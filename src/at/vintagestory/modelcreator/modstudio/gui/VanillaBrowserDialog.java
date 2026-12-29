package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.ModelCreator;
import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.ModStudioContext;
import at.vintagestory.modelcreator.modstudio.json.VsJson;
import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;
import com.google.gson.JsonElement;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Modal browser for Vintage Story vanilla game assets (assets/survival and assets/game).
 * Allows searching, filtering by category, live previewing JSON and PNG textures,
 * copying vanilla assets into the active mod, creating JSON patches, and copying asset paths.
 */
public class VanillaBrowserDialog extends JDialog {

    private static final String[] CATEGORIES = {
            "All", "itemtypes", "blocktypes", "recipes", "shapes", "textures", "entities", "worldgen", "lang"
    };
    private static final String[] SCAN_DOMAINS = {"survival", "game"};
    private static final long MAX_PRETTY_JSON_BYTES = 512 * 1024;

    private static final String CARD_EMPTY = "empty";
    private static final String CARD_JSON = "json";
    private static final String CARD_IMAGE = "image";

    public record VanillaAsset(
            String sourceDomain,
            String category,
            String relativePath,
            Path filePath,
            String searchBlob
    ) {
        public String displayLabel() {
            return sourceDomain + ":" + relativePath;
        }

        /**
         * Vintage Story JSON patch target "file" path.
         * Both "survival" and "game" domains map to "game:" in Vintage Story patches.
         */
        public String patchTargetPath() {
            String vsDomain = "survival".equalsIgnoreCase(sourceDomain) ? "game" : sourceDomain;
            return vsDomain + ":" + relativePath;
        }

        /**
         * Asset reference suitable for copying into Vintage Story JSON files.
         * Shapes and textures omit the category prefix and file extension; other assets use patch path.
         */
        public String clipboardAssetRef() {
            String vsDomain = "survival".equalsIgnoreCase(sourceDomain) ? "game" : sourceDomain;
            if ("textures".equals(category)) {
                String sub = relativePath.startsWith("textures/") ? relativePath.substring("textures/".length()) : relativePath;
                if (sub.toLowerCase(Locale.ROOT).endsWith(".png")) {
                    sub = sub.substring(0, sub.length() - 4);
                }
                return vsDomain + ":" + sub;
            }
            if ("shapes".equals(category)) {
                String sub = relativePath.startsWith("shapes/") ? relativePath.substring("shapes/".length()) : relativePath;
                if (sub.toLowerCase(Locale.ROOT).endsWith(".json")) {
                    sub = sub.substring(0, sub.length() - 5);
                }
                return vsDomain + ":" + sub;
            }
            return patchTargetPath();
        }

        public boolean isJson() {
            return relativePath.toLowerCase(Locale.ROOT).endsWith(".json");
        }

        public boolean isPng() {
            return relativePath.toLowerCase(Locale.ROOT).endsWith(".png");
        }
    }

    private final ModWorkspace workspace;
    private final Runnable onWorkspaceChanged;
    private final Consumer<String> onCreatePatchForTarget;

    private final JTextField searchField = new JTextField(26);
    private final JComboBox<String> categoryCombo = new JComboBox<>(buildCategoryItems());
    private final JLabel countLabel = new JLabel(" ");
    private final JLabel statusLabel = new JLabel(" ");

    private final FastAssetListModel listModel = new FastAssetListModel();
    private final JList<VanillaAsset> assetList = new JList<>(listModel);

    private final JLabel previewHeaderLabel = new JLabel(" ");
    private final CardLayout previewCards = new CardLayout();
    private final JPanel previewCardPanel = new JPanel(previewCards);
    private final JTextArea jsonPreviewArea = new JTextArea();
    private final ImagePreviewPanel imagePreviewPanel = new ImagePreviewPanel();
    private final JLabel imageMetaLabel = new JLabel(" ");
    private final JComboBox<String> zoomCombo = new JComboBox<>(new String[]{I18n.pick("Авто", "Auto"), "2x", "4x", "8x", "16x"});

    private static String[] buildCategoryItems() {
        String[] items = new String[CATEGORIES.length];
        items[0] = I18n.pick("Все", "All");
        System.arraycopy(CATEGORIES, 1, items, 1, CATEGORIES.length - 1);
        return items;
    }

