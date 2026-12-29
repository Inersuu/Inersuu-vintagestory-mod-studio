package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.catalog.ModAssetCatalog;
import at.vintagestory.modelcreator.modstudio.climate.WeatherClimateDocument;
import at.vintagestory.modelcreator.modstudio.climate.WeatherClimateDocument.Kind;
import at.vintagestory.modelcreator.modstudio.climate.WeatherClimateDocument.NatFloat;
import at.vintagestory.modelcreator.modstudio.climate.WeatherClimateDocument.NoiseSpec;
import at.vintagestory.modelcreator.modstudio.json.VsJson;
import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;
import com.google.gson.JsonObject;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * Weather, Climate &amp; Color configuration editor tab for VS Mod Studio.
 * Supports all Vintage Story climate/weather/color config files with 5 focused sub-tabs,
 * asynchronous workspace scanning/loading/saving via {@link SwingWorker}, and live visual previews.
 */
public class WeatherClimateTab extends JPanel {

    private static final String[] NATFLOAT_DISTS = {
            "", "uniform", "gaussian", "invexp", "stronginvexp", "strongerinvexp", "verystronginvexp", "triangle", "dirac"
    };
    private static final String[] WEIGHT_FUNCTIONS = {
            "", "TestRainTemp", "AvoidHotAndDry"
    };
    private static final String[] PRECIPITATION_TYPES = {
            "", "auto", "rain", "snow", "hail"
    };

    private final Supplier<ModWorkspace> workspaceSupplier;
    private final Runnable onWorkspaceChanged;
    private ModWorkspace explicitWorkspace;

    // Async generation guards to prevent stale SwingWorker completions
    private final AtomicLong scanGeneration = new AtomicLong();
    private final AtomicLong openGeneration = new AtomicLong();
    private final AtomicLong colorMapImageGeneration = new AtomicLong();

    // Active documents per category
    private WeatherClimateDocument patternDoc = WeatherClimateDocument.createWeatherPatternPreset("cumulonimbus");
    private WeatherClimateDocument eventDoc = WeatherClimateDocument.createWeatherEventPreset("heavythunder");
    private WeatherClimateDocument windDoc = WeatherClimateDocument.createWindPatternPreset("storm");
    private WeatherClimateDocument weatherConfigDoc = WeatherClimateDocument.createWeatherConfigPreset();
    private WeatherClimateDocument riftDoc = WeatherClimateDocument.createRiftWeatherPreset();
    private WeatherClimateDocument colorMapsDoc = WeatherClimateDocument.createColorMapsPreset();
    private WeatherClimateDocument colorPresetsDoc = WeatherClimateDocument.createColorPresetsPreset();

    // Sub-mode tracking for dual sub-tabs (Tab 3 & Tab 4)
    private boolean generalRiftShowsRift = false;
    private boolean colorsShowsPresets = false;

    // Loading guards to avoid feedback loops during UI population
    private boolean loadingPattern = false;
    private boolean loadingEvent = false;
    private boolean loadingWind = false;
    private boolean loadingWeatherConfig = false;
    private boolean loadingRift = false;
    private boolean loadingColorMaps = false;
    private boolean loadingColorPresets = false;
    private boolean updatingJsonArea = false;
    private WeatherClimateDocument lastJsonDoc;
    private Consumer<ModAssetCatalog.CatalogEntry> onExternalAssetPicked;

    public void setOnExternalAssetPicked(Consumer<ModAssetCatalog.CatalogEntry> onExternalAssetPicked) {
        this.onExternalAssetPicked = onExternalAssetPicked;
    }

    private void notifyExternalAsset(ModAssetCatalog.CatalogEntry entry) {
        if (entry != null && onExternalAssetPicked != null) {
            onExternalAssetPicked.accept(entry);
        }
    }

    // Spotlight target components
    private JPanel workspaceFilesPanel;
    private JPanel weatherPatternsPanel;
    private JPanel weatherEventsPanel;
    private JPanel windPatternsPanel;
    private JPanel generalRiftPanel;
    private JPanel colorsPanel;
    private JPanel liveJsonPanel;

    private final JTabbedPane subTabs = new JTabbedPane();

    // Workspace files sidebar controls
    private final DefaultListModel<WorkspaceFileItem> workspaceFilesModel = new DefaultListModel<>();
    private final JList<WorkspaceFileItem> workspaceFilesList = new JList<>(workspaceFilesModel);
    private final JLabel workspaceFilesStatusLabel = new JLabel(" ");

    // Shared Live JSON controls
    private final JTextField activeRelPathField = new JTextField(28);
    private final JTextArea liveJsonArea = createJsonArea();
    private final JLabel liveJsonStatusLabel = new JLabel(" ");

    // ===== Sub-Tab 0: Weather Patterns controls =====
    private final JComboBox<String> patEntryCombo = new JComboBox<>();
    private final JTextField patCodeField = new JTextField(16);
    private final JTextField patNameField = new JTextField(20);
    private final JTextField patDescField = new JTextField(24);
    private final JSpinner patWeightSpinner = createDoubleSpinner(1.0, 0.0, 1000.0, 0.1);
    private final JComboBox<String> patWeightFnCombo = new JComboBox<>(WEIGHT_FUNCTIONS);
    private final OptionalDoubleEditor patMinRainField = new OptionalDoubleEditor(0.0, 0.0, 1.0, 0.05);
    private final OptionalDoubleEditor patMaxRainField = new OptionalDoubleEditor(1.0, 0.0, 1.0, 0.05);
    private final OptionalDoubleEditor patRainRangeField = new OptionalDoubleEditor(0.5, 0.0, 2.0, 0.05);
    private final OptionalDoubleEditor patMinTempField = new OptionalDoubleEditor(-10.0, -60.0, 60.0, 1.0);
    private final OptionalDoubleEditor patMaxTempField = new OptionalDoubleEditor(35.0, -60.0, 60.0, 1.0);
    private final NatFloatEditor patDurationEditor = new NatFloatEditor(6.0, 48.0, "invexp", 0.0, 1000.0, 1.0);
    private final NatFloatEditor patSceneBrightEditor = new NatFloatEditor(0.9, 0.05, "", 0.0, 2.0, 0.05);

    private final NatFloatEditor patCloudBaseEditor = new NatFloatEditor(0.0, 0.0, "", -2.0, 5.0, 0.05);
    private final NatFloatEditor patCloudOpaqueEditor = new NatFloatEditor(1.0, 0.1, "", 0.0, 5.0, 0.05);
    private final NatFloatEditor patCloudThinEditor = new NatFloatEditor(0.0, 0.0, "", 0.0, 2.0, 0.05);
    private final NatFloatEditor patCloudUndulEditor = new NatFloatEditor(0.0, 0.0, "", 0.0, 2.0, 0.05);
    private final NatFloatEditor patCloudBrightEditor = new NatFloatEditor(0.9, 0.05, "", 0.0, 2.0, 0.05);
    private final NatFloatEditor patCloudHeightEditor = new NatFloatEditor(1.0, 0.0, "", 0.0, 5.0, 0.05);
    private final JTextField patCloudLocAmpField = new JTextField(16);
    private final JTextField patCloudLocFreqField = new JTextField(16);

    private final NatFloatEditor patFogBrightEditor = new NatFloatEditor(0.7, 0.1, "", 0.0, 2.0, 0.05);
    private final NatFloatEditor patFogDensityEditor = new NatFloatEditor(3.0, 12.0, "strongerinvexp", 0.0, 200.0, 0.5);
    private final NatFloatEditor patFogMistDensityEditor = new NatFloatEditor(0.0, 0.0, "", -200.0, 500.0, 1.0);
    private final NatFloatEditor patFogMistYPosEditor = new NatFloatEditor(70.0, 0.0, "invexp", -100.0, 500.0, 1.0);

    private final JComboBox<String> patPrecTypeCombo = new JComboBox<>(PRECIPITATION_TYPES);
    private final OptionalDoubleEditor patPrecSizeField = new OptionalDoubleEditor(1.5, 0.0, 20.0, 0.1);
    private final NatFloatEditor patPrecIntensityEditor = new NatFloatEditor(0.3, 0.0, "", 0.0, 10.0, 0.05);

    // ===== Sub-Tab 1: Weather Events controls =====
    private final JComboBox<String> evtEntryCombo = new JComboBox<>();
    private final JTextField evtCodeField = new JTextField(18);
    private final JSpinner evtWeightSpinner = createDoubleSpinner(1.0, 0.0, 1000.0, 0.1);
    private final JComboBox<String> evtWeightFnCombo = new JComboBox<>(WEIGHT_FUNCTIONS);
    private final JComboBox<String> evtPrecTypeCombo = new JComboBox<>(PRECIPITATION_TYPES);
    private final OptionalDoubleEditor evtMinTempField = new OptionalDoubleEditor(12.0, -60.0, 60.0, 1.0);
    private final OptionalDoubleEditor evtMinRainField = new OptionalDoubleEditor(0.3, 0.0, 1.0, 0.05);
    private final NatFloatEditor evtStrengthEditor = new NatFloatEditor(0.4, 0.2, "", 0.0, 10.0, 0.05);
    private final NatFloatEditor evtParticleSizeEditor = new NatFloatEditor(1.0, 0.25, "", 0.0, 20.0, 0.05);
    private final JCheckBox evtLightningCheck = new JCheckBox(I18n.pick("Включить молнии (lightning)", "Enable Lightning"));
    private final JSpinner evtLightMinTempSpinner = createDoubleSpinner(12.0, -60.0, 60.0, 1.0);
    private final JSpinner evtLightNearSpinner = createDoubleSpinner(0.35, 0.0, 10.0, 0.05);
    private final JSpinner evtLightDistantSpinner = createDoubleSpinner(0.75, 0.0, 10.0, 0.05);
    private final JSpinner evtLightRateSpinner = createDoubleSpinner(1.0, 0.0, 10.0, 0.05);
    private final JLabel evtLightningKeyHintLabel = new JLabel(" ");

    // ===== Sub-Tab 2: Wind Patterns controls =====
    private final JComboBox<String> windEntryCombo = new JComboBox<>();
    private final JTextField windCodeField = new JTextField(18);
    private final JTextField windNameField = new JTextField(20);
    private final JSpinner windWeightSpinner = createDoubleSpinner(0.4, 0.0, 1000.0, 0.1);
    private final NatFloatEditor windDurationEditor = new NatFloatEditor(4.0, 6.0, "invexp", 0.0, 1000.0, 1.0);
    private final NatFloatEditor windStrengthEditor = new NatFloatEditor(1.0, 0.1, "", 0.0, 10.0, 0.05);
    private final JTextField windNoiseAmpField = new JTextField(20);
    private final JTextField windNoiseFreqField = new JTextField(20);
    private final WindCurvePreviewPanel windCurvePreview = new WindCurvePreviewPanel();

    // ===== Sub-Tab 3: General Weather & Rift Weather controls =====
    private final JToggleButton genWeatherToggleBtn = new JToggleButton("weather.json", true);
    private final JToggleButton riftWeatherToggleBtn = new JToggleButton("riftweather.json", false);
    private final CardLayout generalRiftCards = new CardLayout();
    private final JPanel generalRiftCardHost = new JPanel(generalRiftCards);

    // weather.json controls
    private final DefaultListModel<String> snowLayersModel = new DefaultListModel<>();
    private final JList<String> snowLayersList = new JList<>(snowLayersModel);
    private final JTextField snowLayerAddField = new JTextField(18);
    private final JTextField cfgOverlayCodeField = new JTextField(16);
    private final JTextField cfgOverlayNameField = new JTextField(18);
    private final JTextField cfgOverlayDescField = new JTextField(22);
    private final NatFloatEditor cfgSceneBrightEditor = new NatFloatEditor(0.65, 0.1, "", 0.0, 2.0, 0.05);
    private final NatFloatEditor cfgCloudBaseEditor = new NatFloatEditor(1.0, 0.0, "", -2.0, 5.0, 0.05);
    private final NatFloatEditor cfgCloudOpaqueEditor = new NatFloatEditor(1.0, 0.0, "", 0.0, 5.0, 0.05);
    private final NatFloatEditor cfgCloudThinEditor = new NatFloatEditor(1.0, 0.0, "", 0.0, 2.0, 0.05);
    private final NatFloatEditor cfgCloudBrightEditor = new NatFloatEditor(0.55, 0.05, "", 0.0, 2.0, 0.05);
    private final NatFloatEditor cfgCloudHeightEditor = new NatFloatEditor(0.4, 0.0, "", 0.0, 5.0, 0.05);
    private final NatFloatEditor cfgFogBrightEditor = new NatFloatEditor(0.55, 0.0, "", 0.0, 2.0, 0.05);
    private final NatFloatEditor cfgFogDensityEditor = new NatFloatEditor(5.0, 30.0, "invexp", 0.0, 200.0, 0.5);
    private final NatFloatEditor cfgFogMistDensityEditor = new NatFloatEditor(11.0, 2.0, "", -200.0, 500.0, 1.0);
    private final NatFloatEditor cfgFogMistYPosEditor = new NatFloatEditor(11.0, 5.0, "", -100.0, 500.0, 1.0);
    private final JComboBox<String> cfgPrecTypeCombo = new JComboBox<>(PRECIPITATION_TYPES);
    private final OptionalDoubleEditor cfgPrecSizeField = new OptionalDoubleEditor(1.5, 0.0, 20.0, 0.1);
    private final NatFloatEditor cfgPrecIntensityEditor = new NatFloatEditor(1.0, 0.0, "", 0.0, 10.0, 0.05);

    // riftweather.json controls
    private final DefaultTableModel riftTableModel = new DefaultTableModel(
            new Object[]{"code", "chance", "mobSpawnMul", "dur.avg", "dur.var", "startTotalHours"}, 0
    ) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable riftTable = new JTable(riftTableModel);
    private final JTextField riftCodeField = new JTextField(16);
    private final JSpinner riftChanceSpinner = createDoubleSpinner(0.15, 0.0, 10.0, 0.01);
    private final JSpinner riftMobMulSpinner = createDoubleSpinner(0.5, 0.0, 50.0, 0.1);
    private final NatFloatEditor riftDurationEditor = new NatFloatEditor(20.0, 10.0, "", 0.0, 1000.0, 1.0);
    private final JSpinner riftStartHoursSpinner = createDoubleSpinner(72.0, 0.0, 100000.0, 12.0);
    private final RiftDistributionBar riftDistributionBar = new RiftDistributionBar();

    // ===== Sub-Tab 4: Color Maps & Color Presets controls =====
    private final JToggleButton colorMapsToggleBtn = new JToggleButton("colormaps.json", true);
    private final JToggleButton colorPresetsToggleBtn = new JToggleButton("colorpresets.json", false);
    private final CardLayout colorsCards = new CardLayout();
    private final JPanel colorsCardHost = new JPanel(colorsCards);

    // colormaps.json controls
    private final DefaultTableModel colorMapsTableModel = new DefaultTableModel(
            new Object[]{"code", "texture.base", "padding", "atlas", "extraFlags"}, 0
    ) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable colorMapsTable = new JTable(colorMapsTableModel);
    private final JTextField cmapCodeField = new JTextField(18);
    private final JTextField cmapTextureField = new JTextField(24);
    private final OptionalIntEditor cmapPaddingField = new OptionalIntEditor(4, 0, 64);
    private final JCheckBox cmapAtlasCheck = new JCheckBox("loadIntoBlockTextureAtlas", true);
    private final OptionalIntEditor cmapExtraFlagsField = new OptionalIntEditor(1, 0, Integer.MAX_VALUE);
    private final ColorMapPreviewPanel colorMapPreviewPanel = new ColorMapPreviewPanel();

    // colorpresets.json controls
    private final JComboBox<String> cpresetNameCombo = new JComboBox<>();
    private final DefaultTableModel cpresetTableModel = new DefaultTableModel(
            new Object[]{I18n.pick("Цвет", "Swatch"), I18n.pick("Ключ", "Key"), "ARGB (0xAARRGGBB)", "RGBA"}, 0
    ) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable cpresetTable = new JTable(cpresetTableModel);
    private final JTextField cpresetKeyField = new JTextField(18);
    private final JTextField cpresetHexField = new JTextField(12);
    private final JSlider cpresetAlphaSlider = new JSlider(0, 255, 200);
    private final JLabel cpresetAlphaValueLabel = new JLabel("200");
    private final ColorSwatchPreviewPanel cpresetPreviewPanel = new ColorSwatchPreviewPanel();
    private String selectedPresetColorKey = "";

    public WeatherClimateTab() {
        this(() -> null, null);
    }

    public WeatherClimateTab(Supplier<ModWorkspace> workspaceSupplier, Runnable onWorkspaceChanged) {
        this.workspaceSupplier = workspaceSupplier != null ? workspaceSupplier : () -> null;
        this.onWorkspaceChanged = onWorkspaceChanged;

        setLayout(new BorderLayout(6, 6));
        setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        workspaceFilesPanel = buildWorkspaceFilesPanel();
        weatherPatternsPanel = buildWeatherPatternsPanel();
        weatherEventsPanel = buildWeatherEventsPanel();
        windPatternsPanel = buildWindPatternsPanel();
        generalRiftPanel = buildGeneralRiftPanel();
        colorsPanel = buildColorsPanel();
        liveJsonPanel = buildLiveJsonPanel();

        subTabs.addTab(I18n.pick("Погодные паттерны", "Weather Patterns"), weatherPatternsPanel);
        subTabs.addTab(I18n.pick("Погодные события", "Weather Events"), weatherEventsPanel);
        subTabs.addTab(I18n.pick("Ветровые паттерны", "Wind Patterns"), windPatternsPanel);
        subTabs.addTab(I18n.pick("Общая погода и Рифты", "General & Rifts"), generalRiftPanel);
        subTabs.addTab(I18n.pick("Цвета и Карты", "Colors & Maps"), colorsPanel);

        subTabs.addChangeListener(e -> refreshLiveJsonForActiveDocument());

        JSplitPane rightSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, subTabs, liveJsonPanel);
        rightSplit.setResizeWeight(0.68);
        rightSplit.setBorder(BorderFactory.createEmptyBorder());

