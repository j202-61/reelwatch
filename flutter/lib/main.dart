import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

void main() => runApp(const ReelWatchApp());

class ReelWatchApp extends StatelessWidget {
  const ReelWatchApp({super.key});

  @override
  Widget build(BuildContext context) => MaterialApp(
        title: 'ReelWatch',
        debugShowCheckedModeBanner: false,
        theme: ThemeData(
          colorScheme: ColorScheme.fromSeed(
            seedColor: const Color(0xFF8B5CF6),
            brightness: Brightness.dark,
          ),
          useMaterial3: true,
        ),
        home: const BenchPage(),
      );
}

class BenchPage extends StatefulWidget {
  const BenchPage({super.key});

  @override
  State<BenchPage> createState() => _BenchPageState();
}

class _BenchPageState extends State<BenchPage> {
  static const _methods = MethodChannel('reelwatch/ble');
  static const _events = EventChannel('reelwatch/ble/events');

  String _status = 'Prêt à connecter la montre';
  String _device = 'Aucune montre connectée';
  bool _connecting = false;
  bool _running = false;
  List<Map<String, dynamic>> _results = const [];
  String? _error;
  final List<String> _logs = [];

  @override
  void initState() {
    super.initState();
    _events.receiveBroadcastStream().listen((event) {
      if (!mounted || event is! Map) return;
      final message = event['status']?.toString() ?? '';
      if (message.isEmpty) return;
      setState(() {
        _status = message;
        _logs.add('[${DateTime.now().toIso8601String().substring(11, 23)}] $message');
        if (_logs.length > 250) _logs.removeAt(0);
      });
    }, onError: (Object error) {
      if (mounted) setState(() => _error = error.toString());
    });
  }

  void _logResults(String label, List<Map<String, dynamic>> rows) {
    final timestamp = DateTime.now().toIso8601String().substring(11, 23);
    setState(() {
      _logs.add('[$timestamp] $label · ${rows.length} mesure(s)');
      for (final row in rows) {
        final parts = <String>[];
        if (row.containsKey('window')) parts.add('fenêtre=${row['window']}');
        if (row.containsKey('requested_mtu')) {
          parts.add('MTU demandé=${row['requested_mtu']}');
          parts.add('MTU négocié=${row['mtu'] ?? "—"}');
        }
        if (row.containsKey('size')) parts.add('taille=${row['size']} octets');
        if (row.containsKey('messages')) parts.add('messages=${row['messages']}');
        if (row.containsKey('bytes')) parts.add('volume=${row['bytes']} octets');
        if (row.containsKey('seconds')) {
          final seconds = (row['seconds'] as num).toStringAsFixed(3);
          parts.add('durée=${seconds}s');
        }
        if (row.containsKey('kib_s')) {
          parts.add('débit=${(row['kib_s'] as num).toStringAsFixed(2)} KiB/s');
        }
        if (row.containsKey('mbit_s')) {
          parts.add('${(row['mbit_s'] as num).toStringAsFixed(3)} Mbit/s');
        }
        if (row.containsKey('retries')) parts.add('reprises FULL=${row['retries']}');
        if (row.containsKey('error')) parts.add('ERREUR=${row['error']}');
        _logs.add('[$timestamp]   • ${parts.join(' · ')}');
      }
      if (_logs.length > 250) {
        _logs.removeRange(0, _logs.length - 250);
      }
    });
  }

  Future<void> _copyLogs() async {
    final text = _logs.isEmpty ? 'Aucun log.' : _logs.join('\n');
    await Clipboard.setData(ClipboardData(text: text));
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(
      const SnackBar(content: Text('Logs copiés dans le presse-papiers')),
    );
  }

  Future<void> _clearLogs() async {
    setState(_logs.clear);
  }

  Future<void> _connect() async {
    setState(() {
      _connecting = true;
      _error = null;
      _status = 'Connexion BLE et ouverture du canal FMC K…';
    });
    try {
      final result = await _methods.invokeMapMethod<String, dynamic>('connect');
      setState(() {
        _device = result?['device']?.toString() ?? 'CMF Watch';
        _status = 'Canal FMC K connecté';
      });
    } on PlatformException catch (e) {
      setState(() {
        _error = e.message ?? e.code;
        _status = 'Échec de connexion';
      });
    } finally {
      if (mounted) setState(() => _connecting = false);
    }
  }

