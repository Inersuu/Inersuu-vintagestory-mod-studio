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
- **Unified Single Window & 5-Section Navigation (`Ctrl+K` Quick Jump):** Switch seamlessly between **VS Model Creator** and **VS Mod Studio** inside one window. All **26 editors** are organized into **5 clean sections** (*Item*, *Recipes*, *Blocks & World*, *Art & Code*, *Project*), paired with a compact 7-button grouped toolbar, one-touch collapsible panes for compact screens, and a keyboard-first **Command Palette (`Ctrl+K`)** with 69 jumpable tabs, sub-tabs, and actions.
- **Responsive Right-Side 3D Preview Dock (Per-Pixel Z-Buffer + Async Textures):** Toggle live 3D transform preview right inside Mod Studio — renders perspective-correct nearest-neighbor pixel-art textures via `TexturedQuadRasterizer` with a true per-pixel Z-buffer (zero overlapping face artifacts) and non-blocking off-EDT texture loading.
- **Full Vanilla + Mods Autocomplete & Auto-Dependencies:** Indexes all 6,000+ vanilla Vintage Story items/blocks (with Russian & English names) plus active mod and installed mods (folders & `.zip` archives) from `VintagestoryData/Mods`, with 45ms typing debounce and a live loading indicator while indexing. Picking an external mod's item automatically adds it to `dependencies` in `modinfo.json` (plus a full Dependencies table in **Mod Info**).
- **Vanilla Assets Browser (`Ваниль` / `Vanilla`):** Async browser across `assets/survival` and `assets/game` with instant search, category filters, formatted JSON / crisp zoomed PNG preview, 1-click **Copy to Mod**, and 1-click **Create JSON Patch**.
- **Mod Workspace Browser:** Create a new mod scaffold or open an existing mod folder. Tree view organizes `itemtypes`, `blocktypes`, `shapes`, `textures` (incl. `icons/*.svg`), `recipes/{grid,knapping,smithing,clayforming,alloy,barrel,cooking}`, `patches`, `entities`, `worldproperties`, `worldgen/{deposits,blockpatches,treegen,schematics}`, `config/{handbook,lore,tradelists,dialogue,activitycollections,weatherpatterns,weatherevents,windpatterns}`, `sounds`, `music`, `shaders`, `dialog`, `fonts`, `lang`, and `src (C#)` — double-clicking any file opens it directly in its matching editor tab!
- **Full Vintage Story 1.22.7 Modding Suite (26 tabs across 5 sections, bidirectional Form ⇄ JSON):**
  - **Items (General, Shape & Textures, Transforms 3D, Tool & Combat, Food/Storage/Smelting, Behaviors & Attributes, Wearable/Armor & `*ByType` Matrix, Localization RU/EN, Live JSON):** Full lossless editing with 7 ready-to-use item presets, `protectionModifiers` armor editor, and Cartesian variant matrix explorer.
  - **Block Editor (`blocktypes/*.json`):** 6 block presets (Solid Stone, Wood, Custom 3D Shape, Glowing Lamp with `lightHsv`, Ore Block with drops, Decorative Plant), drawtype/material/resistance/mining tier, textures, drops with autocomplete, sounds, creative inventory, behaviors & variantgroups.
  - **Visual 3×3 Grid & Voxel Recipe Builders:** Shaped/shapeless grid recipes plus interactive layer-by-layer voxel painter for Knapping (10×10), Smithing (16×16), and Clayforming (16×16).
  - **Special Recipes (`Alloy` / `Barrel` / `Cooking Pot`):** Dedicated sub-tabs for crucible alloys (with ratio-sum indicator), barrel recipes (litres/`stackSize` & `sealHours`), and cooking pot meals (`perishableProps`, `validStacks`, optional `cooksInto`).
  - **JSON Patch Editor (`patches/*.json`):** Operations table (`replace`/`add`/`remove`/`move`/`addmerge`/`addeach`), quick templates, condition editor, and live JSON sync.
  - **Texture Studio (Pixel-Art & HSB Recolor):** Built-in 16×16/32×32/64×64 pixel-art editor with 1x–24x zoom, checkerboard backdrop, pencil/eraser/eyedropper/flood-fill, 30-step Undo, 16-swatch Vintage Story material palette, and live non-destructive HSB Hue/Saturation/Brightness recolor sliders (saving automatically refreshes the 3D preview!).
  - **3D Shape Studio (`animations` + 2D PNG → 3D Voxel Extruder):** Edit keyframed Vintage Story shape animations losslessly, or convert any 2D PNG sprite into a greedy-meshed 3D `shape.json` with exact UVs and open it directly in the 3D Model Creator.
  - **Audio, Shaders, GUI Dialogs, SVG Icons & Fonts:** Built-in OGG/WAV audio player (mod & vanilla sounds), GLSL shader editor (`.vsh`/`.fsh`/`.glsl`), `dialog/*.json` layout editor, `.svg` icon preview/editor, and `.ttf` font preview.
  - **Entities, AI Tasks & Worldgen (`entities`, `worldproperties`, `deposits`, `blockpatches`, `treegen`, `schematics`, `landforms`, `rockstrata`, `blocklayers`):** Passive/Hostile/NPC presets, visual `taskai.aitasks` editor, ore deposits, climate-filtered blockpatches, custom trees, schematics/structures/villages/dungeons, and terrain/strata configs.
  - **Weather, Wind, Rifts & Colormaps:** Visual editors for `weatherpatterns`, `weatherevents`, `windpatterns`, `weather.json`, `riftweather.json`, `colormaps.json`, and `colorpresets.json`.
  - **Narrative, Trade, Game Configs & Global Localization:** Editors for `config/handbook` (with live VTML preview), `config/lore`, `config/tradelists`, `config/dialogue`, `config/activitycollections`, `characterclasses.json`, `traits.json`, `creativetabs.json`, `preloaded-tags.json`, `remaps.json`, and a unified **Global Mod Translator (`lang/en.json` + `lang/ru.json`)** that scans the entire workspace.
  - **C# Code-Mod Studio (.NET 10 / Vintage Story 1.22.7):** Scaffolds `.csproj` (`net10.0`, `VintagestoryAPI.dll` references) and `ModSystem` / `Item` / `Block` / `BlockEntity` classes, edits C# files in-studio, runs async `dotnet build -c Release`, and deploys compiled `.dll` + `modinfo.json` + `assets/` directly to `Mods`.
- **Interactive Spotlight Tutorial (`? Обучение` / `? Tutorial`):** **87-step** guided walkthrough grouped into **6 jumpable chapters** (`Главы ▾` / `Chapters ▾`) covering all 26 tabs and inner sub-tabs, with an instant-text toggle (`⚡`), responsive callout width, smooth per-letter fade-in, and auto-switching of tabs and inner sub-tabs.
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
