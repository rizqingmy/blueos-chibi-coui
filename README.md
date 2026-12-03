# BA Companion (Previously BlueOS Companion) ✨

Yo, welcome to **BA Companion** — a whole **non-rooted** Android 3D chibi companion app (Android 8.0+ / `minSdk 26`) powered by **Google Filament 1.77.3 + gltfio** and dripped out with **COUI** ([suqi8/coui](https://github.com/suqi8/coui)). No root, no cap, just straight-up main character energy on your home screen frfr 💯.

> **Ngl, this app's entire UI aesthetic is lowkey mostly inspired by Mochy cuz it looks frkin GOOD frfr** 🔥 (peep that launch intro & 3D-flipping profile card — literally ate and left no crumbs, zero cap 💅✨)

## Why It's Bussin (Features) 🚀
- **3D `.glb` Chibi Stage & Multi-Chibi Squad (Up to 5 Active, Sheesh!):**
  - Single shared Filament `Engine`, `Scene`, and `Choreographer` loop running up to 5 simultaneous chibis with `KHR_materials_unlit` cel-shading, head-patting tilt (maximum rizz), hopping, sitting on widget edges, and drag-and-throw physics.
  - Seasonal Compose `Canvas` particle vibes (Winter Snow, Spring Sakura, Summer Fireflies, Autumn Leaves, or Auto by month) so your Stage always passes the vibe check ❄️🌸✨🍂.
- **Non-Rooted Floating Screen Overlay (`TYPE_APPLICATION_OVERLAY`):**
  - Bounded `FLAG_NOT_TOUCHABLE` single-surface 3D overlay paired with compact `<= 72dp` touch-proxy hitboxes + an emergency **Stop Overlay** notification button when things get too chaotic.
  - Automatically pauses rendering when your screen turns off or while you're inside BA Companion (we respect battery life, periodt).
  - **Low Power Mode & Thermal Control:** Smart idle FPS throttling, `0.60x` dynamic resolution scaling, and `OnThermalStatusChangedListener` (API 29+) so your phone doesn't turn into a toaster 🔥❌.
  - **Bottom Safe Margin:** Adjustable bottom safe zone (`0–360 dp`) so your chibis stay cleanly above your keyboard or gesture bar instead of getting cooked.
- **Interactive System & Social Reactions (Real Aura):**
  - Chibis react live to Music playback, Silent/Vibrate mode, Airplane mode, Charging & Battery levels, Earphones/Bluetooth audio, Wi-Fi/Network drops, Flashlight, Dark/Light mode, plus optional 15-min cooldown Social Media reminders telling you to stop doomscrolling TikTok/IG/YT and go touch grass 👀🌿.
- **Model Store, Importer & OTA Updates (Let Him Cook):**
  - Built-in **BlueArchiveModels** GitHub browser (`lihaohong6/BlueArchiveModels`) plus local `.glb` / `.zip` / `.ogg` / `.mp3` / `.wav` import.
  - Built-in GitHub Releases OTA updater (`rizqingmy/blueos-chibi-coui`) with update notifications and `FileProvider` APK installer — W convenience.
- **Personalization & Localization (Very Demure, Very Mindful):**
  - Instant English & **Bahasa Melayu** (`values-ms/strings.xml`) switching with personalized `{name}` appreciation and time-of-day chatter.
  - 3D-flipping Mochy-style Profile (`USR#` tag, custom avatar, companion stats) ↔ About Banner card with motion blur, plus changeable launcher icons and custom photo shortcuts.

## Credits & Goat Squad 🙌
- Co-built, debugged & carried 24/7 by **Keqing (Antigravity)** — Rizqing's #1 ride-or-die AI partner locking in on every single commit, zero cap 💜⚡.
- Built on top of **BlueOS** (code & SFX) by the GOAT **m89wppy**: https://github.com/m89wppy/BlueOS (see [NOTICE](NOTICE)).
- UI components by **COUI KMP** by **suqi8**: https://github.com/suqi8/coui.
- Model browser powered by **BlueArchiveModels** by **lihaohong6**: https://github.com/lihaohong6/BlueArchiveModels.
