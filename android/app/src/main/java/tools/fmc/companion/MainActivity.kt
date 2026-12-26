package tools.fmc.companion

import android.Manifest
import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tools.fmc.companion.wire.KSession
import java.util.Locale

class MainActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var link: BleLink? = null
    private var session: KSession? = null
    private var benchmarkJob: Job? = null
    private lateinit var status: TextView
    private lateinit var results: TextView
    private lateinit var connectButton: Button
    private lateinit var benchmarkButton: Button
    private lateinit var stopButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        buildUi()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 28, 24, 24)
        }
        root.addView(TextView(this).apply {
            text = "ReelWatch · BLE benchmark"
            textSize = 24f
        })
        status = TextView(this).apply {
            text = "Non connecté"
            textSize = 16f
            setPadding(0, 20, 0, 20)
        }
        connectButton = Button(this).apply {
            text = "Connecter la CMF Watch"
            setOnClickListener { connectOrRequestPermission() }
        }
        benchmarkButton = Button(this).apply {
            text = "Lancer le test (3 tailles · 5 s)"
            isEnabled = false
            setOnClickListener { runBenchmark() }
        }
        stopButton = Button(this).apply {
            text = "Arrêter"
            isEnabled = false
            setOnClickListener { benchmarkJob?.cancel() }
        }
        results = TextView(this).apply {
            text = "Résultats affichés ici.\n\nLa montre doit être appairée dans Nothing X et ReelWatch doit être lancé dessus."
            textSize = 14f
            setPadding(0, 20, 0, 0)
        }
        root.addView(status)
        root.addView(connectButton)
        root.addView(benchmarkButton)
        root.addView(stopButton)
        root.addView(results)
        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun requiredPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= 31) arrayOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT
        ) else emptyArray()

    private fun connectOrRequestPermission() {
        val missing = requiredPermissions().filter {
            checkSelfPermission(it) != android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            requestPermissions(missing.toTypedArray(), REQUEST_BLUETOOTH)
            return
        }
        connect()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_BLUETOOTH && requiredPermissions().all {
                checkSelfPermission(it) == android.content.pm.PackageManager.PERMISSION_GRANTED
            }) connect()
    }

    private fun connect() {
        connectButton.isEnabled = false
        status.text = "Connexion BLE et ouverture du canal FMC…"
        scope.launch {
            try {
                val pair = withContext(Dispatchers.IO) {
                    val newLink = BleLink(this@MainActivity)
                    newLink.connect(scan = true)
                    try {
                        val opened = KSession.open(newLink)
                        newLink to opened.first
                    } catch (e: Exception) {
                        newLink.disconnect()
                        throw e
                    }
                }
                link = pair.first
                session = pair.second
                status.text = "Connecté à ${link?.watchName ?: "CMF Watch"} · MTU ${link?.negotiatedMtu ?: "?"}"
                benchmarkButton.isEnabled = true
                results.text = "Canal FMC K ouvert. Prêt à mesurer le débit applicatif."
            } catch (e: Exception) {
                status.text = "Échec de connexion"
                results.text = e.message ?: e.javaClass.simpleName
                connectButton.isEnabled = true
            }
        }
    }

    private fun runBenchmark() {
        val activeSession = session ?: return
        benchmarkButton.isEnabled = false
        stopButton.isEnabled = true
        results.text = "Test en cours…\nNe quitte pas l'application et laisse ReelWatch ouvert sur la montre."
        benchmarkJob = scope.launch {
            val report = StringBuilder()
            try {
                for (size in listOf(20, 64, 120)) {
                    val metrics = withContext(Dispatchers.IO) {
                        val payload = ByteArray(size) { i -> ((i * 31 + size) and 0xFF).toByte() }
                        var sent = 0L
                        var messages = 0
                        val start = SystemClock.elapsedRealtimeNanos()
                        val deadline = start + 5_000_000_000L
                        while (SystemClock.elapsedRealtimeNanos() < deadline) {
                            activeSession.send(payload)
                            sent += size
                            messages++
                        }
                        val elapsed = (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000_000.0
                        Triple(sent, messages, elapsed)
                    }
                    val (sent, messages, elapsed) = metrics
                    val kib = sent / 1024.0 / elapsed
                    val mbps = sent * 8.0 / 1_000_000.0 / elapsed
                    report.append(String.format(
                        Locale.US,
                        "%d octets/message : %.2f KiB/s · %.3f Mbit/s\n%d messages · %d octets utiles · %.2f s\n\n",
                        size, kib, mbps, messages, sent, elapsed
                    ))
                    results.text = report.toString()
                }
                status.text = "Benchmark terminé"
            } catch (e: CancellationException) {
                status.text = "Benchmark arrêté"
                throw e
            } catch (e: Exception) {
                status.text = "Benchmark interrompu"
                report.append("\nErreur : ").append(e.message ?: e.javaClass.simpleName)
                results.text = report.toString()
            } finally {
                benchmarkButton.isEnabled = session != null
                stopButton.isEnabled = false
            }
        }
    }

    override fun onDestroy() {
        benchmarkJob?.cancel()
        link?.disconnect()
        scope.coroutineContext[Job]?.cancel()
        super.onDestroy()
    }

    companion object {
        private const val REQUEST_BLUETOOTH = 410
    }
}
