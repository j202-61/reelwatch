package com.webbourban.reelwatch_companion

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.EventChannel
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tools.fmc.companion.BleLink
import tools.fmc.companion.wire.KSession
class MainActivity : FlutterActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var bleLink: BleLink? = null
    private var session: KSession? = null
    private var benchmarkJob: Job? = null
    private var pendingConnectResult: MethodChannel.Result? = null
    private var eventSink: EventChannel.EventSink? = null

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)

        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, METHOD_CHANNEL)
            .setMethodCallHandler(::handleMethodCall)

        EventChannel(flutterEngine.dartExecutor.binaryMessenger, EVENT_CHANNEL)
            .setStreamHandler(object : EventChannel.StreamHandler {
                override fun onListen(arguments: Any?, events: EventChannel.EventSink?) {
                    eventSink = events
                }

                override fun onCancel(arguments: Any?) {
                    eventSink = null
                }
            })
    }

    private fun handleMethodCall(call: MethodCall, result: MethodChannel.Result) {
        when (call.method) {
            "connect" -> connectOrRequestPermission(result)
            "benchmark" -> runBenchmark(result)
            "benchmarkMtu" -> runMtuBenchmark(result)
            "benchmarkPipeline" -> runPipelineBenchmark(result)
            "stop" -> {
                benchmarkJob?.cancel()
                result.success(null)
            }
            else -> result.notImplemented()
        }
    }

    private fun requiredPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    private fun hasBluetoothPermissions(): Boolean =
        requiredPermissions().all {
            checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
        }

    private fun connectOrRequestPermission(result: MethodChannel.Result) {
        if (session != null) {
            result.success(mapOf(
                "device" to (bleLink?.watchName ?: "CMF Watch"),
                "mtu" to (bleLink?.negotiatedMtu ?: 23)
            ))
            return
        }
        if (pendingConnectResult != null) {
            result.error("CONNECTING", "Une connexion est déjà en cours.", null)
            return
        }
        if (!hasBluetoothPermissions()) {
            pendingConnectResult = result
            requestPermissions(requiredPermissions(), REQUEST_BLUETOOTH)
            return
        }
        connect(result)
    }

    @Suppress("DEPRECATION")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_BLUETOOTH) return

        val result = pendingConnectResult
        pendingConnectResult = null
        if (result == null) return

        if (hasBluetoothPermissions()) {
            connect(result)
        } else {
            result.error(
                "PERMISSION_DENIED",
                "Les permissions Bluetooth sont nécessaires pour joindre la montre.",
                null
            )
        }
    }

    private fun connect(result: MethodChannel.Result) {
        emitStatus("Connexion BLE à la CMF Watch…")
        scope.launch {
            var candidate: BleLink? = null
            try {
                emitStatus("Recherche de la montre et connexion GATT…")
                val opened = withContext(Dispatchers.IO) {
                    candidate = BleLink(applicationContext)
                    withContext(Dispatchers.Main.immediate) {
                        candidate!!.connect(scan = true)
                    }
                    try {
                        emitStatus("GATT prêt · MTU ${candidate!!.negotiatedMtu} · ouverture du shell FMC…")
                        KSession.open(candidate!!)
                    } catch (error: Exception) {
                        Log.e("ReelWatch", "BLE connect failed inside IO block", error)
                        withContext(Dispatchers.Main.immediate) { candidate?.disconnect() }
                        throw error
                    }
                }
                bleLink = candidate
                session = opened.first
                emitStatus("Shell FMC OK · canal applicatif ouvert")
                val deviceName = candidate?.watchName ?: "CMF Watch"
                emitStatus("Canal FMC K connecté · $deviceName")
                result.success(mapOf(
                    "device" to deviceName,
                    "mtu" to (candidate?.negotiatedMtu ?: 23)
                ))
            } catch (error: Exception) {
                Log.e("ReelWatch", "BLE connect failed", error)
                candidate?.disconnect()
                val message = error.message ?: error.javaClass.simpleName
                emitStatus("ERREUR ${error.javaClass.simpleName} : $message")
                result.error("BLE_CONNECT_FAILED", message, null)
            }
        }
    }

    private fun runBenchmark(result: MethodChannel.Result) {
        val activeSession = session
        if (activeSession == null) {
            result.error("NOT_CONNECTED", "Connecte d'abord la CMF Watch.", null)
            return
        }
        if (benchmarkJob?.isActive == true) {
            result.error("BENCHMARK_RUNNING", "Un benchmark est déjà en cours.", null)
            return
        }

        emitStatus("Benchmark BLE en cours…")
        benchmarkJob = scope.launch {
            try {
                val measurements = mutableListOf<Map<String, Any>>()
                for (size in listOf(20, 64, 120)) {
                    emitStatus("Mesure du débit · messages de $size octets…")
                    val metric = withContext(Dispatchers.IO) {
                        val payload = ByteArray(size) { index ->
                            ((index * 31 + size) and 0xFF).toByte()
                        }
                        var bytesSent = 0L
                        var messages = 0
                        val start = SystemClock.elapsedRealtimeNanos()
                        val deadline = start + TEST_DURATION_NS
                        while (SystemClock.elapsedRealtimeNanos() < deadline) {
                            activeSession.send(payload)
                            bytesSent += size
                            messages++
                        }
                        val seconds =
                            (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000_000.0
                        val kibPerSecond = bytesSent / 1024.0 / seconds
                        val megabitsPerSecond = bytesSent * 8.0 / 1_000_000.0 / seconds
                        mapOf(
                            "size" to size,
                            "messages" to messages,
                            "bytes" to bytesSent,
                            "seconds" to seconds,
                            "kib_s" to kibPerSecond,
                            "mbit_s" to megabitsPerSecond
                        )
                    }
                    measurements += metric
                }
                emitStatus("Benchmark terminé")
                result.success(measurements)
            } catch (cancelled: CancellationException) {
                emitStatus("Benchmark arrêté")
                result.error("BENCHMARK_CANCELLED", "Benchmark arrêté.", null)
                throw cancelled
            } catch (error: Exception) {
                val message = error.message ?: error.javaClass.simpleName
                emitStatus("Benchmark interrompu : $message")
                result.error("BENCHMARK_FAILED", message, null)
            } finally {
                benchmarkJob = null
            }
        }
    }



    private fun runPipelineBenchmark(result: MethodChannel.Result) {
        val activeSession = session
        if (activeSession == null) {
            result.error("NOT_CONNECTED", "Connecte d'abord la CMF Watch.", null)
            return
        }
        if (benchmarkJob?.isActive == true) {
            result.error("BENCHMARK_RUNNING", "Un benchmark est déjà en cours.", null)
            return
        }

        emitStatus("Benchmark pipeline FMC en cours…")
        benchmarkJob = scope.launch {
            try {
                val measurements = mutableListOf<Map<String, Any>>()
                val payload = ByteArray(120) { index -> ((index * 31 + 120) and 0xFF).toByte() }
                for (window in listOf(1, 2, 4, 8)) {
                    emitStatus("Pipeline · fenêtre de $window message(s)…")
                    val metric = withContext(Dispatchers.IO) {
                        var bytesSent = 0L
                        var messages = 0
                        var retries = 0
                        val start = SystemClock.elapsedRealtimeNanos()
                        val deadline = start + TEST_DURATION_NS
                        while (SystemClock.elapsedRealtimeNanos() < deadline) {
                            val count = minOf(window, 8)
                            retries += activeSession.sendWindow(payload, count)
                            bytesSent += 120L * count
                            messages += count
                        }
                        val seconds =
                            (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000_000.0
                        mapOf(
                            "window" to window,
                            "size" to 120,
                            "messages" to messages,
                            "bytes" to bytesSent,
                            "retries" to retries,
                            "seconds" to seconds,
                            "kib_s" to bytesSent / 1024.0 / seconds,
                            "mbit_s" to bytesSent * 8.0 / 1_000_000.0 / seconds
                        )
                    }
                    measurements += metric
                }
                emitStatus("Benchmark pipeline terminé")
                result.success(measurements)
            } catch (cancelled: CancellationException) {
                emitStatus("Benchmark pipeline arrêté")
                result.error("BENCHMARK_CANCELLED", "Benchmark arrêté.", null)
                throw cancelled
            } catch (error: Exception) {
                val message = error.message ?: error.javaClass.simpleName
                emitStatus("Benchmark pipeline interrompu : $message")
                result.error("BENCHMARK_FAILED", message, null)
            } finally {
                benchmarkJob = null
            }
        }
    }

    private fun runMtuBenchmark(result: MethodChannel.Result) {
        if (benchmarkJob?.isActive == true) {
            result.error("BENCHMARK_RUNNING", "Un benchmark est déjà en cours.", null)
            return
        }
        if (!hasBluetoothPermissions()) {
            result.error("PERMISSION_DENIED", "Les permissions Bluetooth sont nécessaires.", null)
            return
        }

        emitStatus("Préparation du test MTU…")
        benchmarkJob = scope.launch {
            val measurements = mutableListOf<Map<String, Any>>()
            var lastWorkingLink: BleLink? = null
            var lastWorkingSession: KSession? = null
            try {
                // Chaque valeur est testée sur une nouvelle connexion GATT.
                for (requested in listOf(64, 128, 185, 247)) {
                    lastWorkingLink?.disconnect()
                    lastWorkingLink = null
                    lastWorkingSession = null
                    bleLink = null
                    session = null
                    val candidate = BleLink(applicationContext)
                    try {
                        emitStatus("Connexion · MTU demandé $requested…")
                        val opened = withContext(Dispatchers.IO) {
                            candidate.connect(scan = true, requestedMtu = requested)
                            val openedSession = KSession.open(candidate).first
                            val actualMtu = candidate.negotiatedMtu
                            val maxPayload = (1..128).lastOrNull { size ->
                                val encryptedBody = ((size + 5) / 16 + 1) * 16
                                11 + encryptedBody <= actualMtu - 3
                            } ?: 0
                            if (maxPayload == 0) {
                                throw IllegalStateException(
                                    "MTU négocié $actualMtu trop petit pour une trame FMC"
                                )
                            }

                            val payload = ByteArray(maxPayload) { index ->
                                ((index * 31 + requested) and 0xFF).toByte()
                            }
                            var bytesSent = 0L
                            var messages = 0
                            val start = SystemClock.elapsedRealtimeNanos()
                            val deadline = start + TEST_DURATION_NS
                            while (SystemClock.elapsedRealtimeNanos() < deadline) {
                                openedSession.send(payload)
                                bytesSent += maxPayload
                                messages++
                            }
                            val seconds =
                                (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000_000.0
                            mapOf(
                                "requested_mtu" to requested,
                                "mtu" to actualMtu,
                                "size" to maxPayload,
                                "messages" to messages,
                                "bytes" to bytesSent,
                                "seconds" to seconds,
                                "kib_s" to bytesSent / 1024.0 / seconds,
                                "mbit_s" to bytesSent * 8.0 / 1_000_000.0 / seconds
                            ) to openedSession
                        }
                        measurements += opened.first
                        lastWorkingLink = candidate
                        lastWorkingSession = opened.second
                        emitStatus(
                            "MTU demandé $requested · négocié ${candidate.negotiatedMtu} · test terminé"
                        )
                    } catch (cancelled: CancellationException) {
                        candidate.disconnect()
                        throw cancelled
                    } catch (error: Exception) {
                        candidate.disconnect()
                        measurements += mapOf(
                            "requested_mtu" to requested,
                            "error" to (error.message ?: error.javaClass.simpleName)
                        )
                    }
                }
                bleLink = lastWorkingLink
                session = lastWorkingSession
                emitStatus("Test MTU terminé")
                result.success(measurements)
            } catch (cancelled: CancellationException) {
                lastWorkingLink?.disconnect()
                emitStatus("Test MTU arrêté")
                result.error("BENCHMARK_CANCELLED", "Test MTU arrêté.", null)
                throw cancelled
            } catch (error: Exception) {
                lastWorkingLink?.disconnect()
                val message = error.message ?: error.javaClass.simpleName
                emitStatus("Test MTU interrompu : $message")
                result.error("BENCHMARK_FAILED", message, null)
            } finally {
                benchmarkJob = null
            }
        }
    }

    private fun emitStatus(status: String) {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            eventSink?.success(mapOf("status" to status))
        } else {
            runOnUiThread {
                eventSink?.success(mapOf("status" to status))
            }
        }
    }

    override fun onDestroy() {
        benchmarkJob?.cancel()
        bleLink?.disconnect()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val METHOD_CHANNEL = "reelwatch/ble"
        private const val EVENT_CHANNEL = "reelwatch/ble/events"
        private const val REQUEST_BLUETOOTH = 410
        private const val TEST_DURATION_NS = 5_000_000_000L
    }
}
