# ✂️ OpenCut — free CapCut-style video editor for Android

OpenCut is an open-source video editor for Android, built with Kotlin, Jetpack Compose and
Google's Media3 (ExoPlayer + Transformer). No account, no watermark, no ads, works offline.

## 📲 Download

Go to **[Releases](../../releases/latest)** and download the latest `OpenCut-v1.0.x.apk`,
then open it on your phone (Android 10 or newer). If Android asks, allow
*Install unknown apps* for your browser / file manager.

Every push to `main` is built automatically by GitHub Actions and published as a new release.

## ✨ Features

**Settings & updates**
- Update checker: Settings → Check for updates finds the newest GitHub release and opens its download in your browser (OpenCut never installs apps itself)
- Default export resolution / quality, default canvas, default photo and text lengths, cache cleanup

**Projects & templates**
- Multiple auto-saved projects, rename / delete, undo / redo for every edit
- 10 one-tap templates: Cinematic, Vlog, Retro VHS, Fast montage, Travel, Birthday, Minimal, Reels hook, Noir, Dreamy

**Timeline (CapCut-style)**
- Fixed centre playhead, scroll to scrub, pinch or +/− to zoom
- Drag the white handles on a selected clip to trim
- Film-strip thumbnails, text/overlay lane, one lane per audio track (drag to move), beat markers
- Tap the marker between two clips to set the transition
- Free tracks for overlays, text, stickers, captions and audio: drag a block to move it, drag its edges to change its length
- "+ Overlay / Text / Sticker / Audio" buttons on the timeline add a layer right at the playhead
- Long-press and drag a clip to reorder the main track

**Clip editing**
- Split · Trim · Delete · Duplicate · Reorder · Freeze frame · Reverse
- Speed 0.25×–4× plus speed curves (Montage, Hero, Bullet, Jump cut, Flash in/out, Ramp up/down)
- Volume 0–200 %, mute, fade in / fade out (picture and sound)
- Rotate, mirror, flip, Fit / Fill
- Photo clips with adjustable duration

**Transitions & animation**
- 9 transitions: Fade, Flash, Zoom, Shrink, Push left/right/up/down, Spin
- In / Out animations: fade, zoom, slide, spin, bounce
- Motion (keyframed across the clip): Ken Burns in/out, pan, pulse, sway, shake

**Look**
- 15 colour filters + brightness / contrast / saturation
- 14 GPU video effects: Glitch, VHS, Old film, Grain, Vignette, Glow, Cinema bars, RGB split, Shake, Pixelate, Soft blur, Mirror, Neon edges, Rainbow
- Canvas background: black or blurred copy of the clip

**Text, captions & stickers**
- 9 fonts, colours, size, bold, outline, shadow, box
- Text animations: fade, typewriter, pop, rise; set when each text appears and disappears
- **Auto-captions** fully offline (Vosk): English (US/India), Hindi, Telugu, Gujarati, Spanish, French, German, Portuguese, Russian
- 70+ emoji stickers, drag anything on the preview

**Overlays (picture in picture)**
- Photo or video on top of a clip, size / opacity / position
- Chroma key (green / blue screen) on overlays **and** main clips, with a tap-to-pick colour tool, strength, softness and fill colour
- "To overlay" turns a green-screen clip into a layer over the previous clip
- On-device AI background removal (ML Kit)

**Audio**
- Multiple tracks: music, voiceover recording, 12 built-in sound effects, any audio file
- Extract a clip's sound to its own track
- Per-track volume, fades, trim, loop, position
- Beat detection and **auto beat sync** (cut on every 1 / 2 / 4 beats)

**Export**
- Video: 480p – 4K, frame rate (original / 24 / 30), quality, H.264 MP4, no watermark
- Animated GIF, or audio-only (.m4a)
- Saved to Movies / Pictures / Music → OpenCut, with Open and Share

## 🚧 Not included

CapCut's cloud-only features (licensed music and sticker libraries, online template store, AI avatars,
cloud storage) need proprietary servers and aren't part of OpenCut. Transitions are "dip" style
(one clip leaves, the next arrives) rather than true cross-dissolves.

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

Kotlin 2.0 · Jetpack Compose (Material 3) · Media3 1.4 (ExoPlayer, Transformer, Effect) · Vosk · ML Kit ·
minSdk 29 · targetSdk 34

## License

MIT
