# NECK CRACK (Android)

APK Android (`com.neckcrack.app`).

- **Chat** (écran principal) : client OpenAI-compatible multi-provider (OpenCode Zen, Kilo Gateway, endpoint personnalisé), modèles free listés depuis `/models`, streaming SSE, rendu `reasoning_content` repliable ("Thoughts"), bouton stop, sélection provider/modèle, réglages (endpoint / clé optionnelle / prompt système), entrée micro, pièce jointe texte, wallpaper PixAI embarqué.
- **Bootstrap sandbox** au premier lancement : télécharge et installe un rootfs Debian bookworm (`aarch64`, proot-distro v4.0.2) dans le stockage privé de l'app, puis ouvre le chat. Pas d'écran terminal.

## Build local

```bash
ANDROID_HOME=/path/to/android-sdk bash build.sh
```

Le script génère `build/neck-crack.apk` (signé avec `keystore/neck.p12`).

## CI

Le workflow `.github/workflows/build.yml` build sur push `main` et publie `build/neck-crack.apk` dans la release rolling `latest`.
