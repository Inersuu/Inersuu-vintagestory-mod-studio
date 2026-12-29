package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.ModelCreator;
import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.ModStudioContext;
import at.vintagestory.modelcreator.modstudio.json.VsJson;
import at.vintagestory.modelcreator.modstudio.media.AudioPlayerUtil;
import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;
import com.google.gson.JsonElement;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Combined Media, Shaders, GUI Dialogs, SVG Icons & Fonts tab for VS Mod Studio.
 * Contains 4 sub-tabs:
 * <ol>
 *   <li>Sounds &amp; Music ({@code sounds/}, {@code music/} + vanilla browser with off-EDT scanning)</li>
 *   <li>Shaders ({@code shaders/}, {@code shaderincludes/})</li>
 *   <li>GUI Dialogs ({@code dialog/*.json})</li>
 *   <li>SVG Icons &amp; Fonts ({@code textures/icons/*.svg}, {@code fonts/*.ttf,*.otf})</li>
 * </ol>
 */
public class MediaShadersTab extends JPanel {

    private static final String FALLBACK_GAME_PATH = "F:\\Games\\VintageStory";

    private static final Color VALID_COLOR = new Color(0x78, 0xC2, 0x6A);
    private static final Color INVALID_COLOR = new Color(0xE0, 0x6C, 0x65);

    private record AudioEntry(Path path, String displayLabel, String assetCode, boolean vanilla) {
        @Override
        public String toString() {
            return displayLabel;
        }
    }

    private record FileListEntry(Path path, String displayLabel) {
        @Override
        public String toString() {
            return displayLabel;
        }
    }

    private final Supplier<ModWorkspace> workspaceSupplier;
    private final Runnable onWorkspaceChanged;
    private ModWorkspace workspaceOverride;

    private final JTabbedPane subTabs = new JTabbedPane();
    private final JPanel audioPanel = new JPanel(new BorderLayout(8, 8));
    private final JPanel shadersPanel = new JPanel(new BorderLayout(8, 8));
    private final JPanel dialogsPanel = new JPanel(new BorderLayout(8, 8));
    private final JPanel svgFontsPanel = new JPanel(new BorderLayout(8, 8));

    // ===== Sub-tab 0: Audio =====
    private final AudioPlayerUtil audioPlayer = new AudioPlayerUtil();
    private final DefaultListModel<AudioEntry> modAudioModel = new DefaultListModel<>();
    private final JList<AudioEntry> modAudioList = new JList<>(modAudioModel);
    private final JTextField modAudioSearchField = new JTextField(16);
    private final List<AudioEntry> allModAudio = new ArrayList<>();

    private final DefaultListModel<AudioEntry> vanillaAudioModel = new DefaultListModel<>();
    private final JList<AudioEntry> vanillaAudioList = new JList<>(vanillaAudioModel);
    private final JTextField vanillaAudioSearchField = new JTextField(16);
    private final JLabel vanillaScanStatusLabel = new JLabel(" ");
    private final List<AudioEntry> allVanillaAudio = new ArrayList<>();
    private SwingWorker<List<AudioEntry>, Void> vanillaAudioWorker;
    private SwingWorker<AudioPlayerUtil.AudioInfo, Void> audioProbeWorker;

    private final JButton playButton = new JButton(I18n.pick("▶ Воспроизвести", "▶ Play"));
    private final JButton stopButton = new JButton(I18n.pick("■ Стоп", "■ Stop"));
    private final JSlider volumeSlider = new JSlider(0, 100, 85);
    private final JLabel playerStatusLabel = new JLabel(I18n.pick("Готов", "Ready"));
    private final JLabel audioInfoLabel = new JLabel(" ");
    private Path selectedAudioPath = null;

    // ===== Sub-tab 1: Shaders =====
    private final DefaultListModel<FileListEntry> modShadersModel = new DefaultListModel<>();
    private final JList<FileListEntry> modShadersList = new JList<>(modShadersModel);
    private final JComboBox<FileListEntry> vanillaShaderCombo = new JComboBox<>();
    private SwingWorker<List<FileListEntry>, Void> vanillaShaderWorker;
    private final JLabel shaderPathLabel = new JLabel(I18n.pick("Шейдер не выбран", "No shader selected"));
    private final JTextArea shaderEditorArea = createCodeArea();
    private final JLabel shaderValidationLabel = new JLabel(" ");
    private Path currentShaderPath = null;
    private boolean loadingShader = false;

    // ===== Sub-tab 2: Dialogs =====
    private final DefaultListModel<FileListEntry> dialogsModel = new DefaultListModel<>();
    private final JList<FileListEntry> dialogsList = new JList<>(dialogsModel);
    private final JLabel dialogPathLabel = new JLabel(I18n.pick("Диалог не выбран", "No dialog selected"));
    private final JComboBox<String> dialogSnippetCombo = new JComboBox<>(new String[]{
            I18n.pick("Компонент: Текст (StaticText)", "Component: Label (StaticText)"),
            I18n.pick("Компонент: Кнопка (Button)", "Component: Button"),
            I18n.pick("Компонент: Ввод текста (TextInput)", "Component: TextInput"),
            I18n.pick("Диалог NPC: Узел ответа (Trigger)", "NPC Dialog: Response Trigger")
    });
    private final JTextArea dialogEditorArea = createCodeArea();
    private final JLabel dialogValidationLabel = new JLabel(" ");
    private Path currentDialogPath = null;
    private boolean loadingDialog = false;

    // ===== Sub-tab 3: SVG Icons & Fonts =====
    private final DefaultListModel<FileListEntry> svgModel = new DefaultListModel<>();
    private final JList<FileListEntry> svgList = new JList<>(svgModel);
    private final JLabel svgPathLabel = new JLabel(I18n.pick("SVG не выбран", "No SVG selected"));
    private final SvgPreviewPanel svgPreviewPanel = new SvgPreviewPanel();
    private final JTextArea svgEditorArea = createCodeArea();
    private Path currentSvgPath = null;
    private boolean loadingSvg = false;

    private final DefaultListModel<FileListEntry> fontModel = new DefaultListModel<>();
    private final JList<FileListEntry> fontList = new JList<>(fontModel);
    private final JLabel fontMetaLabel = new JLabel(I18n.pick("Шрифт не выбран", "No font selected"));
    private final JTextField fontSampleField = new JTextField(
            "Съешь же ещё этих мягких французских булок — The quick brown fox 0123456789"
    );
    private final JSpinner fontSizeSpinner = new JSpinner(new SpinnerNumberModel(24, 10, 72, 2));
    private final JTextArea fontPreviewArea = new JTextArea();
    private Font loadedBaseFont = null;

    public MediaShadersTab(Supplier<ModWorkspace> workspaceSupplier) {
        this(workspaceSupplier, null);
    }

    public MediaShadersTab(Supplier<ModWorkspace> workspaceSupplier, Runnable onWorkspaceChanged) {
        this.workspaceSupplier = workspaceSupplier;
        this.onWorkspaceChanged = onWorkspaceChanged;

        setLayout(new BorderLayout(6, 6));
        setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        buildAudioSubTab();
        buildShadersSubTab();
        buildDialogsSubTab();
        buildSvgFontsSubTab();

        subTabs.addTab(I18n.pick("Звуки и Музыка", "Sounds & Music"), audioPanel);
        subTabs.addTab(I18n.pick("Шейдеры (GLSL)", "Shaders (GLSL)"), shadersPanel);
        subTabs.addTab(I18n.pick("Диалоги GUI", "GUI Dialogs"), dialogsPanel);
        subTabs.addTab(I18n.pick("SVG-иконки и Шрифты", "SVG Icons & Fonts"), svgFontsPanel);

        add(subTabs, BorderLayout.CENTER);
    }

    // ===== Public Integration API =====

    public void setWorkspace(ModWorkspace workspace) {
        this.workspaceOverride = workspace;
        refreshFromWorkspace();
    }

    public void refreshFromWorkspace() {
        refreshModAudioList();
        refreshVanillaAudioAsync();
        refreshModShadersList();
        refreshVanillaShadersAsync();
        refreshDialogsList();
        refreshSvgList();
        refreshFontsList();
    }

    public void selectSubTab(int index) {
        if (index >= 0 && index < subTabs.getTabCount()) {
            subTabs.setSelectedIndex(index);
        }
    }

    public void stopAudio() {
        audioPlayer.stop();
        SwingUtilities.invokeLater(() -> playerStatusLabel.setText(I18n.pick("Остановлено", "Stopped")));
    }

    /**
     * Routes a file to the appropriate sub-tab based on path/extension and opens it in the editor or player.
     */
    public boolean openFile(Path file) {
        if (file == null || !Files.isRegularFile(file)) {
            return false;
        }
        Path norm = file.toAbsolutePath().normalize();
        String name = norm.getFileName().toString().toLowerCase(Locale.ROOT);
        String fullLower = norm.toString().replace('\\', '/').toLowerCase(Locale.ROOT);

        if (name.endsWith(".ogg") || name.endsWith(".wav")) {
            selectSubTab(0);
            refreshModAudioList();
            selectOrLoadAudioFile(norm);
            return true;
        }
        if (name.endsWith(".vsh") || name.endsWith(".fsh") || name.endsWith(".glsl") || name.endsWith(".gsh")) {
            selectSubTab(1);
            refreshModShadersList();
            loadShaderFile(norm);
            selectInList(modShadersList, modShadersModel, norm);
            return true;
        }
        if (name.endsWith(".json") && (fullLower.contains("/dialog/") || hasParentNamed(norm, "dialog"))) {
            selectSubTab(2);
            refreshDialogsList();
            loadDialogFile(norm);
            selectInList(dialogsList, dialogsModel, norm);
            return true;
        }
        if (name.endsWith(".svg")) {
            selectSubTab(3);
            refreshSvgList();
            loadSvgFile(norm);
            selectInList(svgList, svgModel, norm);
            return true;
        }
        if (name.endsWith(".ttf") || name.endsWith(".otf")) {
            selectSubTab(3);
            refreshFontsList();
            loadFontFile(norm);
            selectInList(fontList, fontModel, norm);
            return true;
        }
        return false;
    }

    // ===== Tutorial Getters =====

    public JComponent getSubTabsComponent() {
        return subTabs;
    }

    public JComponent getAudioPanelComponent() {
        return audioPanel;
    }

    public JComponent getVanillaAudioListComponent() {
        return vanillaAudioList;
    }

    public JComponent getShadersPanelComponent() {
        return shadersPanel;
    }

    public JComponent getDialogsPanelComponent() {
        return dialogsPanel;
    }

    public JComponent getSvgFontsPanelComponent() {
        return svgFontsPanel;
    }

    // =========================================================================
    // SUB-TAB 0: AUDIO (sounds/ & music/ + vanilla browser)
    // =========================================================================

    private void buildAudioSubTab() {
        audioPanel.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        // Left: Mod audio
        JPanel modBox = new JPanel(new BorderLayout(6, 6));
        modBox.setBorder(BorderFactory.createTitledBorder(I18n.pick("Аудио мода (sounds/ и music/)", "Mod Audio (sounds/ & music/)")));

        JPanel modTop = new JPanel(new BorderLayout(4, 4));
        modTop.add(new JLabel(I18n.pick("Фильтр: ", "Filter: ")), BorderLayout.WEST);
        modTop.add(modAudioSearchField, BorderLayout.CENTER);
        modBox.add(modTop, BorderLayout.NORTH);

        modAudioList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        modBox.add(new JScrollPane(modAudioList), BorderLayout.CENTER);

        JPanel modBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        JButton importAudioBtn = new JButton(I18n.pick("Импорт (.ogg/.wav)", "Import (.ogg/.wav)"));
        JButton copyModCodeBtn = new JButton(I18n.pick("Копировать код", "Copy Code"));
        JButton deleteModAudioBtn = new JButton(I18n.pick("Удалить", "Delete"));
        modBtns.add(importAudioBtn);
        modBtns.add(copyModCodeBtn);
        modBtns.add(deleteModAudioBtn);
        modBox.add(modBtns, BorderLayout.SOUTH);

        // Right: Vanilla audio
        JPanel vanillaBox = new JPanel(new BorderLayout(6, 6));
        vanillaBox.setBorder(BorderFactory.createTitledBorder(I18n.pick("Ванильные звуки и музыка (vsGamePath)", "Vanilla Sounds & Music (vsGamePath)")));

        JPanel vanillaTop = new JPanel(new BorderLayout(4, 4));
        vanillaTop.add(new JLabel(I18n.pick("Поиск: ", "Search: ")), BorderLayout.WEST);
        vanillaTop.add(vanillaAudioSearchField, BorderLayout.CENTER);
        JButton rescanVanillaBtn = new JButton(I18n.pick("Обновить", "Scan"));
        vanillaTop.add(rescanVanillaBtn, BorderLayout.EAST);
        vanillaBox.add(vanillaTop, BorderLayout.NORTH);

        vanillaAudioList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        vanillaBox.add(new JScrollPane(vanillaAudioList), BorderLayout.CENTER);

        JPanel vanillaBottom = new JPanel(new BorderLayout(4, 2));
        JPanel vanillaBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        JButton copyVanillaToModBtn = new JButton(I18n.pick("Копировать в мод", "Copy to Mod"));
        JButton copyVanillaCodeBtn = new JButton(I18n.pick("Копировать код", "Copy Code"));
        vanillaBtns.add(copyVanillaToModBtn);
        vanillaBtns.add(copyVanillaCodeBtn);
        vanillaScanStatusLabel.setForeground(VsTheme.TEXT_MUTED);
        vanillaBottom.add(vanillaBtns, BorderLayout.WEST);
        vanillaBottom.add(vanillaScanStatusLabel, BorderLayout.EAST);
        vanillaBox.add(vanillaBottom, BorderLayout.SOUTH);

        JSplitPane audioSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, modBox, vanillaBox);
        audioSplit.setResizeWeight(0.45);
        audioSplit.setOneTouchExpandable(true);
        audioPanel.add(audioSplit, BorderLayout.CENTER);

        // Bottom player controls bar
        JPanel playerBar = new JPanel(new BorderLayout(8, 4));
        playerBar.setBackground(VsTheme.BG_PANEL);
        playerBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(VsTheme.BORDER),
                BorderFactory.createEmptyBorder(6, 8, 6, 8)
        ));

        JPanel controlsLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        controlsLeft.setOpaque(false);
        VsTheme.styleAccentButton(playButton);
        controlsLeft.add(playButton);
        controlsLeft.add(stopButton);
        controlsLeft.add(new JLabel(I18n.pick("Громкость:", "Volume:")));
        volumeSlider.setPreferredSize(new Dimension(110, 24));
        volumeSlider.setOpaque(false);
        controlsLeft.add(volumeSlider);
        playerBar.add(controlsLeft, BorderLayout.WEST);

        JPanel infoPanel = new JPanel(new GridLayout(2, 1, 2, 2));
        infoPanel.setOpaque(false);
        playerStatusLabel.setForeground(VsTheme.ACCENT_BRIGHT);
        audioInfoLabel.setForeground(VsTheme.TEXT_MUTED);
        infoPanel.add(playerStatusLabel);
        infoPanel.add(audioInfoLabel);
        playerBar.add(infoPanel, BorderLayout.CENTER);

        audioPanel.add(playerBar, BorderLayout.SOUTH);

        // Wire audio events
        modAudioSearchField.getDocument().addDocumentListener(SimpleDocListener.of(this::filterModAudio));
        vanillaAudioSearchField.getDocument().addDocumentListener(SimpleDocListener.of(this::filterVanillaAudio));
        rescanVanillaBtn.addActionListener(e -> refreshVanillaAudioAsync());

        modAudioList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                AudioEntry sel = modAudioList.getSelectedValue();
                if (sel != null) {
                    vanillaAudioList.clearSelection();
                    onAudioSelected(sel.path());
                }
            }
        });
        vanillaAudioList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                AudioEntry sel = vanillaAudioList.getSelectedValue();
                if (sel != null) {
                    modAudioList.clearSelection();
                    onAudioSelected(sel.path());
                }
            }
        });

        MouseAdapter doubleClickPlay = new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && selectedAudioPath != null) {
                    playSelectedAudio();
                }
            }
        };
        modAudioList.addMouseListener(doubleClickPlay);
        vanillaAudioList.addMouseListener(doubleClickPlay);

        playButton.addActionListener(e -> playSelectedAudio());
        stopButton.addActionListener(e -> stopAudio());
        volumeSlider.addChangeListener(e -> audioPlayer.setVolume(volumeSlider.getValue() / 100.0f));

        importAudioBtn.addActionListener(e -> onImportAudio());
        copyModCodeBtn.addActionListener(e -> copySelectedAudioCode(modAudioList));
        deleteModAudioBtn.addActionListener(e -> onDeleteModAudio());
        copyVanillaToModBtn.addActionListener(e -> onCopyVanillaAudioToMod());
        copyVanillaCodeBtn.addActionListener(e -> copySelectedAudioCode(vanillaAudioList));
    }

    private void refreshModAudioList() {
        allModAudio.clear();
        ModWorkspace ws = resolveWorkspace();
        if (ws != null) {
            Path domain = ws.getAssetsDomainDir();
            String modId = ws.getModId();
            collectAudioFiles(domain.resolve("sounds"), "sounds", modId, false, allModAudio);
            collectAudioFiles(domain.resolve("music"), "music", modId, false, allModAudio);
        }
        filterModAudio();
    }

    private void filterModAudio() {
        String q = modAudioSearchField.getText() == null ? "" : modAudioSearchField.getText().trim().toLowerCase(Locale.ROOT);
        modAudioModel.clear();
        for (AudioEntry entry : allModAudio) {
            if (q.isEmpty() || entry.displayLabel().toLowerCase(Locale.ROOT).contains(q)) {
                modAudioModel.addElement(entry);
            }
        }
    }

    private void refreshVanillaAudioAsync() {
        if (vanillaAudioWorker != null && !vanillaAudioWorker.isDone()) {
            vanillaAudioWorker.cancel(true);
        }
        Path gameAssets = resolveVanillaAssetsDir();
        if (gameAssets == null || !Files.isDirectory(gameAssets)) {
            allVanillaAudio.clear();
            vanillaAudioModel.clear();
            vanillaScanStatusLabel.setText(I18n.pick("vsGamePath не найден", "vsGamePath not found"));
            return;
        }

        vanillaScanStatusLabel.setText(I18n.pick("Сканирование ванили...", "Scanning vanilla..."));
        final Path assetsRoot = gameAssets;
        SwingWorker<List<AudioEntry>, Void> worker = new SwingWorker<>() {
            @Override
            protected List<AudioEntry> doInBackground() {
                List<AudioEntry> found = new ArrayList<>();
                String[] domains = {"survival", "game", "creative"};
                for (String domain : domains) {
                    if (isCancelled()) return found;
                    Path domainDir = assetsRoot.resolve(domain);
                    String vsDomain = "survival".equals(domain) ? "game" : domain;
                    collectAudioFiles(domainDir.resolve("sounds"), "sounds", vsDomain, true, found);
                    if (isCancelled()) return found;
                    collectAudioFiles(domainDir.resolve("music"), "music", vsDomain, true, found);
                }
                return found;
            }

            @Override
            protected void done() {
                if (isCancelled() || vanillaAudioWorker != this) {
                    return;
                }
                try {
                    List<AudioEntry> result = get();
                    allVanillaAudio.clear();
                    allVanillaAudio.addAll(result);
                    filterVanillaAudio();
                    vanillaScanStatusLabel.setText(I18n.pick("Найдено: ", "Found: ") + allVanillaAudio.size());
                } catch (Exception ex) {
                    vanillaScanStatusLabel.setText(I18n.pick("Ошибка: ", "Error: ") + ex.getMessage());
                }
            }
        };
        vanillaAudioWorker = worker;
        worker.execute();
    }

    private void filterVanillaAudio() {
        String q = vanillaAudioSearchField.getText() == null ? "" : vanillaAudioSearchField.getText().trim().toLowerCase(Locale.ROOT);
        vanillaAudioModel.clear();
        int count = 0;
        for (AudioEntry entry : allVanillaAudio) {
            if (q.isEmpty() || entry.displayLabel().toLowerCase(Locale.ROOT).contains(q)
                    || entry.assetCode().toLowerCase(Locale.ROOT).contains(q)) {
                vanillaAudioModel.addElement(entry);
                count++;
                if (count >= 2500) {
                    break;
                }
            }
        }
    }

    private static void collectAudioFiles(Path baseDir, String category, String domain, boolean vanilla, List<AudioEntry> out) {
        if (baseDir == null || !Files.isDirectory(baseDir)) {
            return;
        }
        try (Stream<Path> stream = Files.walk(baseDir)) {
            stream.filter(Files::isRegularFile)
                    .filter(p -> {
                        String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
                        return n.endsWith(".ogg") || n.endsWith(".wav");
                    })
                    .sorted(Comparator.comparing(Path::toString))
                    .forEach(p -> {
                        String rel = baseDir.relativize(p).toString().replace('\\', '/');
                        String noExt = stripExtension(rel);
                        String display = (vanilla ? "[" + domain + "] " : "") + category + "/" + rel;
                        String assetCode = domain + ":" + category + "/" + noExt;
                        out.add(new AudioEntry(p.toAbsolutePath().normalize(), display, assetCode, vanilla));
                    });
        } catch (IOException ignored) {
        }
    }

    private void selectOrLoadAudioFile(Path file) {
        for (int i = 0; i < modAudioModel.size(); i++) {
            if (modAudioModel.get(i).path().equals(file)) {
                modAudioList.setSelectedIndex(i);
                modAudioList.ensureIndexIsVisible(i);
                return;
            }
        }
        onAudioSelected(file);
    }

    private void onAudioSelected(Path file) {
        selectedAudioPath = file;
        if (file == null) {
            audioInfoLabel.setText(" ");
            return;
        }
        audioInfoLabel.setText(I18n.pick("Анализ метаданных...", "Probing audio metadata..."));
        if (audioProbeWorker != null && !audioProbeWorker.isDone()) {
            audioProbeWorker.cancel(true);
        }
        final Path target = file;
        SwingWorker<AudioPlayerUtil.AudioInfo, Void> worker = new SwingWorker<>() {
            @Override
            protected AudioPlayerUtil.AudioInfo doInBackground() {
                return AudioPlayerUtil.probeAudioInfo(target);
            }

            @Override
            protected void done() {
                if (isCancelled() || audioProbeWorker != this) {
                    return;
                }
                try {
                    AudioPlayerUtil.AudioInfo info = get();
                    if (info.valid()) {
                        audioInfoLabel.setText(String.format(
                                "%s  |  %d Hz  |  %s  |  %s  |  %s",
                                info.format(),
                                info.sampleRate(),
                                info.channelLabel(),
                                AudioPlayerUtil.formatDuration(info.durationSeconds()),
                                AudioPlayerUtil.formatFileSize(info.fileSizeBytes())
                        ));
                    } else {
                        audioInfoLabel.setText(I18n.pick("Некорректный аудиофайл: ", "Invalid audio: ") + info.errorMessage());
                    }
                } catch (Exception ex) {
                    audioInfoLabel.setText(ex.getMessage());
                }
            }
        };
        audioProbeWorker = worker;
        worker.execute();
    }

    private void playSelectedAudio() {
        if (selectedAudioPath == null || !Files.isRegularFile(selectedAudioPath)) {
            playerStatusLabel.setText(I18n.pick("Выберите аудиофайл (.ogg/.wav)", "Select an audio file (.ogg/.wav)"));
            return;
        }
        audioPlayer.setVolume(volumeSlider.getValue() / 100.0f);
        Path toPlay = selectedAudioPath;
        playerStatusLabel.setText(I18n.pick("Запуск: ", "Starting: ") + toPlay.getFileName());
        audioPlayer.playAsync(toPlay, state -> SwingUtilities.invokeLater(() -> {
            switch (state.status()) {
                case PLAYING -> playerStatusLabel.setText(I18n.pick("▶ Играет: ", "▶ Playing: ") + toPlay.getFileName());
                case FINISHED -> playerStatusLabel.setText(I18n.pick("Готово: ", "Finished: ") + toPlay.getFileName());
                case STOPPED -> playerStatusLabel.setText(I18n.pick("Остановлено", "Stopped"));
                case ERROR -> playerStatusLabel.setText(I18n.pick("Ошибка аудио: ", "Audio error: ") + state.message());
                default -> {
                }
            }
        }));
    }

    private void onImportAudio() {
        ModWorkspace ws = requireWorkspace();
        if (ws == null) return;

        JFileChooser chooser = new JFileChooser();
        chooser.setFileFilter(new FileNameExtensionFilter("OGG / WAV Audio (*.ogg, *.wav)", "ogg", "wav"));
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        Path src = chooser.getSelectedFile().toPath();
        String[] folders = {"sounds", "music"};
        String targetFolder = (String) JOptionPane.showInputDialog(
                this,
                I18n.pick("Куда импортировать аудиофайл?", "Select target asset folder:"),
                I18n.pick("Импорт аудио", "Import Audio"),
                JOptionPane.PLAIN_MESSAGE,
                null,
                folders,
                folders[0]
        );
        if (targetFolder == null) return;

        String relPath = JOptionPane.showInputDialog(
                this,
                I18n.pick("Относительный путь внутри " + targetFolder + "/:", "Relative path inside " + targetFolder + "/:"),
                src.getFileName().toString()
        );
        if (relPath == null || relPath.isBlank()) return;

        try {
            Path dest = safeResolveUnder(ws.getAssetsDomainDir().resolve(targetFolder), relPath);
            Files.createDirectories(dest.getParent());
            Files.copy(src, dest, StandardCopyOption.REPLACE_EXISTING);
            refreshModAudioList();
            selectOrLoadAudioFile(dest);
            notifyWorkspaceChanged();
        } catch (Exception ex) {
            showError(I18n.pick("Не удалось импортировать аудио: ", "Failed to import audio: ") + ex.getMessage());
        }
    }

    private void onCopyVanillaAudioToMod() {
        ModWorkspace ws = requireWorkspace();
        if (ws == null) return;
        AudioEntry sel = vanillaAudioList.getSelectedValue();
        if (sel == null) return;

        String defaultSub = sel.displayLabel().replaceFirst("^\\[[^]]+]\\s*", "");
        String relPath = JOptionPane.showInputDialog(
                this,
                I18n.pick("Путь назначения внутри assets/" + ws.getModId() + "/:", "Target path inside assets/" + ws.getModId() + "/:"),
                defaultSub
        );
        if (relPath == null || relPath.isBlank()) return;

        try {
            Path dest = safeResolveUnder(ws.getAssetsDomainDir(), relPath);
            Files.createDirectories(dest.getParent());
            Files.copy(sel.path(), dest, StandardCopyOption.REPLACE_EXISTING);
            refreshModAudioList();
            selectOrLoadAudioFile(dest);
            notifyWorkspaceChanged();
        } catch (Exception ex) {
            showError(I18n.pick("Не удалось скопировать звук: ", "Failed to copy sound: ") + ex.getMessage());
        }
    }

    private Path safeResolveUnder(Path baseDir, String rawRel) throws java.io.IOException {
        String clean = rawRel == null ? "" : rawRel.trim().replace('\\', '/');
        while (clean.startsWith("/")) {
            clean = clean.substring(1);
        }
        if (clean.isEmpty() || clean.contains("..")) {
            throw new java.io.IOException(I18n.pick("Недопустимый относительный путь: ", "Invalid relative path: ") + rawRel);
        }
        Path normBase = baseDir.toAbsolutePath().normalize();
        Path resolved = normBase.resolve(clean).toAbsolutePath().normalize();
        if (!resolved.startsWith(normBase)) {
            throw new java.io.IOException(I18n.pick("Путь выходит за пределы папки мода: ", "Path escapes mod directory: ") + rawRel);
        }
        return resolved;
    }

    private void onDeleteModAudio() {
        AudioEntry sel = modAudioList.getSelectedValue();
        if (sel == null) return;
        if (!confirmDelete(sel.displayLabel())) return;
        if (sel.path().equals(audioPlayer.getCurrentFile())) {
            stopAudio();
        }
        try {
            Files.deleteIfExists(sel.path());
            refreshModAudioList();
            notifyWorkspaceChanged();
        } catch (Exception ex) {
            showError(ex.getMessage());
        }
    }

    private void copySelectedAudioCode(JList<AudioEntry> list) {
        AudioEntry sel = list.getSelectedValue();
        if (sel == null) return;
        copyToClipboard(sel.assetCode());
        playerStatusLabel.setText(I18n.pick("Скопирован код: ", "Copied asset code: ") + sel.assetCode());
    }

    // =========================================================================
    // SUB-TAB 1: SHADERS (shaders/ & shaderincludes/)
    // =========================================================================

    private void buildShadersSubTab() {
        shadersPanel.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        JPanel left = new JPanel(new BorderLayout(6, 6));
        left.setBorder(BorderFactory.createTitledBorder(I18n.pick("Шейдеры мода", "Mod Shaders")));
        left.setPreferredSize(new Dimension(250, 400));

        modShadersList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        left.add(new JScrollPane(modShadersList), BorderLayout.CENTER);

        JPanel leftControls = new JPanel();
        leftControls.setLayout(new BoxLayout(leftControls, BoxLayout.Y_AXIS));

        JPanel createRow = new JPanel(new GridLayout(2, 2, 4, 4));
        JButton newVshBtn = new JButton("+ Vertex (.vsh)");
        JButton newFshBtn = new JButton("+ Fragment (.fsh)");
        JButton newGlslBtn = new JButton("+ Include (.glsl)");
        JButton delShaderBtn = new JButton(I18n.pick("Удалить", "Delete"));
        createRow.add(newVshBtn);
        createRow.add(newFshBtn);
        createRow.add(newGlslBtn);
        createRow.add(delShaderBtn);
        leftControls.add(createRow);

        JPanel vanillaRefBox = new JPanel(new BorderLayout(4, 4));
        vanillaRefBox.setBorder(BorderFactory.createTitledBorder(I18n.pick("Ванильные шейдеры", "Vanilla Shaders")));
        vanillaRefBox.add(vanillaShaderCombo, BorderLayout.CENTER);
        JButton copyVanillaShaderBtn = new JButton(I18n.pick("Копировать в мод", "Copy to Mod"));
        vanillaRefBox.add(copyVanillaShaderBtn, BorderLayout.SOUTH);
        leftControls.add(Box.createVerticalStrut(6));
        leftControls.add(vanillaRefBox);

        left.add(leftControls, BorderLayout.SOUTH);

        // Right: GLSL editor
        JPanel right = new JPanel(new BorderLayout(6, 6));
        JPanel topBar = new JPanel(new BorderLayout(6, 4));
        shaderPathLabel.setForeground(VsTheme.ACCENT_BRIGHT);
        shaderPathLabel.setFont(shaderPathLabel.getFont().deriveFont(Font.BOLD));
        topBar.add(shaderPathLabel, BorderLayout.WEST);

        JPanel shaderActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 2));
        JButton checkGlslBtn = new JButton(I18n.pick("Проверить GLSL", "Check GLSL"));
        JButton saveShaderBtn = new JButton(I18n.pick("Сохранить шейдер", "Save Shader"));
        VsTheme.styleAccentButton(saveShaderBtn);
        shaderActions.add(checkGlslBtn);
        shaderActions.add(saveShaderBtn);
        topBar.add(shaderActions, BorderLayout.EAST);
        right.add(topBar, BorderLayout.NORTH);

        right.add(wrapWithLineNumbers(shaderEditorArea), BorderLayout.CENTER);

        shaderValidationLabel.setBorder(BorderFactory.createEmptyBorder(2, 4, 2, 4));
        right.add(shaderValidationLabel, BorderLayout.SOUTH);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, right);
        split.setResizeWeight(0.26);
        split.setOneTouchExpandable(true);
        shadersPanel.add(split, BorderLayout.CENTER);

        // Wire shader events
        modShadersList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                FileListEntry entry = modShadersList.getSelectedValue();
                if (entry != null) {
                    loadShaderFile(entry.path());
                }
            }
        });
        newVshBtn.addActionListener(e -> createShaderFromTemplate("shaders", ".vsh", VERTEX_SHADER_TEMPLATE));
        newFshBtn.addActionListener(e -> createShaderFromTemplate("shaders", ".fsh", FRAGMENT_SHADER_TEMPLATE));
        newGlslBtn.addActionListener(e -> createShaderFromTemplate("shaderincludes", ".glsl", INCLUDE_SHADER_TEMPLATE));
        delShaderBtn.addActionListener(e -> onDeleteShader());
        copyVanillaShaderBtn.addActionListener(e -> onCopyVanillaShaderToMod());
        checkGlslBtn.addActionListener(e -> runShaderCheck());
        saveShaderBtn.addActionListener(e -> saveCurrentShader());

        shaderEditorArea.getDocument().addDocumentListener(SimpleDocListener.of(() -> {
            if (!loadingShader) {
                runShaderCheck();
            }
        }));
    }

    private void refreshModShadersList() {
        modShadersModel.clear();
        ModWorkspace ws = resolveWorkspace();
        if (ws == null) return;
        Path domain = ws.getAssetsDomainDir();
        collectFilesWithExtensions(domain.resolve("shaders"), "shaders/", List.of(".vsh", ".fsh", ".glsl", ".gsh"), modShadersModel);
        collectFilesWithExtensions(domain.resolve("shaderincludes"), "shaderincludes/", List.of(".vsh", ".fsh", ".glsl", ".gsh"), modShadersModel);
    }

    private void refreshVanillaShadersAsync() {
        if (vanillaShaderWorker != null && !vanillaShaderWorker.isDone()) {
            vanillaShaderWorker.cancel(true);
        }
        Path assets = resolveVanillaAssetsDir();
        if (assets == null) {
            vanillaShaderCombo.removeAllItems();
            return;
        }
        Path gameShaders = assets.resolve("game").resolve("shaders");
        if (!Files.isDirectory(gameShaders)) {
            vanillaShaderCombo.removeAllItems();
            return;
        }

        SwingWorker<List<FileListEntry>, Void> worker = new SwingWorker<>() {
            @Override
            protected List<FileListEntry> doInBackground() {
                List<FileListEntry> out = new ArrayList<>();
                try (Stream<Path> stream = Files.walk(gameShaders)) {
                    stream.filter(Files::isRegularFile)
                            .filter(p -> {
                                String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
                                return n.endsWith(".vsh") || n.endsWith(".fsh") || n.endsWith(".glsl") || n.endsWith(".gsh");
                            })
                            .sorted(Comparator.comparing(Path::toString))
                            .forEach(p -> out.add(new FileListEntry(p, gameShaders.relativize(p).toString().replace('\\', '/'))));
                } catch (IOException ignored) {
                }
                return out;
            }

            @Override
            protected void done() {
                if (isCancelled() || vanillaShaderWorker != this) return;
                try {
                    vanillaShaderCombo.removeAllItems();
                    for (FileListEntry e : get()) {
                        vanillaShaderCombo.addItem(e);
                    }
                } catch (Exception ignored) {
                }
            }
        };
        vanillaShaderWorker = worker;
        worker.execute();
    }

    private void loadShaderFile(Path path) {
        if (path == null || !Files.isRegularFile(path)) return;
        loadingShader = true;
        try {
            currentShaderPath = path.toAbsolutePath().normalize();
            shaderPathLabel.setText(currentShaderPath.getFileName().toString());
            shaderEditorArea.setText(Files.readString(currentShaderPath, StandardCharsets.UTF_8));
            shaderEditorArea.setCaretPosition(0);
            runShaderCheck();
        } catch (Exception ex) {
            shaderValidationLabel.setForeground(INVALID_COLOR);
            shaderValidationLabel.setText(I18n.pick("Ошибка чтения: ", "Read error: ") + ex.getMessage());
        } finally {
            loadingShader = false;
        }
    }

    private void createShaderFromTemplate(String folder, String ext, String template) {
        ModWorkspace ws = requireWorkspace();
        if (ws == null) return;
        String baseName = JOptionPane.showInputDialog(
                this,
                I18n.pick("Имя файла шейдера (без расширения):", "Shader filename (without extension):"),
                "custom"
        );
        if (baseName == null || baseName.isBlank()) return;
        String clean = baseName.trim().replace('\\', '/');
        if (!clean.toLowerCase(Locale.ROOT).endsWith(ext)) {
            clean = clean + ext;
        }
        try {
            Path target = safeResolveUnder(ws.getAssetsDomainDir().resolve(folder), clean);
            Files.createDirectories(target.getParent());
            Files.writeString(target, template, StandardCharsets.UTF_8);
            refreshModShadersList();
            loadShaderFile(target);
            selectInList(modShadersList, modShadersModel, target);
            notifyWorkspaceChanged();
        } catch (Exception ex) {
            showError(ex.getMessage());
        }
    }

    private void onCopyVanillaShaderToMod() {
        ModWorkspace ws = requireWorkspace();
        if (ws == null) return;
        FileListEntry sel = (FileListEntry) vanillaShaderCombo.getSelectedItem();
        if (sel == null) return;
        try {
            Path dest = safeResolveUnder(ws.getAssetsDomainDir().resolve("shaders"), sel.displayLabel());
            Files.createDirectories(dest.getParent());
            Files.copy(sel.path(), dest, StandardCopyOption.REPLACE_EXISTING);
            refreshModShadersList();
            loadShaderFile(dest);
            selectInList(modShadersList, modShadersModel, dest);
            notifyWorkspaceChanged();
        } catch (Exception ex) {
            showError(ex.getMessage());
        }
    }

    private void saveCurrentShader() {
        if (currentShaderPath == null) {
            createShaderFromTemplate("shaders", ".fsh", shaderEditorArea.getText().isBlank() ? FRAGMENT_SHADER_TEMPLATE : shaderEditorArea.getText());
            return;
        }
        try {
            Files.createDirectories(currentShaderPath.getParent());
            Files.writeString(currentShaderPath, shaderEditorArea.getText(), StandardCharsets.UTF_8);
            runShaderCheck();
            shaderValidationLabel.setText(shaderValidationLabel.getText() + "  |  " + I18n.pick("Сохранено.", "Saved."));
            notifyWorkspaceChanged();
        } catch (Exception ex) {
            showError(I18n.pick("Ошибка сохранения шейдера: ", "Failed to save shader: ") + ex.getMessage());
        }
    }

    private void onDeleteShader() {
        FileListEntry sel = modShadersList.getSelectedValue();
        if (sel == null) return;
        if (!confirmDelete(sel.displayLabel())) return;
        try {
            Files.deleteIfExists(sel.path());
            if (sel.path().equals(currentShaderPath)) {
                currentShaderPath = null;
                shaderPathLabel.setText(I18n.pick("Шейдер не выбран", "No shader selected"));
                shaderEditorArea.setText("");
            }
            refreshModShadersList();
            notifyWorkspaceChanged();
        } catch (Exception ex) {
            showError(ex.getMessage());
        }
    }

    private void runShaderCheck() {
        String fileName = currentShaderPath != null ? currentShaderPath.getFileName().toString() : "shader.fsh";
        List<String> issues = validateGlslBasic(shaderEditorArea.getText(), fileName);
        if (issues.isEmpty()) {
            shaderValidationLabel.setForeground(VALID_COLOR);
            shaderValidationLabel.setText(I18n.pick("✓ GLSL базовая проверка пройдена", "✓ GLSL basic syntax check passed"));
        } else {
            shaderValidationLabel.setForeground(INVALID_COLOR);
            shaderValidationLabel.setText("⚠ " + String.join(" | ", issues));
        }
    }

    /**
     * Performs lightweight GLSL validation: bracket balance (ignoring comments/strings),
     * {@code #version} directive and {@code void main()} presence for {@code .vsh}/{@code .fsh}/{@code .gsh}.
     */
    public static List<String> validateGlslBasic(String source, String fileName) {
        List<String> issues = new ArrayList<>();
        if (source == null || source.isBlank()) {
            issues.add(I18n.pick("Пустой файл шейдера", "Empty shader file"));
            return issues;
        }
        String stripped = stripCComments(source);
        int braces = 0;
        int parens = 0;
        int brackets = 0;
        boolean inStr = false;
        for (int i = 0; i < stripped.length(); i++) {
            char c = stripped.charAt(i);
            if (c == '"' && (i == 0 || stripped.charAt(i - 1) != '\\')) {
                inStr = !inStr;
                continue;
            }
            if (inStr) continue;
            switch (c) {
                case '{' -> braces++;
                case '}' -> braces--;
                case '(' -> parens++;
                case ')' -> parens--;
                case '[' -> brackets++;
                case ']' -> brackets--;
                default -> {
                }
            }
        }
        if (braces != 0) issues.add(I18n.pick("Несбалансированные фигурные скобки {}", "Unbalanced curly braces {}"));
        if (parens != 0) issues.add(I18n.pick("Несбалансированные круглые скобки ()", "Unbalanced parentheses ()"));
        if (brackets != 0) issues.add(I18n.pick("Несбалансированные квадратные скобки []", "Unbalanced square brackets []"));

        String lowerName = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        boolean isInclude = lowerName.endsWith(".glsl");
        if (!isInclude) {
            if (!Pattern.compile("(?m)^\\s*#version\\s+\\d+").matcher(stripped).find()) {
                issues.add(I18n.pick("Отсутствует директива #version", "Missing #version directive"));
            }
            if (!Pattern.compile("\\bvoid\\s+main\\s*\\(").matcher(stripped).find()) {
                issues.add(I18n.pick("Отсутствует точка входа void main()", "Missing void main() entry point"));
            }
        }
        return issues;
    }

    private static String stripCComments(String src) {
        StringBuilder out = new StringBuilder(src.length());
        int n = src.length();
        for (int i = 0; i < n; i++) {
            char c = src.charAt(i);
            if (c == '/' && i + 1 < n && src.charAt(i + 1) == '/') {
                i += 2;
                while (i < n && src.charAt(i) != '\n') i++;
                if (i < n) out.append('\n');
            } else if (c == '/' && i + 1 < n && src.charAt(i + 1) == '*') {
                i += 2;
                while (i + 1 < n && !(src.charAt(i) == '*' && src.charAt(i + 1) == '/')) i++;
                i++;
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    // =========================================================================
    // SUB-TAB 2: GUI DIALOGS (dialog/*.json)
    // =========================================================================

    private void buildDialogsSubTab() {
        dialogsPanel.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        JPanel left = new JPanel(new BorderLayout(6, 6));
        left.setBorder(BorderFactory.createTitledBorder(I18n.pick("Диалоги мода (dialog/)", "Mod Dialogs (dialog/)")));
        left.setPreferredSize(new Dimension(240, 400));

        dialogsList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        left.add(new JScrollPane(dialogsList), BorderLayout.CENTER);

        JPanel templateBtns = new JPanel(new GridLayout(4, 1, 4, 4));
        JButton newBasicBtn = new JButton(I18n.pick("+ Базовый диалог", "+ Basic Dialog"));
        JButton newNpcBtn = new JButton(I18n.pick("+ Диалог NPC / Торговца", "+ NPC / Trader Dialog"));
        JButton newInfoBtn = new JButton(I18n.pick("+ Информационное окно", "+ Info Window"));
        JButton delDialogBtn = new JButton(I18n.pick("Удалить диалог", "Delete Dialog"));
        templateBtns.add(newBasicBtn);
        templateBtns.add(newNpcBtn);
        templateBtns.add(newInfoBtn);
        templateBtns.add(delDialogBtn);
        left.add(templateBtns, BorderLayout.SOUTH);

        // Right: JSON editor
        JPanel right = new JPanel(new BorderLayout(6, 6));
        JPanel topBar = new JPanel(new BorderLayout(6, 4));
        dialogPathLabel.setForeground(VsTheme.ACCENT_BRIGHT);
        dialogPathLabel.setFont(dialogPathLabel.getFont().deriveFont(Font.BOLD));
        topBar.add(dialogPathLabel, BorderLayout.WEST);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 2));
        JButton insertSnippetBtn = new JButton(I18n.pick("Вставить", "Insert"));
        JButton formatJsonBtn = new JButton(I18n.pick("Форматировать JSON", "Format JSON"));
        JButton saveDialogBtn = new JButton(I18n.pick("Сохранить диалог", "Save Dialog"));
        VsTheme.styleAccentButton(saveDialogBtn);
        actions.add(dialogSnippetCombo);
        actions.add(insertSnippetBtn);
        actions.add(formatJsonBtn);
        actions.add(saveDialogBtn);
        topBar.add(actions, BorderLayout.EAST);
        right.add(topBar, BorderLayout.NORTH);

        right.add(wrapWithLineNumbers(dialogEditorArea), BorderLayout.CENTER);
        dialogValidationLabel.setBorder(BorderFactory.createEmptyBorder(2, 4, 2, 4));
        right.add(dialogValidationLabel, BorderLayout.SOUTH);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, right);
        split.setResizeWeight(0.25);
        split.setOneTouchExpandable(true);
        dialogsPanel.add(split, BorderLayout.CENTER);

        // Wire dialog events
        dialogsList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                FileListEntry entry = dialogsList.getSelectedValue();
                if (entry != null) {
                    loadDialogFile(entry.path());
                }
            }
        });
        newBasicBtn.addActionListener(e -> createDialogFromTemplate("custom-dialog", DIALOG_BASIC_TEMPLATE));
        newNpcBtn.addActionListener(e -> createDialogFromTemplate("trader-dialog", DIALOG_NPC_TEMPLATE));
        newInfoBtn.addActionListener(e -> createDialogFromTemplate("info-window", DIALOG_INFO_TEMPLATE));
        delDialogBtn.addActionListener(e -> onDeleteDialog());
        insertSnippetBtn.addActionListener(e -> onInsertDialogSnippet());
        formatJsonBtn.addActionListener(e -> formatDialogJson());
        saveDialogBtn.addActionListener(e -> saveCurrentDialog());

        dialogEditorArea.getDocument().addDocumentListener(SimpleDocListener.of(() -> {
            if (!loadingDialog) {
                validateDialogJsonLive();
            }
        }));
    }

    private void refreshDialogsList() {
        dialogsModel.clear();
        ModWorkspace ws = resolveWorkspace();
        if (ws == null) return;
        collectFilesWithExtensions(ws.getAssetsDomainDir().resolve("dialog"), "dialog/", List.of(".json"), dialogsModel);
    }

    private void loadDialogFile(Path path) {
        if (path == null || !Files.isRegularFile(path)) return;
        loadingDialog = true;
        try {
            currentDialogPath = path.toAbsolutePath().normalize();
            dialogPathLabel.setText(currentDialogPath.getFileName().toString());
            dialogEditorArea.setText(Files.readString(currentDialogPath, StandardCharsets.UTF_8));
            dialogEditorArea.setCaretPosition(0);
            validateDialogJsonLive();
        } catch (Exception ex) {
            dialogValidationLabel.setForeground(INVALID_COLOR);
            dialogValidationLabel.setText(I18n.pick("Ошибка чтения: ", "Read error: ") + ex.getMessage());
        } finally {
            loadingDialog = false;
        }
    }

    private void createDialogFromTemplate(String defaultName, String template) {
        ModWorkspace ws = requireWorkspace();
        if (ws == null) return;
        String name = JOptionPane.showInputDialog(
                this,
                I18n.pick("Имя файла диалога (в dialog/):", "Dialog file name (inside dialog/):"),
                defaultName
        );
        if (name == null || name.isBlank()) return;
        String clean = name.trim().replace('\\', '/');
        if (!clean.toLowerCase(Locale.ROOT).endsWith(".json")) {
            clean = clean + ".json";
        }
        String code = stripExtension(clean).replace('/', '-');
        String content = template.replace("${MODID}", ws.getModId()).replace("${CODE}", code);
        try {
            Path target = safeResolveUnder(ws.getAssetsDomainDir().resolve("dialog"), clean);
            Files.createDirectories(target.getParent());
            Files.writeString(target, content, StandardCharsets.UTF_8);
            refreshDialogsList();
            loadDialogFile(target);
            selectInList(dialogsList, dialogsModel, target);
            notifyWorkspaceChanged();
        } catch (Exception ex) {
            showError(ex.getMessage());
        }
    }

    private void onInsertDialogSnippet() {
        int idx = dialogSnippetCombo.getSelectedIndex();
        String snippet = switch (idx) {
            case 0 -> """
                    {
                      "code": "label-main",
                      "type": "statictext",
                      "text": "dialog-label-text",
                      "bounds": { "x": 10, "y": 35, "width": 320, "height": 28 }
                    }""";
            case 1 -> """
                    {
                      "code": "btn-confirm",
                      "type": "button",
                      "text": "dialog-btn-confirm",
                      "action": "confirm",
                      "bounds": { "x": 10, "y": 80, "width": 140, "height": 32 }
                    }""";
            case 2 -> """
                    {
                      "code": "input-value",
                      "type": "textinput",
                      "placeholder": "dialog-input-hint",
                      "bounds": { "x": 10, "y": 120, "width": 240, "height": 30 }
                    }""";
            default -> """
                    {
                      "code": "reply-greet",
                      "type": "talk",
                      "text": [
                        { "value": "npc-greeting-line", "jumpTo": "mainmenu" }
                      ]
                    }""";
        };
        int pos = dialogEditorArea.getCaretPosition();
        dialogEditorArea.insert(snippet, pos);
    }

    private void formatDialogJson() {
        try {
            JsonElement parsed = VsJson.parse(dialogEditorArea.getText());
            dialogEditorArea.setText(VsJson.formatPretty(parsed));
            validateDialogJsonLive();
        } catch (Exception ex) {
            dialogValidationLabel.setForeground(INVALID_COLOR);
            dialogValidationLabel.setText(I18n.pick("Ошибка JSON: ", "JSON error: ") + ex.getMessage());
        }
    }

    private void validateDialogJsonLive() {
        String text = dialogEditorArea.getText();
        if (text == null || text.isBlank()) {
            dialogValidationLabel.setForeground(VsTheme.TEXT_MUTED);
            dialogValidationLabel.setText(I18n.pick("Пустой JSON", "Empty JSON"));
            return;
        }
        try {
            VsJson.parse(text);
            dialogValidationLabel.setForeground(VALID_COLOR);
            dialogValidationLabel.setText(I18n.pick("✓ JSON валиден", "✓ Valid JSON"));
        } catch (Exception ex) {
            dialogValidationLabel.setForeground(INVALID_COLOR);
            dialogValidationLabel.setText("✗ " + ex.getMessage());
        }
    }

    private void saveCurrentDialog() {
        try {
            VsJson.parse(dialogEditorArea.getText());
        } catch (Exception ex) {
            int res = JOptionPane.showConfirmDialog(
                    this,
                    I18n.pick("JSON содержит ошибку синтаксиса:\n" + ex.getMessage() + "\nСохранить всё равно?",
                            "JSON has a syntax error:\n" + ex.getMessage() + "\nSave anyway?"),
                    I18n.pick("Предупреждение", "Warning"),
                    JOptionPane.YES_NO_OPTION,
                    JOptionPane.WARNING_MESSAGE
            );
            if (res != JOptionPane.YES_OPTION) return;
        }
        if (currentDialogPath == null) {
            createDialogFromTemplate("custom-dialog", dialogEditorArea.getText().isBlank() ? DIALOG_BASIC_TEMPLATE : dialogEditorArea.getText());
            return;
        }
        try {
            Files.createDirectories(currentDialogPath.getParent());
            Files.writeString(currentDialogPath, dialogEditorArea.getText(), StandardCharsets.UTF_8);
            validateDialogJsonLive();
            dialogValidationLabel.setText(dialogValidationLabel.getText() + "  |  " + I18n.pick("Сохранено.", "Saved."));
            notifyWorkspaceChanged();
        } catch (Exception ex) {
            showError(I18n.pick("Ошибка сохранения диалога: ", "Failed to save dialog: ") + ex.getMessage());
        }
    }

    private void onDeleteDialog() {
        FileListEntry sel = dialogsList.getSelectedValue();
        if (sel == null) return;
        if (!confirmDelete(sel.displayLabel())) return;
        try {
            Files.deleteIfExists(sel.path());
            if (sel.path().equals(currentDialogPath)) {
                currentDialogPath = null;
                dialogPathLabel.setText(I18n.pick("Диалог не выбран", "No dialog selected"));
                dialogEditorArea.setText("");
            }
            refreshDialogsList();
            notifyWorkspaceChanged();
        } catch (Exception ex) {
            showError(ex.getMessage());
        }
    }

    // =========================================================================
    // SUB-TAB 3: SVG ICONS & FONTS (textures/icons/*.svg, fonts/*.ttf|otf)
    // =========================================================================

    private void buildSvgFontsSubTab() {
        svgFontsPanel.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        // Left pane: SVG icons
        JPanel svgSection = new JPanel(new BorderLayout(6, 6));
        svgSection.setBorder(BorderFactory.createTitledBorder(I18n.pick("SVG-иконки (textures/icons/)", "SVG Icons (textures/icons/)")));

        JPanel svgLeft = new JPanel(new BorderLayout(4, 4));
        svgLeft.setPreferredSize(new Dimension(175, 360));
        svgList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        svgLeft.add(new JScrollPane(svgList), BorderLayout.CENTER);

        JPanel svgLeftBtns = new JPanel(new GridLayout(4, 1, 3, 3));
        JButton newSvgBtn = new JButton(I18n.pick("+ Шаблон SVG", "+ New SVG"));
        JButton importSvgBtn = new JButton(I18n.pick("Импорт .svg", "Import .svg"));
        JButton saveSvgBtn = new JButton(I18n.pick("Сохранить SVG", "Save SVG"));
        VsTheme.styleAccentButton(saveSvgBtn);
        JButton delSvgBtn = new JButton(I18n.pick("Удалить", "Delete"));
        svgLeftBtns.add(newSvgBtn);
        svgLeftBtns.add(importSvgBtn);
        svgLeftBtns.add(saveSvgBtn);
        svgLeftBtns.add(delSvgBtn);
        svgLeft.add(svgLeftBtns, BorderLayout.SOUTH);

        JPanel svgRight = new JPanel(new BorderLayout(4, 4));
        svgPathLabel.setForeground(VsTheme.ACCENT_BRIGHT);
        svgRight.add(svgPathLabel, BorderLayout.NORTH);

        svgPreviewPanel.setPreferredSize(new Dimension(240, 175));
        JSplitPane svgEditorSplit = new JSplitPane(
                JSplitPane.VERTICAL_SPLIT,
                svgPreviewPanel,
                wrapWithLineNumbers(svgEditorArea)
        );
        svgEditorSplit.setResizeWeight(0.45);
        svgEditorSplit.setOneTouchExpandable(true);
        svgRight.add(svgEditorSplit, BorderLayout.CENTER);

        svgSection.add(svgLeft, BorderLayout.WEST);
        svgSection.add(svgRight, BorderLayout.CENTER);

        // Right pane: Fonts
        JPanel fontsSection = new JPanel(new BorderLayout(6, 6));
        fontsSection.setBorder(BorderFactory.createTitledBorder(I18n.pick("Шрифты мода (fonts/)", "Mod Fonts (fonts/)")));

        JPanel fontTop = new JPanel(new BorderLayout(6, 6));
        fontList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        JScrollPane fontListScroll = new JScrollPane(fontList);
        fontListScroll.setPreferredSize(new Dimension(220, 130));
        fontTop.add(fontListScroll, BorderLayout.CENTER);

        JPanel fontBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        JButton importFontBtn = new JButton(I18n.pick("Импорт (.ttf/.otf)", "Import (.ttf/.otf)"));
        JButton delFontBtn = new JButton(I18n.pick("Удалить", "Delete"));
        fontBtns.add(importFontBtn);
        fontBtns.add(delFontBtn);
        fontTop.add(fontBtns, BorderLayout.SOUTH);

        JPanel fontPreviewBox = new JPanel(new BorderLayout(6, 6));
        JPanel fontControls = new JPanel(new BorderLayout(6, 4));
        fontMetaLabel.setForeground(VsTheme.ACCENT_BRIGHT);
        fontControls.add(fontMetaLabel, BorderLayout.NORTH);

        JPanel sampleRow = new JPanel(new BorderLayout(4, 4));
        sampleRow.add(new JLabel(I18n.pick("Текст:", "Text:")), BorderLayout.WEST);
        sampleRow.add(fontSampleField, BorderLayout.CENTER);
        JPanel sizePanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        sizePanel.add(new JLabel(I18n.pick("Размер:", "Size:")));
        sizePanel.add(fontSizeSpinner);
        sampleRow.add(sizePanel, BorderLayout.EAST);
        fontControls.add(sampleRow, BorderLayout.SOUTH);

        fontPreviewArea.setLineWrap(true);
        fontPreviewArea.setWrapStyleWord(true);
        fontPreviewArea.setEditable(false);
        fontPreviewArea.setBackground(VsTheme.BG_INPUT);
        fontPreviewArea.setForeground(VsTheme.TEXT_PRIMARY);
        fontPreviewArea.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        updateFontPreview();

        fontPreviewBox.add(fontControls, BorderLayout.NORTH);
        fontPreviewBox.add(new JScrollPane(fontPreviewArea), BorderLayout.CENTER);

        fontsSection.add(fontTop, BorderLayout.NORTH);
        fontsSection.add(fontPreviewBox, BorderLayout.CENTER);

        JSplitPane mainSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, svgSection, fontsSection);
        mainSplit.setResizeWeight(0.56);
        mainSplit.setOneTouchExpandable(true);
        svgFontsPanel.add(mainSplit, BorderLayout.CENTER);

        // Wire SVG & Fonts events
        svgList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                FileListEntry entry = svgList.getSelectedValue();
                if (entry != null) {
                    loadSvgFile(entry.path());
                }
            }
        });
        svgEditorArea.getDocument().addDocumentListener(SimpleDocListener.of(() -> {
            if (!loadingSvg) {
                svgPreviewPanel.setSvgSource(svgEditorArea.getText());
            }
        }));
        newSvgBtn.addActionListener(e -> onNewSvg());
        importSvgBtn.addActionListener(e -> onImportSvg());
        saveSvgBtn.addActionListener(e -> saveCurrentSvg());
        delSvgBtn.addActionListener(e -> onDeleteSvg());

        fontList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                FileListEntry entry = fontList.getSelectedValue();
                if (entry != null) {
                    loadFontFile(entry.path());
                }
            }
        });
        fontSampleField.getDocument().addDocumentListener(SimpleDocListener.of(this::updateFontPreview));
        fontSizeSpinner.addChangeListener(e -> updateFontPreview());
        importFontBtn.addActionListener(e -> onImportFont());
        delFontBtn.addActionListener(e -> onDeleteFont());
    }

    private void refreshSvgList() {
        svgModel.clear();
        ModWorkspace ws = resolveWorkspace();
        if (ws == null) return;
        collectFilesWithExtensions(ws.getTexturesDir().resolve("icons"), "textures/icons/", List.of(".svg"), svgModel);
    }

    private void loadSvgFile(Path path) {
        if (path == null || !Files.isRegularFile(path)) return;
        loadingSvg = true;
        try {
            currentSvgPath = path.toAbsolutePath().normalize();
            svgPathLabel.setText(currentSvgPath.getFileName().toString());
            String content = Files.readString(currentSvgPath, StandardCharsets.UTF_8);
            svgEditorArea.setText(content);
            svgEditorArea.setCaretPosition(0);
            svgPreviewPanel.setSvgSource(content);
        } catch (Exception ex) {
            svgPreviewPanel.setError(ex.getMessage());
        } finally {
            loadingSvg = false;
        }
    }

    private void onNewSvg() {
        ModWorkspace ws = requireWorkspace();
        if (ws == null) return;
        String name = JOptionPane.showInputDialog(
                this,
                I18n.pick("Имя файла SVG (в textures/icons/):", "SVG filename (inside textures/icons/):"),
                "custom-icon.svg"
        );
        if (name == null || name.isBlank()) return;
        String clean = name.trim().replace('\\', '/');
        if (!clean.toLowerCase(Locale.ROOT).endsWith(".svg")) {
            clean = clean + ".svg";
        }
        try {
            Path target = safeResolveUnder(ws.getTexturesDir().resolve("icons"), clean);
            Files.createDirectories(target.getParent());
            Files.writeString(target, SVG_ICON_TEMPLATE, StandardCharsets.UTF_8);
            refreshSvgList();
            loadSvgFile(target);
            selectInList(svgList, svgModel, target);
            notifyWorkspaceChanged();
        } catch (Exception ex) {
            showError(ex.getMessage());
        }
    }

    private void onImportSvg() {
        ModWorkspace ws = requireWorkspace();
        if (ws == null) return;
        JFileChooser chooser = new JFileChooser();
        chooser.setFileFilter(new FileNameExtensionFilter("SVG Vector Icon (*.svg)", "svg"));
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        Path src = chooser.getSelectedFile().toPath();
        try {
            Path dest = safeResolveUnder(ws.getTexturesDir().resolve("icons"), src.getFileName().toString());
            Files.createDirectories(dest.getParent());
            Files.copy(src, dest, StandardCopyOption.REPLACE_EXISTING);
            refreshSvgList();
            loadSvgFile(dest);
            selectInList(svgList, svgModel, dest);
            notifyWorkspaceChanged();
        } catch (Exception ex) {
            showError(ex.getMessage());
        }
    }

    private void saveCurrentSvg() {
        if (currentSvgPath == null) {
            onNewSvg();
            return;
        }
        try {
            Files.createDirectories(currentSvgPath.getParent());
            Files.writeString(currentSvgPath, svgEditorArea.getText(), StandardCharsets.UTF_8);
            svgPreviewPanel.setSvgSource(svgEditorArea.getText());
            notifyWorkspaceChanged();
        } catch (Exception ex) {
            showError(ex.getMessage());
        }
    }

    private void onDeleteSvg() {
        FileListEntry sel = svgList.getSelectedValue();
        if (sel == null) return;
        if (!confirmDelete(sel.displayLabel())) return;
        try {
            Files.deleteIfExists(sel.path());
            if (sel.path().equals(currentSvgPath)) {
                currentSvgPath = null;
                svgPathLabel.setText(I18n.pick("SVG не выбран", "No SVG selected"));
                svgEditorArea.setText("");
                svgPreviewPanel.setSvgSource("");
            }
            refreshSvgList();
            notifyWorkspaceChanged();
        } catch (Exception ex) {
            showError(ex.getMessage());
        }
    }

    private void refreshFontsList() {
        fontModel.clear();
        ModWorkspace ws = resolveWorkspace();
        if (ws == null) return;
        collectFilesWithExtensions(ws.getAssetsDomainDir().resolve("fonts"), "fonts/", List.of(".ttf", ".otf"), fontModel);
    }

    private void loadFontFile(Path path) {
        if (path == null || !Files.isRegularFile(path)) return;
        try {
            long size = Files.size(path);
            Font font = Font.createFont(Font.TRUETYPE_FONT, path.toFile());
            loadedBaseFont = font;
            fontMetaLabel.setForeground(VsTheme.ACCENT_BRIGHT);
            fontMetaLabel.setText(String.format(
                    "%s (%s)  |  %s",
                    font.getFontName(),
                    font.getFamily(),
                    AudioPlayerUtil.formatFileSize(size)
            ));
            updateFontPreview();
        } catch (Exception ex) {
            loadedBaseFont = null;
            fontMetaLabel.setForeground(INVALID_COLOR);
            fontMetaLabel.setText(I18n.pick("Ошибка шрифта: ", "Font error: ") + ex.getMessage());
            updateFontPreview();
        }
    }

    private void updateFontPreview() {
        int size = ((Number) fontSizeSpinner.getValue()).intValue();
        Font previewFont = loadedBaseFont != null
                ? loadedBaseFont.deriveFont((float) size)
                : new Font(Font.SANS_SERIF, Font.PLAIN, size);
        fontPreviewArea.setFont(previewFont);
        String sample = fontSampleField.getText();
        fontPreviewArea.setText(sample + "\n\nABCDEFGHIJKLMNOPQRSTUVWXYZ\nabcdefghijklmnopqrstuvwxyz\nАБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯ\nабвгдеёжзийклмнопрстуфхцчшщъыьэюя\n0123456789 !@#$%^&*()");
        fontPreviewArea.setCaretPosition(0);
    }

    private void onImportFont() {
        ModWorkspace ws = requireWorkspace();
        if (ws == null) return;
        JFileChooser chooser = new JFileChooser();
        chooser.setFileFilter(new FileNameExtensionFilter("TrueType / OpenType Font (*.ttf, *.otf)", "ttf", "otf"));
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        Path src = chooser.getSelectedFile().toPath();
        try {
            Path dest = ws.getAssetsDomainDir().resolve("fonts").resolve(src.getFileName().toString()).normalize();
            Files.createDirectories(dest.getParent());
            Files.copy(src, dest, StandardCopyOption.REPLACE_EXISTING);
            refreshFontsList();
            loadFontFile(dest);
            selectInList(fontList, fontModel, dest);
            notifyWorkspaceChanged();
        } catch (Exception ex) {
            showError(ex.getMessage());
        }
    }

    private void onDeleteFont() {
        FileListEntry sel = fontList.getSelectedValue();
        if (sel == null) return;
        if (!confirmDelete(sel.displayLabel())) return;
        try {
            Files.deleteIfExists(sel.path());
            loadedBaseFont = null;
            fontMetaLabel.setText(I18n.pick("Шрифт не выбран", "No font selected"));
            updateFontPreview();
            refreshFontsList();
            notifyWorkspaceChanged();
        } catch (Exception ex) {
            showError(ex.getMessage());
        }
    }

    // =========================================================================
    // Shared Helpers & Inner Components
    // =========================================================================

    private ModWorkspace resolveWorkspace() {
        if (workspaceOverride != null) {
            return workspaceOverride;
        }
        return workspaceSupplier != null ? workspaceSupplier.get() : null;
    }

    private ModWorkspace requireWorkspace() {
        ModWorkspace ws = resolveWorkspace();
        if (ws == null) {
            JOptionPane.showMessageDialog(
                    this,
                    I18n.pick("Сначала откройте или создайте мод.", "Open or create a mod workspace first."),
                    I18n.pick("Нет активного мода", "No Active Mod"),
                    JOptionPane.WARNING_MESSAGE
            );
        }
        return ws;
    }

    private Path resolveVanillaAssetsDir() {
        try {
            ModStudioContext.ensureDefaultGamePath();
        } catch (Throwable ignored) {
        }
        String gamePath = null;
        if (ModelCreator.prefs != null) {
            gamePath = ModelCreator.prefs.get("vsGamePath", "");
        }
        if (gamePath != null && !gamePath.isBlank()) {
            Path p = Path.of(gamePath, "assets");
            if (Files.isDirectory(p)) {
                return p;
            }
        }
        Path fallback = Path.of(FALLBACK_GAME_PATH, "assets");
        return Files.isDirectory(fallback) ? fallback : null;
    }

    private void notifyWorkspaceChanged() {
        if (onWorkspaceChanged != null) {
            onWorkspaceChanged.run();
        }
    }

    private boolean confirmDelete(String label) {
        return JOptionPane.showConfirmDialog(
                this,
                I18n.pick("Удалить файл \"" + label + "\"?", "Delete file \"" + label + "\"?"),
                I18n.pick("Подтверждение удаления", "Confirm Delete"),
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE
        ) == JOptionPane.YES_OPTION;
    }

    private void showError(String msg) {
        JOptionPane.showMessageDialog(this, msg, I18n.pick("Ошибка", "Error"), JOptionPane.ERROR_MESSAGE);
    }

    private static void copyToClipboard(String text) {
        try {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
        } catch (Throwable ignored) {
        }
    }

    private static void collectFilesWithExtensions(
            Path dir, String prefix, List<String> exts, DefaultListModel<FileListEntry> model
    ) {
        if (dir == null || !Files.isDirectory(dir)) return;
        try (Stream<Path> stream = Files.walk(dir)) {
            stream.filter(Files::isRegularFile)
                    .filter(p -> {
                        String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
                        for (String ext : exts) {
                            if (n.endsWith(ext)) return true;
                        }
                        return false;
                    })
                    .sorted(Comparator.comparing(Path::toString))
                    .forEach(p -> {
                        String rel = dir.relativize(p).toString().replace('\\', '/');
                        model.addElement(new FileListEntry(p.toAbsolutePath().normalize(), prefix + rel));
                    });
        } catch (IOException ignored) {
        }
    }

    private static void selectInList(JList<FileListEntry> list, DefaultListModel<FileListEntry> model, Path target) {
        Path norm = target.toAbsolutePath().normalize();
        for (int i = 0; i < model.size(); i++) {
            if (model.get(i).path().equals(norm)) {
                list.setSelectedIndex(i);
                list.ensureIndexIsVisible(i);
                return;
            }
        }
    }

    private static boolean hasParentNamed(Path p, String dirName) {
        Path cur = p.getParent();
        while (cur != null) {
            if (cur.getFileName() != null && dirName.equalsIgnoreCase(cur.getFileName().toString())) {
                return true;
            }
            cur = cur.getParent();
        }
        return false;
    }

    private static String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private static JTextArea createCodeArea() {
        JTextArea area = new JTextArea();
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        area.setTabSize(4);
        area.setBackground(VsTheme.BG_INPUT);
        area.setForeground(VsTheme.TEXT_PRIMARY);
        area.setCaretColor(VsTheme.ACCENT_BRIGHT);
        area.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        return area;
    }

    private static JScrollPane wrapWithLineNumbers(JTextArea area) {
        JScrollPane scroll = new JScrollPane(area);
        JTextArea gutter = new JTextArea("1");
        gutter.setEditable(false);
        gutter.setFocusable(false);
        gutter.setFont(area.getFont());
        gutter.setBackground(VsTheme.BG_PANEL);
        gutter.setForeground(VsTheme.TEXT_MUTED);
        gutter.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 0, 1, VsTheme.BORDER),
                BorderFactory.createEmptyBorder(6, 6, 6, 6)
        ));
        Runnable syncLines = () -> {
            int lines = Math.max(1, area.getLineCount());
            StringBuilder sb = new StringBuilder(lines * 4);
            for (int i = 1; i <= lines; i++) {
                if (i > 1) sb.append('\n');
                sb.append(i);
            }
            gutter.setText(sb.toString());
        };
        area.getDocument().addDocumentListener(SimpleDocListener.of(syncLines));
        scroll.setRowHeaderView(gutter);
        return scroll;
    }

    // ===== Lightweight, Dependency-Free SVG Preview Panel =====

    private static final class SvgPreviewPanel extends JPanel {

        private record StyledShape(Shape shape, Color fill, Color stroke, float strokeWidth, float opacity) {
        }

        private double vbX = 0, vbY = 0, vbW = 24, vbH = 24;
        private List<StyledShape> shapes = List.of();
        private String statusText = I18n.pick("Нет SVG", "No SVG");
        private boolean hasError = false;

        SvgPreviewPanel() {
            setBackground(VsTheme.BG_INPUT);
            setBorder(BorderFactory.createLineBorder(VsTheme.BORDER));
        }

        void setError(String msg) {
            shapes = List.of();
            hasError = true;
            statusText = I18n.pick("Ошибка SVG: ", "SVG error: ") + msg;
            repaint();
        }

        void setSvgSource(String xml) {
            if (xml == null || xml.isBlank()) {
                shapes = List.of();
                hasError = false;
                statusText = I18n.pick("Пустой SVG", "Empty SVG");
                repaint();
                return;
            }
            try {
                DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
                dbf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
                dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
                dbf.setFeature("http://xml.org/sax/features/external-general-entities", false);
                dbf.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
                dbf.setXIncludeAware(false);
                dbf.setExpandEntityReferences(false);
                DocumentBuilder builder = dbf.newDocumentBuilder();
                Document doc = builder.parse(new InputSource(new StringReader(xml)));
                Element root = doc.getDocumentElement();
                if (root == null || !"svg".equalsIgnoreCase(stripNs(root.getTagName()))) {
                    setError(I18n.pick("Корневой элемент должен быть <svg>", "Root element must be <svg>"));
                    return;
                }

                parseViewBox(root);
                List<StyledShape> parsed = new ArrayList<>();
                collectSvgShapes(root, parsed, VsTheme.ACCENT_BRIGHT, null, 1.0f, 1.0f);
                shapes = parsed;
                hasError = false;
                statusText = String.format(Locale.ROOT, "viewBox: %.0f %.0f %.0f %.0f  |  shapes: %d",
                        vbX, vbY, vbW, vbH, shapes.size());
                repaint();
            } catch (Exception ex) {
                setError(ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName());
            }
        }

        private void parseViewBox(Element svg) {
            vbX = 0; vbY = 0; vbW = 24; vbH = 24;
            String vb = svg.getAttribute("viewBox");
            if (vb != null && !vb.isBlank()) {
                List<Double> nums = parseNumbers(vb);
                if (nums.size() >= 4 && nums.get(2) > 0 && nums.get(3) > 0) {
                    vbX = nums.get(0);
                    vbY = nums.get(1);
                    vbW = nums.get(2);
                    vbH = nums.get(3);
                    return;
                }
            }
            double w = parseDoubleAttr(svg, "width", 24);
            double h = parseDoubleAttr(svg, "height", 24);
            if (w > 0) vbW = w;
            if (h > 0) vbH = h;
        }

        private void collectSvgShapes(
                Element parent, List<StyledShape> out,
                Color inheritedFill, Color inheritedStroke, float inheritedStrokeW, float inheritedOpacity
        ) {
            NodeList children = parent.getChildNodes();
            for (int i = 0; i < children.getLength(); i++) {
                Node node = children.item(i);
                if (!(node instanceof Element el)) continue;
                String tag = stripNs(el.getTagName()).toLowerCase(Locale.ROOT);

                Color fill = resolveColorAttr(el, "fill", inheritedFill);
                Color stroke = resolveColorAttr(el, "stroke", inheritedStroke);
                float strokeW = (float) parseDoubleAttr(el, "stroke-width", inheritedStrokeW);
                float opacity = Math.max(0f, Math.min(1f,
                        inheritedOpacity * (float) parseDoubleAttr(el, "opacity", 1.0)));

                if ("g".equals(tag) || "svg".equals(tag)) {
                    collectSvgShapes(el, out, fill, stroke, strokeW, opacity);
                    continue;
                }

                Shape shape = switch (tag) {
                    case "rect" -> {
                        double x = parseDoubleAttr(el, "x", 0);
                        double y = parseDoubleAttr(el, "y", 0);
                        double w = parseDoubleAttr(el, "width", 0);
                        double h = parseDoubleAttr(el, "height", 0);
                        yield (w > 0 && h > 0) ? new Rectangle2D.Double(x, y, w, h) : null;
                    }
                    case "circle" -> {
                        double cx = parseDoubleAttr(el, "cx", 0);
                        double cy = parseDoubleAttr(el, "cy", 0);
                        double r = parseDoubleAttr(el, "r", 0);
                        yield r > 0 ? new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2) : null;
                    }
                    case "ellipse" -> {
                        double cx = parseDoubleAttr(el, "cx", 0);
                        double cy = parseDoubleAttr(el, "cy", 0);
                        double rx = parseDoubleAttr(el, "rx", 0);
                        double ry = parseDoubleAttr(el, "ry", 0);
                        yield (rx > 0 && ry > 0) ? new Ellipse2D.Double(cx - rx, cy - ry, rx * 2, ry * 2) : null;
                    }
                    case "line" -> new Line2D.Double(
                            parseDoubleAttr(el, "x1", 0),
                            parseDoubleAttr(el, "y1", 0),
                            parseDoubleAttr(el, "x2", 0),
                            parseDoubleAttr(el, "y2", 0)
                    );
                    case "polygon" -> buildPolyShape(el.getAttribute("points"), true);
                    case "polyline" -> buildPolyShape(el.getAttribute("points"), false);
                    case "path" -> parseSimpleSvgPath(el.getAttribute("d"));
                    default -> null;
                };

                if (shape != null) {
                    out.add(new StyledShape(shape, fill, stroke, Math.max(0.25f, strokeW), opacity));
                }
            }
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth();
                int h = getHeight();
                int footerH = 22;
                int drawH = Math.max(1, h - footerH);

                // Subtle checkerboard background
                int tile = 12;
                Color c1 = new Color(0x20, 0x1D, 0x19);
                Color c2 = new Color(0x28, 0x24, 0x1F);
                for (int y = 0; y < drawH; y += tile) {
                    for (int x = 0; x < w; x += tile) {
                        g2.setColor(((x / tile + y / tile) % 2 == 0) ? c1 : c2);
                        g2.fillRect(x, y, Math.min(tile, w - x), Math.min(tile, drawH - y));
                    }
                }

                if (!hasError && !shapes.isEmpty() && vbW > 0 && vbH > 0) {
                    double pad = 16.0;
                    double availW = Math.max(16.0, w - pad * 2);
                    double availH = Math.max(16.0, drawH - pad * 2);
                    double scale = Math.min(availW / vbW, availH / vbH);
                    double tx = (w - vbW * scale) * 0.5 - vbX * scale;
                    double ty = (drawH - vbH * scale) * 0.5 - vbY * scale;

                    Graphics2D sg = (Graphics2D) g2.create();
                    sg.translate(tx, ty);
                    sg.scale(scale, scale);
                    for (StyledShape ss : shapes) {
                        sg.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, ss.opacity()));
                        if (ss.fill() != null && !(ss.shape() instanceof Line2D)) {
                            sg.setColor(ss.fill());
                            sg.fill(ss.shape());
                        }
                        if (ss.stroke() != null) {
                            sg.setColor(ss.stroke());
                            sg.setStroke(new BasicStroke(ss.strokeWidth(), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                            sg.draw(ss.shape());
                        }
                    }
                    sg.dispose();
                } else {
                    g2.setColor(hasError ? INVALID_COLOR : VsTheme.TEXT_MUTED);
                    FontMetrics fm = g2.getFontMetrics();
                    String centerMsg = hasError
                            ? I18n.pick("Не удалось отрисовать SVG", "Unable to render SVG")
                            : I18n.pick("Предпросмотр SVG", "SVG Preview");
                    g2.drawString(centerMsg, (w - fm.stringWidth(centerMsg)) / 2, drawH / 2);
                }

                // Footer metadata bar
                g2.setColor(VsTheme.BG_PANEL);
                g2.fillRect(0, drawH, w, footerH);
                g2.setColor(VsTheme.BORDER);
                g2.drawLine(0, drawH, w, drawH);
                g2.setColor(hasError ? INVALID_COLOR : VsTheme.TEXT_MUTED);
                g2.drawString(statusText, 8, drawH + 15);
            } finally {
                g2.dispose();
            }
        }

        private static Shape buildPolyShape(String pointsAttr, boolean close) {
            List<Double> nums = parseNumbers(pointsAttr);
            if (nums.size() < 4) return null;
            Path2D.Double path = new Path2D.Double();
            path.moveTo(nums.get(0), nums.get(1));
            for (int i = 2; i + 1 < nums.size(); i += 2) {
                path.lineTo(nums.get(i), nums.get(i + 1));
            }
            if (close) path.closePath();
            return path;
        }

        private static Shape parseSimpleSvgPath(String d) {
            if (d == null || d.isBlank()) return null;
            Path2D.Double path = new Path2D.Double();
            Matcher m = Pattern.compile("([MmLlHhVvCcSsQqTtAaZz])([^MmLlHhVvCcSsQqTtAaZz]*)").matcher(d);
            double cx = 0, cy = 0, sx = 0, sy = 0;
            boolean hasAny = false;
            while (m.find()) {
                char cmd = m.group(1).charAt(0);
                List<Double> nums = parseNumbers(m.group(2));
                switch (cmd) {
                    case 'M', 'm' -> {
                        boolean rel = (cmd == 'm');
                        for (int i = 0; i + 1 < nums.size(); i += 2) {
                            double x = rel ? cx + nums.get(i) : nums.get(i);
                            double y = rel ? cy + nums.get(i + 1) : nums.get(i + 1);
                            if (i == 0) {
                                path.moveTo(x, y);
                                sx = x; sy = y;
                            } else {
                                path.lineTo(x, y);
                            }
                            cx = x; cy = y;
                            hasAny = true;
                        }
                    }
                    case 'L', 'l' -> {
                        boolean rel = (cmd == 'l');
                        for (int i = 0; i + 1 < nums.size(); i += 2) {
                            cx = rel ? cx + nums.get(i) : nums.get(i);
                            cy = rel ? cy + nums.get(i + 1) : nums.get(i + 1);
                            path.lineTo(cx, cy);
                            hasAny = true;
                        }
                    }
                    case 'H', 'h' -> {
                        boolean rel = (cmd == 'h');
                        for (double v : nums) {
                            cx = rel ? cx + v : v;
                            path.lineTo(cx, cy);
                            hasAny = true;
                        }
                    }
                    case 'V', 'v' -> {
                        boolean rel = (cmd == 'v');
                        for (double v : nums) {
                            cy = rel ? cy + v : v;
                            path.lineTo(cx, cy);
                            hasAny = true;
                        }
                    }
                    case 'C', 'c' -> {
                        boolean rel = (cmd == 'c');
                        for (int i = 0; i + 5 < nums.size(); i += 6) {
                            double x1 = rel ? cx + nums.get(i) : nums.get(i);
                            double y1 = rel ? cy + nums.get(i + 1) : nums.get(i + 1);
                            double x2 = rel ? cx + nums.get(i + 2) : nums.get(i + 2);
                            double y2 = rel ? cy + nums.get(i + 3) : nums.get(i + 3);
                            double x = rel ? cx + nums.get(i + 4) : nums.get(i + 4);
                            double y = rel ? cy + nums.get(i + 5) : nums.get(i + 5);
                            path.curveTo(x1, y1, x2, y2, x, y);
                            cx = x; cy = y;
                            hasAny = true;
                        }
                    }
                    case 'S', 's' -> {
                        boolean rel = (cmd == 's');
                        for (int i = 0; i + 3 < nums.size(); i += 4) {
                            double x2 = rel ? cx + nums.get(i) : nums.get(i);
                            double y2 = rel ? cy + nums.get(i + 1) : nums.get(i + 1);
                            double x = rel ? cx + nums.get(i + 2) : nums.get(i + 2);
                            double y = rel ? cy + nums.get(i + 3) : nums.get(i + 3);
                            path.quadTo(x2, y2, x, y);
                            cx = x; cy = y;
                            hasAny = true;
                        }
                    }
                    case 'Q', 'q' -> {
                        boolean rel = (cmd == 'q');
                        for (int i = 0; i + 3 < nums.size(); i += 4) {
                            double x1 = rel ? cx + nums.get(i) : nums.get(i);
                            double y1 = rel ? cy + nums.get(i + 1) : nums.get(i + 1);
                            double x = rel ? cx + nums.get(i + 2) : nums.get(i + 2);
                            double y = rel ? cy + nums.get(i + 3) : nums.get(i + 3);
                            path.quadTo(x1, y1, x, y);
                            cx = x; cy = y;
                            hasAny = true;
                        }
                    }
                    case 'T', 't' -> {
                        boolean rel = (cmd == 't');
                        for (int i = 0; i + 1 < nums.size(); i += 2) {
                            cx = rel ? cx + nums.get(i) : nums.get(i);
                            cy = rel ? cy + nums.get(i + 1) : nums.get(i + 1);
                            path.lineTo(cx, cy);
                            hasAny = true;
                        }
                    }
                    case 'A', 'a' -> {
                        boolean rel = (cmd == 'a');
                        for (int i = 0; i + 6 < nums.size(); i += 7) {
                            cx = rel ? cx + nums.get(i + 5) : nums.get(i + 5);
                            cy = rel ? cy + nums.get(i + 6) : nums.get(i + 6);
                            path.lineTo(cx, cy);
                            hasAny = true;
                        }
                    }
                    case 'Z', 'z' -> {
                        path.closePath();
                        cx = sx; cy = sy;
                    }
                    default -> {
                    }
                }
            }
            return hasAny ? path : null;
        }

        private static List<Double> parseNumbers(String s) {
            List<Double> out = new ArrayList<>();
            if (s == null || s.isBlank()) return out;
            Matcher m = Pattern.compile("[-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?").matcher(s);
            while (m.find()) {
                try {
                    out.add(Double.parseDouble(m.group()));
                } catch (NumberFormatException ignored) {
                }
            }
            return out;
        }

        private static double parseDoubleAttr(Element el, String name, double fallback) {
            String v = el.getAttribute(name);
            if (v == null || v.isBlank()) return fallback;
            List<Double> nums = parseNumbers(v);
            return nums.isEmpty() ? fallback : nums.get(0);
        }

        private static Color resolveColorAttr(Element el, String attr, Color fallback) {
            String raw = el.getAttribute(attr);
            if (raw == null || raw.isBlank()) {
                return fallback;
            }
            String s = raw.trim().toLowerCase(Locale.ROOT);
            if ("none".equals(s) || "transparent".equals(s)) {
                return null;
            }
            if ("currentcolor".equals(s)) {
                return VsTheme.ACCENT_BRIGHT;
            }
            if (s.startsWith("#")) {
                try {
                    String hex = s.substring(1);
                    if (hex.length() == 3) {
                        int r = Integer.parseInt(hex.substring(0, 1), 16) * 17;
                        int g = Integer.parseInt(hex.substring(1, 2), 16) * 17;
                        int b = Integer.parseInt(hex.substring(2, 3), 16) * 17;
                        return new Color(r, g, b);
                    }
                    if (hex.length() == 6) {
                        return new Color(Integer.parseInt(hex, 16));
                    }
                } catch (NumberFormatException ignored) {
                }
            }
            return switch (s) {
                case "white" -> Color.WHITE;
                case "black" -> Color.BLACK;
                case "red" -> new Color(0xE0, 0x55, 0x55);
                case "green" -> new Color(0x62, 0xBA, 0x62);
                case "blue" -> new Color(0x5A, 0x98, 0xE0);
                case "yellow", "gold" -> VsTheme.ACCENT_BRIGHT;
                case "gray", "grey" -> Color.GRAY;
                default -> fallback;
            };
        }

        private static String stripNs(String tag) {
            int idx = tag.indexOf(':');
            return idx >= 0 ? tag.substring(idx + 1) : tag;
        }
    }

    // ===== Built-in Vintage Story Templates =====

    private static final String VERTEX_SHADER_TEMPLATE = """
            #version 330 core
            #extension GL_ARB_explicit_attrib_location: enable

            layout(location = 0) in vec3 vertexPositionIn;
            layout(location = 1) in vec2 uvIn;
            layout(location = 2) in vec4 rgbaIn;

            uniform mat4 projectionMatrix;
            uniform mat4 modelViewMatrix;

            out vec2 uv;
            out vec4 color;

            void main() {
                uv = uvIn;
                color = rgbaIn;
                gl_Position = projectionMatrix * modelViewMatrix * vec4(vertexPositionIn, 1.0);
            }
            """;

    private static final String FRAGMENT_SHADER_TEMPLATE = """
            #version 330 core

            in vec2 uv;
            in vec4 color;

            uniform sampler2D tex2d;
            uniform vec4 rgbaFogIn;

            out vec4 outColor;

            void main() {
                vec4 texColor = texture(tex2d, uv) * color;
                if (texColor.a < 0.005) discard;
                outColor = texColor;
            }
            """;

    private static final String INCLUDE_SHADER_TEMPLATE = """
            // Vintage Story shader include helper
            vec3 applyWarmTint(vec3 rgb, float strength) {
                vec3 warm = vec3(1.08, 0.98, 0.86);
                return mix(rgb, rgb * warm, clamp(strength, 0.0, 1.0));
            }
            """;

    private static final String DIALOG_BASIC_TEMPLATE = """
            {
              "code": "${CODE}",
              "dialogTitle": "${MODID}:dialog-${CODE}-title",
              "width": 420,
              "height": 260,
              "components": [
                {
                  "code": "title-text",
                  "type": "statictext",
                  "text": "${MODID}:dialog-${CODE}-body",
                  "bounds": { "x": 16, "y": 40, "width": 388, "height": 120 }
                },
                {
                  "code": "btn-ok",
                  "type": "button",
                  "text": "${MODID}:dialog-${CODE}-ok",
                  "action": "close",
                  "bounds": { "x": 150, "y": 200, "width": 120, "height": 34 }
                }
              ]
            }
            """;

    private static final String DIALOG_NPC_TEMPLATE = """
            {
              "code": "${CODE}",
              "components": [
                {
                  "code": "mainmenu",
                  "type": "talk",
                  "text": [
                    { "value": "${MODID}:dialogue-${CODE}-greeting" }
                  ],
                  "responses": [
                    {
                      "value": "${MODID}:dialogue-${CODE}-trade",
                      "jumpTo": "opentrade"
                    },
                    {
                      "value": "${MODID}:dialogue-${CODE}-goodbye",
                      "jumpTo": "closedlg"
                    }
                  ]
                },
                {
                  "code": "opentrade",
                  "type": "trigger",
                  "name": "opentrade"
                },
                {
                  "code": "closedlg",
                  "type": "trigger",
                  "name": "closedlg"
                }
              ]
            }
            """;

    private static final String DIALOG_INFO_TEMPLATE = """
            {
              "code": "${CODE}",
              "dialogTitle": "${MODID}:dialog-${CODE}-header",
              "closable": true,
              "components": [
                {
                  "code": "info-body",
                  "type": "richtext",
                  "text": "${MODID}:dialog-${CODE}-description",
                  "bounds": { "x": 16, "y": 38, "width": 460, "height": 220 }
                }
              ]
            }
            """;

    private static final String SVG_ICON_TEMPLATE = """
            <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" width="24" height="24">
              <circle cx="12" cy="12" r="9" fill="#cc9344" stroke="#efe6d8" stroke-width="1.5"/>
              <path d="M12 6 L14.5 11 L19 12 L14.5 14 L12 18 L9.5 14 L5 12 L9.5 11 Z" fill="#24201c"/>
            </svg>
            """;
}
