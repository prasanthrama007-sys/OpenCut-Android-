# ✂️ OpenCut — free CapCut-style video editor for Android

OpenCut is an open-source video editor for Android, built with Kotlin, Jetpack Compose and
Google's Media3 (ExoPlayer + Transformer). No account, no watermark, no ads, works offline.

## 📲 Download

Go to **[Releases](../../releases/latest)** and download the latest `OpenCut-v1.0.x.apk`,
then open it on your phone (Android 10 or newer). If Android asks, allow
*Install unknown apps* for your browser / file manager.

Every push to `main` is built automatically by GitHub Actions and published as a new release.

## ✨ Features

**Projects**
- Multiple projects, auto-saved, rename / delete
- Import videos and photos from the gallery (system photo picker)

**Timeline (CapCut-style)**
- Fixed centre playhead, scroll to scrub, zoom in/out
- Film-strip thumbnails, text track and audio track
- Undo / redo for every edit

**Clip editing**
- Split at playhead · Trim (range slider) · Delete · Duplicate · Reorder
- Speed 0.25×–4× (pitch preserved)
- Volume 0–200 %, mute
- Rotate 90°, mirror, flip
- Fit / Fill (crop) to canvas
- Freeze frame (inserts a 3 s still at the playhead)
- Photo clips with adjustable duration

**Look**
- 15 filters: Vivid, Pop, Warm, Golden, Cool, Teal, Film, Fade, Vintage, Sepia, Drama, Mono, Noir, Invert…
- Adjust: brightness, contrast, saturation
- "Apply to all clips" for filters and adjustments
- Live preview of filters and transforms

**Text & stickers**
- Text layers with colour, size, bold, background box
- Drag text directly on the preview; quick "Center" / "Caption" positions
- Copy a text layer to all clips
- 64 emoji stickers

**Audio**
- Background music from any audio file, auto-loops, volume control
- "Mute original" in one tap

**Canvas & export**
- Aspect ratios: 9:16, 16:9, 1:1, 4:5, 3:4, 4:3, 21:9 (letter-boxed or filled)
- Export 480p / 720p / 1080p / 2K / 4K, H.264 + AAC MP4
- Saved to `Movies/OpenCut`, with Play and Share buttons

## 🚧 Not included (yet)

CapCut's cloud/AI features need proprietary servers and models, so these aren't in OpenCut:
auto-captions, AI background removal, AI effects/avatars, template marketplace, licensed music
and sticker libraries, keyframe animation, transitions between clips, picture-in-picture overlays,
reverse playback and chroma key. Pull requests welcome!

## 🛠 Build it yourself

Requirements: JDK 17, Android SDK 34, Gradle 8.9.

```bash
base64 -d keystore.b64 > app/release.keystore   # optional: community signing key
gradle assembleRelease
```

The APK is written to `app/build/outputs/apk/release/`.

> **Signing note:** `keystore.b64` is a *public* community signing key so that anyone can
> build updates that install over the official releases. If you fork OpenCut to publish your
> own app, generate your own key and keep it private.

## Tech

Kotlin 2.0 · Jetpack Compose (Material 3) · Media3 1.4 (ExoPlayer, Transformer, Effect) ·
minSdk 29 · targetSdk 34

## License

MIT
