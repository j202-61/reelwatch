package tools.fmc.companion

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.os.Build
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import tools.fmc.companion.wire.Link
import tools.fmc.companion.wire.Uuid

@SuppressLint("MissingPermission")
class BleLink(private val context: Context) : Link {
    private val manager = context.getSystemService(BluetoothManager::class.java)
    private var gatt: BluetoothGatt? = null
    private val chars = mutableMapOf<String, BluetoothGattCharacteristic>()
    private val handlers = CopyOnWriteArrayList<(String, ByteArray) -> Unit>()
    private val ops = Mutex()
    private class Step(val op: Op, val done: CompletableDeferred<Unit> = CompletableDeferred())
    private enum class Op { CONNECT, MTU, SERVICES, DESCRIPTOR, WRITE }
    @Volatile private var step: Step? = null
    @Volatile private var dropped = false
    @Volatile private var mtu = 23
    val negotiatedMtu: Int get() = mtu
    var watchName: String? = null
        private set

    suspend fun connect(scan: Boolean = true, requestedMtu: Int = 247) {
        val adapter = manager?.adapter ?: error("Bluetooth indisponible")
        check(adapter.isEnabled) { "Bluetooth désactivé" }
        fun isWatch(device: BluetoothDevice) =
            device.name?.startsWith("CMF Watch") == true

        val device = manager.getConnectedDevices(BluetoothProfile.GATT).firstOrNull(::isWatch)
            ?: adapter.bondedDevices.firstOrNull {
                isWatch(it) && it.type != BluetoothDevice.DEVICE_TYPE_CLASSIC
            }
            ?: (if (scan) scanForWatch() else null)
            ?: error("Aucune CMF Watch trouvée. Vérifie qu'elle est appairée dans Nothing X.")

        watchName = device.name
        dropped = false
        gattStep(Op.CONNECT) {
            gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
        }
        val connection = gatt ?: error("Connexion GATT impossible")
        require(requestedMtu in 23..517) { "MTU demandé invalide" }
        gattStep(Op.MTU) { connection.requestMtu(requestedMtu) }
        gattStep(Op.SERVICES) { connection.discoverServices() }

        val required = listOf(Uuid.CMD_WRITE, Uuid.CMD_NOTIFY, Uuid.SHELL_WRITE, Uuid.SHELL_NOTIFY)
        val notify = listOf(Uuid.CMD_NOTIFY, Uuid.SHELL_NOTIFY)
        for (service in connection.services) for (characteristic in service.characteristics) {
            val id = characteristic.uuid.toString().uppercase()
            if (id in required) chars[id] = characteristic
        }
        check(required.all { it in chars }) {
            "Caractéristiques FMC manquantes (service GATT incomplet)"
        }
        for (id in notify) {
            val characteristic = chars[id] ?: continue
            check(connection.setCharacteristicNotification(characteristic, true)) {
                "Impossible d'activer les notifications BLE"
            }
            val descriptor = characteristic.getDescriptor(CCCD)
                ?: error("Descripteur CCCD absent pour $id")
            gattStep(Op.DESCRIPTOR) { writeDescriptor(connection, descriptor) }
        }
    }

    fun disconnect() {
        gatt?.run {
            disconnect()
            close()
        }
        gatt = null
        dropped = true
        step?.done?.completeExceptionally(IllegalStateException("Connexion BLE perdue"))
    }

    override fun onNotify(handler: (String, ByteArray) -> Unit) {
        handlers += handler
    }

    override suspend fun write(uuid: String, data: ByteArray) = ops.withLock {
        val connection = gatt?.takeUnless { dropped } ?: error("Connexion BLE perdue")
        val characteristic = chars[uuid.uppercase()]
            ?: error("Caractéristique BLE absente: $uuid")
        val noResponse =
            characteristic.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0
        val writeType = if (data.size > mtu - 3 || !noResponse) {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        }
        stepLocked(Op.WRITE) {
            if (Build.VERSION.SDK_INT >= 33) {
                connection.writeCharacteristic(characteristic, data, writeType) ==
                    BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                characteristic.writeType = writeType
                @Suppress("DEPRECATION")
                characteristic.value = data
                @Suppress("DEPRECATION")
                connection.writeCharacteristic(characteristic)
            }
        }
    }

    private fun writeDescriptor(
        connection: BluetoothGatt,
        descriptor: BluetoothGattDescriptor
    ): Boolean {
        val value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        return if (Build.VERSION.SDK_INT >= 33) {
            connection.writeDescriptor(descriptor, value) == BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            descriptor.value = value
            @Suppress("DEPRECATION")
            connection.writeDescriptor(descriptor)
        }
    }

    private suspend fun gattStep(op: Op, start: () -> Any?) =
        ops.withLock { stepLocked(op, start) }

    private suspend fun stepLocked(op: Op, start: () -> Any?) {
        val current = Step(op)
        step = current
        val accepted = withContext(Dispatchers.Main.immediate) { start() }
        if (accepted == false) error("Android a refusé l'opération GATT: $op")
        withTimeout(15_000) { current.done.await() }
    }

    private suspend fun scanForWatch(): BluetoothDevice? {
        val scanner = manager?.adapter?.bluetoothLeScanner ?: return null
        val found = CompletableDeferred<BluetoothDevice>()
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                if ((result.scanRecord?.deviceName ?: result.device.name)
                        ?.startsWith("CMF Watch") == true
                ) {
                    found.complete(result.device)
                }
            }
        }
        withContext(Dispatchers.Main.immediate) { scanner.startScan(callback) }
        return try {
            withTimeoutOrNull(10_000) { found.await() }
        } finally {
            withContext(Dispatchers.Main.immediate) { scanner.stopScan(callback) }
        }
    }

    private fun finish(op: Op, status: Int) {
        val current = step?.takeIf { it.op == op } ?: return
        if (status == BluetoothGatt.GATT_SUCCESS) current.done.complete(Unit)
        else current.done.completeExceptionally(IllegalStateException("Erreur GATT $status"))
    }

    private fun dispatch(characteristic: BluetoothGattCharacteristic, value: ByteArray) {
        val id = characteristic.uuid.toString().uppercase()
        handlers.forEach { handler -> handler(id, value) }
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(
            gatt: BluetoothGatt,
            status: Int,
            newState: Int
        ) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED ->
                    finish(Op.CONNECT, BluetoothGatt.GATT_SUCCESS)
                BluetoothProfile.STATE_DISCONNECTED -> {
                    dropped = true
                    step?.done?.completeExceptionally(
                        IllegalStateException("Connexion BLE perdue (status $status)")
                    )
                }
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, value: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) mtu = value
            finish(Op.MTU, BluetoothGatt.GATT_SUCCESS)
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) =
            finish(Op.SERVICES, status)

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int
        ) = finish(Op.DESCRIPTOR, status)

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) = finish(Op.WRITE, status)

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) = dispatch(characteristic, value)

        @Deprecated("Android 12 and older")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            @Suppress("DEPRECATION")
            if (Build.VERSION.SDK_INT < 33) {
                dispatch(characteristic, characteristic.value?.copyOf() ?: return)
            }
        }
    }

    private companion object {
        val CCCD: UUID =
            UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }
}
