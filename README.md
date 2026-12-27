# SONIQRA IA

**Sonido inteligente que se adapta a tu ritmo.**

SONIQRA IA es el proyecto personal de Guille para una app Android de música con DJ IA: biblioteca, búsqueda, playlists, letras sincronizadas, cola y reproducción, con una experiencia propia en desarrollo.

## Estado

- **Android primero:** en desarrollo, todavía sin publicación en tienda ni Release.
- Diseño aprobado: distribución estilo Spotify en horizontal, con cristal translúcido tipo FENORA.
- **Aplicación aparte:** package Android `com.guillermo2g.soniqraia` (debug: `com.guillermo2g.soniqraia.debug`), para coexistir con Orchard sin reemplazarla.
- APK debug: pendiente de habilitar/publicar el workflow **Android CI** en GitHub Actions; al correr, dejará el artifact `SONIQRA-IA-Debug-APK`.

## Base y créditos

Este repositorio es un fork de [Orchard](https://github.com/SFG5453/Orchard), creado por SFG5453 y colaboradores. SONIQRA IA conserva los avisos de autoría y licencias del proyecto original.

- Código principal: **AGPL-3.0-or-later** (ver `LICENSE`).
- Motor de mezcla Earmark / Adaptive Mix: **PolyForm Shield** (ver `LICENSE-POLYFORM-SHIELD` y `LICENSE-EXCEPTION.md`).

SONIQRA IA no está afiliada ni respaldada por Google, YouTube, Apple o Qobuz.

## Desarrollo Android

Requisitos y estructura están en `mobile/README.md`. Compilación local de referencia:

```bash
npm ci --prefix providers/youtube
cd mobile/android
./gradlew assembleDebug
```

El APK debug generado por CI es solo para pruebas personales.
