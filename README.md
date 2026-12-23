# Aether

32 live wallpapers for Android, drawn in real time by your phone's GPU. No ads, no tracking.

![Roche Limit, Rosen Bridge, Jovian Eye, Coronal Rain, Vela Beacon and Kepler Dawn](docs/deep-field.webp)

**[Download the latest APK](https://github.com/bmanzzs/aether-wallpaper/releases/latest)** · Android 9 or newer

## Features

- Scenes react to touch, tilt and home-screen swipes
- 34 color palettes, plus framing, speed and brightness controls
- Separate wallpapers for Home and Lock, or your own video, GIF or photo
- Up to 120 fps, easing off when idle, hot or in battery saver, and stopping when hidden

![The home, gallery and editor screens](docs/app.webp)

## Collection

![All 32 wallpapers](docs/collection.webp)

| Set | Wallpapers |
| --- | --- |
| Deep Field | Roche Limit, Rosen Bridge, Jovian Eye, Coronal Rain, Vela Beacon |
| Wonders | Bottled Tide, Captive Storm, Midnight Tourbillon, Bismuth Bloom, Lodestone Spire |
| Space | Aether Sanctuary, Gargantua, Carina Cliffs, Sovereign Rift, Kepler Dawn, Slipstream Warp, Kuiper Drift, Veil Transit |
| Nature | Astral Medusa, Mirror Pines, Glasswing, Ember Lotus, Koi Current, Glowcap Grove |
| Atelier | Paper Bellows, Silk Spindle, Brass Choir |
| Abstract | Shattered Prism, Neon Rain, Gilded Kintsugi, Silk Aurora, Liquid Obsidian |

## Install

1. Open the APK on your phone and allow the install if asked.
2. Pick a wallpaper and tap **Apply**.

Aether checks GitHub for new versions and verifies every download before installing it.

## Build

Needs JDK 17 or newer and the Android SDK (API 37).

```sh
./gradlew assembleDebug
```

Every scene is a GLSL ES 3.0 fragment shader in [`render/`](app/src/main/java/com/aether/livewall/render).