  Future<void> _benchmark() async {
    setState(() {
      _running = true;
      _error = null;
      _results = const [];
      _status = 'Benchmark en cours…';
    });
    try {
      final raw = await _methods.invokeListMethod<dynamic>('benchmark');
      final rows = (raw ?? [])
          .whereType<Map>()
          .map((row) => Map<String, dynamic>.from(row))
          .toList();
      setState(() {
        _results = rows;
        _status = 'Benchmark terminé';
      });
      _logResults('Résultats benchmark BLE', rows);
    } on PlatformException catch (e) {
      setState(() {
        _error = e.message ?? e.code;
        _status = 'Benchmark interrompu';
      });
    } finally {
      if (mounted) setState(() => _running = false);
    }
  }

  Future<void> _benchmarkMtu() async {
    setState(() {
      _running = true;
      _error = null;
      _results = const [];
      _status = 'Test des MTU BLE en cours…';
    });
    try {
      final raw = await _methods.invokeListMethod<dynamic>('benchmarkMtu');
      final rows = (raw ?? [])
          .whereType<Map>()
          .map((row) => Map<String, dynamic>.from(row))
          .toList();
      setState(() {
        _results = rows;
        _status = 'Test MTU terminé';
      });
      _logResults('Résultats test MTU', rows);
    } on PlatformException catch (e) {
      setState(() {
        _error = e.message ?? e.code;
        _status = 'Test MTU interrompu';
      });
    } finally {
      if (mounted) setState(() => _running = false);
    }
  }


  Future<void> _benchmarkPipeline() async {
    setState(() {
      _running = true;
      _error = null;
      _results = const [];
      _status = 'Benchmark du pipeline FMC en cours…';
    });
    try {
      final raw = await _methods.invokeListMethod<dynamic>('benchmarkPipeline');
      final rows = (raw ?? [])
          .whereType<Map>()
          .map((row) => Map<String, dynamic>.from(row))
          .toList();
      setState(() {
        _results = rows;
        _status = 'Benchmark pipeline terminé';
      });
      _logResults('Résultats benchmark pipeline FMC', rows);
    } on PlatformException catch (e) {
      setState(() {
        _error = e.message ?? e.code;
        _status = 'Benchmark pipeline interrompu';
      });
    } finally {
      if (mounted) setState(() => _running = false);
    }
  }

  Future<void> _stop() async {
    await _methods.invokeMethod<void>('stop');
    setState(() => _status = 'Arrêt demandé…');
  }

