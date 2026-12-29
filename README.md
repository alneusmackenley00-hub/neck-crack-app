# NECK CRACK

APK Android (`com.neckcrack.app`) — écran de chat OpenCode Zen, construit par GitHub Actions.

- Écran de chat uniquement, calqué sur la capture : boutons ronds dans la barre du haut (☰, pill modèle, ring contexte, ⋮), bulles avec avatar, **Thoughts** repliables avec barre bleue, input « Ask Anything » avec `+`, micro et bouton envoyer/stop.
- Endpoint `https://opencode.ai/zen/v1` keyless par défaut, modèles free chargés depuis `/models` (défaut `hy4-flash-free`), streaming SSE, bannière quota free (`429` + retry-after) / clé (`401`).
- Wallpaper PixAI embarqué (fond discret + avatar circulaire + application au wallpaper système via le menu).

## Téléchargement

Dernier APK : onglet **Releases**, tag `latest`.

## Build local

```bash
bash build.sh
```

## Notes

- Signature : `keystore/neck.p12` (pass `neckcrack`), identique à chaque build.
- `minSdkVersion 26`, `targetSdkVersion 28`.
