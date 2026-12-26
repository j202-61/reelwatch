# ReelWatch Android · BLE benchmark

Premier APK de diagnostic pour mesurer le débit **applicatif téléphone → CMF Watch 3 Pro** sur le canal FMC K.

## Prérequis

- JDK 17
- Android SDK avec Android 36
- CMF Watch 3 Pro appairée et connectée dans Nothing X
- Firmware patché et App Loader installés
- Application ReelWatch watch déjà lancée sur la montre

## Compiler

Ouvre le dossier `android/` dans Android Studio. Le projet utilise Gradle 8.14.3 et Android Gradle Plugin 8.13.2.

Si Gradle 8.14.3 est déjà installé sur le PC :

```powershell
gradle assembleDebug
```

Pour générer un wrapper local (une seule fois) puis compiler avec lui :

```powershell
gradle wrapper --gradle-version 8.14.3
.\gradlew.bat assembleDebug
```

APK : `app/build/outputs/apk/debug/app-debug.apk`

Installer avec ADB depuis le dossier `android/` :

```powershell
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Mesure

1. Lance ReelWatch sur la montre.
2. Garde Nothing X connecté à la montre.
3. Lance **ReelWatch BLE Bench** sur le téléphone.
4. Accorde les permissions Bluetooth.
5. Appuie sur **Connecter la CMF Watch**.
6. Lance le test.

Le test envoie des messages synthétiques de 20, 64 puis 120 octets, pendant 5 secondes par taille. Chaque envoi attend l'accusé de réception FMC de la montre. Le rapport affiche le débit utile (payload applicatif), le nombre de messages et les octets acceptés.

## Interprétation et limites

- Ce n'est pas le débit radio brut : le temps de chiffrement, les échanges FMC, les ACK et la file de réception sont inclus.
- Les messages sont envoyés séquentiellement, conformément au protocole FMC (pas de parallélisme artificiel).
- Le test mesure uniquement téléphone → montre. Le firmware watch actuel consomme les messages et compte leur nombre ; il ne renvoie pas de flux de données de benchmark.
- Si la connexion GATT secondaire échoue, c'est une limite connue du transport Android FMC : le README amont indique qu'il n'a pas encore été validé sur une vraie montre.
- Aucune clé de canal n'est enregistrée ni affichée. Les données envoyées sont synthétiques.

## Transport

Le transport BLE et les classes WireKit sont adaptées de [fmctools/companion](https://github.com/fmctools/companion), projet MIT. Cette première intégration ne copie que le sous-ensemble nécessaire à l'ouverture du canal K et à l'envoi de messages.
