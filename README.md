# NECK CRACK

APK Android (`com.neckcrack.app`) construit par GitHub Actions.

- UI chat OpenCode Zen keyless (`https://opencode.ai/zen/v1`) calquée sur la capture : pill modèle, ring contexte, bulles, **Thoughts** repliables avec barre bleue, input « Ask Anything », chip `WARP ok`, bannière quota free (`429 FreeUsageLimitError` + retry-after) / clé (`401`).
- Modèles free auto-chargés depuis `/models` (défaut `hy4-flash-free`), streaming SSE, bouton stop, attachement fichier texte, dictée vocale.
- Terminal **Ubuntu 24.04 aarch64** sous proot (bundle proot Termux + rootfs proot-distro téléchargé au premier lancement), touches `~ ↑ ↓ ← → ESC TAB CTRL`, chips `+ NOVA / SESS / STOP / PROMPT / MAIS`, test réseau `curl` intégré.
- Wallpaper PixAI embarqué (fond + avatar circulaire + application au wallpaper système via le menu).

## Téléchargement

Dernier APK : onglet **Releases**, tag `latest` — ou artifact `neck-crack-apk` du dernier workflow.

## Build local

```bash
bash build.sh
```

## Notes

- `targetSdkVersion 28` volontaire : permet l'exécution des binaires du rootfs (proot) depuis le stockage applicatif sur Android 10+ (SELinux W^X). `minSdkVersion 26`.
- Signature : `keystore/neck.p12` (pass `neckcrack`), identique à chaque build.
- Statut SELinux/ptrace : si le terminal ne démarre pas sur un appareil, `PROOT_NO_SECCOMP=1` est déjà positionné.
