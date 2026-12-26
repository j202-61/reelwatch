# ReelWatch Companion (Flutter)

Interface Flutter du compagnon ReelWatch. Le projet Android natif historique reste
dans `../android/` pendant la migration.

## Prérequis Linux

- Flutter stable (avec la cible Android activée)
- JDK 17
- Android SDK command-line tools + platform-tools
- Un téléphone Android 12 ou supérieur

Vérifier l'environnement :

```bash
flutter doctor -v
flutter --version
java -version
```

## Générer la plateforme Android

Depuis ce dossier :

```bash
flutter create --platforms=android --org com.webbourban .
flutter pub get
flutter run
```

Cette première étape valide le shell Flutter. L'écran utilise un MethodChannel
(`reelwatch/ble`) et un EventChannel (`reelwatch/ble/events`) pour parler au
transport BLE Android natif. Le pont Kotlin FMC est la prochaine étape de la
migration ; les appels natifs ne sont donc pas encore disponibles dans ce
scaffold.

## Architecture cible

- Flutter/Dart : interface, état, résultats et prévisualisation.
- Kotlin Android : BLE GATT, canal FMC K, chiffrement et ACK.
- Watch : récepteur Rust ReelWatch et protocole RGB565.

Le transport Kotlin existant est conservé dans `../android/` comme référence
pendant son intégration au plugin Android Flutter.
