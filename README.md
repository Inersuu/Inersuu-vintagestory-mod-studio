<img src="/BunnyRunning.gif" alt="Vintage Story Model & Mod Studio" width="320"/>

# Vintage Story Model & Mod Studio (Java 23)

Enhanced fork of the official [Vintage Story Model Creator](https://github.com/anegostudios/vsmodelcreator) modernized for **Java 23** and expanded into a visual **Mod Studio** for creating custom Vintage Story items, crafting recipes, localizations, and 3D models in one place.

> Based on [anegostudios/vsmodelcreator](https://github.com/anegostudios/vsmodelcreator) (originally based on [MrCrayfish's Model Creator](https://github.com/MrCrayfish/ModelCreator)), licensed under the **Apache License 2.0** (see [license.txt](license.txt)).

---

## What's New in Mod Studio

### Modern Java 23 & Vintage Story UI
- **Java 23 + Gradle 8.12.1 Wrapper** — builds and runs cleanly without Eclipse, Ant, or Java 8.
- **Vintage Story Warm Charcoal & Antique Brass Theme** powered by **FlatLaf 3.5.4** (replaces legacy JTattoo 1.6.11).
- **Zero SWT dependency** — native AWT file dialogs instead of platform-locked `swt.jar`.
- **Upgraded Gson 2.11** with lossless JSONC/JSON5 support (preserves comments, trailing commas, `*ByType` keys, and unknown custom mod attributes).

### Integrated Mod Studio (Single-Window `◫ VS Model Creator ⇄ ◈ VS Mod Studio` or `Ctrl+M`)
- **Unified Single Window:** Switch seamlessly between **VS Model Creator** and **VS Mod Studio** inside one window (with automatic LWJGL message-pump handling so Swing stays responsive).
- **Responsive Right-Side 3D Preview Dock (Real Textured Rendering):** Toggle live 3D transform preview right inside Mod Studio — renders real nearest-neighbor pixel-art textures via `TexturedQuadRasterizer` (with alpha cutout and directional shading), orbits with mouse drag, zooms with scroll wheel, adapts proportionally to window width, and displays `guiTransform` slot frame, `groundTransform` plane, and hand anchor axes.
- **Full Vanilla + Mods Autocomplete & Auto-Dependencies:** Indexes all 6,000+ vanilla Vintage Story items/blocks (with Russian & English names) plus active mod and installed mods (folders & `.zip` archives) from `VintagestoryData/Mods`. Picking an external mod's item automatically adds it to `dependencies` in `modinfo.json` (plus a full Dependencies table in **Mod Info**).
- **Vanilla Assets Browser (`Ваниль` / `Vanilla`):** Async browser across `assets/survival` and `assets/game` with instant search, category filters, formatted JSON / crisp zoomed PNG preview, 1-click **Copy to Mod**, and 1-click **Create JSON Patch**.
- **Mod Workspace Browser:** Create a new mod scaffold or open an existing mod folder. Tree view organizes `itemtypes`, `blocktypes`, `shapes`, `textures`, `recipes/{grid,knapping,smithing,clayforming,alloy,barrel,cooking}`, `patches`, `entities`, `worldgen/{deposits,blockpatches}`, `lang`, and `src (C#)` — double-clicking any file opens it directly in its matching editor tab!
- **Full Custom Item, Block, Recipe, Patch, Texture, Worldgen & C# Editors (18 scrollable tabs, bidirectional Form ⇄ JSON):**
  - **Items (General, Shape & Textures, Transforms 3D, Tool & Combat, Food/Storage/Smelting, Behaviors & Attributes, Localization RU/EN, Live JSON):** Full lossless editing with 7 ready-to-use item presets.
  - **Block Editor (`blocktypes/*.json`):** 6 block presets (Solid Stone, Wood, Custom 3D Shape, Glowing Lamp with `lightHsv`, Ore Block with drops, Decorative Plant), drawtype/material/resistance/mining tier, textures, drops with autocomplete, sounds, creative inventory, behaviors & variantgroups.
  - **Visual 3×3 Grid & Voxel Recipe Builders:** Shaped/shapeless grid recipes plus interactive layer-by-layer voxel painter for Knapping (10×10), Smithing (16×16), and Clayforming (16×16).
  - **Special Recipes (`Alloy` / `Barrel` / `Cooking Pot`):** Dedicated sub-tabs for crucible alloys (with ratio-sum indicator), barrel recipes (litres/quantity & `sealHours`), and cooking pot meals (`perishableProps`, `validStacks`, optional `cooksInto`).
  - **JSON Patch Editor (`patches/*.json`):** Operations table (`replace`/`add`/`remove`/`move`/`addmerge`/`addeach`), quick templates, condition editor, and live JSON sync.
  - **Texture Studio (Pixel-Art & HSB Recolor):** Built-in 16×16/32×32/64×64 pixel-art editor with 1x–24x zoom, checkerboard backdrop, pencil/eraser/eyedropper/flood-fill, 30-step Undo, 16-swatch Vintage Story material palette, and live non-destructive HSB Hue/Saturation/Brightness recolor sliders (saving automatically refreshes the 3D preview!).
  - **Entities & Worldgen (`entities`, `worldgen/deposits`, `worldgen/blockpatches`):** Presets for Passive/Hostile/NPC entities, ore deposits (triesPerChunk, generator, inblock/placeblock/surfaceBlock, radius/yPosRel/thickness), and climate-filtered blockpatches.
  - **C# Code-Mod Studio (.NET 10 / Vintage Story 1.22.7):** Scaffolds `.csproj` (`net10.0`, `VintagestoryAPI.dll` references) and `ModSystem` / `Item` / `Block` / `BlockEntity` classes, edits C# files in-studio, runs async `dotnet build -c Release`, and deploys compiled `.dll` + `modinfo.json` + `assets/` directly to `Mods`.
- **Interactive Spotlight Tutorial (`? Обучение` / `? Tutorial`):** Guided walkthrough highlighting every major studio capability and parameter with a smooth per-letter fade-in callout card (`Back` / `Next` / `✕`).
- **Mod Validator & One-Click Export:** Validates `modinfo.json`, `itemtypes`, `blocktypes`, all 7 recipe types, `patches`, `entities`, `worldgen/deposits`, `worldgen/blockpatches`, shapes, textures, and translations; exports clean `.zip` archives or deploys straight to `%APPDATA%\VintagestoryData\Mods\<modid>_dev`.

### 3D Model Editor Improvements
- **Mirror Element (X / Y / Z)** under `Tools → Mirror Element` (mirrors selected cube and its children recursively).
- **Domain-Aware Texture Loading:** Resolves `modid:...` and `game:...` textures from the active Mod Workspace, relative `assets/<domain>/textures/`, and configured Vintage Story game path.
- **Multi-Texture UV Map Export:** Exports separate per-texture UV PNGs when a model uses multiple textures.
- **Safer Color Config Loading:** Lenient UTF-8 JSON parsing with graceful fallback.

---

## Requirements

- **Java 23** (JDK 23+ for building, JRE/JDK 23 for running)
- Windows / Linux / macOS

---

## Quick Start

### Run from source
```powershell
# Windows
.\gradlew.bat run
```
```bash
# Linux / macOS
./gradlew run
```

### Build runnable distribution & tests
```powershell
.\gradlew.bat test installDist
```
After building, you can launch anytime via `run.bat` (Windows) or package a release ZIP with:
```powershell
.\gradlew.bat distZip
```
The ZIP archive is generated at `build/distributions/vsmodelcreator-2.0.0-modstudio.zip`.

---

## RU — Кратко о запуске

1. Установите **JDK 23** (`java -version` должен показывать `23`).
2. Соберите и запустите редактор:
   ```powershell
   .\gradlew.bat test installDist
   .\run.bat
   ```
3. В открывшемся редакторе нажмите **`Ctrl+M`** (или меню **`Mod Studio`**) для работы с модами, предметами, рецептами и локализацией.
4. Нажмите **`? Обучение`** на верхней панели Mod Studio для пошагового интерактивного обзора всех параметров.

---

## Credits & License

- Original **Vintage Story Model Creator**: [Anego Studios](https://github.com/anegostudios/vsmodelcreator) / Tyron
- Original **Model Creator**: [MrCrayfish](https://github.com/MrCrayfish/ModelCreator)
- License: **Apache License 2.0** — see [license.txt](license.txt).
