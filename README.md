# BA Companion (Previously BlueOS Companion)

A standalone, **non-rooted** Android 3D chibi companion app (Android 8.0+ / `minSdk 26`) powered by **Google Filament 1.77.3 + gltfio** and styled with **COUI** ([suqi8/coui](https://github.com/suqi8/coui)).

> ngl this app's UI vibes are mostly inspired by **Mochy** cuz it looks frkin GOOD frfr ✨ (peep the intro & 3D-flipping profile card, zero cap!)

## Features
- **3D `.glb` Chibi Stage & Multi-Chibi Support (Up to 5 Active)**:
  - Single shared Filament `Engine`, `Scene`, and `Choreographer` loop supporting up to 5 simultaneous chibis with `KHR_materials_unlit` cel-shading, head-patting tilt, hopping, sitting on edges, and drag-and-throw physics.
  - Seasonal Compose `Canvas` particle effects (Winter Snow, Spring Sakura, Summer Fireflies, Autumn Leaves, or Auto by month).
- **Non-Rooted Floating Screen Overlay (`TYPE_APPLICATION_OVERLAY`)**:
  - Bounded `FLAG_NOT_TOUCHABLE` single-surface 3D overlay paired with compact `<= 72dp` touch-proxy hitboxes and an emergency **Stop Overlay** notification action.
  - Automatically pauses rendering when the screen turns off or while BA Companion is in the foreground.
  - **Low Power Mode & Thermal Control:** Smart idle FPS throttling, `0.60x` dynamic resolution scaling, and `OnThermalStatusChangedListener` (API 29+) throttling.
  - **Bottom Safe Margin:** Adjustable bottom safe zone (`0–360 dp`) to keep chibis cleanly above your keyboard or gesture bar.
- **Interactive System & Social Reactions**:
  - Reacts live to Music playback, Silent/Vibrate mode, Airplane mode, Charging & Battery levels, Earphones/Bluetooth audio, Wi-Fi/Network changes, Flashlight, Dark/Light mode, and optional 15-minute cooldown Social Media break reminders.
- **Model Store, Importer & OTA Updates**:
  - Built-in **BlueArchiveModels** GitHub browser (`lihaohong6/BlueArchiveModels`) plus local `.glb` / `.zip` / `.ogg` / `.mp3` / `.wav` import.
  - Built-in GitHub Releases OTA updater (`rizqingmy/blueos-chibi-coui`) with update notifications and `FileProvider` APK installer.
- **Personalization & Localization**:
  - English & **Bahasa Melayu** (`values-ms/strings.xml`) with personalized `{name}` appreciation and time-of-day chatter.
  - 3D-flipping Mochy-style Profile (`USR#` tag, avatar, companion stats) ↔ About Banner card, plus changeable launcher icons and custom photo shortcuts.

## Attribution
- Based on and uses code and sound effects from **BlueOS** by **m89wppy**: https://github.com/m89wppy/BlueOS (see [NOTICE](NOTICE)).
- UI components powered by **COUI KMP** by **suqi8**: https://github.com/suqi8/coui.
- Model browser powered by **BlueArchiveModels** by **lihaohong6**: https://github.com/lihaohong6/BlueArchiveModels.
