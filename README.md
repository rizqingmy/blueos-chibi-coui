# BlueOS Chibi Companion (Non-Rooted • COUI 17)

A standalone, **non-rooted** Android companion app that brings **BlueOS's 3D `.glb` chibi character experience** to any Android phone, styled with **COUI 17** ([suqi8/coui](https://github.com/suqi8/coui)).

## Features
- **3D `.glb` Chibi Stage (Google Filament 1.77.3 + gltfio)**:
  - Walk, hop between COUI widget cards, sit on edges, play café/victory acts, and react to taps, gifts, head pats (`Bip001 Head` / `Bip001 Neck` bending + floating heart emotes), and long-press drag & drop with gravity.
  - Automatic `KHR_materials_unlit` cel-shading patcher on model load (toggleable).
- **Non-Rooted Floating Screen Pet (`TYPE_APPLICATION_OVERLAY`)**:
  - Uses standard Android *"Display over other apps"* permission—no root or custom ROM required.
  - Compact movable overlay window so the rest of your screen stays completely responsive.
- **Asset Importer**:
  - Includes a built-in rigged demo chibi (`sample_chibi.glb`) so it works immediately out of the box.
  - Import your own `.glb` character models, `.zip` packs, or `.ogg`/`.mp3`/`.wav` voice clips directly in the **Characters** tab.
- **COUI 17 Design**:
  - Built with `io.github.suqi8.coui.kmp` (`coui-ui`, `coui-preference`, `coui-icons`, `coui-blur` `2.1.0`) with ColorOS 17 Monet dynamic color schemes.

## Attribution
- This project is based on and uses code and sound effects from **BlueOS** by **m89wppy**: https://github.com/m89wppy/BlueOS (see [NOTICE](NOTICE)).
- UI powered by **COUI** by **suqi8**: https://github.com/suqi8/coui.