  @override
  Widget build(BuildContext context) {
    final connected = _device != 'Aucune montre connectée';
    return Scaffold(
      appBar: AppBar(
        title: const Text('ReelWatch'),
        actions: [
          Padding(
            padding: const EdgeInsets.only(right: 16),
            child: Center(
              child: Text('BLE BENCH',
                  style: Theme.of(context).textTheme.labelSmall),
            ),
          ),
        ],
      ),
      body: ListView(
        padding: const EdgeInsets.all(20),
        children: [
          Card(
            child: Padding(
              padding: const EdgeInsets.all(18),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(children: [
                    Icon(
                      connected ? Icons.watch : Icons.watch_off,
                      size: 28,
                    ),
                    const SizedBox(width: 12),
                    Expanded(
                      child: Text(_device,
                          style: Theme.of(context).textTheme.titleMedium),
                    ),
                    if (connected)
                      const Icon(Icons.check_circle, color: Colors.green),
                  ]),
                  const SizedBox(height: 14),
                  Text(_status),
                  if (_connecting) ...[
                    const SizedBox(height: 12),
                    const LinearProgressIndicator(),
                  ],
                ],
              ),
            ),
          ),
          const SizedBox(height: 16),
          FilledButton.icon(
            onPressed: _connecting || _running ? null : _connect,
            icon: const Icon(Icons.bluetooth_searching),
            label: Text(_connecting ? 'Connexion…' : 'Connecter la CMF Watch'),
          ),
          const SizedBox(height: 10),
          FilledButton.tonalIcon(
            onPressed: connected && !_running ? _benchmark : null,
            icon: const Icon(Icons.speed),
            label: const Text('Mesurer le débit BLE'),
          ),
          FilledButton.tonalIcon(
            onPressed: connected && !_running ? _benchmarkMtu : null,
            icon: const Icon(Icons.tune),
            label: const Text('Tester plusieurs MTU (≈ 20 s)'),
          ),
          FilledButton.tonalIcon(
            onPressed: connected && !_running ? _benchmarkPipeline : null,
            icon: const Icon(Icons.swap_horiz),
            label: const Text('Tester le pipeline FMC (≈ 20 s)'),
          ),
          if (_running) ...[
            const SizedBox(height: 10),
            OutlinedButton.icon(
              onPressed: _stop,
              icon: const Icon(Icons.stop),
              label: const Text('Arrêter le test'),
            ),
          ],
          if (_error != null) ...[
            const SizedBox(height: 16),
            Card(
              color: Theme.of(context).colorScheme.errorContainer,
              child: Padding(
                padding: const EdgeInsets.all(14),
                child: Text(_error!),
              ),
            ),
          ],
          const SizedBox(height: 24),
          Row(
            children: [
              Expanded(
                child: Text('Journal de diagnostic',
                    style: Theme.of(context).textTheme.titleLarge),
              ),
              IconButton(
                tooltip: 'Copier les logs',
                onPressed: _logs.isEmpty ? null : _copyLogs,
                icon: const Icon(Icons.copy),
              ),
              IconButton(
                tooltip: 'Vider les logs',
                onPressed: _logs.isEmpty ? null : _clearLogs,
                icon: const Icon(Icons.delete_outline),
              ),
            ],
          ),
          Container(
            constraints: const BoxConstraints(maxHeight: 230),
            width: double.infinity,
            padding: const EdgeInsets.all(12),
            decoration: BoxDecoration(
              color: Theme.of(context).colorScheme.surfaceContainerHighest,
              borderRadius: BorderRadius.circular(12),
            ),
            child: SingleChildScrollView(
              child: SelectableText(
                _logs.isEmpty ? 'Les événements apparaîtront ici.' : _logs.join('\n'),
                style: const TextStyle(
                  fontFamily: 'monospace',
                  fontSize: 11,
                  height: 1.4,
                ),
              ),
            ),
          ),
          const SizedBox(height: 24),
          Text('Résultats', style: Theme.of(context).textTheme.titleLarge),
          const SizedBox(height: 8),
          if (_results.isEmpty)
            const Text('Les mesures apparaîtront ici après le premier test.')
          else
            ..._results.map((r) => Card(
                  child: ListTile(
                    title: Text(r.containsKey('requested_mtu')
                        ? 'MTU demandé ${r['requested_mtu']} · négocié ${r['mtu'] ?? "—"}'
                        : r.containsKey('window')
                            ? 'Pipeline · fenêtre ${r['window']} · ${r['size']} octets'
                            : '${r['size']} octets / message'),
                    subtitle: Text([
                      '${r['messages']} messages',
                      '${r['bytes']} octets',
                      '${r['seconds']} s',
                      if (r.containsKey('retries'))
                        '${r['retries']} reprises FULL',
                    ].join(' · ')),
                    trailing: Column(
                      mainAxisAlignment: MainAxisAlignment.center,
                      crossAxisAlignment: CrossAxisAlignment.end,
                      children: [
                        Text('${r['kib_s']} KiB/s',
                            style: Theme.of(context).textTheme.titleMedium),
                        Text('${r['mbit_s']} Mbit/s',
                            style: Theme.of(context).textTheme.bodySmall),
                      ],
                    ),
                  ),
                )),
          const SizedBox(height: 24),
          const Text(
            'Le benchmark mesure le débit applicatif téléphone → montre, '
            'avec les échanges FMC et les accusés de réception inclus.',
          ),
        ],
      ),
    );
  }
}