        JSplitPane mainSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, workspaceFilesPanel, rightSplit);
        mainSplit.setResizeWeight(0.18);
        mainSplit.setDividerLocation(235);
        mainSplit.setBorder(BorderFactory.createEmptyBorder());
        add(mainSplit, BorderLayout.CENTER);

        populatePatternUi();
        populateEventUi();
        populateWindUi();
        populateWeatherConfigUi();
        populateRiftUi();
        populateColorMapsUi();
        populateColorPresetsUi();
        refreshLiveJsonForActiveDocument();
        refreshFromWorkspace();
    }

    // =========================================================================
    // Public API
    // =========================================================================

    public void setWorkspace(ModWorkspace workspace) {
        this.explicitWorkspace = workspace;
        refreshFromWorkspace();
        reloadColorMapPreviewAsync();
    }

    private ModWorkspace getWorkspace() {
        if (explicitWorkspace != null) {
            return explicitWorkspace;
        }
        return workspaceSupplier.get();
    }

    public void refreshFromWorkspace() {
        ModWorkspace ws = getWorkspace();
        long gen = scanGeneration.incrementAndGet();
        if (ws == null) {
            runOnEdt(() -> {
                if (scanGeneration.get() != gen) return;
                workspaceFilesModel.clear();
                workspaceFilesStatusLabel.setText(I18n.pick("Мод не открыт", "No mod open"));
            });
            return;
        }

        Path configDir = ws.getAssetsDomainDir().resolve("config");
        runOnEdt(() -> {
            if (scanGeneration.get() == gen) {
                workspaceFilesStatusLabel.setText(I18n.pick("Сканирование...", "Scanning..."));
            }
        });

        new SwingWorker<List<WorkspaceFileItem>, Void>() {
            @Override
            protected List<WorkspaceFileItem> doInBackground() {
                List<WorkspaceFileItem> found = new ArrayList<>();
                if (!Files.isDirectory(configDir)) {
                    return found;
                }
                List<Path> candidates = new ArrayList<>();
                // Known top-level config files
                for (String name : new String[]{"weather.json", "riftweather.json", "colormaps.json", "colorpresets.json"}) {
                    Path f = configDir.resolve(name);
                    if (Files.isRegularFile(f)) {
                        candidates.add(f);
                    }
                }
                // Known climate subdirectories
                for (String sub : new String[]{"weatherpatterns", "weatherevents", "windpatterns"}) {
                    Path dir = configDir.resolve(sub);
                    if (Files.isDirectory(dir)) {
                        try (Stream<Path> walk = Files.walk(dir)) {
                            walk.filter(Files::isRegularFile)
                                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json"))
                                    .sorted(Comparator.comparing(Path::toString))
                                    .forEach(candidates::add);
                        } catch (IOException ignored) {
                        }
                    }
                }

                for (Path p : candidates) {
                    Kind k = WeatherClimateDocument.detectKind(p);
                    if (k == null) {
                        k = Kind.WEATHER_PATTERN;
                    }
                    String rel = configDir.relativize(p).toString().replace('\\', '/');
                    found.add(new WorkspaceFileItem(p, rel, k));
                }
                return found;
            }

            @Override
            protected void done() {
                if (scanGeneration.get() != gen) {
                    return;
                }
                try {
                    List<WorkspaceFileItem> items = get();
                    workspaceFilesModel.clear();
                    for (WorkspaceFileItem item : items) {
                        workspaceFilesModel.addElement(item);
                    }
                    workspaceFilesStatusLabel.setText(I18n.pick(
                            "Найдено файлов: " + items.size(),
                            "Files found: " + items.size()
                    ));
                } catch (InterruptedException | ExecutionException ex) {
                    workspaceFilesStatusLabel.setText(I18n.pick("Ошибка сканирования", "Scan failed"));
                }
            }
        }.execute();
    }

    public void openFile(Path path) {
        if (path == null) {
            return;
        }
        long gen = openGeneration.incrementAndGet();
        Kind guessed = WeatherClimateDocument.detectKind(path);
        if (guessed != null) {
            runOnEdt(() -> switchToKind(guessed));
        }

        new SwingWorker<WeatherClimateDocument, Void>() {
            @Override
            protected WeatherClimateDocument doInBackground() throws Exception {
                return WeatherClimateDocument.load(path);
            }

            @Override
            protected void done() {
                if (openGeneration.get() != gen) {
                    return;
                }
                try {
                    WeatherClimateDocument loaded = get();
                    applyLoadedDocument(loaded);
                    setLiveStatus(I18n.pick("Открыт: ", "Opened: ") + path.getFileName(), false);
                } catch (InterruptedException | ExecutionException ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    setLiveStatus(I18n.pick("Ошибка открытия: ", "Failed to open: ") + cause.getMessage(), true);
                }
            }
        }.execute();
    }

    public void selectSubTab(int index) {
        if (index >= 0 && index < subTabs.getTabCount()) {
            subTabs.setSelectedIndex(index);
        }
    }

    public int getSubTabCount() {
        return subTabs.getTabCount();
    }

    public int getSelectedSubTabIndex() {
        return subTabs.getSelectedIndex();
    }

    public JComponent getWorkspaceFilesComponent() {
        return workspaceFilesPanel;
    }

    public JComponent getWeatherPatternsComponent() {
        return weatherPatternsPanel;
    }

    public JComponent getWeatherEventsComponent() {
        return weatherEventsPanel;
    }

    public JComponent getWindPatternsComponent() {
        return windPatternsPanel;
    }

    public JComponent getGeneralRiftComponent() {
        return generalRiftPanel;
    }

    public JComponent getColorsComponent() {
        return colorsPanel;
    }

    public JComponent getLiveJsonComponent() {
        return liveJsonPanel;
    }

    public WeatherClimateDocument getActiveDocument() {
        int idx = subTabs.getSelectedIndex();
        return switch (idx) {
            case 0 -> patternDoc;
            case 1 -> eventDoc;
            case 2 -> windDoc;
            case 3 -> generalRiftShowsRift ? riftDoc : weatherConfigDoc;
            case 4 -> colorsShowsPresets ? colorPresetsDoc : colorMapsDoc;
            default -> patternDoc;
        };
    }

    public void saveActiveDocument() {
        WeatherClimateDocument doc = getActiveDocument();
        if (doc == null) {
            return;
        }
        Path target = resolveTargetSavePath(doc);
        if (target == null) {
            setLiveStatus(I18n.pick(
                    "Сначала откройте или создайте мод для сохранения файла",
                    "Open or create a mod workspace first to save this file"
            ), true);
            return;
        }

        final String prettySnapshot = doc.toPrettyJson();
        final Path finalTarget = target;
        setLiveStatus(I18n.pick("Сохранение...", "Saving..."), false);

        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                VsJson.write(finalTarget, VsJson.parse(prettySnapshot));
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    doc.setFilePath(finalTarget);
                    activeRelPathField.setText(computeDisplayRelPath(doc));
                    setLiveStatus(I18n.pick("Сохранено: ", "Saved: ") + finalTarget.getFileName(), false);
                    if (onWorkspaceChanged != null) {
                        onWorkspaceChanged.run();
                    }
                    refreshFromWorkspace();
                } catch (InterruptedException | ExecutionException ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    setLiveStatus(I18n.pick("Ошибка сохранения: ", "Save failed: ") + cause.getMessage(), true);
                }
            }
        }.execute();
    }

    private Path resolveTargetSavePath(WeatherClimateDocument doc) {
        ModWorkspace ws = getWorkspace();
        String relText = activeRelPathField.getText().trim().replace('\\', '/');
        if (ws != null) {
            Path configDir = ws.getAssetsDomainDir().resolve("config").toAbsolutePath().normalize();
            if (!relText.isEmpty()) {
                if (!relText.toLowerCase(Locale.ROOT).endsWith(".json")) {
                    relText = relText + ".json";
                }
                while (relText.startsWith("/")) {
                    relText = relText.substring(1);
                }
                if (relText.contains("..")) {
                    setLiveStatus(I18n.pick("Недопустимый путь (.. запрещено): ", "Invalid path ('..' not allowed): ") + relText, true);
                    return null;
                }
                Path resolved = configDir.resolve(relText).toAbsolutePath().normalize();
                if (!resolved.startsWith(configDir)) {
                    setLiveStatus(I18n.pick("Путь выходит за пределы config/: ", "Path escapes config/: ") + relText, true);
                    return null;
                }
                return resolved;
            }
            if (doc.getFilePath() != null) {
                return doc.getFilePath();
            }
            return configDir.resolve(doc.getKind().getDefaultRelativeConfigPath()).normalize();
        }
        return doc.getFilePath();
    }

    private String computeDisplayRelPath(WeatherClimateDocument doc) {
        if (doc == null) {
            return "";
        }
        Path p = doc.getFilePath();
        ModWorkspace ws = getWorkspace();
        if (p != null && ws != null) {
            Path configDir = ws.getAssetsDomainDir().resolve("config").toAbsolutePath().normalize();
            Path normP = p.toAbsolutePath().normalize();
            if (normP.startsWith(configDir)) {
                return configDir.relativize(normP).toString().replace('\\', '/');
            }
        }
        if (p != null) {
            String subFolder = doc.getKind().getConfigSubFolder();
            String fileName = p.getFileName().toString();
            if (subFolder != null && !subFolder.isBlank()) {
                return subFolder + "/" + fileName;
            }
            return fileName;
        }
        return doc.getKind().getDefaultRelativeConfigPath();
    }

    private void switchToKind(Kind kind) {
        if (kind == null) return;
        switch (kind) {
            case WEATHER_PATTERN -> subTabs.setSelectedIndex(0);
            case WEATHER_EVENT -> subTabs.setSelectedIndex(1);
            case WIND_PATTERN -> subTabs.setSelectedIndex(2);
            case WEATHER_CONFIG -> {
                setGeneralRiftMode(false);
                subTabs.setSelectedIndex(3);
            }
            case RIFT_WEATHER -> {
                setGeneralRiftMode(true);
                subTabs.setSelectedIndex(3);
            }
            case COLOR_MAPS -> {
                setColorsMode(false);
                subTabs.setSelectedIndex(4);
            }
            case COLOR_PRESETS -> {
                setColorsMode(true);
                subTabs.setSelectedIndex(4);
            }
        }
    }

    private void applyLoadedDocument(WeatherClimateDocument doc) {
        if (doc == null) return;
        switch (doc.getKind()) {
            case WEATHER_PATTERN -> {
                patternDoc = doc;
                populatePatternUi();
                subTabs.setSelectedIndex(0);
            }
            case WEATHER_EVENT -> {
                eventDoc = doc;
                populateEventUi();
                subTabs.setSelectedIndex(1);
            }
            case WIND_PATTERN -> {
                windDoc = doc;
                populateWindUi();
                subTabs.setSelectedIndex(2);
            }
            case WEATHER_CONFIG -> {
                weatherConfigDoc = doc;
                setGeneralRiftMode(false);
                populateWeatherConfigUi();
                subTabs.setSelectedIndex(3);
            }
            case RIFT_WEATHER -> {
                riftDoc = doc;
                setGeneralRiftMode(true);
                populateRiftUi();
                subTabs.setSelectedIndex(3);
            }
            case COLOR_MAPS -> {
                colorMapsDoc = doc;
                setColorsMode(false);
                populateColorMapsUi();
                subTabs.setSelectedIndex(4);
            }
            case COLOR_PRESETS -> {
                colorPresetsDoc = doc;
                setColorsMode(true);
                populateColorPresetsUi();
                subTabs.setSelectedIndex(4);
            }
        }
        refreshLiveJsonForActiveDocument(true);
    }

    // =========================================================================
    // Left Sidebar: Workspace Climate Files
    // =========================================================================

    private JPanel buildWorkspaceFilesPanel() {
        JPanel panel = new JPanel(new BorderLayout(6, 6));
        panel.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Файлы климата в моде", "Mod Climate Files")
        ));
        panel.setPreferredSize(new Dimension(235, 420));

        JPanel topBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        JButton refreshBtn = new JButton(I18n.pick("Обновить", "Refresh"));
        JButton newFileBtn = new JButton(I18n.pick("+ Новый...", "+ New..."));
        VsTheme.styleAccentButton(newFileBtn);
        topBar.add(refreshBtn);
        topBar.add(newFileBtn);
        panel.add(topBar, BorderLayout.NORTH);

        workspaceFilesList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        workspaceFilesList.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof WorkspaceFileItem item) {
                    setText(badgeForKind(item.kind()) + " " + item.relativePath());
                    setToolTipText(item.path().toString());
                }
                return this;
            }
        });
        workspaceFilesList.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() >= 1) {
                    WorkspaceFileItem selected = workspaceFilesList.getSelectedValue();
                    if (selected != null) {
                        openFile(selected.path());
                    }
                }
            }
        });

        panel.add(new JScrollPane(workspaceFilesList), BorderLayout.CENTER);

        workspaceFilesStatusLabel.setForeground(VsTheme.TEXT_MUTED);
        workspaceFilesStatusLabel.setFont(workspaceFilesStatusLabel.getFont().deriveFont(11f));
        panel.add(workspaceFilesStatusLabel, BorderLayout.SOUTH);

        refreshBtn.addActionListener(e -> refreshFromWorkspace());

        JPopupMenu newMenu = new JPopupMenu();
        addNewFileMenuItem(newMenu, I18n.pick("Погодный паттерн (weatherpatterns/)", "Weather Pattern (weatherpatterns/)"), Kind.WEATHER_PATTERN);
        addNewFileMenuItem(newMenu, I18n.pick("Погодное событие (weatherevents/)", "Weather Event (weatherevents/)"), Kind.WEATHER_EVENT);
        addNewFileMenuItem(newMenu, I18n.pick("Ветровой паттерн (windpatterns/)", "Wind Pattern (windpatterns/)"), Kind.WIND_PATTERN);
        newMenu.addSeparator();
        addNewFileMenuItem(newMenu, "weather.json", Kind.WEATHER_CONFIG);
        addNewFileMenuItem(newMenu, "riftweather.json", Kind.RIFT_WEATHER);
        newMenu.addSeparator();
        addNewFileMenuItem(newMenu, "colormaps.json", Kind.COLOR_MAPS);
        addNewFileMenuItem(newMenu, "colorpresets.json", Kind.COLOR_PRESETS);

        newFileBtn.addActionListener(e -> newMenu.show(newFileBtn, 0, newFileBtn.getHeight()));

        return panel;
    }

    private void addNewFileMenuItem(JPopupMenu menu, String title, Kind kind) {
        JMenuItem item = new JMenuItem(title);
        item.addActionListener(e -> createNewDocumentForKind(kind));
        menu.add(item);
    }

    private void createNewDocumentForKind(Kind kind) {
        WeatherClimateDocument doc = switch (kind) {
            case WEATHER_PATTERN -> WeatherClimateDocument.createWeatherPatternPreset("cumulonimbus");
            case WEATHER_EVENT -> WeatherClimateDocument.createWeatherEventPreset("heavythunder");
            case WIND_PATTERN -> WeatherClimateDocument.createWindPatternPreset("storm");
            case WEATHER_CONFIG -> WeatherClimateDocument.createWeatherConfigPreset();
            case RIFT_WEATHER -> WeatherClimateDocument.createRiftWeatherPreset();
            case COLOR_MAPS -> WeatherClimateDocument.createColorMapsPreset();
            case COLOR_PRESETS -> WeatherClimateDocument.createColorPresetsPreset();
        };

        if (kind == Kind.WEATHER_PATTERN || kind == Kind.WEATHER_EVENT || kind == Kind.WIND_PATTERN) {
            String suggested = kind.getDefaultRelativeConfigPath();
            String input = JOptionPane.showInputDialog(
                    this,
                    I18n.pick("Относительный путь внутри config/:", "Relative path inside config/:"),
                    suggested
            );
            if (input == null || input.isBlank()) {
                return;
            }
            String clean = input.trim().replace('\\', '/');
            if (!clean.toLowerCase(Locale.ROOT).endsWith(".json")) {
                clean += ".json";
            }
            ModWorkspace ws = getWorkspace();
            if (ws != null) {
                doc.setFilePath(ws.getAssetsDomainDir().resolve("config").resolve(clean).normalize());
            }
            applyLoadedDocument(doc);
            activeRelPathField.setText(clean);
        } else {
            ModWorkspace ws = getWorkspace();
            if (ws != null) {
                doc.setFilePath(ws.getAssetsDomainDir().resolve("config").resolve(kind.getDefaultRelativeConfigPath()).normalize());
            }
            applyLoadedDocument(doc);
        }
        setLiveStatus(I18n.pick("Создан шаблон — нажмите Сохранить", "Template created — click Save"), false);
    }

    private static String badgeForKind(Kind kind) {
        return switch (kind) {
            case WEATHER_PATTERN -> "[Pattern]";
            case WEATHER_EVENT -> "[Event]";
            case WIND_PATTERN -> "[Wind]";
            case WEATHER_CONFIG -> "[Weather]";
            case RIFT_WEATHER -> "[Rift]";
            case COLOR_MAPS -> "[Map]";
            case COLOR_PRESETS -> "[Preset]";
        };
    }

    // =========================================================================
    // Sub-Tab 0: Weather Patterns (weatherpatterns/*.json)
    // =========================================================================

    private JPanel buildWeatherPatternsPanel() {
        JPanel root = new JPanel(new BorderLayout(6, 6));
        root.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));

        // Top toolbar: entry selector + presets
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 3));
        top.add(new JLabel(I18n.pick("Запись:", "Entry:")));
        patEntryCombo.setPreferredSize(new Dimension(210, 26));
        top.add(patEntryCombo);
        JButton addEntryBtn = new JButton("+");
        JButton remEntryBtn = new JButton("-");
        top.add(addEntryBtn);
        top.add(remEntryBtn);

        top.add(Box.createHorizontalStrut(10));
        top.add(new JLabel(I18n.pick("Пресет:", "Preset:")));
        JButton clearBtn = new JButton(I18n.pick("Ясно (Clear Sky)", "Clear Sky"));
        JButton rainBtn = new JButton(I18n.pick("Грозовой дождь (Cumulonimbus)", "Cumulonimbus Rain"));
        JButton overcastBtn = new JButton(I18n.pick("Пасмурно / Туман (Overcast)", "Overcast / Fog"));
        top.add(clearBtn);
        top.add(rainBtn);
        top.add(overcastBtn);
        root.add(top, BorderLayout.NORTH);

        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.setBorder(BorderFactory.createEmptyBorder(4, 4, 8, 8));

        // Core & Climate section
        JPanel coreSec = new JPanel(new GridBagLayout());
        coreSec.setBorder(BorderFactory.createTitledBorder(I18n.pick("Основные параметры и климат", "Core & Climate Filters")));
        patWeightFnCombo.setEditable(true);
        GridBagConstraints g = gbc();
        addFormRow(coreSec, g, 0, "code:", patCodeField, "name:", patNameField);
        addFormRowSingle(coreSec, g, 1, "description:", patDescField);
        addFormRow(coreSec, g, 2, "weight:", patWeightSpinner, "weightFunction:", patWeightFnCombo);
        addFormRow(coreSec, g, 3, "minRain:", patMinRainField, "maxRain:", patMaxRainField);
        addFormRow(coreSec, g, 4, "rainRange:", patRainRangeField, "minTemp:", patMinTempField);
        addFormRowSingle(coreSec, g, 5, "maxTemp:", patMaxTempField);
        addFormRowSingle(coreSec, g, 6, "durationHours:", patDurationEditor);
        addFormRowSingle(coreSec, g, 7, "sceneBrightness:", patSceneBrightEditor);
        form.add(coreSec);
        form.add(Box.createVerticalStrut(6));

        // Clouds section
        JPanel cloudsSec = new JPanel(new GridBagLayout());
        cloudsSec.setBorder(BorderFactory.createTitledBorder(I18n.pick("Облака (clouds)", "Clouds")));
        GridBagConstraints cg = gbc();
        addFormRowSingle(cloudsSec, cg, 0, "baseThickness:", patCloudBaseEditor);
        addFormRowSingle(cloudsSec, cg, 1, "opaqueness:", patCloudOpaqueEditor);
        addFormRowSingle(cloudsSec, cg, 2, "thinCloudMode:", patCloudThinEditor);
        addFormRowSingle(cloudsSec, cg, 3, "undulatingCloudMode:", patCloudUndulEditor);
        addFormRowSingle(cloudsSec, cg, 4, "brightness:", patCloudBrightEditor);
        addFormRowSingle(cloudsSec, cg, 5, "heightMul:", patCloudHeightEditor);
        addFormRow(cloudsSec, cg, 6, "locationalThickness.amplitudes:", patCloudLocAmpField,
                "frequencies:", patCloudLocFreqField);
        form.add(cloudsSec);
        form.add(Box.createVerticalStrut(6));

        // Fog section
        JPanel fogSec = new JPanel(new GridBagLayout());
        fogSec.setBorder(BorderFactory.createTitledBorder(I18n.pick("Туман и дымка (fog)", "Fog & Mist")));
        GridBagConstraints fg = gbc();
        addFormRowSingle(fogSec, fg, 0, "fogBrightness:", patFogBrightEditor);
        addFormRowSingle(fogSec, fg, 1, "density:", patFogDensityEditor);
        addFormRowSingle(fogSec, fg, 2, "mistDensity:", patFogMistDensityEditor);
        addFormRowSingle(fogSec, fg, 3, "mistYPos:", patFogMistYPosEditor);
        form.add(fogSec);
        form.add(Box.createVerticalStrut(6));

        // Precipitation section
        JPanel precSec = new JPanel(new GridBagLayout());
        precSec.setBorder(BorderFactory.createTitledBorder(I18n.pick("Осадки (precipitation)", "Precipitation")));
        patPrecTypeCombo.setEditable(true);
        GridBagConstraints pg = gbc();
        addFormRow(precSec, pg, 0, "type:", patPrecTypeCombo, "particleSize:", patPrecSizeField);
        addFormRowSingle(precSec, pg, 1, "baseIntensity:", patPrecIntensityEditor);
        form.add(precSec);

        JScrollPane scroll = new JScrollPane(form);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        root.add(scroll, BorderLayout.CENTER);

        // Listeners
        patEntryCombo.addActionListener(e -> {
            if (!loadingPattern && patEntryCombo.getSelectedIndex() >= 0) {
                patternDoc.setSelectedIndex(patEntryCombo.getSelectedIndex());
                populatePatternUi();
                refreshLiveJsonForActiveDocument();
            }
        });
        addEntryBtn.addActionListener(e -> {
            patternDoc.addEntry();
            populatePatternUi();
            refreshLiveJsonForActiveDocument();
        });
        remEntryBtn.addActionListener(e -> {
            if (patternDoc.removeSelectedEntry()) {
                populatePatternUi();
                refreshLiveJsonForActiveDocument();
            }
        });
        clearBtn.addActionListener(e -> applyPatternPreset("clearsky"));
        rainBtn.addActionListener(e -> applyPatternPreset("cumulonimbus"));
        overcastBtn.addActionListener(e -> applyPatternPreset("overcast"));

        // Surgical field listeners (preserve unknown & untouched keys!)
        patCodeField.getDocument().addDocumentListener(SimpleDocListener.of(() -> {
            if (loadingPattern) return;
            patternDoc.setCode(patCodeField.getText());
            updateComboLabelWithoutEvents(patEntryCombo, patternDoc, () -> loadingPattern = true, () -> loadingPattern = false);
            refreshLiveJsonForActiveDocument();
        }));
        patNameField.getDocument().addDocumentListener(SimpleDocListener.of(() -> {
            if (loadingPattern) return;
            patternDoc.setName(patNameField.getText());
            updateComboLabelWithoutEvents(patEntryCombo, patternDoc, () -> loadingPattern = true, () -> loadingPattern = false);
            refreshLiveJsonForActiveDocument();
        }));
        patDescField.getDocument().addDocumentListener(SimpleDocListener.of(() -> {
            if (loadingPattern) return;
            patternDoc.setDescription(patDescField.getText());
            refreshLiveJsonForActiveDocument();
        }));
        patWeightSpinner.addChangeListener(e -> {
            if (loadingPattern) return;
            patternDoc.setWeight(spinnerDouble(patWeightSpinner));
            refreshLiveJsonForActiveDocument();
        });
        Runnable syncPatWeightFn = () -> {
            if (loadingPattern) return;
            patternDoc.setWeightFunction(comboText(patWeightFnCombo));
            refreshLiveJsonForActiveDocument();
        };
        patWeightFnCombo.addActionListener(e -> syncPatWeightFn.run());
        attachEditableComboListener(patWeightFnCombo, syncPatWeightFn);

        patMinRainField.onChange(() -> { if (!loadingPattern) { patternDoc.setMinRain(patMinRainField.getValue()); refreshLiveJsonForActiveDocument(); }});
        patMaxRainField.onChange(() -> { if (!loadingPattern) { patternDoc.setMaxRain(patMaxRainField.getValue()); refreshLiveJsonForActiveDocument(); }});
        patRainRangeField.onChange(() -> { if (!loadingPattern) { patternDoc.setRainRange(patRainRangeField.getValue()); refreshLiveJsonForActiveDocument(); }});
        patMinTempField.onChange(() -> { if (!loadingPattern) { patternDoc.setMinTemp(patMinTempField.getValue()); refreshLiveJsonForActiveDocument(); }});
        patMaxTempField.onChange(() -> { if (!loadingPattern) { patternDoc.setMaxTemp(patMaxTempField.getValue()); refreshLiveJsonForActiveDocument(); }});

        patDurationEditor.onChange(() -> { if (!loadingPattern) { patternDoc.setDurationHours(patDurationEditor.getAvg(), patDurationEditor.getVar(), patDurationEditor.getDist()); refreshLiveJsonForActiveDocument(); }});
        patSceneBrightEditor.onChange(() -> { if (!loadingPattern) { patternDoc.setSceneBrightness(patSceneBrightEditor.getAvg(), patSceneBrightEditor.getVar(), patSceneBrightEditor.getDist()); refreshLiveJsonForActiveDocument(); }});

        patCloudBaseEditor.onChange(() -> { if (!loadingPattern) { patternDoc.setCloudBaseThickness(patCloudBaseEditor.getAvg(), patCloudBaseEditor.getVar(), patCloudBaseEditor.getDist()); refreshLiveJsonForActiveDocument(); }});
        patCloudOpaqueEditor.onChange(() -> { if (!loadingPattern) { patternDoc.setCloudOpaqueness(patCloudOpaqueEditor.getAvg(), patCloudOpaqueEditor.getVar(), patCloudOpaqueEditor.getDist()); refreshLiveJsonForActiveDocument(); }});
        patCloudThinEditor.onChange(() -> { if (!loadingPattern) { patternDoc.setCloudThinCloudMode(patCloudThinEditor.getAvg(), patCloudThinEditor.getVar(), patCloudThinEditor.getDist()); refreshLiveJsonForActiveDocument(); }});
        patCloudUndulEditor.onChange(() -> { if (!loadingPattern) { patternDoc.setCloudUndulatingCloudMode(patCloudUndulEditor.getAvg(), patCloudUndulEditor.getVar(), patCloudUndulEditor.getDist()); refreshLiveJsonForActiveDocument(); }});
        patCloudBrightEditor.onChange(() -> { if (!loadingPattern) { patternDoc.setCloudBrightness(patCloudBrightEditor.getAvg(), patCloudBrightEditor.getVar(), patCloudBrightEditor.getDist()); refreshLiveJsonForActiveDocument(); }});
        patCloudHeightEditor.onChange(() -> { if (!loadingPattern) { patternDoc.setCloudHeightMul(patCloudHeightEditor.getAvg(), patCloudHeightEditor.getVar(), patCloudHeightEditor.getDist()); refreshLiveJsonForActiveDocument(); }});

        Runnable syncCloudNoise = () -> {
            if (loadingPattern) return;
            patternDoc.setCloudLocationalThickness(
                    WeatherClimateDocument.parseDoubleList(patCloudLocAmpField.getText()),
                    WeatherClimateDocument.parseDoubleList(patCloudLocFreqField.getText())
            );
            refreshLiveJsonForActiveDocument();
        };
        patCloudLocAmpField.getDocument().addDocumentListener(SimpleDocListener.of(syncCloudNoise));
        patCloudLocFreqField.getDocument().addDocumentListener(SimpleDocListener.of(syncCloudNoise));

        patFogBrightEditor.onChange(() -> { if (!loadingPattern) { patternDoc.setFogBrightness(patFogBrightEditor.getAvg(), patFogBrightEditor.getVar(), patFogBrightEditor.getDist()); refreshLiveJsonForActiveDocument(); }});
        patFogDensityEditor.onChange(() -> { if (!loadingPattern) { patternDoc.setFogDensity(patFogDensityEditor.getAvg(), patFogDensityEditor.getVar(), patFogDensityEditor.getDist()); refreshLiveJsonForActiveDocument(); }});
        patFogMistDensityEditor.onChange(() -> { if (!loadingPattern) { patternDoc.setFogMistDensity(patFogMistDensityEditor.getAvg(), patFogMistDensityEditor.getVar(), patFogMistDensityEditor.getDist()); refreshLiveJsonForActiveDocument(); }});
        patFogMistYPosEditor.onChange(() -> { if (!loadingPattern) { patternDoc.setFogMistYPos(patFogMistYPosEditor.getAvg(), patFogMistYPosEditor.getVar(), patFogMistYPosEditor.getDist()); refreshLiveJsonForActiveDocument(); }});

        Runnable syncPatPrecType = () -> {
            if (loadingPattern) return;
            patternDoc.setPrecipitationType(comboText(patPrecTypeCombo));
            refreshLiveJsonForActiveDocument();
        };
        patPrecTypeCombo.addActionListener(e -> syncPatPrecType.run());
        attachEditableComboListener(patPrecTypeCombo, syncPatPrecType);
        patPrecSizeField.onChange(() -> { if (!loadingPattern) { patternDoc.setPrecipitationParticleSize(patPrecSizeField.getValue()); refreshLiveJsonForActiveDocument(); }});
        patPrecIntensityEditor.onChange(() -> { if (!loadingPattern) { patternDoc.setPrecipitationBaseIntensity(patPrecIntensityEditor.getAvg(), patPrecIntensityEditor.getVar(), patPrecIntensityEditor.getDist()); refreshLiveJsonForActiveDocument(); }});

        return root;
    }

    private void applyPatternPreset(String preset) {
        Path existingPath = patternDoc.getFilePath();
        patternDoc = WeatherClimateDocument.createWeatherPatternPreset(preset);
        patternDoc.setFilePath(existingPath);
        populatePatternUi();
        refreshLiveJsonForActiveDocument();
    }

    private void populatePatternUi() {
        loadingPattern = true;
        try {
            rebuildEntryCombo(patEntryCombo, patternDoc);
            patCodeField.setText(patternDoc.getCode());
            patNameField.setText(patternDoc.getName());
            patDescField.setText(patternDoc.getDescription());
            setSpinnerValueClamped(patWeightSpinner, patternDoc.getWeight());
            patWeightFnCombo.setSelectedItem(patternDoc.getWeightFunction());

            patMinRainField.setValue(patternDoc.getMinRain());
            patMaxRainField.setValue(patternDoc.getMaxRain());
            patRainRangeField.setValue(patternDoc.getRainRange());
            patMinTempField.setValue(patternDoc.getMinTemp());
            patMaxTempField.setValue(patternDoc.getMaxTemp());

            patDurationEditor.setValue(patternDoc.getDurationHours());
            patSceneBrightEditor.setValue(patternDoc.getSceneBrightness());

            patCloudBaseEditor.setValue(patternDoc.getCloudBaseThickness());
            patCloudOpaqueEditor.setValue(patternDoc.getCloudOpaqueness());
            patCloudThinEditor.setValue(patternDoc.getCloudThinCloudMode());
            patCloudUndulEditor.setValue(patternDoc.getCloudUndulatingCloudMode());
            patCloudBrightEditor.setValue(patternDoc.getCloudBrightness());
            patCloudHeightEditor.setValue(patternDoc.getCloudHeightMul());

            NoiseSpec loc = patternDoc.getCloudLocationalThickness();
            patCloudLocAmpField.setText(WeatherClimateDocument.formatDoubleList(loc.amplitudes()));
            patCloudLocFreqField.setText(WeatherClimateDocument.formatDoubleList(loc.frequencies()));

            patFogBrightEditor.setValue(patternDoc.getFogBrightness());
            patFogDensityEditor.setValue(patternDoc.getFogDensity());
            patFogMistDensityEditor.setValue(patternDoc.getFogMistDensity());
            patFogMistYPosEditor.setValue(patternDoc.getFogMistYPos());

            patPrecTypeCombo.setSelectedItem(patternDoc.getPrecipitationType());
            patPrecSizeField.setValue(patternDoc.getPrecipitationParticleSize());
            patPrecIntensityEditor.setValue(patternDoc.getPrecipitationBaseIntensity());
        } finally {
            loadingPattern = false;
        }
    }

    // =========================================================================
    // Sub-Tab 1: Weather Events (weatherevents/*.json)
    // =========================================================================

    private JPanel buildWeatherEventsPanel() {
        JPanel root = new JPanel(new BorderLayout(6, 6));
        root.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 3));
        top.add(new JLabel(I18n.pick("Запись:", "Entry:")));
        evtEntryCombo.setPreferredSize(new Dimension(200, 26));
        top.add(evtEntryCombo);
        JButton addBtn = new JButton("+");
        JButton remBtn = new JButton("-");
        top.add(addBtn);
        top.add(remBtn);

        top.add(Box.createHorizontalStrut(10));
        top.add(new JLabel(I18n.pick("Пресет:", "Preset:")));
        JButton heavyBtn = new JButton(I18n.pick("Сильная гроза", "Heavy Thunder"));
        JButton lightBtn = new JButton(I18n.pick("Лёгкая гроза", "Light Thunder"));
        JButton hailBtn = new JButton(I18n.pick("Крупный град", "Large Hail"));
        JButton calmBtn = new JButton(I18n.pick("Без события", "No Event"));
        top.add(heavyBtn);
        top.add(lightBtn);
        top.add(hailBtn);
        top.add(calmBtn);
        root.add(top, BorderLayout.NORTH);

        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.setBorder(BorderFactory.createEmptyBorder(4, 4, 8, 8));

        JPanel coreSec = new JPanel(new GridBagLayout());
        coreSec.setBorder(BorderFactory.createTitledBorder(I18n.pick("Параметры события", "Event Parameters")));
        evtWeightFnCombo.setEditable(true);
        evtPrecTypeCombo.setEditable(true);
        GridBagConstraints g = gbc();
        addFormRow(coreSec, g, 0, "code:", evtCodeField, "weight:", evtWeightSpinner);
        addFormRow(coreSec, g, 1, "weightFunction:", evtWeightFnCombo, "precType:", evtPrecTypeCombo);
        addFormRow(coreSec, g, 2, "minTemp:", evtMinTempField, "minRain:", evtMinRainField);
        addFormRowSingle(coreSec, g, 3, "strength:", evtStrengthEditor);
        addFormRowSingle(coreSec, g, 4, "particleSize:", evtParticleSizeEditor);
        form.add(coreSec);
        form.add(Box.createVerticalStrut(6));

        JPanel lightSec = new JPanel(new GridBagLayout());
        lightSec.setBorder(BorderFactory.createTitledBorder(I18n.pick("Молнии и гром (lightning)", "Lightning & Thunder")));
        GridBagConstraints lg = gbc();
        lg.gridx = 0; lg.gridy = 0; lg.gridwidth = 4; lg.anchor = GridBagConstraints.WEST;
        lightSec.add(evtLightningCheck, lg);
        lg.gridwidth = 1;
        addFormRow(lightSec, lg, 1, "minTemperature:", evtLightMinTempSpinner, "lightningRate:", evtLightRateSpinner);
        addFormRow(lightSec, lg, 2, "nearRate / nearThunderRate:", evtLightNearSpinner,
                "distantRate / distantThunderRate:", evtLightDistantSpinner);
        evtLightningKeyHintLabel.setForeground(VsTheme.TEXT_MUTED);
        evtLightningKeyHintLabel.setFont(evtLightningKeyHintLabel.getFont().deriveFont(11f));
        lg.gridx = 0; lg.gridy = 3; lg.gridwidth = 4; lg.fill = GridBagConstraints.HORIZONTAL;
        lightSec.add(evtLightningKeyHintLabel, lg);
        form.add(lightSec);

        JScrollPane scroll = new JScrollPane(form);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        root.add(scroll, BorderLayout.CENTER);

        // Listeners
        evtEntryCombo.addActionListener(e -> {
            if (!loadingEvent && evtEntryCombo.getSelectedIndex() >= 0) {
                eventDoc.setSelectedIndex(evtEntryCombo.getSelectedIndex());
                populateEventUi();
                refreshLiveJsonForActiveDocument();
            }
        });
        addBtn.addActionListener(e -> {
            eventDoc.addEntry();
            populateEventUi();
            refreshLiveJsonForActiveDocument();
        });
        remBtn.addActionListener(e -> {
            if (eventDoc.removeSelectedEntry()) {
                populateEventUi();
                refreshLiveJsonForActiveDocument();
            }
        });
        heavyBtn.addActionListener(e -> applyEventPreset("heavythunder"));
        lightBtn.addActionListener(e -> applyEventPreset("lightthunder"));
        hailBtn.addActionListener(e -> applyEventPreset("largehail"));
        calmBtn.addActionListener(e -> applyEventPreset("noevent"));

        evtCodeField.getDocument().addDocumentListener(SimpleDocListener.of(() -> {
            if (loadingEvent) return;
            eventDoc.setCode(evtCodeField.getText());
            updateComboLabelWithoutEvents(evtEntryCombo, eventDoc, () -> loadingEvent = true, () -> loadingEvent = false);
            refreshLiveJsonForActiveDocument();
        }));
        evtWeightSpinner.addChangeListener(e -> {
            if (loadingEvent) return;
            eventDoc.setWeight(spinnerDouble(evtWeightSpinner));
            refreshLiveJsonForActiveDocument();
        });
        Runnable syncEvtWeightFn = () -> {
            if (loadingEvent) return;
            eventDoc.setWeightFunction(comboText(evtWeightFnCombo));
            refreshLiveJsonForActiveDocument();
        };
        evtWeightFnCombo.addActionListener(e -> syncEvtWeightFn.run());
        attachEditableComboListener(evtWeightFnCombo, syncEvtWeightFn);

        Runnable syncEvtPrecType = () -> {
            if (loadingEvent) return;
            eventDoc.setPrecType(comboText(evtPrecTypeCombo));
            refreshLiveJsonForActiveDocument();
        };
        evtPrecTypeCombo.addActionListener(e -> syncEvtPrecType.run());
        attachEditableComboListener(evtPrecTypeCombo, syncEvtPrecType);

        evtMinTempField.onChange(() -> { if (!loadingEvent) { eventDoc.setMinTemp(evtMinTempField.getValue()); refreshLiveJsonForActiveDocument(); }});
        evtMinRainField.onChange(() -> { if (!loadingEvent) { eventDoc.setMinRain(evtMinRainField.getValue()); refreshLiveJsonForActiveDocument(); }});
        evtStrengthEditor.onChange(() -> { if (!loadingEvent) { eventDoc.setStrength(evtStrengthEditor.getAvg(), evtStrengthEditor.getVar(), evtStrengthEditor.getDist()); refreshLiveJsonForActiveDocument(); }});
        evtParticleSizeEditor.onChange(() -> { if (!loadingEvent) { eventDoc.setEventParticleSize(evtParticleSizeEditor.getAvg(), evtParticleSizeEditor.getVar(), evtParticleSizeEditor.getDist()); refreshLiveJsonForActiveDocument(); }});

        evtLightningCheck.addActionListener(e -> {
            if (loadingEvent) return;
            boolean enabled = evtLightningCheck.isSelected();
            eventDoc.setLightningEnabled(enabled);
            updateLightningControlsEnabled(enabled);
            if (enabled) {
                populateEventLightningValues();
            }
            refreshLiveJsonForActiveDocument();
        });
        evtLightMinTempSpinner.addChangeListener(e -> {
            if (loadingEvent || !evtLightningCheck.isSelected()) return;
            eventDoc.setLightningMinTemperature(spinnerDouble(evtLightMinTempSpinner));
            refreshLiveJsonForActiveDocument();
        });
        evtLightNearSpinner.addChangeListener(e -> {
            if (loadingEvent || !evtLightningCheck.isSelected()) return;
            eventDoc.setLightningNearRate(spinnerDouble(evtLightNearSpinner));
            refreshLiveJsonForActiveDocument();
        });
        evtLightDistantSpinner.addChangeListener(e -> {
            if (loadingEvent || !evtLightningCheck.isSelected()) return;
            eventDoc.setLightningDistantRate(spinnerDouble(evtLightDistantSpinner));
            refreshLiveJsonForActiveDocument();
        });
        evtLightRateSpinner.addChangeListener(e -> {
            if (loadingEvent || !evtLightningCheck.isSelected()) return;
            eventDoc.setLightningRate(spinnerDouble(evtLightRateSpinner));
            refreshLiveJsonForActiveDocument();
        });

        return root;
    }

    private void applyEventPreset(String preset) {
        Path existingPath = eventDoc.getFilePath();
        eventDoc = WeatherClimateDocument.createWeatherEventPreset(preset);
        eventDoc.setFilePath(existingPath);
        populateEventUi();
        refreshLiveJsonForActiveDocument();
    }

    private void populateEventUi() {
        loadingEvent = true;
        try {
            rebuildEntryCombo(evtEntryCombo, eventDoc);
            evtCodeField.setText(eventDoc.getCode());
            setSpinnerValueClamped(evtWeightSpinner, eventDoc.getWeight());
            evtWeightFnCombo.setSelectedItem(eventDoc.getWeightFunction());
            evtPrecTypeCombo.setSelectedItem(eventDoc.getPrecType());
            evtMinTempField.setValue(eventDoc.getMinTemp());
            evtMinRainField.setValue(eventDoc.getMinRain());
            evtStrengthEditor.setValue(eventDoc.getStrength());
            evtParticleSizeEditor.setValue(eventDoc.getEventParticleSize());
            boolean hasLight = eventDoc.isLightningEnabled();
            evtLightningCheck.setSelected(hasLight);
            updateLightningControlsEnabled(hasLight);
            populateEventLightningValues();
        } finally {
            loadingEvent = false;
        }
    }

    private void populateEventLightningValues() {
        setSpinnerValueClamped(evtLightMinTempSpinner, eventDoc.getLightningMinTemperature());
        setSpinnerValueClamped(evtLightNearSpinner, eventDoc.getLightningNearRate());
        setSpinnerValueClamped(evtLightDistantSpinner, eventDoc.getLightningDistantRate());
        setSpinnerValueClamped(evtLightRateSpinner, eventDoc.getLightningRate());
        boolean thunderKeys = eventDoc.usesThunderRateKeys();
        evtLightningKeyHintLabel.setText(thunderKeys
                ? I18n.pick("Ключи JSON: nearThunderRate / distantThunderRate (сохраняются lossless)",
                "JSON keys: nearThunderRate / distantThunderRate (preserved losslessly)")
                : I18n.pick("Ключи JSON: nearRate / distantRate (сохраняются lossless)",
                "JSON keys: nearRate / distantRate (preserved losslessly)"));
    }

    private void updateLightningControlsEnabled(boolean enabled) {
        evtLightMinTempSpinner.setEnabled(enabled);
        evtLightNearSpinner.setEnabled(enabled);
        evtLightDistantSpinner.setEnabled(enabled);
        evtLightRateSpinner.setEnabled(enabled);
    }

    // =========================================================================
    // Sub-Tab 2: Wind Patterns (windpatterns/*.json) + Wind Strength Chart
    // =========================================================================

    private JPanel buildWindPatternsPanel() {
        JPanel root = new JPanel(new BorderLayout(6, 6));
        root.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 3));
        top.add(new JLabel(I18n.pick("Запись:", "Entry:")));
        windEntryCombo.setPreferredSize(new Dimension(200, 26));
        top.add(windEntryCombo);
        JButton addBtn = new JButton("+");
        JButton remBtn = new JButton("-");
        top.add(addBtn);
        top.add(remBtn);

        top.add(Box.createHorizontalStrut(10));
        top.add(new JLabel(I18n.pick("Пресет:", "Preset:")));
        JButton stillBtn = new JButton(I18n.pick("Штиль (Still)", "Still"));
        JButton breezeBtn = new JButton(I18n.pick("Бриз (Medium Breeze)", "Medium Breeze"));
        JButton stormBtn = new JButton(I18n.pick("Шторм (Storm)", "Storm"));
        top.add(stillBtn);
        top.add(breezeBtn);
        top.add(stormBtn);
        root.add(top, BorderLayout.NORTH);

        JPanel content = new JPanel();
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.setBorder(BorderFactory.createEmptyBorder(4, 4, 8, 8));

        JPanel coreSec = new JPanel(new GridBagLayout());
        coreSec.setBorder(BorderFactory.createTitledBorder(I18n.pick("Параметры ветра", "Wind Pattern Parameters")));
        GridBagConstraints g = gbc();
        addFormRow(coreSec, g, 0, "code:", windCodeField, "name:", windNameField);
        addFormRowSingle(coreSec, g, 1, "weight:", windWeightSpinner);
        addFormRowSingle(coreSec, g, 2, "durationHours:", windDurationEditor);
        addFormRowSingle(coreSec, g, 3, "strength:", windStrengthEditor);
        addFormRow(coreSec, g, 4, "strengthNoise.amplitudes:", windNoiseAmpField,
                "frequencies:", windNoiseFreqField);
        content.add(coreSec);
        content.add(Box.createVerticalStrut(8));

        JPanel chartSec = new JPanel(new BorderLayout(4, 4));
        chartSec.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Визуализация кривой силы ветра и порывов", "Wind Strength & Gust Curve Preview")
        ));
        windCurvePreview.setPreferredSize(new Dimension(520, 170));
        chartSec.add(windCurvePreview, BorderLayout.CENTER);
        content.add(chartSec);

        JScrollPane scroll = new JScrollPane(content);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        root.add(scroll, BorderLayout.CENTER);

        // Listeners
        windEntryCombo.addActionListener(e -> {
            if (!loadingWind && windEntryCombo.getSelectedIndex() >= 0) {
                windDoc.setSelectedIndex(windEntryCombo.getSelectedIndex());
                populateWindUi();
                refreshLiveJsonForActiveDocument();
            }
        });
        addBtn.addActionListener(e -> {
            windDoc.addEntry();
            populateWindUi();
            refreshLiveJsonForActiveDocument();
        });
        remBtn.addActionListener(e -> {
            if (windDoc.removeSelectedEntry()) {
                populateWindUi();
                refreshLiveJsonForActiveDocument();
            }
        });
        stillBtn.addActionListener(e -> applyWindPreset("still"));
        breezeBtn.addActionListener(e -> applyWindPreset("mediumbreeze"));
        stormBtn.addActionListener(e -> applyWindPreset("storm"));

        windCodeField.getDocument().addDocumentListener(SimpleDocListener.of(() -> {
            if (loadingWind) return;
            windDoc.setCode(windCodeField.getText());
            updateComboLabelWithoutEvents(windEntryCombo, windDoc, () -> loadingWind = true, () -> loadingWind = false);
            refreshLiveJsonForActiveDocument();
        }));
        windNameField.getDocument().addDocumentListener(SimpleDocListener.of(() -> {
            if (loadingWind) return;
            windDoc.setName(windNameField.getText());
            updateComboLabelWithoutEvents(windEntryCombo, windDoc, () -> loadingWind = true, () -> loadingWind = false);
            refreshLiveJsonForActiveDocument();
        }));
        windWeightSpinner.addChangeListener(e -> {
            if (loadingWind) return;
            windDoc.setWeight(spinnerDouble(windWeightSpinner));
            refreshLiveJsonForActiveDocument();
        });
        windDurationEditor.onChange(() -> {
            if (loadingWind) return;
            windDoc.setDurationHours(windDurationEditor.getAvg(), windDurationEditor.getVar(), windDurationEditor.getDist());
            refreshLiveJsonForActiveDocument();
        });
        windStrengthEditor.onChange(() -> {
            if (loadingWind) return;
            windDoc.setStrength(windStrengthEditor.getAvg(), windStrengthEditor.getVar(), windStrengthEditor.getDist());
            updateWindCurvePreview();
            refreshLiveJsonForActiveDocument();
        });
        Runnable syncWindNoise = () -> {
            if (loadingWind) return;
            windDoc.setStrengthNoise(
                    WeatherClimateDocument.parseDoubleList(windNoiseAmpField.getText()),
                    WeatherClimateDocument.parseDoubleList(windNoiseFreqField.getText())
            );
            updateWindCurvePreview();
            refreshLiveJsonForActiveDocument();
        };
        windNoiseAmpField.getDocument().addDocumentListener(SimpleDocListener.of(syncWindNoise));
        windNoiseFreqField.getDocument().addDocumentListener(SimpleDocListener.of(syncWindNoise));

        return root;
    }

    private void applyWindPreset(String preset) {
        Path existingPath = windDoc.getFilePath();
        windDoc = WeatherClimateDocument.createWindPatternPreset(preset);
        windDoc.setFilePath(existingPath);
        populateWindUi();
        refreshLiveJsonForActiveDocument();
    }

    private void populateWindUi() {
        loadingWind = true;
        try {
            rebuildEntryCombo(windEntryCombo, windDoc);
            windCodeField.setText(windDoc.getCode());
            windNameField.setText(windDoc.getName());
            setSpinnerValueClamped(windWeightSpinner, windDoc.getWeight());
            windDurationEditor.setValue(windDoc.getDurationHours());
            windStrengthEditor.setValue(windDoc.getStrength());
            NoiseSpec noise = windDoc.getStrengthNoise();
            windNoiseAmpField.setText(WeatherClimateDocument.formatDoubleList(noise.amplitudes()));
            windNoiseFreqField.setText(WeatherClimateDocument.formatDoubleList(noise.frequencies()));
            updateWindCurvePreview();
        } finally {
            loadingWind = false;
        }
    }

    private void updateWindCurvePreview() {
        windCurvePreview.updateSpec(windDoc.getStrength(), windDoc.getStrengthNoise());
    }

    // =========================================================================
    // Sub-Tab 3: General Weather (weather.json) & Rift Weather (riftweather.json)
    // =========================================================================

    private JPanel buildGeneralRiftPanel() {
        JPanel root = new JPanel(new BorderLayout(6, 6));
        root.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));

        JPanel modeBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 3));
        ButtonGroup bg = new ButtonGroup();
        bg.add(genWeatherToggleBtn);
        bg.add(riftWeatherToggleBtn);
        modeBar.add(new JLabel(I18n.pick("Конфиг:", "Config:")));
        modeBar.add(genWeatherToggleBtn);
        modeBar.add(riftWeatherToggleBtn);
        root.add(modeBar, BorderLayout.NORTH);

        generalRiftCardHost.add(buildWeatherConfigPane(), "WEATHER");
        generalRiftCardHost.add(buildRiftWeatherPane(), "RIFT");
        root.add(generalRiftCardHost, BorderLayout.CENTER);

        genWeatherToggleBtn.addActionListener(e -> {
            setGeneralRiftMode(false);
            refreshLiveJsonForActiveDocument();
        });
        riftWeatherToggleBtn.addActionListener(e -> {
            setGeneralRiftMode(true);
            refreshLiveJsonForActiveDocument();
        });

        return root;
    }

    private void setGeneralRiftMode(boolean showRift) {
        generalRiftShowsRift = showRift;
        genWeatherToggleBtn.setSelected(!showRift);
        riftWeatherToggleBtn.setSelected(showRift);
        generalRiftCards.show(generalRiftCardHost, showRift ? "RIFT" : "WEATHER");
    }

    private JPanel buildWeatherConfigPane() {
        JPanel root = new JPanel(new BorderLayout(6, 6));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        JButton resetBtn = new JButton(I18n.pick("Загрузить стандартный weather.json", "Load Default weather.json"));
        top.add(resetBtn);
        root.add(top, BorderLayout.NORTH);

        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.setBorder(BorderFactory.createEmptyBorder(4, 4, 8, 8));

        // snowLayerBlockCodes section
        JPanel snowSec = new JPanel(new BorderLayout(4, 4));
        snowSec.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Слои снега (snowLayerBlockCodes)", "Snow Layer Block Codes")
        ));
        snowLayersList.setVisibleRowCount(4);
        JScrollPane snowScroll = new JScrollPane(snowLayersList);
        snowScroll.setPreferredSize(new Dimension(320, 88));
        snowSec.add(snowScroll, BorderLayout.CENTER);

        JPanel snowBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        JButton addSnowBtn = new JButton(I18n.pick("+ Добавить", "+ Add"));
        JButton remSnowBtn = new JButton(I18n.pick("- Удалить", "- Remove"));
        JButton upSnowBtn = new JButton("▲");
        JButton downSnowBtn = new JButton("▼");
        AssetAutoComplete.attach(snowLayerAddField, true, this::notifyExternalAsset);
        snowBtns.add(snowLayerAddField);
        snowBtns.add(addSnowBtn);
        snowBtns.add(remSnowBtn);
        snowBtns.add(upSnowBtn);
        snowBtns.add(downSnowBtn);
        snowSec.add(snowBtns, BorderLayout.SOUTH);
        form.add(snowSec);
        form.add(Box.createVerticalStrut(6));

        // rainOverlayPattern section
        JPanel overlaySec = new JPanel(new GridBagLayout());
        overlaySec.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Паттерн наложения дождя (rainOverlayPattern)", "Rain Overlay Pattern")
        ));
        cfgPrecTypeCombo.setEditable(true);
        GridBagConstraints g = gbc();
        addFormRow(overlaySec, g, 0, "code:", cfgOverlayCodeField, "name:", cfgOverlayNameField);
        addFormRowSingle(overlaySec, g, 1, "description:", cfgOverlayDescField);
        addFormRowSingle(overlaySec, g, 2, "sceneBrightness:", cfgSceneBrightEditor);
        addFormRowSingle(overlaySec, g, 3, "clouds.baseThickness:", cfgCloudBaseEditor);
        addFormRowSingle(overlaySec, g, 4, "clouds.opaqueness:", cfgCloudOpaqueEditor);
        addFormRowSingle(overlaySec, g, 5, "clouds.thinCloudMode:", cfgCloudThinEditor);
        addFormRowSingle(overlaySec, g, 6, "clouds.brightness:", cfgCloudBrightEditor);
        addFormRowSingle(overlaySec, g, 7, "clouds.heightMul:", cfgCloudHeightEditor);
        addFormRowSingle(overlaySec, g, 8, "fog.fogBrightness:", cfgFogBrightEditor);
        addFormRowSingle(overlaySec, g, 9, "fog.density:", cfgFogDensityEditor);
        addFormRowSingle(overlaySec, g, 10, "fog.mistDensity:", cfgFogMistDensityEditor);
        addFormRowSingle(overlaySec, g, 11, "fog.mistYPos:", cfgFogMistYPosEditor);
        addFormRow(overlaySec, g, 12, "precipitation.type:", cfgPrecTypeCombo, "particleSize:", cfgPrecSizeField);
        addFormRowSingle(overlaySec, g, 13, "precipitation.baseIntensity:", cfgPrecIntensityEditor);
        form.add(overlaySec);

        JScrollPane scroll = new JScrollPane(form);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        root.add(scroll, BorderLayout.CENTER);

        // Listeners
        resetBtn.addActionListener(e -> {
            Path p = weatherConfigDoc.getFilePath();
            weatherConfigDoc = WeatherClimateDocument.createWeatherConfigPreset();
            weatherConfigDoc.setFilePath(p);
            populateWeatherConfigUi();
            refreshLiveJsonForActiveDocument();
        });
        addSnowBtn.addActionListener(e -> {
            String code = snowLayerAddField.getText().trim();
            if (!code.isEmpty()) {
                snowLayersModel.addElement(code);
                snowLayerAddField.setText("");
                syncSnowLayerCodes();
            }
        });
        remSnowBtn.addActionListener(e -> {
            int row = snowLayersList.getSelectedIndex();
            if (row >= 0) {
                snowLayersModel.remove(row);
                syncSnowLayerCodes();
            }
        });
        upSnowBtn.addActionListener(e -> {
            int row = snowLayersList.getSelectedIndex();
            if (row > 0) {
                String val = snowLayersModel.remove(row);
                snowLayersModel.add(row - 1, val);
                snowLayersList.setSelectedIndex(row - 1);
                syncSnowLayerCodes();
            }
        });
        downSnowBtn.addActionListener(e -> {
            int row = snowLayersList.getSelectedIndex();
            if (row >= 0 && row < snowLayersModel.size() - 1) {
                String val = snowLayersModel.remove(row);
                snowLayersModel.add(row + 1, val);
                snowLayersList.setSelectedIndex(row + 1);
                syncSnowLayerCodes();
            }
        });

        cfgOverlayCodeField.getDocument().addDocumentListener(SimpleDocListener.of(() -> { if (!loadingWeatherConfig) { weatherConfigDoc.setCode(cfgOverlayCodeField.getText()); refreshLiveJsonForActiveDocument(); }}));
        cfgOverlayNameField.getDocument().addDocumentListener(SimpleDocListener.of(() -> { if (!loadingWeatherConfig) { weatherConfigDoc.setName(cfgOverlayNameField.getText()); refreshLiveJsonForActiveDocument(); }}));
        cfgOverlayDescField.getDocument().addDocumentListener(SimpleDocListener.of(() -> { if (!loadingWeatherConfig) { weatherConfigDoc.setDescription(cfgOverlayDescField.getText()); refreshLiveJsonForActiveDocument(); }}));
        cfgSceneBrightEditor.onChange(() -> { if (!loadingWeatherConfig) { weatherConfigDoc.setSceneBrightness(cfgSceneBrightEditor.getAvg(), cfgSceneBrightEditor.getVar(), cfgSceneBrightEditor.getDist()); refreshLiveJsonForActiveDocument(); }});
        cfgCloudBaseEditor.onChange(() -> { if (!loadingWeatherConfig) { weatherConfigDoc.setCloudBaseThickness(cfgCloudBaseEditor.getAvg(), cfgCloudBaseEditor.getVar(), cfgCloudBaseEditor.getDist()); refreshLiveJsonForActiveDocument(); }});
        cfgCloudOpaqueEditor.onChange(() -> { if (!loadingWeatherConfig) { weatherConfigDoc.setCloudOpaqueness(cfgCloudOpaqueEditor.getAvg(), cfgCloudOpaqueEditor.getVar(), cfgCloudOpaqueEditor.getDist()); refreshLiveJsonForActiveDocument(); }});
        cfgCloudThinEditor.onChange(() -> { if (!loadingWeatherConfig) { weatherConfigDoc.setCloudThinCloudMode(cfgCloudThinEditor.getAvg(), cfgCloudThinEditor.getVar(), cfgCloudThinEditor.getDist()); refreshLiveJsonForActiveDocument(); }});
        cfgCloudBrightEditor.onChange(() -> { if (!loadingWeatherConfig) { weatherConfigDoc.setCloudBrightness(cfgCloudBrightEditor.getAvg(), cfgCloudBrightEditor.getVar(), cfgCloudBrightEditor.getDist()); refreshLiveJsonForActiveDocument(); }});
        cfgCloudHeightEditor.onChange(() -> { if (!loadingWeatherConfig) { weatherConfigDoc.setCloudHeightMul(cfgCloudHeightEditor.getAvg(), cfgCloudHeightEditor.getVar(), cfgCloudHeightEditor.getDist()); refreshLiveJsonForActiveDocument(); }});
        cfgFogBrightEditor.onChange(() -> { if (!loadingWeatherConfig) { weatherConfigDoc.setFogBrightness(cfgFogBrightEditor.getAvg(), cfgFogBrightEditor.getVar(), cfgFogBrightEditor.getDist()); refreshLiveJsonForActiveDocument(); }});
        cfgFogDensityEditor.onChange(() -> { if (!loadingWeatherConfig) { weatherConfigDoc.setFogDensity(cfgFogDensityEditor.getAvg(), cfgFogDensityEditor.getVar(), cfgFogDensityEditor.getDist()); refreshLiveJsonForActiveDocument(); }});
        cfgFogMistDensityEditor.onChange(() -> { if (!loadingWeatherConfig) { weatherConfigDoc.setFogMistDensity(cfgFogMistDensityEditor.getAvg(), cfgFogMistDensityEditor.getVar(), cfgFogMistDensityEditor.getDist()); refreshLiveJsonForActiveDocument(); }});
        cfgFogMistYPosEditor.onChange(() -> { if (!loadingWeatherConfig) { weatherConfigDoc.setFogMistYPos(cfgFogMistYPosEditor.getAvg(), cfgFogMistYPosEditor.getVar(), cfgFogMistYPosEditor.getDist()); refreshLiveJsonForActiveDocument(); }});

        Runnable syncCfgPrecType = () -> {
            if (!loadingWeatherConfig) {
                weatherConfigDoc.setPrecipitationType(comboText(cfgPrecTypeCombo));
                refreshLiveJsonForActiveDocument();
            }
        };
        cfgPrecTypeCombo.addActionListener(e -> syncCfgPrecType.run());
        attachEditableComboListener(cfgPrecTypeCombo, syncCfgPrecType);
        cfgPrecSizeField.onChange(() -> { if (!loadingWeatherConfig) { weatherConfigDoc.setPrecipitationParticleSize(cfgPrecSizeField.getValue()); refreshLiveJsonForActiveDocument(); }});
        cfgPrecIntensityEditor.onChange(() -> { if (!loadingWeatherConfig) { weatherConfigDoc.setPrecipitationBaseIntensity(cfgPrecIntensityEditor.getAvg(), cfgPrecIntensityEditor.getVar(), cfgPrecIntensityEditor.getDist()); refreshLiveJsonForActiveDocument(); }});

        return root;
    }

    private void syncSnowLayerCodes() {
        if (loadingWeatherConfig) return;
        List<String> list = new ArrayList<>();
        for (int i = 0; i < snowLayersModel.size(); i++) {
            list.add(snowLayersModel.getElementAt(i));
        }
        weatherConfigDoc.setSnowLayerBlockCodes(list);
        refreshLiveJsonForActiveDocument();
    }

    private void populateWeatherConfigUi() {
        loadingWeatherConfig = true;
        try {
            snowLayersModel.clear();
            for (String code : weatherConfigDoc.getSnowLayerBlockCodes()) {
                snowLayersModel.addElement(code);
            }
            cfgOverlayCodeField.setText(weatherConfigDoc.getCode());
            cfgOverlayNameField.setText(weatherConfigDoc.getName());
            cfgOverlayDescField.setText(weatherConfigDoc.getDescription());
            cfgSceneBrightEditor.setValue(weatherConfigDoc.getSceneBrightness());
            cfgCloudBaseEditor.setValue(weatherConfigDoc.getCloudBaseThickness());
            cfgCloudOpaqueEditor.setValue(weatherConfigDoc.getCloudOpaqueness());
            cfgCloudThinEditor.setValue(weatherConfigDoc.getCloudThinCloudMode());
            cfgCloudBrightEditor.setValue(weatherConfigDoc.getCloudBrightness());
            cfgCloudHeightEditor.setValue(weatherConfigDoc.getCloudHeightMul());
            cfgFogBrightEditor.setValue(weatherConfigDoc.getFogBrightness());
            cfgFogDensityEditor.setValue(weatherConfigDoc.getFogDensity());
            cfgFogMistDensityEditor.setValue(weatherConfigDoc.getFogMistDensity());
            cfgFogMistYPosEditor.setValue(weatherConfigDoc.getFogMistYPos());
            cfgPrecTypeCombo.setSelectedItem(weatherConfigDoc.getPrecipitationType());
            cfgPrecSizeField.setValue(weatherConfigDoc.getPrecipitationParticleSize());
            cfgPrecIntensityEditor.setValue(weatherConfigDoc.getPrecipitationBaseIntensity());
        } finally {
            loadingWeatherConfig = false;
        }
    }

    private JPanel buildRiftWeatherPane() {
        JPanel root = new JPanel(new BorderLayout(6, 6));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        JButton addBtn = new JButton(I18n.pick("+ Добавить уровень активности", "+ Add Rift Pattern"));
        JButton remBtn = new JButton(I18n.pick("- Удалить", "- Remove"));
        JButton presetBtn = new JButton(I18n.pick("Стандартные уровни рифтов", "Default Rift Patterns"));
        top.add(addBtn);
        top.add(remBtn);
        top.add(presetBtn);
        root.add(top, BorderLayout.NORTH);

        riftTable.setRowHeight(22);
        riftTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        JScrollPane tableScroll = new JScrollPane(riftTable);
        tableScroll.setPreferredSize(new Dimension(520, 150));

        JPanel editorSec = new JPanel(new GridBagLayout());
        editorSec.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Выбранный паттерн активности рифтов", "Selected Rift Activity Pattern")
        ));
        GridBagConstraints g = gbc();
        addFormRow(editorSec, g, 0, "code:", riftCodeField, "chance:", riftChanceSpinner);
        addFormRow(editorSec, g, 1, "mobSpawnMul:", riftMobMulSpinner, "startTotalHours:", riftStartHoursSpinner);
        addFormRowSingle(editorSec, g, 2, "durationHours:", riftDurationEditor);

        JPanel south = new JPanel(new BorderLayout(6, 6));
        south.add(editorSec, BorderLayout.CENTER);
        riftDistributionBar.setPreferredSize(new Dimension(520, 44));
        south.add(riftDistributionBar, BorderLayout.SOUTH);

        root.add(tableScroll, BorderLayout.CENTER);
        root.add(south, BorderLayout.SOUTH);

        riftTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !loadingRift) {
                int row = riftTable.getSelectedRow();
                if (row >= 0) {
                    riftDoc.setSelectedIndex(row);
                    populateSelectedRiftFields();
                }
            }
        });
        addBtn.addActionListener(e -> {
            riftDoc.addEntry();
            populateRiftUi();
            refreshLiveJsonForActiveDocument();
        });
        remBtn.addActionListener(e -> {
            if (riftDoc.removeSelectedEntry()) {
                populateRiftUi();
                refreshLiveJsonForActiveDocument();
            }
        });
        presetBtn.addActionListener(e -> {
            Path p = riftDoc.getFilePath();
            riftDoc = WeatherClimateDocument.createRiftWeatherPreset();
            riftDoc.setFilePath(p);
            populateRiftUi();
            refreshLiveJsonForActiveDocument();
        });

        riftCodeField.getDocument().addDocumentListener(SimpleDocListener.of(() -> {
            if (loadingRift) return;
            riftDoc.setCode(riftCodeField.getText());
            refreshRiftTableRowAndBar();
            refreshLiveJsonForActiveDocument();
        }));
        riftChanceSpinner.addChangeListener(e -> {
            if (loadingRift) return;
            riftDoc.setRiftChance(spinnerDouble(riftChanceSpinner));
            refreshRiftTableRowAndBar();
            refreshLiveJsonForActiveDocument();
        });
        riftMobMulSpinner.addChangeListener(e -> {
            if (loadingRift) return;
            riftDoc.setRiftMobSpawnMul(spinnerDouble(riftMobMulSpinner));
            refreshRiftTableRowAndBar();
            refreshLiveJsonForActiveDocument();
        });
        riftStartHoursSpinner.addChangeListener(e -> {
            if (loadingRift) return;
            riftDoc.setRiftStartTotalHours(spinnerDouble(riftStartHoursSpinner));
            refreshRiftTableRowAndBar();
            refreshLiveJsonForActiveDocument();
        });
        riftDurationEditor.onChange(() -> {
            if (loadingRift) return;
            riftDoc.setDurationHours(riftDurationEditor.getAvg(), riftDurationEditor.getVar(), riftDurationEditor.getDist());
            refreshRiftTableRowAndBar();
            refreshLiveJsonForActiveDocument();
        });

        return root;
    }

    private void populateRiftUi() {
        loadingRift = true;
        try {
            riftTableModel.setRowCount(0);
            List<JsonObject> patterns = riftDoc.getRiftPatterns();
            for (JsonObject p : patterns) {
                NatFloat dur = WeatherClimateDocument.readNatFloat(p, "durationHours", 16.0, 6.0, "");
                riftTableModel.addRow(new Object[]{
                        VsJson.getString(p, "code", ""),
                        VsJson.getDouble(p, "chance", 0.0),
                        VsJson.getDouble(p, "mobSpawnMul", 0.0),
                        dur.avg(),
                        dur.var(),
                        VsJson.getDouble(p, "startTotalHours", 0.0)
                });
            }
            int sel = riftDoc.getSelectedIndex();
            if (sel >= 0 && sel < riftTableModel.getRowCount()) {
                riftTable.setRowSelectionInterval(sel, sel);
            }
            populateSelectedRiftFields();
            riftDistributionBar.setPatterns(patterns);
        } finally {
            loadingRift = false;
        }
    }

    private void populateSelectedRiftFields() {
        boolean prev = loadingRift;
        loadingRift = true;
        try {
            riftCodeField.setText(riftDoc.getCode());
            setSpinnerValueClamped(riftChanceSpinner, riftDoc.getRiftChance());
            setSpinnerValueClamped(riftMobMulSpinner, riftDoc.getRiftMobSpawnMul());
            riftDurationEditor.setValue(riftDoc.getDurationHours());
            setSpinnerValueClamped(riftStartHoursSpinner, riftDoc.getRiftStartTotalHours());
        } finally {
            loadingRift = prev;
        }
    }

    private void refreshRiftTableRowAndBar() {
        int sel = riftDoc.getSelectedIndex();
        if (sel >= 0 && sel < riftTableModel.getRowCount()) {
            NatFloat dur = riftDoc.getDurationHours();
            riftTableModel.setValueAt(riftDoc.getCode(), sel, 0);
            riftTableModel.setValueAt(riftDoc.getRiftChance(), sel, 1);
            riftTableModel.setValueAt(riftDoc.getRiftMobSpawnMul(), sel, 2);
            riftTableModel.setValueAt(dur.avg(), sel, 3);
            riftTableModel.setValueAt(dur.var(), sel, 4);
            riftTableModel.setValueAt(riftDoc.getRiftStartTotalHours(), sel, 5);
        }
        riftDistributionBar.setPatterns(riftDoc.getRiftPatterns());
    }

    // =========================================================================
    // Sub-Tab 4: Color Maps (colormaps.json) & Color Presets (colorpresets.json)
    // =========================================================================

    private JPanel buildColorsPanel() {
        JPanel root = new JPanel(new BorderLayout(6, 6));
        root.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));

        JPanel modeBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 3));
        ButtonGroup bg = new ButtonGroup();
        bg.add(colorMapsToggleBtn);
        bg.add(colorPresetsToggleBtn);
        modeBar.add(new JLabel(I18n.pick("Режим:", "Mode:")));
        modeBar.add(colorMapsToggleBtn);
        modeBar.add(colorPresetsToggleBtn);
        root.add(modeBar, BorderLayout.NORTH);

        colorsCardHost.add(buildColorMapsPane(), "MAPS");
        colorsCardHost.add(buildColorPresetsPane(), "PRESETS");
        root.add(colorsCardHost, BorderLayout.CENTER);

        colorMapsToggleBtn.addActionListener(e -> {
            setColorsMode(false);
            refreshLiveJsonForActiveDocument();
        });
        colorPresetsToggleBtn.addActionListener(e -> {
            setColorsMode(true);
            refreshLiveJsonForActiveDocument();
        });

        return root;
    }

    private void setColorsMode(boolean showPresets) {
        colorsShowsPresets = showPresets;
        colorMapsToggleBtn.setSelected(!showPresets);
        colorPresetsToggleBtn.setSelected(showPresets);
        colorsCards.show(colorsCardHost, showPresets ? "PRESETS" : "MAPS");
    }

    private JPanel buildColorMapsPane() {
        JPanel root = new JPanel(new BorderLayout(6, 6));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        JButton addBtn = new JButton(I18n.pick("+ Добавить карту", "+ Add ColorMap"));
        JButton remBtn = new JButton(I18n.pick("- Удалить", "- Remove"));
        JButton presetBtn = new JButton(I18n.pick("Стандартные карты", "Default ColorMaps"));
        top.add(addBtn);
        top.add(remBtn);
        top.add(presetBtn);
        root.add(top, BorderLayout.NORTH);

        // Left: table + field editor
        JPanel left = new JPanel(new BorderLayout(6, 6));
        colorMapsTable.setRowHeight(22);
        colorMapsTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        JScrollPane tableScroll = new JScrollPane(colorMapsTable);
        tableScroll.setPreferredSize(new Dimension(380, 150));
        left.add(tableScroll, BorderLayout.CENTER);

        JPanel editorSec = new JPanel(new GridBagLayout());
        editorSec.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Свойства карты оттенков", "ColorMap Properties")
        ));
        GridBagConstraints g = gbc();
        addFormRowSingle(editorSec, g, 0, "code:", cmapCodeField);
        addFormRowSingle(editorSec, g, 1, "texture.base:", cmapTextureField);
        addFormRow(editorSec, g, 2, "padding:", cmapPaddingField, "extraFlags:", cmapExtraFlagsField);
        g.gridx = 0; g.gridy = 3; g.gridwidth = 4; g.anchor = GridBagConstraints.WEST;
        editorSec.add(cmapAtlasCheck, g);
        left.add(editorSec, BorderLayout.SOUTH);

        // Right: Visual texture/gradient preview with tint sampler
        JPanel previewHost = new JPanel(new BorderLayout(4, 4));
        previewHost.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Превью текстуры колормапы (клик — проба цвета)", "ColorMap Texture Preview (click to sample tint)")
        ));
        colorMapPreviewPanel.setPreferredSize(new Dimension(250, 230));
        previewHost.add(colorMapPreviewPanel, BorderLayout.CENTER);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, previewHost);
        split.setResizeWeight(0.62);
        split.setBorder(BorderFactory.createEmptyBorder());
        root.add(split, BorderLayout.CENTER);

        // Listeners
        colorMapsTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !loadingColorMaps) {
                int row = colorMapsTable.getSelectedRow();
                if (row >= 0) {
                    colorMapsDoc.setSelectedIndex(row);
                    populateSelectedColorMapFields();
                    reloadColorMapPreviewAsync();
                }
            }
        });
        addBtn.addActionListener(e -> {
            colorMapsDoc.addEntry();
            populateColorMapsUi();
            refreshLiveJsonForActiveDocument();
        });
        remBtn.addActionListener(e -> {
            if (colorMapsDoc.removeSelectedEntry()) {
                populateColorMapsUi();
                refreshLiveJsonForActiveDocument();
            }
        });
        presetBtn.addActionListener(e -> {
            Path p = colorMapsDoc.getFilePath();
            colorMapsDoc = WeatherClimateDocument.createColorMapsPreset();
            colorMapsDoc.setFilePath(p);
            populateColorMapsUi();
            refreshLiveJsonForActiveDocument();
        });

        cmapCodeField.getDocument().addDocumentListener(SimpleDocListener.of(() -> {
            if (loadingColorMaps) return;
            colorMapsDoc.setCode(cmapCodeField.getText());
            refreshColorMapsTableRow();
            refreshLiveJsonForActiveDocument();
        }));
        cmapTextureField.getDocument().addDocumentListener(SimpleDocListener.of(() -> {
            if (loadingColorMaps) return;
            colorMapsDoc.setColorMapTextureBase(cmapTextureField.getText());
            refreshColorMapsTableRow();
            reloadColorMapPreviewAsync();
            refreshLiveJsonForActiveDocument();
        }));
        cmapPaddingField.onChange(() -> {
            if (loadingColorMaps) return;
            colorMapsDoc.setColorMapPadding(cmapPaddingField.getValue());
            refreshColorMapsTableRow();
            refreshLiveJsonForActiveDocument();
        });
        cmapExtraFlagsField.onChange(() -> {
            if (loadingColorMaps) return;
            colorMapsDoc.setColorMapExtraFlags(cmapExtraFlagsField.getValue());
            refreshColorMapsTableRow();
            refreshLiveJsonForActiveDocument();
        });
        cmapAtlasCheck.addActionListener(e -> {
            if (loadingColorMaps) return;
            colorMapsDoc.setColorMapLoadIntoAtlas(cmapAtlasCheck.isSelected());
            refreshColorMapsTableRow();
            refreshLiveJsonForActiveDocument();
        });

        return root;
    }

    private void populateColorMapsUi() {
        loadingColorMaps = true;
        try {
            colorMapsTableModel.setRowCount(0);
            int count = colorMapsDoc.getEntryCount();
            for (int i = 0; i < count; i++) {
                JsonObject obj = colorMapsDoc.getEntryObjectAt(i);
                JsonObject tex = VsJson.getObject(obj, "texture");
                Integer pad = VsJson.getInt(obj, "padding");
                Integer flags = VsJson.getInt(obj, "extraFlags");
                colorMapsTableModel.addRow(new Object[]{
                        VsJson.getString(obj, "code", ""),
                        VsJson.getString(tex, "base", ""),
                        pad == null ? "" : pad,
                        VsJson.getBoolean(obj, "loadIntoBlockTextureAtlas", false),
                        flags == null ? "" : flags
                });
            }
            int sel = colorMapsDoc.getSelectedIndex();
            if (sel >= 0 && sel < colorMapsTableModel.getRowCount()) {
                colorMapsTable.setRowSelectionInterval(sel, sel);
            }
            populateSelectedColorMapFields();
            reloadColorMapPreviewAsync();
        } finally {
            loadingColorMaps = false;
        }
    }

    private void populateSelectedColorMapFields() {
        boolean prev = loadingColorMaps;
        loadingColorMaps = true;
        try {
            cmapCodeField.setText(colorMapsDoc.getCode());
            cmapTextureField.setText(colorMapsDoc.getColorMapTextureBase());
            cmapPaddingField.setValue(colorMapsDoc.getColorMapPadding());
            cmapAtlasCheck.setSelected(colorMapsDoc.isColorMapLoadIntoAtlas());
            cmapExtraFlagsField.setValue(colorMapsDoc.getColorMapExtraFlags());
        } finally {
            loadingColorMaps = prev;
        }
    }

    private void refreshColorMapsTableRow() {
        int sel = colorMapsDoc.getSelectedIndex();
        if (sel >= 0 && sel < colorMapsTableModel.getRowCount()) {
            Integer pad = colorMapsDoc.getColorMapPadding();
            Integer flags = colorMapsDoc.getColorMapExtraFlags();
            colorMapsTableModel.setValueAt(colorMapsDoc.getCode(), sel, 0);
            colorMapsTableModel.setValueAt(colorMapsDoc.getColorMapTextureBase(), sel, 1);
            colorMapsTableModel.setValueAt(pad == null ? "" : pad, sel, 2);
            colorMapsTableModel.setValueAt(colorMapsDoc.isColorMapLoadIntoAtlas(), sel, 3);
            colorMapsTableModel.setValueAt(flags == null ? "" : flags, sel, 4);
        }
    }

    private void reloadColorMapPreviewAsync() {
        final long gen = colorMapImageGeneration.incrementAndGet();
        final String textureRef = colorMapsDoc.getColorMapTextureBase();
        final ModWorkspace ws = getWorkspace();
        if (textureRef == null || textureRef.isBlank() || ws == null) {
            colorMapPreviewPanel.setImage(null, textureRef);
            return;
        }
        new SwingWorker<BufferedImage, Void>() {
            @Override
            protected BufferedImage doInBackground() {
                Path resolved = ws.resolveAsset(textureRef, "textures", ".png");
                if (resolved == null || !Files.isRegularFile(resolved)) {
                    return null;
                }
                try {
                    return ImageIO.read(resolved.toFile());
                } catch (IOException ex) {
                    return null;
                }
            }

            @Override
            protected void done() {
                if (colorMapImageGeneration.get() != gen) {
                    return;
                }
                try {
                    colorMapPreviewPanel.setImage(get(), textureRef);
                } catch (InterruptedException | ExecutionException ex) {
                    colorMapPreviewPanel.setImage(null, textureRef);
                }
            }
        }.execute();
    }

    private JPanel buildColorPresetsPane() {
        JPanel root = new JPanel(new BorderLayout(6, 6));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 3));
        top.add(new JLabel(I18n.pick("Пресет:", "Preset:")));
        cpresetNameCombo.setPreferredSize(new Dimension(150, 26));
        top.add(cpresetNameCombo);
        JButton addPresetBtn = new JButton(I18n.pick("+ Пресет", "+ Preset"));
        JButton renamePresetBtn = new JButton(I18n.pick("Переименовать", "Rename"));
        JButton remPresetBtn = new JButton(I18n.pick("- Удалить", "- Remove"));
        JButton resetPresetsBtn = new JButton(I18n.pick("Стандартные", "Defaults"));
        top.add(addPresetBtn);
        top.add(renamePresetBtn);
        top.add(remPresetBtn);
        top.add(resetPresetsBtn);
        root.add(top, BorderLayout.NORTH);

        // Left: colors table with swatch renderer + add/remove key bar
        JPanel left = new JPanel(new BorderLayout(6, 6));
        cpresetTable.setRowHeight(26);
        cpresetTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        cpresetTable.getColumnModel().getColumn(0).setPreferredWidth(54);
        cpresetTable.getColumnModel().getColumn(0).setMaxWidth(64);
        cpresetTable.getColumnModel().getColumn(0).setCellRenderer(new ColorSwatchCellRenderer());
        JScrollPane tableScroll = new JScrollPane(cpresetTable);
        tableScroll.setPreferredSize(new Dimension(410, 180));
        left.add(tableScroll, BorderLayout.CENTER);

        JPanel keyBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        keyBar.add(new JLabel(I18n.pick("Ключ:", "Key:")));
        keyBar.add(cpresetKeyField);
        JButton addKeyBtn = new JButton(I18n.pick("+ Цвет", "+ Color"));
        JButton remKeyBtn = new JButton(I18n.pick("- Удалить", "- Remove"));
        keyBar.add(addKeyBtn);
        keyBar.add(remKeyBtn);
        left.add(keyBar, BorderLayout.SOUTH);

        // Right: Live ARGB color preview + JColorChooser + alpha slider + hex input
        JPanel right = new JPanel(new BorderLayout(6, 6));
        right.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Редактор цвета ARGB (0xAARRGGBB)", "ARGB Color Editor (0xAARRGGBB)")
        ));
        cpresetPreviewPanel.setPreferredSize(new Dimension(240, 120));
        right.add(cpresetPreviewPanel, BorderLayout.CENTER);

        JPanel controls = new JPanel(new GridBagLayout());
        GridBagConstraints g = gbc();
        JButton pickColorBtn = new JButton(I18n.pick("Выбрать цвет (Color Picker)...", "Pick Color..."));
        VsTheme.styleAccentButton(pickColorBtn);

        g.gridx = 0; g.gridy = 0; g.gridwidth = 3; g.fill = GridBagConstraints.HORIZONTAL; g.weightx = 1.0;
        controls.add(pickColorBtn, g);

        g.gridwidth = 1; g.weightx = 0.0; g.gridx = 0; g.gridy = 1;
        controls.add(new JLabel("Hex:"), g);
        g.gridx = 1; g.gridwidth = 2; g.weightx = 1.0;
        controls.add(cpresetHexField, g);

        g.gridwidth = 1; g.weightx = 0.0; g.gridx = 0; g.gridy = 2;
        controls.add(new JLabel("Alpha:"), g);
        g.gridx = 1; g.weightx = 1.0;
        controls.add(cpresetAlphaSlider, g);
        g.gridx = 2; g.weightx = 0.0;
        cpresetAlphaValueLabel.setPreferredSize(new Dimension(36, 20));
        controls.add(cpresetAlphaValueLabel, g);

        right.add(controls, BorderLayout.SOUTH);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, right);
        split.setResizeWeight(0.60);
        split.setBorder(BorderFactory.createEmptyBorder());
        root.add(split, BorderLayout.CENTER);

        // Listeners
        cpresetNameCombo.addActionListener(e -> {
            if (!loadingColorPresets && cpresetNameCombo.getSelectedItem() != null) {
                colorPresetsDoc.setSelectedPresetName(String.valueOf(cpresetNameCombo.getSelectedItem()));
                populateColorPresetTable();
            }
        });
        addPresetBtn.addActionListener(e -> {
            String name = JOptionPane.showInputDialog(this,
                    I18n.pick("Имя нового пресета:", "New preset name:"),
                    "preset" + (colorPresetsDoc.getPresetNames().size() + 1));
            if (name != null && !name.isBlank() && colorPresetsDoc.addPreset(name.trim())) {
                populateColorPresetsUi();
                refreshLiveJsonForActiveDocument();
            }
        });
        renamePresetBtn.addActionListener(e -> {
            String oldName = colorPresetsDoc.getSelectedPresetName();
            if (oldName.isBlank()) return;
            String next = JOptionPane.showInputDialog(this,
                    I18n.pick("Новое имя пресета:", "Rename preset:"), oldName);
            if (next != null && !next.isBlank() && colorPresetsDoc.renamePreset(oldName, next.trim())) {
                populateColorPresetsUi();
                refreshLiveJsonForActiveDocument();
            }
        });
        remPresetBtn.addActionListener(e -> {
            String name = colorPresetsDoc.getSelectedPresetName();
            if (!name.isBlank() && colorPresetsDoc.getPresetNames().size() > 1 && colorPresetsDoc.removePreset(name)) {
                populateColorPresetsUi();
                refreshLiveJsonForActiveDocument();
            }
        });
        resetPresetsBtn.addActionListener(e -> {
            Path p = colorPresetsDoc.getFilePath();
            colorPresetsDoc = WeatherClimateDocument.createColorPresetsPreset();
            colorPresetsDoc.setFilePath(p);
            populateColorPresetsUi();
            refreshLiveJsonForActiveDocument();
        });

        cpresetTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !loadingColorPresets) {
                int row = cpresetTable.getSelectedRow();
                if (row >= 0 && row < cpresetTableModel.getRowCount()) {
                    selectedPresetColorKey = String.valueOf(cpresetTableModel.getValueAt(row, 1));
                    String hex = String.valueOf(cpresetTableModel.getValueAt(row, 2));
                    loadSelectedPresetColorIntoEditor(selectedPresetColorKey, hex);
                }
            }
        });
        cpresetTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && !selectedPresetColorKey.isBlank()) {
                    openColorPickerForSelectedPresetColor();
                }
            }
        });

        addKeyBtn.addActionListener(e -> {
            String preset = colorPresetsDoc.getSelectedPresetName();
            String key = cpresetKeyField.getText().trim();
            if (preset.isBlank() || key.isEmpty()) return;
            String hex = cpresetHexField.getText().trim();
            if (WeatherClimateDocument.parseArgbColor(hex) == null) {
                hex = "0xFF64C864";
            }
            colorPresetsDoc.setPresetColor(preset, key, hex);
            selectedPresetColorKey = key;
            populateColorPresetTable();
            refreshLiveJsonForActiveDocument();
        });
        remKeyBtn.addActionListener(e -> {
            String preset = colorPresetsDoc.getSelectedPresetName();
            if (!preset.isBlank() && !selectedPresetColorKey.isBlank()
                    && colorPresetsDoc.removePresetColor(preset, selectedPresetColorKey)) {
                selectedPresetColorKey = "";
                populateColorPresetTable();
                refreshLiveJsonForActiveDocument();
            }
        });

        pickColorBtn.addActionListener(e -> openColorPickerForSelectedPresetColor());

        cpresetHexField.getDocument().addDocumentListener(SimpleDocListener.of(() -> {
            if (loadingColorPresets || selectedPresetColorKey.isBlank()) return;
            String hex = cpresetHexField.getText().trim();
            Color parsed = WeatherClimateDocument.parseArgbColor(hex);
            if (parsed == null) return;
            loadingColorPresets = true;
            try {
                cpresetAlphaSlider.setValue(parsed.getAlpha());
                cpresetAlphaValueLabel.setText(String.valueOf(parsed.getAlpha()));
                cpresetPreviewPanel.setColor(selectedPresetColorKey, parsed);
            } finally {
                loadingColorPresets = false;
            }
            applyPresetColorUpdate(selectedPresetColorKey, WeatherClimateDocument.formatArgbColor(parsed));
        }));

        cpresetAlphaSlider.addChangeListener(e -> {
            int alpha = cpresetAlphaSlider.getValue();
            cpresetAlphaValueLabel.setText(String.valueOf(alpha));
            if (loadingColorPresets || selectedPresetColorKey.isBlank()) return;
            Color current = WeatherClimateDocument.parseArgbColor(cpresetHexField.getText().trim());
            if (current == null) {
                current = new Color(100, 200, 100, alpha);
            }
            Color updated = new Color(current.getRed(), current.getGreen(), current.getBlue(), alpha);
            String formatted = WeatherClimateDocument.formatArgbColor(updated);
            loadingColorPresets = true;
            try {
                cpresetHexField.setText(formatted);
                cpresetPreviewPanel.setColor(selectedPresetColorKey, updated);
            } finally {
                loadingColorPresets = false;
            }
            applyPresetColorUpdate(selectedPresetColorKey, formatted);
        });

        return root;
    }

    private void openColorPickerForSelectedPresetColor() {
        String preset = colorPresetsDoc.getSelectedPresetName();
        if (preset.isBlank()) return;
        String key = selectedPresetColorKey.isBlank() ? cpresetKeyField.getText().trim() : selectedPresetColorKey;
        if (key.isBlank()) {
            key = "customColor";
        }
        Color current = WeatherClimateDocument.parseArgbColor(cpresetHexField.getText().trim());
        if (current == null) {
            current = new Color(0x64, 0xC8, 0x64, 0xAA);
        }
        Color picked = showArgbColorPickerDialog(this, key, current);
        if (picked != null) {
            selectedPresetColorKey = key;
            String hex = WeatherClimateDocument.formatArgbColor(picked);
            loadSelectedPresetColorIntoEditor(key, hex);
            colorPresetsDoc.setPresetColor(preset, key, hex);
            populateColorPresetTable();
            refreshLiveJsonForActiveDocument();
        }
    }

    private void applyPresetColorUpdate(String key, String formattedHex) {
        String preset = colorPresetsDoc.getSelectedPresetName();
        if (preset.isBlank() || key.isBlank()) return;
        colorPresetsDoc.setPresetColor(preset, key, formattedHex);
        int row = cpresetTable.getSelectedRow();
        if (row >= 0 && row < cpresetTableModel.getRowCount()
                && key.equals(String.valueOf(cpresetTableModel.getValueAt(row, 1)))) {
            Color c = WeatherClimateDocument.parseArgbColor(formattedHex);
            cpresetTableModel.setValueAt(c, row, 0);
            cpresetTableModel.setValueAt(formattedHex, row, 2);
            cpresetTableModel.setValueAt(formatRgbaSummary(c), row, 3);
        }
        refreshLiveJsonForActiveDocument();
    }

    private void populateColorPresetsUi() {
        loadingColorPresets = true;
        try {
            cpresetNameCombo.removeAllItems();
            for (String name : colorPresetsDoc.getPresetNames()) {
                cpresetNameCombo.addItem(name);
            }
            String active = colorPresetsDoc.getSelectedPresetName();
            if (!active.isBlank()) {
                cpresetNameCombo.setSelectedItem(active);
            }
        } finally {
            loadingColorPresets = false;
        }
        populateColorPresetTable();
    }

    private void populateColorPresetTable() {
        loadingColorPresets = true;
        try {
            cpresetTableModel.setRowCount(0);
            String preset = colorPresetsDoc.getSelectedPresetName();
            Map<String, String> colors = colorPresetsDoc.getPresetColors(preset);
            int selectRow = -1;
            int idx = 0;
            for (Map.Entry<String, String> entry : colors.entrySet()) {
                Color parsed = WeatherClimateDocument.parseArgbColor(entry.getValue());
                cpresetTableModel.addRow(new Object[]{
                        parsed,
                        entry.getKey(),
                        entry.getValue(),
                        formatRgbaSummary(parsed)
                });
                if (entry.getKey().equals(selectedPresetColorKey)) {
                    selectRow = idx;
                }
                idx++;
            }
            if (selectRow < 0 && cpresetTableModel.getRowCount() > 0) {
                selectRow = 0;
            }
            if (selectRow >= 0) {
                cpresetTable.setRowSelectionInterval(selectRow, selectRow);
                selectedPresetColorKey = String.valueOf(cpresetTableModel.getValueAt(selectRow, 1));
                String hex = String.valueOf(cpresetTableModel.getValueAt(selectRow, 2));
                loadSelectedPresetColorIntoEditor(selectedPresetColorKey, hex);
            } else {
                selectedPresetColorKey = "";
                cpresetKeyField.setText("");
                cpresetHexField.setText("0xFFFFFFFF");
                cpresetPreviewPanel.setColor("", Color.WHITE);
            }
        } finally {
            loadingColorPresets = false;
        }
    }

    private void loadSelectedPresetColorIntoEditor(String key, String hex) {
        boolean prev = loadingColorPresets;
        loadingColorPresets = true;
        try {
            cpresetKeyField.setText(key == null ? "" : key);
            cpresetHexField.setText(hex == null ? "" : hex);
            Color parsed = WeatherClimateDocument.parseArgbColor(hex);
            if (parsed != null) {
                cpresetAlphaSlider.setValue(parsed.getAlpha());
                cpresetAlphaValueLabel.setText(String.valueOf(parsed.getAlpha()));
                cpresetPreviewPanel.setColor(key, parsed);
            } else {
                cpresetPreviewPanel.setColor(key, null);
            }
        } finally {
            loadingColorPresets = prev;
        }
    }

    private static String formatRgbaSummary(Color c) {
        if (c == null) {
            return "invalid";
        }
        return String.format(Locale.ROOT, "R:%d G:%d B:%d A:%d", c.getRed(), c.getGreen(), c.getBlue(), c.getAlpha());
    }

    private static Color showArgbColorPickerDialog(Component parent, String colorKey, Color initial) {
        Window owner = SwingUtilities.getWindowAncestor(parent);
        JDialog dialog = new JDialog(owner,
                I18n.pick("Выбор цвета ARGB — ", "Pick ARGB Color — ") + colorKey,
                Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setLayout(new BorderLayout(8, 8));

        Color start = initial != null ? initial : new Color(100, 200, 100, 200);
        JColorChooser chooser = new JColorChooser(new Color(start.getRed(), start.getGreen(), start.getBlue()));
        chooser.setPreviewPanel(new JPanel());

        ColorSwatchPreviewPanel preview = new ColorSwatchPreviewPanel();
        preview.setPreferredSize(new Dimension(260, 74));
        preview.setColor(colorKey, start);

        JSlider alphaSlider = new JSlider(0, 255, start.getAlpha());
        JLabel alphaLabel = new JLabel(String.valueOf(start.getAlpha()));
        alphaLabel.setPreferredSize(new Dimension(36, 20));

        Runnable updatePreview = () -> {
            Color rgb = chooser.getColor();
            int a = alphaSlider.getValue();
            alphaLabel.setText(String.valueOf(a));
            preview.setColor(colorKey, new Color(rgb.getRed(), rgb.getGreen(), rgb.getBlue(), a));
        };
        chooser.getSelectionModel().addChangeListener(e -> updatePreview.run());
        alphaSlider.addChangeListener(e -> updatePreview.run());

        JPanel alphaBar = new JPanel(new BorderLayout(6, 4));
        alphaBar.setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 10));
        alphaBar.add(new JLabel(I18n.pick("Прозрачность (Alpha 0–255):", "Alpha (0–255):")), BorderLayout.WEST);
        alphaBar.add(alphaSlider, BorderLayout.CENTER);
        alphaBar.add(alphaLabel, BorderLayout.EAST);

        final Color[] result = new Color[1];
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 6));
        JButton okBtn = new JButton("OK");
        VsTheme.styleAccentButton(okBtn);
        JButton cancelBtn = new JButton(I18n.pick("Отмена", "Cancel"));
        okBtn.addActionListener(e -> {
            Color rgb = chooser.getColor();
            result[0] = new Color(rgb.getRed(), rgb.getGreen(), rgb.getBlue(), alphaSlider.getValue());
            dialog.dispose();
        });
        cancelBtn.addActionListener(e -> dialog.dispose());
        buttons.add(cancelBtn);
        buttons.add(okBtn);

        JPanel south = new JPanel(new BorderLayout(4, 4));
        south.add(alphaBar, BorderLayout.NORTH);
        south.add(preview, BorderLayout.CENTER);
        south.add(buttons, BorderLayout.SOUTH);

        dialog.add(chooser, BorderLayout.CENTER);
        dialog.add(south, BorderLayout.SOUTH);
        dialog.pack();
        dialog.setLocationRelativeTo(parent);
        dialog.setVisible(true);
        return result[0];
    }

    // =========================================================================
    // Shared Live JSON Panel
    // =========================================================================

    private JPanel buildLiveJsonPanel() {
        JPanel panel = new JPanel(new BorderLayout(4, 4));
        panel.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Живой JSON (config/)", "Live JSON (config/)")
        ));
        panel.setPreferredSize(new Dimension(600, 200));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        top.add(new JLabel("config/"));
        top.add(activeRelPathField);
        JButton applyBtn = new JButton(I18n.pick("Применить JSON", "Apply JSON"));
        JButton saveBtn = new JButton(I18n.pick("Сохранить", "Save"));
        VsTheme.styleAccentButton(saveBtn);
        top.add(applyBtn);
        top.add(saveBtn);
        liveJsonStatusLabel.setForeground(VsTheme.TEXT_MUTED);
        top.add(liveJsonStatusLabel);
        panel.add(top, BorderLayout.NORTH);

        panel.add(new JScrollPane(liveJsonArea), BorderLayout.CENTER);

        applyBtn.addActionListener(e -> applyJsonFromEditor());
        saveBtn.addActionListener(e -> saveActiveDocument());

        return panel;
    }

    private void refreshLiveJsonForActiveDocument() {
        refreshLiveJsonForActiveDocument(false);
    }

    private void refreshLiveJsonForActiveDocument(boolean forcePathUpdate) {
        WeatherClimateDocument doc = getActiveDocument();
        if (doc == null) return;
        boolean docChanged = (doc != lastJsonDoc);
        lastJsonDoc = doc;
        updatingJsonArea = true;
        try {
            liveJsonArea.setText(doc.toPrettyJson());
            liveJsonArea.setCaretPosition(0);
            if (forcePathUpdate || docChanged) {
                activeRelPathField.setText(computeDisplayRelPath(doc));
            }
        } finally {
            updatingJsonArea = false;
        }
    }

    private void applyJsonFromEditor() {
        if (updatingJsonArea) return;
        WeatherClimateDocument doc = getActiveDocument();
        if (doc == null) return;
        try {
            doc.replaceFromJson(liveJsonArea.getText());
            switch (doc.getKind()) {
                case WEATHER_PATTERN -> populatePatternUi();
                case WEATHER_EVENT -> populateEventUi();
                case WIND_PATTERN -> populateWindUi();
                case WEATHER_CONFIG -> populateWeatherConfigUi();
                case RIFT_WEATHER -> populateRiftUi();
                case COLOR_MAPS -> populateColorMapsUi();
                case COLOR_PRESETS -> populateColorPresetsUi();
            }
            refreshLiveJsonForActiveDocument();
            setLiveStatus(I18n.pick("JSON применён", "JSON applied"), false);
        } catch (RuntimeException ex) {
            setLiveStatus(I18n.pick("Ошибка JSON: ", "JSON error: ") + ex.getMessage(), true);
        }
    }

    private void setLiveStatus(String text, boolean isError) {
        liveJsonStatusLabel.setText(text == null ? " " : text);
        liveJsonStatusLabel.setForeground(isError ? new Color(0xE0, 0x6C, 0x6C) : VsTheme.TEXT_MUTED);
    }

    // =========================================================================
    // Helpers & Reusable Inner Components
    // =========================================================================

    private static void rebuildEntryCombo(JComboBox<String> combo, WeatherClimateDocument doc) {
        combo.removeAllItems();
        int count = doc.getEntryCount();
        for (int i = 0; i < count; i++) {
            combo.addItem(doc.getEntryLabel(i));
        }
        int sel = doc.getSelectedIndex();
        if (sel >= 0 && sel < combo.getItemCount()) {
            combo.setSelectedIndex(sel);
        }
    }

    private static void updateComboLabelWithoutEvents(JComboBox<String> combo, WeatherClimateDocument doc,
                                                      Runnable disableFlag, Runnable enableFlag) {
        disableFlag.run();
        try {
            int sel = doc.getSelectedIndex();
            if (sel >= 0 && sel < combo.getItemCount()) {
                DefaultComboBoxModel<String> model = (DefaultComboBoxModel<String>) combo.getModel();
                model.removeElementAt(sel);
                model.insertElementAt(doc.getEntryLabel(sel), sel);
                combo.setSelectedIndex(sel);
            }
        } finally {
            enableFlag.run();
        }
    }

    private static void runOnEdt(Runnable action) {
        if (SwingUtilities.isEventDispatchThread()) {
            action.run();
        } else {
            SwingUtilities.invokeLater(action);
        }
    }

    private static JTextArea createJsonArea() {
        JTextArea area = new JTextArea();
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        area.setTabSize(2);
        return area;
    }

    private static JSpinner createDoubleSpinner(double value, double min, double max, double step) {
        JSpinner sp = new JSpinner(new SpinnerNumberModel(value, min, max, step));
        sp.setPreferredSize(new Dimension(82, 24));
        return sp;
    }

    private static double spinnerDouble(JSpinner spinner) {
        return ((Number) spinner.getValue()).doubleValue();
    }

    private static void setSpinnerValueClamped(JSpinner spinner, double value) {
        SpinnerModel m = spinner.getModel();
        if (m instanceof SpinnerNumberModel nm) {
            double v = value;
            if (nm.getMinimum() instanceof Number min && v < min.doubleValue()) {
                v = min.doubleValue();
            }
            if (nm.getMaximum() instanceof Number max && v > max.doubleValue()) {
                v = max.doubleValue();
            }
            spinner.setValue(v);
        } else {
            spinner.setValue(value);
        }
    }

    private static String comboText(JComboBox<String> combo) {
        if (combo.isEditable()) {
            Object ed = combo.getEditor().getItem();
            return ed == null ? "" : ed.toString().trim();
        }
        Object sel = combo.getSelectedItem();
        return sel == null ? "" : sel.toString().trim();
    }

    private static void attachEditableComboListener(JComboBox<String> combo, Runnable onChange) {
        Component editorComp = combo.getEditor().getEditorComponent();
        if (editorComp instanceof JTextField tf) {
            tf.getDocument().addDocumentListener(SimpleDocListener.of(onChange));
        }
    }

    private static GridBagConstraints gbc() {
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(3, 4, 3, 4);
        g.anchor = GridBagConstraints.WEST;
        g.fill = GridBagConstraints.HORIZONTAL;
        return g;
    }

    private static void addFormRow(JPanel panel, GridBagConstraints g, int row,
                                   String label1, JComponent comp1,
                                   String label2, JComponent comp2) {
        g.gridy = row;
        g.gridwidth = 1;
        g.gridx = 0; g.weightx = 0.0;
        panel.add(new JLabel(label1), g);
        g.gridx = 1; g.weightx = 0.5;
        panel.add(comp1, g);
        g.gridx = 2; g.weightx = 0.0;
        panel.add(new JLabel(label2), g);
        g.gridx = 3; g.weightx = 0.5;
        panel.add(comp2, g);
    }

    private static void addFormRowSingle(JPanel panel, GridBagConstraints g, int row,
                                         String label, JComponent comp) {
        g.gridy = row;
        g.gridx = 0; g.gridwidth = 1; g.weightx = 0.0;
        panel.add(new JLabel(label), g);
        g.gridx = 1; g.gridwidth = 3; g.weightx = 1.0;
        panel.add(comp, g);
        g.gridwidth = 1;
    }

    private record WorkspaceFileItem(Path path, String relativePath, Kind kind) {
    }

    // ===== Inline NatFloat Editor (avg, var, dist) =====

    private static final class NatFloatEditor extends JPanel {
        private final JSpinner avgSpinner;
        private final JSpinner varSpinner;
        private final JComboBox<String> distCombo = new JComboBox<>(NATFLOAT_DISTS);
        private boolean updating = false;

        NatFloatEditor(double defAvg, double defVar, String defDist, double min, double max, double step) {
            super(new FlowLayout(FlowLayout.LEFT, 4, 0));
            setOpaque(false);
            avgSpinner = createDoubleSpinner(defAvg, min, max, step);
            varSpinner = createDoubleSpinner(defVar, 0.0, Math.max(100.0, max), step);
            distCombo.setEditable(true);
            distCombo.setPreferredSize(new Dimension(126, 24));
            distCombo.setSelectedItem(defDist == null ? "" : defDist);

            add(new JLabel("avg:"));
            add(avgSpinner);
            add(new JLabel("var:"));
            add(varSpinner);
            add(new JLabel("dist:"));
            add(distCombo);
        }

        void setValue(NatFloat nf) {
            updating = true;
            try {
                if (nf == null) {
                    setSpinnerValueClamped(avgSpinner, 0.0);
                    setSpinnerValueClamped(varSpinner, 0.0);
                    distCombo.setSelectedItem("");
                } else {
                    setSpinnerValueClamped(avgSpinner, nf.avg());
                    setSpinnerValueClamped(varSpinner, nf.var());
                    distCombo.setSelectedItem(nf.dist() == null ? "" : nf.dist());
                }
            } finally {
                updating = false;
            }
        }

        double getAvg() {
            return spinnerDouble(avgSpinner);
        }

        double getVar() {
            return spinnerDouble(varSpinner);
        }

        String getDist() {
            return comboText(distCombo);
        }

        void onChange(Runnable listener) {
            Runnable wrapped = () -> {
                if (!updating) listener.run();
            };
            avgSpinner.addChangeListener(e -> wrapped.run());
            varSpinner.addChangeListener(e -> wrapped.run());
            distCombo.addActionListener(e -> wrapped.run());
            attachEditableComboListener(distCombo, wrapped);
        }
    }

    // ===== Optional Double Editor (CheckBox + Spinner) =====

    private static final class OptionalDoubleEditor extends JPanel {
        private final JCheckBox checkBox = new JCheckBox();
        private final JSpinner spinner;
        private boolean updating = false;

        OptionalDoubleEditor(double defVal, double min, double max, double step) {
            super(new FlowLayout(FlowLayout.LEFT, 4, 0));
            setOpaque(false);
            spinner = createDoubleSpinner(defVal, min, max, step);
            spinner.setEnabled(false);
            add(checkBox);
            add(spinner);
        }

        void setValue(Double value) {
            updating = true;
            try {
                if (value == null) {
                    checkBox.setSelected(false);
                    spinner.setEnabled(false);
                } else {
                    checkBox.setSelected(true);
                    spinner.setEnabled(true);
                    setSpinnerValueClamped(spinner, value);
                }
            } finally {
                updating = false;
            }
        }

        Double getValue() {
            return checkBox.isSelected() ? spinnerDouble(spinner) : null;
        }

        void onChange(Runnable listener) {
            checkBox.addActionListener(e -> {
                spinner.setEnabled(checkBox.isSelected());
                if (!updating) listener.run();
            });
            spinner.addChangeListener(e -> {
                if (!updating && checkBox.isSelected()) listener.run();
            });
        }
    }

    // ===== Optional Integer Editor (CheckBox + Spinner) =====

    private static final class OptionalIntEditor extends JPanel {
        private final JCheckBox checkBox = new JCheckBox();
        private final JSpinner spinner;
        private boolean updating = false;

        OptionalIntEditor(int defVal, int min, int max) {
            super(new FlowLayout(FlowLayout.LEFT, 4, 0));
            setOpaque(false);
            spinner = new JSpinner(new SpinnerNumberModel(defVal, min, max, 1));
            spinner.setPreferredSize(new Dimension(76, 24));
            spinner.setEnabled(false);
            add(checkBox);
            add(spinner);
        }

        void setValue(Integer value) {
            updating = true;
            try {
                if (value == null) {
                    checkBox.setSelected(false);
                    spinner.setEnabled(false);
                } else {
                    checkBox.setSelected(true);
                    spinner.setEnabled(true);
                    int clamped = value;
                    SpinnerModel m = spinner.getModel();
                    if (m instanceof SpinnerNumberModel nm) {
                        if (nm.getMinimum() instanceof Number min && clamped < min.intValue()) {
                            clamped = min.intValue();
                        }
                        if (nm.getMaximum() instanceof Number max && clamped > max.intValue()) {
                            clamped = max.intValue();
                        }
                    }
                    spinner.setValue(clamped);
                }
            } finally {
                updating = false;
            }
        }

        Integer getValue() {
            return checkBox.isSelected() ? ((Number) spinner.getValue()).intValue() : null;
        }

        void onChange(Runnable listener) {
            checkBox.addActionListener(e -> {
                spinner.setEnabled(checkBox.isSelected());
                if (!updating) listener.run();
            });
            spinner.addChangeListener(e -> {
                if (!updating && checkBox.isSelected()) listener.run();
            });
        }
    }

    // ===== Visual Wind Strength Curve Preview =====

    private static final class WindCurvePreviewPanel extends JPanel {
        private NatFloat strength = new NatFloat(1.0, 0.1, "");
        private NoiseSpec noise = new NoiseSpec(List.of(0.15, 0.1, 0.5), List.of(20.0, 40.0, 150.0));

        WindCurvePreviewPanel() {
            setBackground(VsTheme.BG_INPUT);
        }

        void updateSpec(NatFloat strength, NoiseSpec noise) {
            this.strength = strength != null ? strength : new NatFloat(0.0, 0.0, "");
            this.noise = noise != null ? noise : new NoiseSpec(List.of(), List.of());
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth();
                int h = getHeight();
                int padL = 44;
                int padR = 16;
                int padT = 18;
                int padB = 26;
                int plotW = Math.max(10, w - padL - padR);
                int plotH = Math.max(10, h - padT - padB);

                // Compute scale
                double ampSum = 0.0;
                for (double a : noise.amplitudes()) {
                    ampSum += Math.abs(a);
                }
                double maxY = Math.max(1.2, Math.ceil((strength.avg() + strength.var() + ampSum + 0.25) * 4.0) / 4.0);

                // Grid lines
                g2.setColor(new Color(0x36, 0x30, 0x29));
                int gridRows = 4;
                g2.setFont(getFont().deriveFont(10f));
                for (int i = 0; i <= gridRows; i++) {
                    int y = padT + (int) Math.round(plotH * (i / (double) gridRows));
                    g2.drawLine(padL, y, padL + plotW, y);
                    double val = maxY * (1.0 - i / (double) gridRows);
                    g2.setColor(VsTheme.TEXT_MUTED);
                    g2.drawString(String.format(Locale.ROOT, "%.2f", val), 6, y + 4);
                    g2.setColor(new Color(0x36, 0x30, 0x29));
                }

                // Variance band around avg
                double bandTopVal = Math.min(maxY, strength.avg() + strength.var());
                double bandBotVal = Math.max(0.0, strength.avg() - strength.var());
                int bandTopY = padT + (int) Math.round(plotH * (1.0 - bandTopVal / maxY));
                int bandBotY = padT + (int) Math.round(plotH * (1.0 - bandBotVal / maxY));
                g2.setColor(new Color(0xCC, 0x93, 0x44, 42));
                g2.fillRect(padL, bandTopY, plotW, Math.max(2, bandBotY - bandTopY));

                // Average baseline
                int avgY = padT + (int) Math.round(plotH * (1.0 - Math.min(maxY, Math.max(0.0, strength.avg())) / maxY));
                g2.setColor(new Color(0xCC, 0x93, 0x44, 140));
                Stroke dashed = new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 4f, new float[]{5f, 4f}, 0f);
                g2.setStroke(dashed);
                g2.drawLine(padL, avgY, padL + plotW, avgY);

                // Gust noise curve
                int samples = Math.max(64, plotW / 2);
                int[] xs = new int[samples];
                int[] ys = new int[samples];
                List<Double> amps = noise.amplitudes();
                List<Double> freqs = noise.frequencies();
                int octaves = Math.min(amps.size(), freqs.size());

                double minSample = Double.MAX_VALUE;
                double maxSample = 0.0;
                for (int i = 0; i < samples; i++) {
                    double t = i / (double) (samples - 1);
                    double v = strength.avg();
                    for (int o = 0; o < octaves; o++) {
                        double freq = Math.max(0.1, freqs.get(o)) / 10.0;
                        v += amps.get(o) * Math.sin(t * Math.PI * 2.0 * Math.min(freq, 18.0) + o * 1.37);
                    }
                    v = Math.max(0.0, Math.min(maxY, v));
                    minSample = Math.min(minSample, v);
                    maxSample = Math.max(maxSample, v);
                    xs[i] = padL + (int) Math.round(t * plotW);
                    ys[i] = padT + (int) Math.round(plotH * (1.0 - v / maxY));
                }

                g2.setStroke(new BasicStroke(2f));
                g2.setColor(VsTheme.ACCENT_BRIGHT);
                g2.drawPolyline(xs, ys, samples);

                // Border & summary footer
                g2.setStroke(new BasicStroke(1f));
                g2.setColor(VsTheme.BORDER);
                g2.drawRect(padL, padT, plotW, plotH);

                g2.setColor(VsTheme.TEXT_MUTED);
                String summary = String.format(Locale.ROOT,
                        "avg=%.2f  var=±%.2f  octaves=%d  range=[%.2f .. %.2f]",
                        strength.avg(), strength.var(), octaves,
                        minSample == Double.MAX_VALUE ? 0.0 : minSample, maxSample);
                g2.drawString(summary, padL, h - 8);
            } finally {
                g2.dispose();
            }
        }
    }

    // ===== Visual Rift Activity Chance Distribution Bar =====

    private static final class RiftDistributionBar extends JPanel {
        private static final Color[] PALETTE = {
                new Color(0x4E, 0x8C, 0x62),
                new Color(0x7A, 0x9E, 0x54),
                new Color(0xC9, 0x9A, 0x45),
                new Color(0xD6, 0x6C, 0x3E),
                new Color(0xB8, 0x3D, 0x4A),
                new Color(0x7B, 0x2F, 0x8E)
        };
        private List<JsonObject> patterns = List.of();

        RiftDistributionBar() {
            setOpaque(false);
        }

        void setPatterns(List<JsonObject> patterns) {
            this.patterns = patterns != null ? List.copyOf(patterns) : List.of();
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth() - 8;
                int h = 22;
                int x = 4;
                int y = 4;
                double total = 0.0;
                for (JsonObject p : patterns) {
                    total += Math.max(0.0, VsJson.getDouble(p, "chance", 0.0));
                }
                if (total <= 0.0 || w <= 10) {
                    g2.setColor(VsTheme.BG_INPUT);
                    g2.fillRoundRect(x, y, Math.max(10, w), h, 6, 6);
                    return;
                }
                int cursor = x;
                g2.setFont(getFont().deriveFont(10f));
                for (int i = 0; i < patterns.size(); i++) {
                    JsonObject p = patterns.get(i);
                    double c = Math.max(0.0, VsJson.getDouble(p, "chance", 0.0));
                    int segW = (i == patterns.size() - 1)
                            ? (x + w - cursor)
                            : (int) Math.round(w * (c / total));
                    if (segW <= 0) continue;
                    g2.setColor(PALETTE[i % PALETTE.length]);
                    g2.fillRect(cursor, y, segW, h);
                    String code = VsJson.getString(p, "code", "");
                    int pct = (int) Math.round((c / total) * 100.0);
                    String label = code + " " + pct + "%";
                    if (segW > g2.getFontMetrics().stringWidth(label) + 6) {
                        g2.setColor(Color.WHITE);
                        g2.drawString(label, cursor + 4, y + 15);
                    }
                    cursor += segW;
                }
                g2.setColor(VsTheme.BORDER);
                g2.drawRect(x, y, w, h);
                g2.setColor(VsTheme.TEXT_MUTED);
                g2.drawString(String.format(Locale.ROOT,
                        I18n.pick("Суммарный вес chance: %.3f", "Total chance weight: %.3f"), total), x, y + h + 13);
            } finally {
                g2.dispose();
            }
        }
    }

    // ===== Visual ColorMap Preview (Async PNG or Climate Gradient + Sampler) =====

    private static final class ColorMapPreviewPanel extends JPanel {
        private BufferedImage image;
        private String textureRef = "";
        private Color sampledColor = new Color(0x64, 0xB8, 0x52);
        private Point samplePoint = null;

        ColorMapPreviewPanel() {
            setBackground(VsTheme.BG_INPUT);
            MouseAdapter sampler = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    sampleAt(e.getPoint());
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    sampleAt(e.getPoint());
                }
            };
            addMouseListener(sampler);
            addMouseMotionListener(sampler);
        }

        void setImage(BufferedImage image, String textureRef) {
            this.image = image;
            this.textureRef = textureRef == null ? "" : textureRef;
            repaint();
        }

        private Rectangle computePreviewRect() {
            int pad = 10;
            int footer = 42;
            int w = Math.max(20, getWidth() - pad * 2);
            int h = Math.max(20, getHeight() - pad * 2 - footer);
            return new Rectangle(pad, pad, w, h);
        }

        private void sampleAt(Point pt) {
            Rectangle r = computePreviewRect();
            if (!r.contains(pt)) return;
            double nx = (pt.x - r.x) / (double) Math.max(1, r.width - 1);
            double ny = (pt.y - r.y) / (double) Math.max(1, r.height - 1);
            nx = Math.max(0.0, Math.min(1.0, nx));
            ny = Math.max(0.0, Math.min(1.0, ny));
            samplePoint = pt;
            if (image != null) {
                int ix = (int) Math.round(nx * (image.getWidth() - 1));
                int iy = (int) Math.round(ny * (image.getHeight() - 1));
                sampledColor = new Color(image.getRGB(ix, iy), true);
            } else {
                sampledColor = computeClimateGradientColor(nx, ny);
            }
            repaint();
        }

        private static Color computeClimateGradientColor(double tempNorm, double rainNorm) {
            // Left: cold/arctic, Right: hot/tropical; Top: dry, Bottom: wet
            int r = (int) Math.round(70 + tempNorm * 135 - rainNorm * 55);
            int g = (int) Math.round(105 + rainNorm * 105 + tempNorm * 20);
            int b = (int) Math.round(115 - tempNorm * 65 + rainNorm * 25);
            return new Color(clampByte(r), clampByte(g), clampByte(b), 255);
        }

        private static int clampByte(int v) {
            return Math.max(0, Math.min(255, v));
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Rectangle r = computePreviewRect();

                if (image != null) {
                    paintCheckerboard(g2, r.x, r.y, r.width, r.height, 8);
                    g2.drawImage(image, r.x, r.y, r.width, r.height, null);
                } else {
                    // Procedural climate temperature-moisture preview gradient
                    int step = 4;
                    for (int py = 0; py < r.height; py += step) {
                        double ny = py / (double) Math.max(1, r.height - 1);
                        for (int px = 0; px < r.width; px += step) {
                            double nx = px / (double) Math.max(1, r.width - 1);
                            g2.setColor(computeClimateGradientColor(nx, ny));
                            g2.fillRect(r.x + px, r.y + py, Math.min(step, r.width - px), Math.min(step, r.height - py));
                        }
                    }
                    g2.setColor(new Color(0, 0, 0, 145));
                    g2.fillRoundRect(r.x + 6, r.y + 6, r.width - 12, 22, 6, 6);
                    g2.setColor(VsTheme.TEXT_PRIMARY);
                    g2.setFont(getFont().deriveFont(11f));
                    g2.drawString(I18n.pick("Градиент-заглушка (PNG не найден)", "Gradient placeholder (PNG not found)"),
                            r.x + 12, r.y + 21);
                }

                g2.setColor(VsTheme.BORDER);
                g2.drawRect(r.x, r.y, r.width, r.height);

                if (samplePoint != null && r.contains(samplePoint)) {
                    g2.setColor(Color.BLACK);
                    g2.drawOval(samplePoint.x - 5, samplePoint.y - 5, 10, 10);
                    g2.setColor(Color.WHITE);
                    g2.drawOval(samplePoint.x - 4, samplePoint.y - 4, 8, 8);
                }

                // Footer swatch + info
                int fy = r.y + r.height + 8;
                paintCheckerboard(g2, r.x, fy, 28, 28, 6);
                if (sampledColor != null) {
                    g2.setColor(sampledColor);
                    g2.fillRect(r.x, fy, 28, 28);
                }
                g2.setColor(VsTheme.BORDER);
                g2.drawRect(r.x, fy, 28, 28);

                g2.setFont(getFont().deriveFont(11f));
                g2.setColor(VsTheme.TEXT_PRIMARY);
                String hex = sampledColor != null ? WeatherClimateDocument.formatArgbColor(sampledColor) : "-";
                g2.drawString(I18n.pick("Проба: ", "Tint: ") + hex, r.x + 36, fy + 12);
                g2.setColor(VsTheme.TEXT_MUTED);
                String texLabel = textureRef.isBlank() ? "(no texture)" : textureRef;
                g2.drawString(texLabel, r.x + 36, fy + 26);
            } finally {
                g2.dispose();
            }
        }
    }

    // ===== Large Live ARGB Swatch Preview =====

    private static final class ColorSwatchPreviewPanel extends JPanel {
        private String colorKey = "";
        private Color color = new Color(0x64, 0xC8, 0x64, 0x9C);

        ColorSwatchPreviewPanel() {
            setBackground(VsTheme.BG_INPUT);
        }

        void setColor(String key, Color color) {
            this.colorKey = key == null ? "" : key;
            this.color = color;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth();
                int h = getHeight();
                int pad = 8;
                int boxW = Math.max(20, w - pad * 2);
                int boxH = Math.max(20, h - pad * 2 - 32);

                paintCheckerboard(g2, pad, pad, boxW, boxH, 8);
                if (color != null) {
                    // Left 65%: translucent ARGB over checkerboard; Right 35%: solid RGB comparison
                    int splitX = pad + (int) Math.round(boxW * 0.65);
                    g2.setColor(color);
                    g2.fillRect(pad, pad, splitX - pad, boxH);
                    g2.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), 255));
                    g2.fillRect(splitX, pad, pad + boxW - splitX, boxH);
                }
                g2.setColor(VsTheme.BORDER);
                g2.drawRect(pad, pad, boxW, boxH);

                g2.setFont(getFont().deriveFont(Font.BOLD, 11f));
                g2.setColor(VsTheme.TEXT_PRIMARY);
                String hex = color != null ? WeatherClimateDocument.formatArgbColor(color) : "invalid";
                g2.drawString((colorKey.isBlank() ? "" : colorKey + "  ") + hex, pad, pad + boxH + 15);
                g2.setFont(getFont().deriveFont(11f));
                g2.setColor(VsTheme.TEXT_MUTED);
                g2.drawString(formatRgbaSummary(color), pad, pad + boxH + 29);
            } finally {
                g2.dispose();
            }
        }
    }

    // ===== Table Cell Renderer for ARGB Swatch =====

    private static final class ColorSwatchCellRenderer extends DefaultTableCellRenderer {
        private Color swatchColor;

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                       boolean hasFocus, int row, int column) {
            super.getTableCellRendererComponent(table, "", isSelected, hasFocus, row, column);
            this.swatchColor = value instanceof Color c ? c : null;
            return this;
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            int pad = 4;
            int w = Math.max(8, getWidth() - pad * 2);
            int h = Math.max(8, getHeight() - pad * 2);
            paintCheckerboard(g, pad, pad, w, h, 5);
            if (swatchColor != null) {
                g.setColor(swatchColor);
                g.fillRect(pad, pad, w, h);
            }
            g.setColor(VsTheme.BORDER);
            g.drawRect(pad, pad, w, h);
        }
    }

    private static void paintCheckerboard(Graphics g, int x, int y, int w, int h, int cell) {
        Color c1 = new Color(0xC8, 0xC8, 0xC8);
        Color c2 = new Color(0x88, 0x88, 0x88);
        for (int py = 0; py < h; py += cell) {
            for (int px = 0; px < w; px += cell) {
                boolean dark = ((px / cell) + (py / cell)) % 2 == 0;
                g.setColor(dark ? c1 : c2);
                g.fillRect(x + px, y + py, Math.min(cell, w - px), Math.min(cell, h - py));
            }
        }
    }
}
