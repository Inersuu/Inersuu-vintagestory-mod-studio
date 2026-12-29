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
- **Responsive Right-Side 3D Preview Dock:** Toggle live 3D transform preview right inside Mod Studio — orbits with mouse drag, zooms with scroll wheel, adapts proportionally to window width, and displays `guiTransform` slot frame, `groundTransform` plane, and hand anchor axes.
- **Full Vanilla + Mods Autocomplete & Auto-Dependencies:** Indexes all 6,000+ vanilla Vintage Story items/blocks (with Russian & English names) plus active mod and installed mods (folders & `.zip` archives) from `VintagestoryData/Mods`. Picking an external mod's item automatically adds it to `dependencies` in `modinfo.json` (plus a full Dependencies table in **Mod Info**).
- **Mod Workspace Browser:** Create a new mod scaffold (`modinfo.json` + `assets/<modid>/{shapes, textures, itemtypes, recipes/grid, lang}`) or open an existing mod folder. Double-click any item to edit it and preview its 3D model automatically.
- **Full Custom Item Editor (11 tabs, bidirectional Form ⇄ JSON):**
  - **General:** `code`, `class`, `maxstacksize`, `durability`, `materialDensity`, `storageFlags`, `creativeinventory`, and `variantgroups`.
  - **Shape & Textures:** Direct 3D viewport bridge (open/pull/save current 3D shape and texture mappings, including `shapeByType` fallback).
  - **Transforms (Live 3D Preview):** Edit `guiTransform`, `fpHandTransform`, `tpHandTransform`, `tpOffHandTransform`, and `groundTransform` live in both the right-side preview dock and the main 3D viewport.
  - **Tool & Combat:** `tool`, `tooltier`, `attackpower`, `attackRange`, `damagedby`, and per-material `miningspeed`.
  - **Food / Storage / Smelting:** `nutritionProps`, `transitionableProps` (Perish / Dry / Cure), `combustibleProps` (fuel / smelt / cook / bake / fire), `grindingProps`, and `crushingProps` (with item/block autocomplete).
  - **Behaviors & Attributes:** `behaviors` (`GroundStorable`, etc.), quick shelf/display/rack toggles, and a raw JSON attributes editor.
  - **Localization (RU / EN):** Auto-expands `variantgroups` into `item-` / `itemdesc-` keys and saves directly to `lang/en.json` and `lang/ru.json` (UTF-8).
  - **Visual 3×3 Grid Recipe Builder:** Generates and edits `recipes/grid/*.json` (shaped, shapeless, and multi-variant recipe arrays) with full live autocomplete.
  - **Live JSON & ModInfo:** Lossless JSON editing, editable `dependencies` table, and auto-detected Vintage Story game install path.
- **7 Ready-to-Use Item Presets:** Blank, Material/Ore/Ingot, Tool/Farming, Weapon/Hunting/Fishing, Food/Dish, Pottery/Container, Wearable.
- **Interactive Spotlight Tutorial (`? Обучение` / `? Tutorial`):** 27-step guided walkthrough that highlights each exact parameter with a smooth per-letter fade-in callout card (`Back` / `Next` / `✕`).
- **Mod Validator & One-Click Export:** Checks duplicate codes, missing shapes/textures/translations, and recipe errors; exports clean `.zip` archives or deploys straight to `%APPDATA%\VintagestoryData\Mods\<modid>_dev`.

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
