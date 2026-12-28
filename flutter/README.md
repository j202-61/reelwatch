# ReelWatch Companion (Flutter)

Interface Flutter du compagnon ReelWatch. La plateforme Android héberge le transport FMC natif en Kotlin.

## Prérequis Linux

- Flutter stable avec la cible Android
- JDK 17
- Android SDK command-line tools + platform-tools
- Un téléphone Android 12 ou supérieur
- La montre CMF Watch 3 Pro appairée dans Nothing X

## Générer la plateforme Android

Si le dossier `android/` n'existe pas encore :

```bash
flutter create --platforms=android --org com.webbourban .
```

Puis :

```bash
flutter pub get
flutter build apk --debug
```

APK : `build/app/outputs/flutter-apk/app-debug.apk`.

## Transport natif FMC

Le pont Kotlin est branché aux canaux Flutter suivants :

- MethodChannel : `reelwatch/ble` — `connect`, `benchmark`, `benchmarkMtu`, `benchmarkPipeline`, `stop`.
- EventChannel : `reelwatch/ble/events` — états de connexion et de benchmark.
- BLE GATT + canal FMC K : découverte de la montre, notifications, chiffrement et accusés de réception.
- Benchmark classique : messages applicatifs de 20, 64 et 120 octets, cinq secondes par taille.\n- Benchmark MTU : demande 64, 128, 185 et 247 sur des connexions distinctes.\n- Benchmark pipeline : messages de 120 octets par fenêtres de 1, 2, 4 et 8, cinq secondes par fenêtre. Les réponses FMC n'ayant pas d'identifiant de transaction, les écritures restent ordonnées et les réponses sont collectées dans le même ordre. Les réponses FULL/PAUSED sont réessayées individuellement.

Le benchmark mesure le débit utile téléphone → application montre, ACK FMC compris. Il ne mesure pas encore le flux vidéo ni le débit inverse.

## Test sur matériel

1. Installer et lancer ReelWatch sur la CMF Watch 3 Pro.
2. Laisser la montre appairée dans Nothing X.
3. Installer l'APK compagnon sur le CMF Phone 1.
4. Ouvrir ReelWatch Companion et autoriser les permissions Bluetooth.
5. Appuyer sur **Connecter la CMF Watch**, puis lancer **Mesurer le débit BLE** ou **Tester le pipeline FMC**.

Le transport est porté depuis l'implémentation FMC communautaire et reste à valider sur le matériel réel. Une connexion réussie et des mesures cohérentes sont donc encore à confirmer.

## Architecture

- Flutter/Dart : interface et affichage des mesures.
- Kotlin Android : BLE GATT, canal FMC K, chiffrement et ACK.
- Watch : récepteur Rust ReelWatch et protocole RGB565.

Les sources Kotlin historiques restent dans `../android/` comme référence. Voir `NOTICE.md` pour l'attribution du code FMC adapté.