    private final JButton copyToModBtn = new JButton(I18n.pick("Копировать в мод", "Copy to Mod"));
    private final JButton createPatchBtn = new JButton(I18n.pick("Создать JSON-патч", "Create JSON Patch"));
    private final JButton copyPathBtn = new JButton(I18n.pick("Скопировать путь", "Copy Asset Path"));

    private List<VanillaAsset> allAssets = List.of();
    private SwingWorker<List<VanillaAsset>, Void> activeScanWorker;
    private SwingWorker<PreviewPayload, Void> activePreviewWorker;

    public static void showDialog(
            Component owner,
            ModWorkspace workspace,
            Runnable onWorkspaceChanged,
            Consumer<String> onCreatePatchForTarget
    ) {
        Window parentWindow = (owner instanceof Window w) ? w : SwingUtilities.getWindowAncestor(owner);
        VanillaBrowserDialog dialog = new VanillaBrowserDialog(
                parentWindow,
                workspace,
                onWorkspaceChanged,
                onCreatePatchForTarget
        );
        dialog.setVisible(true);
    }

    private VanillaBrowserDialog(
            Window parentWindow,
            ModWorkspace workspace,
            Runnable onWorkspaceChanged,
            Consumer<String> onCreatePatchForTarget
    ) {
        super(
                parentWindow,
                I18n.pick("Браузер ванильных ассетов Vintage Story", "Vintage Story Vanilla Assets Browser"),
                ModalityType.APPLICATION_MODAL
        );
        this.workspace = workspace;
        this.onWorkspaceChanged = onWorkspaceChanged;
        this.onCreatePatchForTarget = onCreatePatchForTarget;

        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(1060, 700);
        setMinimumSize(new Dimension(780, 520));
        setLocationRelativeTo(parentWindow);

        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        root.add(buildTopFilterBar(), BorderLayout.NORTH);
        root.add(buildCenterSplit(), BorderLayout.CENTER);
        root.add(buildBottomActionBar(), BorderLayout.SOUTH);
        setContentPane(root);

        registerEscapeClose();
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                cancelWorkers();
            }
        });

        updateActionButtons();
        startScanAsync(resolveConfiguredGamePath());
    }

    private JComponent buildTopFilterBar() {
        JPanel bar = new JPanel(new BorderLayout(8, 4));

        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        filters.add(new JLabel(I18n.pick("Поиск:", "Search:")));
        searchField.setToolTipText(I18n.pick(
                "Фильтр по пути/имени файла (например: pickaxe, ingot, torch, oak)",
                "Filter by asset path or filename (e.g. pickaxe, ingot, torch, oak)"
        ));
        searchField.getDocument().addDocumentListener(SimpleDocListener.of(this::applyFilter));
        filters.add(searchField);

        filters.add(new JLabel(I18n.pick("Категория:", "Category:")));
        categoryCombo.addActionListener(e -> applyFilter());
        filters.add(categoryCombo);

        countLabel.setForeground(VsTheme.TEXT_MUTED);
        countLabel.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        filters.add(countLabel);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 2));
        JButton gameDirBtn = new JButton(I18n.pick("Папка игры...", "Game Folder..."));
        gameDirBtn.setToolTipText(I18n.pick(
                "Выбрать папку установки Vintage Story (содержащую assets/)",
                "Choose Vintage Story install directory (containing assets/)"
        ));
        gameDirBtn.addActionListener(e -> chooseGameDirectoryAndRescan());
        right.add(gameDirBtn);

        bar.add(filters, BorderLayout.CENTER);
        bar.add(right, BorderLayout.EAST);
        return bar;
    }

    private JComponent buildCenterSplit() {
        // Left: Matching Vanilla Assets List
        assetList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        assetList.setFixedCellHeight(24);
        assetList.setBackground(VsTheme.BG_INPUT);
        assetList.setForeground(VsTheme.TEXT_PRIMARY);
        assetList.setSelectionBackground(VsTheme.BG_SELECTION);
        assetList.setSelectionForeground(VsTheme.ACCENT_BRIGHT);
        assetList.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        assetList.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof VanillaAsset asset) {
                    setText(asset.displayLabel());
                    setBorder(BorderFactory.createEmptyBorder(2, 8, 2, 8));
                    if (!isSelected) {
                        setBackground(VsTheme.BG_INPUT);
                        setForeground(asset.isPng() ? VsTheme.ACCENT_BRIGHT : VsTheme.TEXT_PRIMARY);
                    }
                }
                return this;
            }
        });
        assetList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                onSelectionChanged();
            }
        });

        JScrollPane listScroll = new JScrollPane(assetList);
        listScroll.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Ванильные файлы (assets/survival & assets/game)", "Vanilla Files (assets/survival & assets/game)")));

        // Right: Preview Panel
        JPanel previewWrapper = new JPanel(new BorderLayout(6, 6));
        previewWrapper.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Предпросмотр", "Preview")));

        previewHeaderLabel.setForeground(VsTheme.ACCENT_BRIGHT);
        previewHeaderLabel.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        previewHeaderLabel.setBorder(BorderFactory.createEmptyBorder(2, 6, 4, 6));
        previewWrapper.add(previewHeaderLabel, BorderLayout.NORTH);

        // Card 1: Empty placeholder
        JPanel emptyCard = new JPanel(new GridBagLayout());
        emptyCard.setBackground(VsTheme.BG_INPUT);
        JLabel emptyLbl = new JLabel(I18n.pick(
                "Выберите ванильный файл слева для предпросмотра",
                "Select a vanilla asset on the left to preview"
        ));
        emptyLbl.setForeground(VsTheme.TEXT_MUTED);
        emptyCard.add(emptyLbl);

        // Card 2: Formatted JSON preview
        jsonPreviewArea.setEditable(false);
        jsonPreviewArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        jsonPreviewArea.setTabSize(2);
        jsonPreviewArea.setBackground(VsTheme.BG_INPUT);
        jsonPreviewArea.setForeground(VsTheme.TEXT_PRIMARY);
        JScrollPane jsonScroll = new JScrollPane(jsonPreviewArea);

        // Card 3: Crisp Zoomed PNG Texture preview
        JPanel imageCard = new JPanel(new BorderLayout(4, 4));
        imageCard.add(new JScrollPane(imagePreviewPanel), BorderLayout.CENTER);

        JPanel imageFooter = new JPanel(new BorderLayout(6, 0));
        imageMetaLabel.setForeground(VsTheme.TEXT_MUTED);
        imageMetaLabel.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
        JPanel zoomRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 2));
        zoomRow.add(new JLabel(I18n.pick("Масштаб:", "Zoom:")));
        zoomCombo.addActionListener(e -> {
            imagePreviewPanel.setZoomMode(parseZoomMode((String) zoomCombo.getSelectedItem()));
        });
        zoomRow.add(zoomCombo);
        imageFooter.add(imageMetaLabel, BorderLayout.WEST);
        imageFooter.add(zoomRow, BorderLayout.EAST);
        imageCard.add(imageFooter, BorderLayout.SOUTH);

        previewCardPanel.add(emptyCard, CARD_EMPTY);
        previewCardPanel.add(jsonScroll, CARD_JSON);
        previewCardPanel.add(imageCard, CARD_IMAGE);
        previewCards.show(previewCardPanel, CARD_EMPTY);

        previewWrapper.add(previewCardPanel, BorderLayout.CENTER);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, listScroll, previewWrapper);
        split.setResizeWeight(0.43);
        split.setContinuousLayout(true);
        return split;
    }

    private JComponent buildBottomActionBar() {
        JPanel bottom = new JPanel(new BorderLayout(8, 0));

        statusLabel.setForeground(VsTheme.TEXT_MUTED);
        statusLabel.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        bottom.add(statusLabel, BorderLayout.WEST);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 2));

        copyToModBtn.addActionListener(e -> copySelectedAssetToMod());
        createPatchBtn.addActionListener(e -> createPatchForSelectedAsset());
        VsTheme.styleAccentButton(createPatchBtn);
        copyPathBtn.addActionListener(e -> copySelectedAssetPath());

        JButton closeBtn = new JButton(I18n.pick("Закрыть", "Close"));
        closeBtn.addActionListener(e -> dispose());

        buttons.add(copyToModBtn);
        buttons.add(createPatchBtn);
        buttons.add(copyPathBtn);
        buttons.add(closeBtn);

        bottom.add(buttons, BorderLayout.EAST);
        return bottom;
    }

    private void registerEscapeClose() {
        getRootPane().registerKeyboardAction(
                e -> dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW
        );
    }

    private String resolveConfiguredGamePath() {
        ModStudioContext.ensureDefaultGamePath();
        return ModelCreator.prefs != null
                ? ModelCreator.prefs.get("vsGamePath", "F:\\Games\\VintageStory")
                : "F:\\Games\\VintageStory";
    }

    private void chooseGameDirectoryAndRescan() {
        String current = resolveConfiguredGamePath();
        JFileChooser fc = new JFileChooser(current != null && !current.isBlank() ? current : ".");
        fc.setDialogTitle(I18n.pick(
                "Выберите папку установки Vintage Story",
                "Select Vintage Story Game Install Folder"
        ));
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            String selected = fc.getSelectedFile().getAbsolutePath();
            if (ModelCreator.prefs != null) {
                ModelCreator.prefs.put("vsGamePath", selected);
            }
            startScanAsync(selected);
        }
    }

    private void startScanAsync(String gamePathStr) {
        if (activeScanWorker != null && !activeScanWorker.isDone()) {
            activeScanWorker.cancel(true);
        }

        Path gameRoot = (gamePathStr != null && !gamePathStr.isBlank()) ? Path.of(gamePathStr) : null;
        Path assetsRoot = gameRoot != null ? gameRoot.resolve("assets") : null;

        allAssets = List.of();
        listModel.setItems(List.of());
        previewCards.show(previewCardPanel, CARD_EMPTY);
        previewHeaderLabel.setText(" ");
        updateActionButtons();

        if (assetsRoot == null || !Files.isDirectory(assetsRoot)) {
            countLabel.setText(I18n.pick("Папка игры не найдена", "Game folder not found"));
            statusLabel.setText(I18n.pick(
                    "Не найдена папка assets в: ",
                    "Assets directory not found at: "
            ) + gamePathStr);
            return;
        }

        countLabel.setText(I18n.pick("Сканирование...", "Scanning..."));
        statusLabel.setText(I18n.pick("Загрузка ассетов из: ", "Scanning vanilla assets in: ") + assetsRoot);

        activeScanWorker = new SwingWorker<>() {
            @Override
            protected List<VanillaAsset> doInBackground() {
                List<VanillaAsset> scanned = new ArrayList<>(4096);
                for (String domain : SCAN_DOMAINS) {
                    if (isCancelled()) break;
                    Path domainDir = assetsRoot.resolve(domain);
                    if (!Files.isDirectory(domainDir)) continue;

                    for (int i = 1; i < CATEGORIES.length; i++) {
                        if (isCancelled()) break;
                        String category = CATEGORIES[i];
                        Path catDir = domainDir.resolve(category);
                        if (!Files.isDirectory(catDir)) continue;

                        try (Stream<Path> walk = Files.walk(catDir)) {
                            walk.filter(Files::isRegularFile).forEach(file -> {
                                String fileName = file.getFileName().toString().toLowerCase(Locale.ROOT);
                                if (!fileName.endsWith(".json") && !fileName.endsWith(".png")) {
                                    return;
                                }
                                String rel = domainDir.relativize(file).toString().replace('\\', '/');
                                String vsDomain = "survival".equals(domain) ? "game" : domain;
                                String blob = (domain + ":" + rel + " " + vsDomain + ":" + rel + " " + category)
                                        .toLowerCase(Locale.ROOT);
                                scanned.add(new VanillaAsset(domain, category, rel, file, blob));
                            });
                        } catch (IOException ignored) {
                        }
                    }
                }
                scanned.sort(Comparator.comparing(VanillaAsset::relativePath)
                        .thenComparing(VanillaAsset::sourceDomain));
                return scanned;
            }

            @Override
            protected void done() {
                if (isCancelled()) return;
                try {
                    allAssets = get();
                    applyFilter();
                    statusLabel.setText(I18n.pick("Готово: ", "Loaded from: ") + assetsRoot);
                } catch (Exception ex) {
                    countLabel.setText(I18n.pick("Ошибка сканирования", "Scan failed"));
                    statusLabel.setText(ex.getMessage());
                }
            }
        };
        activeScanWorker.execute();
    }

    private void applyFilter() {
        int catIdx = categoryCombo.getSelectedIndex();
        boolean allCats = catIdx <= 0 || catIdx >= CATEGORIES.length;
        String selectedCat = allCats ? "All" : CATEGORIES[catIdx];
        String q = searchField.getText() == null ? "" : searchField.getText().trim().toLowerCase(Locale.ROOT);
        String[] tokens = q.isEmpty() ? new String[0] : q.split("\\s+");

        List<VanillaAsset> filtered = new ArrayList<>();
        for (VanillaAsset asset : allAssets) {
            if (!allCats && !asset.category().equals(selectedCat)) {
                continue;
            }
            boolean match = true;
            for (String tok : tokens) {
                if (!asset.searchBlob().contains(tok)) {
                    match = false;
                    break;
                }
            }
            if (match) {
                filtered.add(asset);
            }
        }

        listModel.setItems(filtered);
        countLabel.setText(I18n.pick("Показано: ", "Showing: ") + filtered.size() + " / " + allAssets.size());

        if (!filtered.isEmpty()) {
            assetList.setSelectedIndex(0);
            assetList.ensureIndexIsVisible(0);
        } else {
            assetList.clearSelection();
            onSelectionChanged();
        }
    }

    private void onSelectionChanged() {
        VanillaAsset selected = assetList.getSelectedValue();
        updateActionButtons();

        if (activePreviewWorker != null && !activePreviewWorker.isDone()) {
            activePreviewWorker.cancel(true);
        }

        if (selected == null) {
            previewHeaderLabel.setText(" ");
            previewCards.show(previewCardPanel, CARD_EMPTY);
            return;
        }

        previewHeaderLabel.setText(selected.patchTargetPath() + "   [" + selected.sourceDomain() + "]");

        if (selected.isPng()) {
            loadImagePreviewAsync(selected);
        } else {
            loadJsonPreviewAsync(selected);
        }
    }

    private void loadJsonPreviewAsync(VanillaAsset asset) {
        jsonPreviewArea.setText(I18n.pick("Загрузка...", "Loading..."));
        previewCards.show(previewCardPanel, CARD_JSON);

        activePreviewWorker = new SwingWorker<>() {
            @Override
            protected PreviewPayload doInBackground() {
                try {
                    long size = Files.size(asset.filePath());
                    String raw = Files.readString(asset.filePath(), StandardCharsets.UTF_8);
                    if (size <= MAX_PRETTY_JSON_BYTES) {
                        try {
                            JsonElement el = VsJson.parse(raw);
                            return PreviewPayload.text(VsJson.formatPretty(el));
                        } catch (Exception ignored) {
                            return PreviewPayload.text(raw);
                        }
                    }
                    return PreviewPayload.text(raw);
                } catch (Exception ex) {
                    return PreviewPayload.text(I18n.pick("Не удалось прочитать файл: ", "Failed to read file: ") + ex.getMessage());
                }
            }

            @Override
            protected void done() {
                if (isCancelled()) return;
                try {
                    PreviewPayload payload = get();
                    jsonPreviewArea.setText(payload.text() != null ? payload.text() : "");
                    jsonPreviewArea.setCaretPosition(0);
                    previewCards.show(previewCardPanel, CARD_JSON);
                } catch (Exception ignored) {
                }
            }
        };
        activePreviewWorker.execute();
    }

    private void loadImagePreviewAsync(VanillaAsset asset) {
        imagePreviewPanel.setImage(null);
        imageMetaLabel.setText(I18n.pick("Загрузка изображения...", "Loading image..."));
        previewCards.show(previewCardPanel, CARD_IMAGE);

        activePreviewWorker = new SwingWorker<>() {
            @Override
            protected PreviewPayload doInBackground() {
                try {
                    BufferedImage img = ImageIO.read(asset.filePath().toFile());
                    return PreviewPayload.image(img);
                } catch (Exception ex) {
                    return PreviewPayload.text(I18n.pick("Не удалось прочитать изображение: ", "Failed to read image: ") + ex.getMessage());
                }
            }

            @Override
            protected void done() {
                if (isCancelled()) return;
                try {
                    PreviewPayload payload = get();
                    if (payload.image() != null) {
                        BufferedImage img = payload.image();
                        imagePreviewPanel.setImage(img);
                        imageMetaLabel.setText(img.getWidth() + " × " + img.getHeight() + " px  |  " + asset.clipboardAssetRef());
                        previewCards.show(previewCardPanel, CARD_IMAGE);
                    } else {
                        jsonPreviewArea.setText(payload.text() != null ? payload.text()
                                : I18n.pick("Не удалось загрузить изображение.", "Unable to load image."));
                        previewCards.show(previewCardPanel, CARD_JSON);
                    }
                } catch (Exception ignored) {
                }
            }
        };
        activePreviewWorker.execute();
    }

    private void updateActionButtons() {
        VanillaAsset selected = assetList.getSelectedValue();
        boolean hasSelection = selected != null;
        copyToModBtn.setEnabled(hasSelection && workspace != null);
        copyToModBtn.setToolTipText(workspace == null
                ? I18n.pick("Сначала откройте или создайте мод", "Open or create a mod workspace first")
                : I18n.pick("Скопировать выбранный файл в папку assets/<modid>/", "Copy selected file into assets/<modid>/"));

        boolean canPatch = hasSelection && selected.isJson() && onCreatePatchForTarget != null;
        createPatchBtn.setEnabled(canPatch);
        createPatchBtn.setToolTipText(hasSelection && !selected.isJson()
                ? I18n.pick("JSON-патчи поддерживаются только для .json файлов", "JSON patches apply only to .json files")
                : I18n.pick("Создать операцию JSON-патча для этого файла", "Create a JSON patch operation targeting this file"));

        copyPathBtn.setEnabled(hasSelection);
    }

    private void copySelectedAssetToMod() {
        VanillaAsset selected = assetList.getSelectedValue();
        if (selected == null) return;
        if (workspace == null) {
            JOptionPane.showMessageDialog(
                    this,
                    I18n.pick("Сначала откройте или создайте мод.", "Open or create a mod workspace first."),
                    I18n.pick("Нет активного мода", "No Active Mod"),
                    JOptionPane.WARNING_MESSAGE
            );
            return;
        }

        Path destination = workspace.getAssetsDomainDir().resolve(selected.relativePath());
        try {
            if (Files.exists(destination)) {
                int confirm = JOptionPane.showConfirmDialog(
                        this,
                        I18n.pick("Файл уже существует в моде. Перезаписать?\n", "File already exists in mod. Overwrite?\n")
                                + destination,
                        I18n.pick("Подтверждение", "Confirm Overwrite"),
                        JOptionPane.YES_NO_OPTION,
                        JOptionPane.QUESTION_MESSAGE
                );
                if (confirm != JOptionPane.YES_OPTION) {
                    return;
                }
            }
            Path parent = destination.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.copy(selected.filePath(), destination, StandardCopyOption.REPLACE_EXISTING);
            if (onWorkspaceChanged != null) {
                onWorkspaceChanged.run();
            }
            statusLabel.setText(I18n.pick("Скопировано в мод: ", "Copied to mod: ") + selected.relativePath());
            JOptionPane.showMessageDialog(
                    this,
                    I18n.pick("Файл скопирован в мод:\n", "Copied asset to mod:\n") + destination,
                    I18n.pick("Скопировано", "Copied"),
                    JOptionPane.INFORMATION_MESSAGE
            );
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(
                    this,
                    I18n.pick("Не удалось скопировать файл: ", "Failed to copy file: ") + ex.getMessage(),
                    I18n.pick("Ошибка", "Error"),
                    JOptionPane.ERROR_MESSAGE
            );
        }
    }

    private void createPatchForSelectedAsset() {
        VanillaAsset selected = assetList.getSelectedValue();
        if (selected == null || !selected.isJson()) return;
        String targetPath = selected.patchTargetPath();
        dispose();
        if (onCreatePatchForTarget != null) {
            onCreatePatchForTarget.accept(targetPath);
        }
    }

    private void copySelectedAssetPath() {
        VanillaAsset selected = assetList.getSelectedValue();
        if (selected == null) return;
        String ref = selected.clipboardAssetRef();
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(ref), null);
        statusLabel.setText(I18n.pick("Скопировано в буфер: ", "Copied to clipboard: ") + ref);
    }

    private void cancelWorkers() {
        if (activeScanWorker != null && !activeScanWorker.isDone()) {
            activeScanWorker.cancel(true);
        }
        if (activePreviewWorker != null && !activePreviewWorker.isDone()) {
            activePreviewWorker.cancel(true);
        }
    }

    private static int parseZoomMode(String label) {
        if (label == null || "Auto".equalsIgnoreCase(label) || "Авто".equalsIgnoreCase(label)) return 0;
        String digits = label.replaceAll("[^0-9]", "");
        try {
            return Integer.parseInt(digits);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private record PreviewPayload(String text, BufferedImage image) {
        static PreviewPayload text(String text) {
            return new PreviewPayload(text, null);
        }

        static PreviewPayload image(BufferedImage img) {
            return new PreviewPayload(null, img);
        }
    }

    private static final class FastAssetListModel extends AbstractListModel<VanillaAsset> {
        private List<VanillaAsset> items = List.of();

        void setItems(List<VanillaAsset> next) {
            int oldSize = items.size();
            if (oldSize > 0) {
                items = List.of();
                fireIntervalRemoved(this, 0, oldSize - 1);
            }
            items = next != null ? next : List.of();
            int newSize = items.size();
            if (newSize > 0) {
                fireIntervalAdded(this, 0, newSize - 1);
            }
        }

        @Override
        public int getSize() {
            return items.size();
        }

        @Override
        public VanillaAsset getElementAt(int index) {
            return items.get(index);
        }
    }

    /**
     * Crisp nearest-neighbor zoomed pixel-art texture preview with dark checkerboard backdrop.
     */
    private static final class ImagePreviewPanel extends JPanel {
        private static final Color CHECK_A = new Color(0x28, 0x24, 0x20);
        private static final Color CHECK_B = new Color(0x33, 0x2D, 0x27);

        private BufferedImage image;
        private int zoomMode = 0; // 0 = Auto

        ImagePreviewPanel() {
            setBackground(VsTheme.BG_INPUT);
        }

        void setImage(BufferedImage image) {
            this.image = image;
            revalidate();
            repaint();
        }

        void setZoomMode(int zoomMode) {
            this.zoomMode = zoomMode;
            revalidate();
            repaint();
        }

        @Override
        public Dimension getPreferredSize() {
            if (image == null || zoomMode <= 0) {
                return new Dimension(360, 360);
            }
            int w = Math.max(360, image.getWidth() * zoomMode + 32);
            int h = Math.max(360, image.getHeight() * zoomMode + 32);
            return new Dimension(w, h);
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (image == null) return;

            Graphics2D g2 = (Graphics2D) g.create();
            try {
                int imgW = image.getWidth();
                int imgH = image.getHeight();
                if (imgW <= 0 || imgH <= 0) return;

                int drawW;
                int drawH;
                if (zoomMode > 0) {
                    drawW = imgW * zoomMode;
                    drawH = imgH * zoomMode;
                } else {
                    int availW = Math.max(64, getWidth() - 32);
                    int availH = Math.max(64, getHeight() - 32);
                    double scale = Math.min((double) availW / imgW, (double) availH / imgH);
                    scale = Math.min(scale, 16.0);
                    if (scale >= 1.0) {
                        int intScale = Math.max(1, (int) Math.floor(scale));
                        drawW = imgW * intScale;
                        drawH = imgH * intScale;
                    } else {
                        drawW = Math.max(1, (int) Math.round(imgW * scale));
                        drawH = Math.max(1, (int) Math.round(imgH * scale));
                    }
                }

                int x = Math.max(16, (getWidth() - drawW) / 2);
                int y = Math.max(16, (getHeight() - drawH) / 2);

                // Checkerboard backdrop for transparent PNGs
                int cell = 10;
                Shape oldClip = g2.getClip();
                g2.clipRect(x, y, drawW, drawH);
                for (int cy = y; cy < y + drawH; cy += cell) {
                    for (int cx = x; cx < x + drawW; cx += cell) {
                        boolean alt = (((cx - x) / cell) + ((cy - y) / cell)) % 2 == 0;
                        g2.setColor(alt ? CHECK_A : CHECK_B);
                        g2.fillRect(cx, cy, cell, cell);
                    }
                }
                g2.setClip(oldClip);

                g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_SPEED);
                g2.drawImage(image, x, y, drawW, drawH, null);

                g2.setColor(VsTheme.BORDER);
                g2.drawRect(x - 1, y - 1, drawW + 1, drawH + 1);
            } finally {
                g2.dispose();
            }
        }
    }
}
