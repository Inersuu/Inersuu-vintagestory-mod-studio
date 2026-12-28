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

### Integrated Mod Studio (`Mod Studio` menu or `Ctrl+M`)
- **Mod Workspace Browser:** Create a new mod scaffold (`modinfo.json` + `assets/<modid>/{shapes, textures, itemtypes, recipes/grid, lang}`) or open an existing mod folder. Double-click any 3D shape to load it straight into the viewport.
- **Full Custom Item Editor (11 tabs, bidirectional Form ⇄ JSON):**
  - **General:** `code`, `class`, `maxstacksize`, `durability`, `materialDensity`, `storageFlags`, `creativeinventory`, and `variantgroups`.
  - **Shape & Textures:** Direct 3D viewport bridge (open/pull/save current 3D shape and texture mappings).
  - **Transforms (Live 3D Preview):** Edit `guiTransform`, `fpHandTransform`, `tpHandTransform`, `tpOffHandTransform`, and `groundTransform` while watching the 3D model update live in OpenGL with slot frame, ground plane, and hand anchor guides.
  - **Tool & Combat:** `tool`, `tooltier`, `attackpower`, `attackRange`, `damagedby`, and per-material `miningspeed`.
  - **Food / Storage / Smelting:** `nutritionProps`, `transitionableProps` (Perish / Dry / Cure), `combustibleProps` (fuel / smelt / cook / bake / fire), `grindingProps`, and `crushingProps`.
  - **Behaviors & Attributes:** `behaviors` (`GroundStorable`, etc.), quick shelf/display/rack toggles, and a raw JSON attributes editor.
  - **Localization (RU / EN):** Auto-expands `variantgroups` into `item-` / `itemdesc-` keys and saves directly to `lang/en.json` and `lang/ru.json` (UTF-8).
  - **Visual 3×3 Grid Recipe Builder:** Generates `recipes/grid/*.json` (shaped & shapeless).
  - **Live JSON & ModInfo:** Lossless JSON editing and `modinfo.json` + Vintage Story game install path config.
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
