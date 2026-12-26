# ReelWatch — application montre

Application Rust `no_std` destinée au loader FMC. Elle reçoit un flux d'image RGB565 envoyé par le compagnon Android et dessine progressivement les blocs dans le framebuffer de la montre.

## Build avec le SDK FMC

Le SDK FMC construit les apps dans son propre workspace. Cette arborescence est un modèle de crate à intégrer au checkout du SDK :

1. Cloner [fmctools/cmf-watch-sdk](https://github.com/fmctools/cmf-watch-sdk).
2. Copier le contenu de ce dossier dans `sdk/examples/reelwatch/` (les fichiers `Cargo.toml` et `src/`).
3. Ajouter `"examples/reelwatch"` à la liste `members` de `sdk/Cargo.toml`.
4. Depuis la racine du SDK, lancer `scripts/build-app reelwatch 1` (avec les prérequis FMC : Rust target `thumbv7em-none-eabi`, llvm-tools, uv et les outils LLVM).
5. Inspecter le paquet avec `uv run --locked wp2apps info target/reelwatch.wp2app`.

Le manifeste est volontairement identique au modèle d'un exemple FMC : la dépendance `cmf-wp2-app` est résolue par le chemin relatif du workspace SDK. Ce dépôt ne vend pas un binaire précompilé.

## Installation sur la montre

**Ne pas installer avant d'avoir confirmé la compatibilité du paquet avec le loader/stub présents sur la montre.** La cible est la CMF Watch 3 Pro, firmware patché `1.0.1.77`, App Loader rapporté `79eedde4`, Stub `32`. Les sources FMC contiennent des chemins Watch 3 Pro, mais le guide et le SDK restent principalement documentés autour de Watch Pro 2. La compatibilité exacte de ce couple n'a pas encore été démontrée.

Après validation dans l'émulateur et accord explicite, l'installation se fait avec les outils FMC (`wp2apps install`) sur le périphérique détecté. L'installation physique n'est pas lancée par ce dépôt.

## Ce que fait cette version

- Affiche un écran d'attente.
- Reçoit les messages FMC `MESSAGE` et vide toute la file d'attente.
- Décode le protocole temporaire FMC `B5 01 / B5 02 / B5 03`.
- Dessine progressivement les pixels RGB565 directement dans le framebuffer, sans tampon image complet.
- Centre l'image et rejette les dimensions supérieures à l'écran.
- Interrompt proprement la réception lors d'une pause système ; le téléphone doit recommencer avec `START` après reprise.
- Quitte avec le bouton de la montre.

## Format de flux

Voir [docs/bitmap-assets.md](https://github.com/fmctools/cmf-watch-sdk/blob/main/docs/bitmap-assets.md), section *Streaming images from the phone*. Chaque message fait au plus 128 octets ; les blocs DATA contiennent au plus 120 octets de pixels. Il s'agit d'un transport d'image fixe, pas encore d'une lecture vidéo.

Le protocole est repris de l'exemple public `bitmap-stream` du SDK FMC (MIT), avec une implémentation locale et des tests unitaires dans `src/protocol.rs`.

## Limites / validation restante

- Le code n'a pas encore été compilé dans un checkout FMC ni exécuté sur émulateur ou montre physique.
- La compatibilité avec App Loader `79eedde4` / Stub `32` reste à prouver.
- La partie Android actuelle envoie encore des paquets de benchmark synthétiques ; elle n'envoie pas encore les trames `START/DATA/DONE`.
- Pas de décodage vidéo, audio, contrôle de lecture, reprise de flux, CRC par bloc ni retransmission.
