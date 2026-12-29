package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.catalog.ModAssetCatalog;
import at.vintagestory.modelcreator.modstudio.json.VsJson;
import at.vintagestory.modelcreator.modstudio.narrative.DialogueActivityDocument;
import at.vintagestory.modelcreator.modstudio.narrative.HandbookLoreDocument;
import at.vintagestory.modelcreator.modstudio.narrative.TradeListDocument;
import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;
import com.google.gson.JsonObject;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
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
 * Narrative & Trade editor tab for VS Mod Studio covering Vintage Story 1.22 schemas:
 * <ul>
 *   <li>Sub-tab 0: Handbook Guides &amp; Lore Scrolls ({@code config/handbook/*.json}, {@code config/lore/*.json})</li>
 *   <li>Sub-tab 1: Trade Lists ({@code config/tradelists/*.json})</li>
 *   <li>Sub-tab 2: NPC Dialogues ({@code config/dialogue/*.json})</li>
 *   <li>Sub-tab 3: NPC Activity Collections ({@code config/activitycollections/*.json})</li>
 * </ul>
 * All disk scans, file loads, and file saves run asynchronously on {@link SwingWorker} threads
 * so the Swing EDT is never blocked.
 */
public class NarrativeTradeTab extends JPanel {

    private static final Color STATUS_OK = new Color(0x7D, 0xC6, 0x7A);
    private static final Color STATUS_WARN = new Color(0xE8, 0xA8, 0x4A);
    private static final Color STATUS_ERR = new Color(0xE0, 0x6C, 0x6C);

    private static final String[] DIALOGUE_TYPES = {"talk", "condition", "jump", "setvariables", ""};
    private static final String[] DIALOGUE_TRIGGERS = {
            "", "opentrade", "giveitemstack", "takefrominventory", "playanimation", "revealname", "attack"
    };

    private record FileItem(String label, Path path, String category) {
        @Override
        public String toString() {
            return label;
        }
    }

    private record WorkspaceScanResult(
            List<FileItem> handbookLoreFiles,
            List<FileItem> tradeListFiles,
            List<FileItem> dialogueFiles,
            List<FileItem> activityFiles
    ) {
    }

    private final Supplier<ModWorkspace> workspaceSupplier;
    private final Runnable onWorkspaceChanged;
    private ModWorkspace explicitWorkspace;
    private boolean hasExplicitWorkspace = false;
    private Consumer<ModAssetCatalog.CatalogEntry> onExternalAssetPicked;
    private final AtomicLong scanGeneration = new AtomicLong(0);
    private final AtomicLong openGeneration = new AtomicLong(0);

    private final JTabbedPane subTabs = new JTabbedPane();

    // Spotlight / tutorial target components
    private JComponent handbookLoreEditorPanel;
    private JComponent tradeListEditorPanel;
    private JComponent dialogueEditorPanel;
    private JComponent activityEditorPanel;

    // ===== Sub-Tab 0: Handbook & Lore =====
    private HandbookLoreDocument handbookLoreDoc = HandbookLoreDocument.createHandbookGuide("mymod", "starterguide");
    private boolean loadingHandbookLore = false;

    private final JComboBox<FileItem> hlFileCombo = new JComboBox<>();
    private final JComboBox<String> hlKindCombo = new JComboBox<>(new String[]{
            I18n.pick("Справочник (Handbook)", "Handbook Guide"),
            I18n.pick("Лор-свиток (Lore)", "Lore Scroll")
    });
    private final JTextField hlFileNameField = new JTextField("01-starterguide", 16);
    private final JButton hlSaveBtn = new JButton(I18n.pick("Сохранить", "Save"));
    private final JLabel hlStatusLabel = createStatusLabel();

    private final CardLayout hlCardLayout = new CardLayout();
    private final JPanel hlModeCards = new JPanel(hlCardLayout);
    private final JTextField hbPageCodeField = new JTextField(24);
    private final JTextField hbTitleField = new JTextField(24);
    private final JTextField hbTextField = new JTextField(24);
    private final JTextField hbCategoryCodeField = new JTextField(18);
    private final JTextField hbSortOrderField = new JTextField(8);

    private final JTextField loreCodeField = new JTextField(20);
    private final JTextField loreCategoryField = new JTextField(16);
    private final JTextField loreTitleField = new JTextField(24);
    private final DefaultListModel<String> lorePiecesModel = new DefaultListModel<>();
    private final JList<String> lorePiecesList = new JList<>(lorePiecesModel);
    private final JTextField lorePieceInputField = new JTextField(22);

    private final JTextArea hlLangPreviewArea = createJsonArea();
    private final JTextArea hlJsonArea = createJsonArea();

    // ===== Sub-Tab 1: Trade Lists =====
    private TradeListDocument tradeDoc = TradeListDocument.createTraderPreset();
    private TradeListDocument.Side activeTradeSide = TradeListDocument.Side.SELLING;
    private boolean loadingTrade = false;

    private final JComboBox<FileItem> tradeFileCombo = new JComboBox<>();
    private final JTextField tradeFileNameField = new JTextField("trader-custom", 16);
    private final JButton tradeSaveBtn = new JButton(I18n.pick("Сохранить", "Save"));
    private final JLabel tradeStatusLabel = createStatusLabel();

    private final JSpinner tradeMoneyAvgSpinner = createDoubleSpinner(25.0, 0.0, 100000.0, 1.0);
    private final JSpinner tradeMoneyVarSpinner = createDoubleSpinner(5.0, 0.0, 100000.0, 1.0);
    private final JRadioButton tradeSellingRadio = new JRadioButton(I18n.pick("Продажа (selling)", "Selling"), true);
    private final JRadioButton tradeBuyingRadio = new JRadioButton(I18n.pick("Покупка (buying)", "Buying"), false);
    private final JSpinner tradeMaxItemsSpinner = new JSpinner(new SpinnerNumberModel(12, 0, 500, 1));

    private final DefaultTableModel tradeTableModel = new DefaultTableModel(
            new Object[]{"#", I18n.pick("Код", "Code"), I18n.pick("Тип", "Type"), "Stack", "Stock", "Price", "Attrs"}, 0
    ) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable tradeTable = new JTable(tradeTableModel);
    private final JTextField tradeItemCodeField = new JTextField(22);
    private final JComboBox<String> tradeItemTypeCombo = new JComboBox<>(new String[]{"item", "block"});
    private final JSpinner tradeItemStackSpinner = new JSpinner(new SpinnerNumberModel(1, 1, 9999, 1));
    private final JSpinner tradeItemStockAvgSpinner = createDoubleSpinner(4.0, 0.0, 10000.0, 0.5);
    private final JSpinner tradeItemStockVarSpinner = createDoubleSpinner(1.0, 0.0, 10000.0, 0.5);
    private final JSpinner tradeItemPriceAvgSpinner = createDoubleSpinner(4.0, 0.0, 10000.0, 0.5);
    private final JSpinner tradeItemPriceVarSpinner = createDoubleSpinner(1.0, 0.0, 10000.0, 0.25);
    private final JTextArea tradeItemAttrsArea = createJsonArea();
    private final JTextArea tradeJsonArea = createJsonArea();

    // ===== Sub-Tab 2: Dialogues =====
    private DialogueActivityDocument dialogueDoc = DialogueActivityDocument.createTraderDialogue("trader");
    private boolean loadingDialogue = false;
    private boolean loadingDialogueComponent = false;
    private boolean loadingDialogueLine = false;
    private String lastDialoguePickedAssetType = "item";

    private final JComboBox<FileItem> dlgFileCombo = new JComboBox<>();
    private final JTextField dlgFileNameField = new JTextField("custom-trader", 16);
    private final JButton dlgSaveBtn = new JButton(I18n.pick("Сохранить", "Save"));
    private final JLabel dlgStatusLabel = createStatusLabel();
    private final JLabel dlgJumpValidationLabel = createStatusLabel();

    private final DefaultTableModel dlgCompTableModel = new DefaultTableModel(
            new Object[]{"code", "owner", "type", "jumpTo", I18n.pick("Реплик", "Lines")}, 0
    ) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable dlgCompTable = new JTable(dlgCompTableModel);

    private final JTextField dlgCodeField = new JTextField(16);
    private final JTextField dlgOwnerField = new JTextField(14);
    private final JComboBox<String> dlgTypeCombo = new JComboBox<>(DIALOGUE_TYPES);
    private final JTextField dlgJumpToField = new JTextField(14);
    private final JTextField dlgSoundField = new JTextField(16);
    private final JComboBox<String> dlgTriggerCombo = new JComboBox<>(DIALOGUE_TRIGGERS);
    private final JTextField dlgVariableField = new JTextField(16);
    private final JTextField dlgIsValueField = new JTextField(12);
    private final JTextField dlgIsNotValueField = new JTextField(12);
    private final JTextField dlgThenJumpField = new JTextField(14);
    private final JTextField dlgElseJumpField = new JTextField(14);
    private final JTextField dlgQuickAssetField = new JTextField(18);
    private final JTextArea dlgSetVarsArea = createJsonArea();
    private final JTextArea dlgTriggerDataArea = createJsonArea();

    private final DefaultTableModel dlgLinesTableModel = new DefaultTableModel(
            new Object[]{I18n.pick("Текст / ключ (value)", "Text / Key (value)"), "jumpTo", "condition"}, 0
    ) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable dlgLinesTable = new JTable(dlgLinesTableModel);
    private final JTextField dlgLineValueField = new JTextField(24);
    private final JTextField dlgLineJumpField = new JTextField(14);
    private final JTextField dlgLineConditionField = new JTextField(24);
    private final JTextArea dlgJsonArea = createJsonArea();

    // ===== Sub-Tab 3: Activity Collections =====
    private DialogueActivityDocument activityDoc = DialogueActivityDocument.createNpcActivityCollection("customnpc");
    private boolean loadingActivity = false;
    private boolean loadingActivityDetail = false;
    private String lastActivityPickedAssetType = "item";

    private final JComboBox<FileItem> actFileCombo = new JComboBox<>();
    private final JTextField actFileNameField = new JTextField("customnpc", 16);
    private final JButton actSaveBtn = new JButton(I18n.pick("Сохранить", "Save"));
    private final JLabel actStatusLabel = createStatusLabel();

    private final JTextField actCollectionNameField = new JTextField(18);
    private final DefaultTableModel actTableModel = new DefaultTableModel(
            new Object[]{"Code", "Name", "Slot", "Priority", "CondOp", "#Cond", "#Act"}, 0
    ) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable actTable = new JTable(actTableModel);
    private final JTextField actCodeField = new JTextField(14);
    private final JTextField actNameField = new JTextField(14);
    private final JSpinner actSlotSpinner = new JSpinner(new SpinnerNumberModel(0, 0, 100, 1));
    private final JSpinner actPrioritySpinner = createDoubleSpinner(10.0, -1000.0, 10000.0, 1.0);
    private final JComboBox<String> actCondOpCombo = new JComboBox<>(new String[]{
            "1 — AND (All)",
            "0 — OR (Any)"
    });
    private final JComboBox<String> actCondTemplateCombo = new JComboBox<>(DialogueActivityDocument.CONDITION_TEMPLATES);
    private final JComboBox<String> actActionTemplateCombo = new JComboBox<>(DialogueActivityDocument.ACTION_TEMPLATES);
    private final JTextField actQuickAssetField = new JTextField(18);
    private final JTextArea actConditionsArea = createJsonArea();
    private final JTextArea actActionsArea = createJsonArea();
    private final JTextArea actJsonArea = createJsonArea();

    public NarrativeTradeTab(Runnable onWorkspaceChanged) {
        this(null, onWorkspaceChanged);
    }

    public NarrativeTradeTab(Supplier<ModWorkspace> workspaceSupplier, Runnable onWorkspaceChanged) {
        this.workspaceSupplier = workspaceSupplier;
        this.onWorkspaceChanged = onWorkspaceChanged;

        setLayout(new BorderLayout(6, 6));
        setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        subTabs.addTab(I18n.pick("Справочник и Лор", "Handbook & Lore"), buildHandbookLorePanel());
        subTabs.addTab(I18n.pick("Торговля (Trade Lists)", "Trade Lists"), buildTradeListPanel());
        subTabs.addTab(I18n.pick("Диалоги (Dialogues)", "Dialogues"), buildDialoguePanel());
        subTabs.addTab(I18n.pick("Активности NPC", "NPC Activities"), buildActivityPanel());

        add(subTabs, BorderLayout.CENTER);

        populateHandbookLoreUi();
        populateTradeUi();
        populateDialogueUi();
        populateActivityUi();
        refreshFromWorkspace();
    }

    // =========================================================================
    // Public API
    // =========================================================================

    public void setWorkspace(ModWorkspace workspace) {
        this.explicitWorkspace = workspace;
        this.hasExplicitWorkspace = true;
        refreshFromWorkspace();
    }

    public void setOnExternalAssetPicked(Consumer<ModAssetCatalog.CatalogEntry> listener) {
        this.onExternalAssetPicked = listener;
    }

    public void selectSubTab(int index) {
        if (index >= 0 && index < subTabs.getTabCount()) {
            subTabs.setSelectedIndex(index);
        }
    }

    public JTabbedPane getSubTabs() {
        return subTabs;
    }

    public JComponent getHandbookLoreEditorComponent() {
        return handbookLoreEditorPanel;
    }

    public JComponent getTradeListEditorComponent() {
        return tradeListEditorPanel;
    }

    public JComponent getDialogueEditorComponent() {
        return dialogueEditorPanel;
    }

    public JComponent getActivityEditorComponent() {
        return activityEditorPanel;
    }

    /**
     * Asynchronously scans {@code assets/<modid>/config/{handbook,lore,tradelists,dialogue,activitycollections}}
     * in the active workspace using {@link SwingWorker} and updates all file selectors on EDT.
     */
    public void refreshFromWorkspace() {
        ModWorkspace ws = resolveWorkspace();
        long gen = scanGeneration.incrementAndGet();
        if (ws == null) {
            clearFileSelectors();
            String msg = I18n.pick("Рабочая папка мода не открыта", "No mod workspace open");
            setStatus(hlStatusLabel, msg, VsTheme.TEXT_MUTED);
            setStatus(tradeStatusLabel, msg, VsTheme.TEXT_MUTED);
            setStatus(dlgStatusLabel, msg, VsTheme.TEXT_MUTED);
            setStatus(actStatusLabel, msg, VsTheme.TEXT_MUTED);
            return;
        }

        Path configRoot = ws.getAssetsDomainDir().resolve("config");
        new SwingWorker<WorkspaceScanResult, Void>() {
            @Override
            protected WorkspaceScanResult doInBackground() {
                List<FileItem> hl = new ArrayList<>();
                scanCategory(configRoot.resolve("handbook"), "handbook", "handbook/", hl);
                scanCategory(configRoot.resolve("lore"), "lore", "lore/", hl);

                List<FileItem> trades = new ArrayList<>();
                scanCategory(configRoot.resolve("tradelists"), "tradelists", "", trades);

                List<FileItem> dialogues = new ArrayList<>();
                scanCategory(configRoot.resolve("dialogue"), "dialogue", "", dialogues);

                List<FileItem> activities = new ArrayList<>();
                scanCategory(configRoot.resolve("activitycollections"), "activitycollections", "", activities);

                return new WorkspaceScanResult(hl, trades, dialogues, activities);
            }

            @Override
            protected void done() {
                if (gen != scanGeneration.get()) {
                    return;
                }
                try {
                    WorkspaceScanResult res = get();
                    populateFileCombo(hlFileCombo, res.handbookLoreFiles(), handbookLoreDoc.getFilePath());
                    populateFileCombo(tradeFileCombo, res.tradeListFiles(), tradeDoc.getFilePath());
                    populateFileCombo(dlgFileCombo, res.dialogueFiles(), dialogueDoc.getFilePath());
                    populateFileCombo(actFileCombo, res.activityFiles(), activityDoc.getFilePath());

                    setStatus(hlStatusLabel, I18n.pick("Файлов: ", "Files: ") + res.handbookLoreFiles().size(), VsTheme.TEXT_MUTED);
                    setStatus(tradeStatusLabel, I18n.pick("Файлов: ", "Files: ") + res.tradeListFiles().size(), VsTheme.TEXT_MUTED);
                    setStatus(dlgStatusLabel, I18n.pick("Файлов: ", "Files: ") + res.dialogueFiles().size(), VsTheme.TEXT_MUTED);
                    setStatus(actStatusLabel, I18n.pick("Файлов: ", "Files: ") + res.activityFiles().size(), VsTheme.TEXT_MUTED);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    setStatus(hlStatusLabel, cause.getMessage(), STATUS_ERR);
                }
            }
        }.execute();
    }

    /**
     * Detects the Vintage Story narrative/trade config category for {@code path}, switches to the
     * matching sub-tab, and loads the document asynchronously via {@link SwingWorker}.
     */
    public void openFile(Path path) {
        if (path == null) return;
        Path normalized = path.toAbsolutePath().normalize();
        String pathCategory = detectCategoryFromPath(normalized);
        long gen = openGeneration.incrementAndGet();

        new SwingWorker<LoadedDocument, Void>() {
            @Override
            protected LoadedDocument doInBackground() throws Exception {
                JsonObject obj = VsJson.readObject(normalized);
                String cat = pathCategory != null ? pathCategory : detectCategoryFromJson(obj);
                return switch (cat) {
                    case "handbook" -> new LoadedDocument(0, "handbook",
                            new HandbookLoreDocument(HandbookLoreDocument.Kind.HANDBOOK, obj, normalized), normalized);
                    case "lore" -> new LoadedDocument(0, "lore",
                            new HandbookLoreDocument(HandbookLoreDocument.Kind.LORE, obj, normalized), normalized);
                    case "tradelists" -> new LoadedDocument(1, "tradelists",
                            new TradeListDocument(obj, normalized), normalized);
                    case "activitycollections" -> new LoadedDocument(3, "activitycollections",
                            new DialogueActivityDocument(DialogueActivityDocument.Kind.ACTIVITY_COLLECTION, obj, normalized), normalized);
                    default -> new LoadedDocument(2, "dialogue",
                            new DialogueActivityDocument(DialogueActivityDocument.Kind.DIALOGUE, obj, normalized), normalized);
                };
            }

            @Override
            protected void done() {
                if (gen != openGeneration.get()) {
                    return;
                }
                try {
                    LoadedDocument loaded = get();
                    selectSubTab(loaded.subTabIndex());
                    if (loaded.document() instanceof HandbookLoreDocument hl) {
                        handbookLoreDoc = hl;
                        String subdir = hl.getKind() == HandbookLoreDocument.Kind.LORE ? "lore" : "handbook";
                        hlFileNameField.setText(extractConfigRelativeStem(loaded.path(), subdir));
                        populateHandbookLoreUi();
                        setStatus(hlStatusLabel, I18n.pick("Загружено: ", "Loaded: ") + loaded.path().getFileName(), STATUS_OK);
                    } else if (loaded.document() instanceof TradeListDocument td) {
                        tradeDoc = td;
                        tradeFileNameField.setText(extractConfigRelativeStem(loaded.path(), "tradelists"));
                        populateTradeUi();
                        setStatus(tradeStatusLabel, I18n.pick("Загружено: ", "Loaded: ") + loaded.path().getFileName(), STATUS_OK);
                    } else if (loaded.document() instanceof DialogueActivityDocument da) {
                        if (da.getKind() == DialogueActivityDocument.Kind.ACTIVITY_COLLECTION) {
                            activityDoc = da;
                            actFileNameField.setText(extractConfigRelativeStem(loaded.path(), "activitycollections"));
                            populateActivityUi();
                            setStatus(actStatusLabel, I18n.pick("Загружено: ", "Loaded: ") + loaded.path().getFileName(), STATUS_OK);
                        } else {
                            dialogueDoc = da;
                            dlgFileNameField.setText(extractConfigRelativeStem(loaded.path(), "dialogue"));
                            populateDialogueUi();
                            setStatus(dlgStatusLabel, I18n.pick("Загружено: ", "Loaded: ") + loaded.path().getFileName(), STATUS_OK);
                        }
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    showError(I18n.pick("Не удалось открыть файл: ", "Failed to open file: ") + cause.getMessage());
                }
            }
        }.execute();
    }

    private record LoadedDocument(int subTabIndex, String category, Object document, Path path) {
    }

    // =========================================================================
    // Sub-Tab 0: Handbook & Lore
    // =========================================================================

    private JPanel buildHandbookLorePanel() {
        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        top.add(new JLabel(I18n.pick("Файл мода:", "Mod File:")));
        hlFileCombo.setPreferredSize(new Dimension(210, 26));
        top.add(hlFileCombo);

        JButton newGuideBtn = new JButton(I18n.pick("+ Гайд (Handbook)", "+ Handbook Guide"));
        JButton newLoreBtn = new JButton(I18n.pick("+ Лор (Lore)", "+ Lore Scroll"));
        top.add(newGuideBtn);
        top.add(newLoreBtn);

        top.add(Box.createHorizontalStrut(6));
        top.add(new JLabel(I18n.pick("Тип:", "Kind:")));
        top.add(hlKindCombo);

        top.add(new JLabel(I18n.pick("Имя:", "Name:")));
        top.add(hlFileNameField);
        top.add(new JLabel(".json"));

        VsTheme.styleAccentButton(hlSaveBtn);
        top.add(hlSaveBtn);
        top.add(hlStatusLabel);
        root.add(top, BorderLayout.NORTH);

        // Left editor
        JPanel left = new JPanel(new BorderLayout(6, 6));

        // Card 1: Handbook form
        JPanel hbForm = new JPanel(new GridBagLayout());
        hbForm.setBorder(BorderFactory.createTitledBorder(I18n.pick("Страница справочника (config/handbook/)", "Handbook Page (config/handbook/)")));
        GridBagConstraints g = gbc();
        addFormRowSingle(hbForm, g, 0, "pageCode:", hbPageCodeField);
        addFormRowSingle(hbForm, g, 1, "title (lang key):", hbTitleField);
        addFormRowSingle(hbForm, g, 2, "text (lang key):", hbTextField);
        addFormRow(hbForm, g, 3, "categoryCode:", hbCategoryCodeField, "sortOrder:", hbSortOrderField);
        g.gridy = 4;
        g.weighty = 1.0;
        hbForm.add(Box.createVerticalGlue(), g);

        // Card 2: Lore form
        JPanel loreForm = new JPanel(new BorderLayout(6, 6));
        loreForm.setBorder(BorderFactory.createTitledBorder(I18n.pick("Свиток лора (config/lore/)", "Lore Scroll (config/lore/)")));

        JPanel loreMeta = new JPanel(new GridBagLayout());
        GridBagConstraints lg = gbc();
        addFormRow(loreMeta, lg, 0, "code:", loreCodeField, "category:", loreCategoryField);
        addFormRowSingle(loreMeta, lg, 1, "title (lang key):", loreTitleField);
        loreForm.add(loreMeta, BorderLayout.NORTH);

        JPanel piecesPanel = new JPanel(new BorderLayout(4, 4));
        piecesPanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Фрагменты (pieces)", "Lore Pieces (pieces)")));
        lorePiecesList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        piecesPanel.add(new JScrollPane(lorePiecesList), BorderLayout.CENTER);

        JPanel piecesControls = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 4));
        piecesControls.add(lorePieceInputField);
        JButton addPieceBtn = new JButton(I18n.pick("+ Добавить", "+ Add"));
        JButton updPieceBtn = new JButton(I18n.pick("Обновить", "Update"));
        JButton upPieceBtn = new JButton("↑");
        JButton downPieceBtn = new JButton("↓");
        JButton remPieceBtn = new JButton(I18n.pick("Удалить", "Remove"));
        piecesControls.add(addPieceBtn);
        piecesControls.add(updPieceBtn);
        piecesControls.add(upPieceBtn);
        piecesControls.add(downPieceBtn);
        piecesControls.add(remPieceBtn);
        piecesPanel.add(piecesControls, BorderLayout.SOUTH);
        loreForm.add(piecesPanel, BorderLayout.CENTER);

        hlModeCards.add(hbForm, HandbookLoreDocument.Kind.HANDBOOK.name());
        hlModeCards.add(loreForm, HandbookLoreDocument.Kind.LORE.name());
        left.add(hlModeCards, BorderLayout.CENTER);

        // Lang snippet helper at bottom of left column
        JPanel langPanel = new JPanel(new BorderLayout(4, 4));
        langPanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Сниппет локализации (lang/en.json, ru.json)", "Localization Snippet (lang/en.json, ru.json)")));
        JPanel langBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        JButton genLangBtn = new JButton(I18n.pick("Сгенерировать ключи локализации", "Suggest Lang Keys"));
        JButton copyLangBtn = new JButton(I18n.pick("Копировать сниппет", "Copy Snippet"));
        langBtns.add(genLangBtn);
        langBtns.add(copyLangBtn);
        langPanel.add(langBtns, BorderLayout.NORTH);
        hlLangPreviewArea.setEditable(false);
        JScrollPane langScroll = new JScrollPane(hlLangPreviewArea);
        langScroll.setPreferredSize(new Dimension(380, 120));
        langPanel.add(langScroll, BorderLayout.CENTER);
        left.add(langPanel, BorderLayout.SOUTH);

        handbookLoreEditorPanel = left;

        // Right: Live JSON
        JPanel right = buildLiveJsonPanel(hlJsonArea, () -> applyJsonToDoc(
                hlJsonArea,
                json -> handbookLoreDoc.replaceFromJson(json),
                this::populateHandbookLoreUi,
                hlStatusLabel
        ));

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, right);
        split.setResizeWeight(0.58);
        root.add(split, BorderLayout.CENTER);

        // Listeners
        hlFileCombo.addActionListener(e -> {
            if (loadingHandbookLore) return;
            Object sel = hlFileCombo.getSelectedItem();
            if (sel instanceof FileItem fi && fi.path() != null) {
                openFile(fi.path());
            }
        });

        newGuideBtn.addActionListener(e -> {
            String modId = currentModId();
            handbookLoreDoc = HandbookLoreDocument.createHandbookGuide(modId, "guide");
            hlFileNameField.setText("01-guide");
            populateHandbookLoreUi();
            setStatus(hlStatusLabel, I18n.pick("Создан шаблон гайда", "Handbook guide preset created"), STATUS_OK);
        });

        newLoreBtn.addActionListener(e -> {
            String modId = currentModId();
            handbookLoreDoc = HandbookLoreDocument.createLoreScroll(modId, "chronicle", "villager");
            hlFileNameField.setText("chronicle");
            populateHandbookLoreUi();
            setStatus(hlStatusLabel, I18n.pick("Создан шаблон свитка лора", "Lore scroll preset created"), STATUS_OK);
        });

        hlKindCombo.addActionListener(e -> {
            if (loadingHandbookLore) return;
            HandbookLoreDocument.Kind chosen = hlKindCombo.getSelectedIndex() == 1
                    ? HandbookLoreDocument.Kind.LORE
                    : HandbookLoreDocument.Kind.HANDBOOK;
            if (handbookLoreDoc.getKind() != chosen) {
                handbookLoreDoc = chosen == HandbookLoreDocument.Kind.LORE
                        ? HandbookLoreDocument.createLoreScroll(currentModId(), sanitizeStem(hlFileNameField.getText(), "chronicle"), "villager")
                        : HandbookLoreDocument.createHandbookGuide(currentModId(), sanitizeStem(hlFileNameField.getText(), "guide"));
                populateHandbookLoreUi();
            }
        });

        SimpleDocListener hbDocListener = SimpleDocListener.of(this::syncHandbookLoreFromUi);
        hbPageCodeField.getDocument().addDocumentListener(hbDocListener);
        hbTitleField.getDocument().addDocumentListener(hbDocListener);
        hbTextField.getDocument().addDocumentListener(hbDocListener);
        hbCategoryCodeField.getDocument().addDocumentListener(hbDocListener);
        hbSortOrderField.getDocument().addDocumentListener(hbDocListener);
        loreCodeField.getDocument().addDocumentListener(hbDocListener);
        loreCategoryField.getDocument().addDocumentListener(hbDocListener);
        loreTitleField.getDocument().addDocumentListener(hbDocListener);

        lorePiecesList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                String sel = lorePiecesList.getSelectedValue();
                if (sel != null) {
                    lorePieceInputField.setText(sel);
                }
            }
        });

        addPieceBtn.addActionListener(e -> {
            String key = lorePieceInputField.getText().trim();
            if (key.isEmpty()) {
                String base = handbookLoreDoc.getCode().isBlank() ? "scroll" : handbookLoreDoc.getCode();
                key = currentModId() + ":lore-" + base + "-piece" + (handbookLoreDoc.getPieces().size() + 1);
            }
            handbookLoreDoc.addPiece(key);
            lorePieceInputField.setText("");
            populateHandbookLoreUi();
        });

        updPieceBtn.addActionListener(e -> {
            int idx = lorePiecesList.getSelectedIndex();
            if (idx < 0) return;
            handbookLoreDoc.updatePiece(idx, lorePieceInputField.getText().trim());
            populateHandbookLoreUi();
            if (idx < lorePiecesModel.size()) {
                lorePiecesList.setSelectedIndex(idx);
            }
        });

        upPieceBtn.addActionListener(e -> {
            int idx = lorePiecesList.getSelectedIndex();
            if (idx > 0) {
                handbookLoreDoc.movePiece(idx, idx - 1);
                populateHandbookLoreUi();
                lorePiecesList.setSelectedIndex(idx - 1);
            }
        });

        downPieceBtn.addActionListener(e -> {
            int idx = lorePiecesList.getSelectedIndex();
            if (idx >= 0 && idx < lorePiecesModel.size() - 1) {
                handbookLoreDoc.movePiece(idx, idx + 1);
                populateHandbookLoreUi();
                lorePiecesList.setSelectedIndex(idx + 1);
            }
        });

        remPieceBtn.addActionListener(e -> {
            int idx = lorePiecesList.getSelectedIndex();
            if (idx >= 0) {
                handbookLoreDoc.removePiece(idx);
                populateHandbookLoreUi();
            }
        });

        genLangBtn.addActionListener(e -> updateLangSnippetPreview());
        copyLangBtn.addActionListener(e -> {
            updateLangSnippetPreview();
            String text = hlLangPreviewArea.getText();
            if (!text.isBlank()) {
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
                setStatus(hlStatusLabel, I18n.pick("Сниппет скопирован в буфер", "Snippet copied to clipboard"), STATUS_OK);
            }
        });

        hlSaveBtn.addActionListener(e -> saveHandbookLoreAsync());

        return root;
    }

    private void populateHandbookLoreUi() {
        loadingHandbookLore = true;
        try {
            boolean isLore = handbookLoreDoc.getKind() == HandbookLoreDocument.Kind.LORE;
            hlKindCombo.setSelectedIndex(isLore ? 1 : 0);
            hlCardLayout.show(hlModeCards, handbookLoreDoc.getKind().name());

            hbPageCodeField.setText(handbookLoreDoc.getPageCode());
            hbTitleField.setText(handbookLoreDoc.getTitle());
            hbTextField.setText(handbookLoreDoc.getText());
            hbCategoryCodeField.setText(handbookLoreDoc.getCategoryCode());
            Integer sortOrder = handbookLoreDoc.getSortOrder();
            hbSortOrderField.setText(sortOrder != null ? String.valueOf(sortOrder) : "");

            loreCodeField.setText(handbookLoreDoc.getCode());
            loreCategoryField.setText(handbookLoreDoc.getCategory());
            loreTitleField.setText(handbookLoreDoc.getTitle());
            lorePiecesModel.clear();
            for (String p : handbookLoreDoc.getPieces()) {
                lorePiecesModel.addElement(p);
            }

            hlJsonArea.setText(handbookLoreDoc.toPrettyJson());
            hlJsonArea.setCaretPosition(0);
            updateLangSnippetPreview();
        } finally {
            loadingHandbookLore = false;
        }
    }

    private void syncHandbookLoreFromUi() {
        if (loadingHandbookLore) return;
        if (handbookLoreDoc.getKind() == HandbookLoreDocument.Kind.HANDBOOK) {
            handbookLoreDoc.setPageCode(hbPageCodeField.getText());
            handbookLoreDoc.setTitle(hbTitleField.getText());
            handbookLoreDoc.setText(hbTextField.getText());
            handbookLoreDoc.setCategoryCode(hbCategoryCodeField.getText());
            String sortRaw = hbSortOrderField.getText().trim();
            if (sortRaw.isEmpty()) {
                handbookLoreDoc.setSortOrder(null);
            } else {
                try {
                    handbookLoreDoc.setSortOrder(Integer.parseInt(sortRaw));
                } catch (NumberFormatException ignored) {
                }
            }
        } else {
            handbookLoreDoc.setCode(loreCodeField.getText());
            handbookLoreDoc.setCategory(loreCategoryField.getText());
            handbookLoreDoc.setTitle(loreTitleField.getText());
        }
        hlJsonArea.setText(handbookLoreDoc.toPrettyJson());
        hlJsonArea.setCaretPosition(0);
        updateLangSnippetPreview();
    }

    private void updateLangSnippetPreview() {
        Map<String, String> suggested = handbookLoreDoc.suggestLangEntries();
        JsonObject snippet = new JsonObject();
        for (Map.Entry<String, String> entry : suggested.entrySet()) {
            snippet.addProperty(entry.getKey(), entry.getValue());
        }
        hlLangPreviewArea.setText(VsJson.formatPretty(snippet));
        hlLangPreviewArea.setCaretPosition(0);
    }

    private void saveHandbookLoreAsync() {
        ModWorkspace ws = resolveWorkspace();
        if (ws == null) {
            showError(I18n.pick("Сначала откройте или создайте мод.", "Open or create a mod workspace first."));
            return;
        }
        String subDir = handbookLoreDoc.getKind() == HandbookLoreDocument.Kind.LORE ? "lore" : "handbook";
        Path target;
        try {
            target = resolveJsonTarget(ws.getAssetsDomainDir().resolve("config").resolve(subDir), hlFileNameField.getText());
        } catch (IllegalArgumentException ex) {
            showError(ex.getMessage());
            return;
        }
        String payload = handbookLoreDoc.toPrettyJson() + System.lineSeparator();
        saveTextAsync(target, payload, hlSaveBtn, hlStatusLabel, () -> handbookLoreDoc.setFilePath(target));
    }

    // =========================================================================
    // Sub-Tab 1: Trade Lists
    // =========================================================================

    private JPanel buildTradeListPanel() {
        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        top.add(new JLabel(I18n.pick("Файл:", "File:")));
        tradeFileCombo.setPreferredSize(new Dimension(190, 26));
        top.add(tradeFileCombo);

        JButton traderPresetBtn = new JButton(I18n.pick("Пресет: Торговец", "Preset: Trader"));
        JButton villagerPresetBtn = new JButton(I18n.pick("Пресет: Житель", "Preset: Villager"));
        top.add(traderPresetBtn);
        top.add(villagerPresetBtn);

        top.add(Box.createHorizontalStrut(6));
        top.add(new JLabel(I18n.pick("Имя:", "Name:")));
        top.add(tradeFileNameField);
        top.add(new JLabel(".json"));

        VsTheme.styleAccentButton(tradeSaveBtn);
        top.add(tradeSaveBtn);
        top.add(tradeStatusLabel);
        root.add(top, BorderLayout.NORTH);

        // Left editor
        JPanel left = new JPanel(new BorderLayout(6, 6));

        // Money & side header
        JPanel header = new JPanel(new GridBagLayout());
        header.setBorder(BorderFactory.createTitledBorder(I18n.pick("Капитал и раздел торговли", "Trader Money & Section")));
        GridBagConstraints hg = gbc();
        addFormRow(header, hg, 0, "money.avg:", tradeMoneyAvgSpinner, "money.var:", tradeMoneyVarSpinner);

        ButtonGroup sideGroup = new ButtonGroup();
        sideGroup.add(tradeSellingRadio);
        sideGroup.add(tradeBuyingRadio);
        JPanel sideRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        sideRow.add(tradeSellingRadio);
        sideRow.add(tradeBuyingRadio);
        sideRow.add(Box.createHorizontalStrut(12));
        sideRow.add(new JLabel("maxItems:"));
        sideRow.add(tradeMaxItemsSpinner);
        hg.gridy = 1;
        hg.gridx = 0;
        hg.gridwidth = 4;
        hg.weightx = 1.0;
        header.add(sideRow, hg);
        left.add(header, BorderLayout.NORTH);

        // Table of trade items
        JPanel tablePanel = new JPanel(new BorderLayout(4, 4));
        tablePanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Список товаров (list)", "Trade Items (list)")));
        tradeTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tradeTable.setRowHeight(22);
        JScrollPane tableScroll = new JScrollPane(tradeTable);
        tableScroll.setPreferredSize(new Dimension(480, 180));
        tablePanel.add(tableScroll, BorderLayout.CENTER);

        JPanel tableBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 3));
        JButton addBtn = new JButton(I18n.pick("+ Добавить товар", "+ Add Item"));
        JButton updBtn = new JButton(I18n.pick("Обновить выбранный", "Update Selected"));
        JButton upBtn = new JButton("↑");
        JButton downBtn = new JButton("↓");
        JButton remBtn = new JButton(I18n.pick("Удалить", "Remove"));
        tableBtns.add(addBtn);
        tableBtns.add(updBtn);
        tableBtns.add(upBtn);
        tableBtns.add(downBtn);
        tableBtns.add(remBtn);
        tablePanel.add(tableBtns, BorderLayout.SOUTH);
        left.add(tablePanel, BorderLayout.CENTER);

        // Item editor form
        JPanel itemForm = new JPanel(new BorderLayout(4, 4));
        itemForm.setBorder(BorderFactory.createTitledBorder(I18n.pick("Редактор товара", "Trade Item Editor")));
        JPanel fields = new JPanel(new GridBagLayout());
        GridBagConstraints ig = gbc();
        addFormRow(fields, ig, 0, "code:", tradeItemCodeField, "type:", tradeItemTypeCombo);
        addFormRow(fields, ig, 1, "stacksize:", tradeItemStackSpinner, "stock.avg:", tradeItemStockAvgSpinner);
        addFormRow(fields, ig, 2, "stock.var:", tradeItemStockVarSpinner, "price.avg:", tradeItemPriceAvgSpinner);
        addFormRowSingle(fields, ig, 3, "price.var:", tradeItemPriceVarSpinner);
        itemForm.add(fields, BorderLayout.NORTH);

        JPanel attrsPanel = new JPanel(new BorderLayout(2, 2));
        attrsPanel.add(new JLabel(I18n.pick("attributes JSON (опционально):", "attributes JSON (optional):")), BorderLayout.NORTH);
        JScrollPane attrsScroll = new JScrollPane(tradeItemAttrsArea);
        attrsScroll.setPreferredSize(new Dimension(420, 72));
        attrsPanel.add(attrsScroll, BorderLayout.CENTER);
        itemForm.add(attrsPanel, BorderLayout.CENTER);
        left.add(itemForm, BorderLayout.SOUTH);

        tradeListEditorPanel = left;

        // Autocomplete on trade item code
        AssetAutoComplete.attach(tradeItemCodeField, false, entry -> {
            if (entry != null) {
                tradeItemTypeCombo.setSelectedItem("block".equalsIgnoreCase(entry.type()) ? "block" : "item");
                notifyExternalAsset(entry);
            }
        });

        // Right: Live JSON
        JPanel right = buildLiveJsonPanel(tradeJsonArea, () -> applyJsonToDoc(
                tradeJsonArea,
                json -> tradeDoc.replaceFromJson(json),
                this::populateTradeUi,
                tradeStatusLabel
        ));

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, right);
        split.setResizeWeight(0.6);
        root.add(split, BorderLayout.CENTER);

        // Listeners
        tradeFileCombo.addActionListener(e -> {
            if (loadingTrade) return;
            Object sel = tradeFileCombo.getSelectedItem();
            if (sel instanceof FileItem fi && fi.path() != null) {
                openFile(fi.path());
            }
        });

        traderPresetBtn.addActionListener(e -> {
            tradeDoc = TradeListDocument.createTraderPreset();
            tradeFileNameField.setText("trader-custom");
            populateTradeUi();
            setStatus(tradeStatusLabel, I18n.pick("Загружен пресет торговца", "Trader preset loaded"), STATUS_OK);
        });

        villagerPresetBtn.addActionListener(e -> {
            tradeDoc = TradeListDocument.createVillagerPreset();
            tradeFileNameField.setText("villager-custom");
            populateTradeUi();
            setStatus(tradeStatusLabel, I18n.pick("Загружен пресет жителя", "Villager preset loaded"), STATUS_OK);
        });

        tradeMoneyAvgSpinner.addChangeListener(e -> {
            if (loadingTrade) return;
            tradeDoc.setMoneyAvg(((Number) tradeMoneyAvgSpinner.getValue()).doubleValue());
            refreshTradeJsonOnly();
        });
        tradeMoneyVarSpinner.addChangeListener(e -> {
            if (loadingTrade) return;
            tradeDoc.setMoneyVar(((Number) tradeMoneyVarSpinner.getValue()).doubleValue());
            refreshTradeJsonOnly();
        });

        tradeSellingRadio.addActionListener(e -> {
            activeTradeSide = TradeListDocument.Side.SELLING;
            populateTradeUi();
        });
        tradeBuyingRadio.addActionListener(e -> {
            activeTradeSide = TradeListDocument.Side.BUYING;
            populateTradeUi();
        });

        tradeMaxItemsSpinner.addChangeListener(e -> {
            if (loadingTrade) return;
            tradeDoc.setMaxItems(activeTradeSide, ((Number) tradeMaxItemsSpinner.getValue()).intValue());
            refreshTradeJsonOnly();
        });

        tradeTable.getSelectionModel().addListSelectionListener(e -> {
            if (e.getValueIsAdjusting() || loadingTrade) return;
            int row = tradeTable.getSelectedRow();
            List<TradeListDocument.TradeItem> items = tradeDoc.getItems(activeTradeSide);
            if (row >= 0 && row < items.size()) {
                loadTradeItemIntoForm(items.get(row));
            }
        });

        addBtn.addActionListener(e -> {
            TradeListDocument.TradeItem item = readTradeItemFromForm();
            if (item == null) return;
            try {
                tradeDoc.addItem(activeTradeSide, item);
                populateTradeUi();
                int last = tradeTableModel.getRowCount() - 1;
                if (last >= 0) {
                    tradeTable.setRowSelectionInterval(last, last);
                }
            } catch (Exception ex) {
                showError(I18n.pick("Ошибка в attributes JSON: ", "Invalid attributes JSON: ") + ex.getMessage());
            }
        });

        updBtn.addActionListener(e -> {
            int row = tradeTable.getSelectedRow();
            if (row < 0) {
                showError(I18n.pick("Выберите товар в таблице для обновления.", "Select a trade item row to update."));
                return;
            }
            TradeListDocument.TradeItem item = readTradeItemFromForm();
            if (item == null) return;
            try {
                tradeDoc.updateItem(activeTradeSide, row, item);
                populateTradeUi();
                if (row < tradeTableModel.getRowCount()) {
                    tradeTable.setRowSelectionInterval(row, row);
                }
            } catch (Exception ex) {
                showError(I18n.pick("Ошибка в attributes JSON: ", "Invalid attributes JSON: ") + ex.getMessage());
            }
        });

        upBtn.addActionListener(e -> {
            int row = tradeTable.getSelectedRow();
            if (row > 0) {
                tradeDoc.moveItem(activeTradeSide, row, row - 1);
                populateTradeUi();
                tradeTable.setRowSelectionInterval(row - 1, row - 1);
            }
        });

        downBtn.addActionListener(e -> {
            int row = tradeTable.getSelectedRow();
            if (row >= 0 && row < tradeTableModel.getRowCount() - 1) {
                tradeDoc.moveItem(activeTradeSide, row, row + 1);
                populateTradeUi();
                tradeTable.setRowSelectionInterval(row + 1, row + 1);
            }
        });

        remBtn.addActionListener(e -> {
            int row = tradeTable.getSelectedRow();
            if (row >= 0) {
                tradeDoc.removeItem(activeTradeSide, row);
                populateTradeUi();
            }
        });

        tradeSaveBtn.addActionListener(e -> saveTradeListAsync());

        return root;
    }

    private void populateTradeUi() {
        loadingTrade = true;
        try {
            tradeMoneyAvgSpinner.setValue(tradeDoc.getMoneyAvg());
            tradeMoneyVarSpinner.setValue(tradeDoc.getMoneyVar());
            tradeSellingRadio.setSelected(activeTradeSide == TradeListDocument.Side.SELLING);
            tradeBuyingRadio.setSelected(activeTradeSide == TradeListDocument.Side.BUYING);
            tradeMaxItemsSpinner.setValue(tradeDoc.getMaxItems(activeTradeSide));

            tradeTableModel.setRowCount(0);
            List<TradeListDocument.TradeItem> items = tradeDoc.getItems(activeTradeSide);
            for (int i = 0; i < items.size(); i++) {
                TradeListDocument.TradeItem it = items.get(i);
                tradeTableModel.addRow(new Object[]{
                        i + 1,
                        it.code(),
                        it.type(),
                        it.stacksize(),
                        it.stockAvg() + " ± " + it.stockVar(),
                        it.priceAvg() + " ± " + it.priceVar(),
                        it.attributesJson().isBlank() ? "" : "{...}"
                });
            }
            if (!items.isEmpty()) {
                tradeTable.setRowSelectionInterval(0, 0);
                loadTradeItemIntoForm(items.get(0));
            } else {
                clearTradeItemForm();
            }
            refreshTradeJsonOnly();
        } finally {
            loadingTrade = false;
        }
    }

    private void clearTradeItemForm() {
        tradeItemCodeField.setText("");
        tradeItemTypeCombo.setSelectedItem("item");
        tradeItemStackSpinner.setValue(1);
        tradeItemStockAvgSpinner.setValue(4.0);
        tradeItemStockVarSpinner.setValue(1.0);
        tradeItemPriceAvgSpinner.setValue(4.0);
        tradeItemPriceVarSpinner.setValue(1.0);
        tradeItemAttrsArea.setText("");
    }

    private void loadTradeItemIntoForm(TradeListDocument.TradeItem it) {
        tradeItemCodeField.setText(it.code());
        tradeItemTypeCombo.setSelectedItem("block".equalsIgnoreCase(it.type()) ? "block" : "item");
        tradeItemStackSpinner.setValue(Math.max(1, it.stacksize()));
        tradeItemStockAvgSpinner.setValue(it.stockAvg());
        tradeItemStockVarSpinner.setValue(it.stockVar());
        tradeItemPriceAvgSpinner.setValue(it.priceAvg());
        tradeItemPriceVarSpinner.setValue(it.priceVar());
        tradeItemAttrsArea.setText(it.attributesJson());
        tradeItemAttrsArea.setCaretPosition(0);
    }

    private TradeListDocument.TradeItem readTradeItemFromForm() {
        String code = tradeItemCodeField.getText().trim();
        if (code.isEmpty()) {
            showError(I18n.pick("Укажите код предмета или блока (code).", "Please enter an item or block code."));
            return null;
        }
        String type = String.valueOf(tradeItemTypeCombo.getSelectedItem());
        int stack = ((Number) tradeItemStackSpinner.getValue()).intValue();
        double sAvg = ((Number) tradeItemStockAvgSpinner.getValue()).doubleValue();
        double sVar = ((Number) tradeItemStockVarSpinner.getValue()).doubleValue();
        double pAvg = ((Number) tradeItemPriceAvgSpinner.getValue()).doubleValue();
        double pVar = ((Number) tradeItemPriceVarSpinner.getValue()).doubleValue();
        String attrs = tradeItemAttrsArea.getText().trim();
        return new TradeListDocument.TradeItem(code, type, stack, sAvg, sVar, pAvg, pVar, attrs);
    }

    private void refreshTradeJsonOnly() {
        tradeJsonArea.setText(tradeDoc.toPrettyJson());
        tradeJsonArea.setCaretPosition(0);
    }

    private void saveTradeListAsync() {
        ModWorkspace ws = resolveWorkspace();
        if (ws == null) {
            showError(I18n.pick("Сначала откройте или создайте мод.", "Open or create a mod workspace first."));
            return;
        }
        Path target;
        try {
            target = resolveJsonTarget(ws.getAssetsDomainDir().resolve("config").resolve("tradelists"), tradeFileNameField.getText());
        } catch (IllegalArgumentException ex) {
            showError(ex.getMessage());
            return;
        }
        String payload = tradeDoc.toPrettyJson() + System.lineSeparator();
        saveTextAsync(target, payload, tradeSaveBtn, tradeStatusLabel, () -> tradeDoc.setFilePath(target));
    }

    // =========================================================================
    // Sub-Tab 2: Dialogues
    // =========================================================================

    private JPanel buildDialoguePanel() {
        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        top.add(new JLabel(I18n.pick("Файл:", "File:")));
        dlgFileCombo.setPreferredSize(new Dimension(190, 26));
        top.add(dlgFileCombo);

        JButton presetBtn = new JButton(I18n.pick("Пресет: Торговец", "Preset: Trader Dialogue"));
        top.add(presetBtn);

        top.add(Box.createHorizontalStrut(6));
        top.add(new JLabel(I18n.pick("Имя:", "Name:")));
        top.add(dlgFileNameField);
        top.add(new JLabel(".json"));

        VsTheme.styleAccentButton(dlgSaveBtn);
        top.add(dlgSaveBtn);
        top.add(dlgStatusLabel);
        root.add(top, BorderLayout.NORTH);

        // Left editor
        JPanel left = new JPanel(new BorderLayout(6, 6));

        // Top of left: components list + controls + jump validator
        JPanel compsPanel = new JPanel(new BorderLayout(4, 4));
        compsPanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Узлы диалога (components)", "Dialogue Nodes (components)")));
        dlgCompTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        dlgCompTable.setRowHeight(21);
        JScrollPane compScroll = new JScrollPane(dlgCompTable);
        compScroll.setPreferredSize(new Dimension(480, 130));
        compsPanel.add(compScroll, BorderLayout.CENTER);

        JPanel compBottom = new JPanel(new BorderLayout(4, 2));
        JPanel compBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 2));
        JButton addTalkBtn = new JButton("+ Talk");
        JButton addCondBtn = new JButton("+ Condition");
        JButton addTrigBtn = new JButton("+ Trigger");
        JButton upCompBtn = new JButton("↑");
        JButton downCompBtn = new JButton("↓");
        JButton remCompBtn = new JButton(I18n.pick("Удалить", "Remove"));
        compBtns.add(addTalkBtn);
        compBtns.add(addCondBtn);
        compBtns.add(addTrigBtn);
        compBtns.add(upCompBtn);
        compBtns.add(downCompBtn);
        compBtns.add(remCompBtn);
        compBottom.add(compBtns, BorderLayout.NORTH);
        dlgJumpValidationLabel.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
        compBottom.add(dlgJumpValidationLabel, BorderLayout.SOUTH);
        compsPanel.add(compBottom, BorderLayout.SOUTH);
        left.add(compsPanel, BorderLayout.NORTH);

        // Center of left: scrollable component detail + lines
        JPanel detailContainer = new JPanel();
        detailContainer.setLayout(new BoxLayout(detailContainer, BoxLayout.Y_AXIS));

        JPanel compForm = new JPanel(new GridBagLayout());
        compForm.setBorder(BorderFactory.createTitledBorder(I18n.pick("Параметры выбранного узла", "Selected Node Properties")));
        dlgTypeCombo.setEditable(true);
        dlgTriggerCombo.setEditable(true);
        GridBagConstraints cg = gbc();
        addFormRow(compForm, cg, 0, "code:", dlgCodeField, "owner:", dlgOwnerField);
        addFormRow(compForm, cg, 1, "type:", dlgTypeCombo, "jumpTo:", dlgJumpToField);
        addFormRow(compForm, cg, 2, "trigger:", dlgTriggerCombo, "sound:", dlgSoundField);
        addFormRow(compForm, cg, 3, "variable:", dlgVariableField, "isValue:", dlgIsValueField);
        addFormRow(compForm, cg, 4, "isNotValue:", dlgIsNotValueField, "thenJumpTo:", dlgThenJumpField);
        addFormRowSingle(compForm, cg, 5, "elseJumpTo:", dlgElseJumpField);

        // Quick asset insert row (AssetAutoComplete)
        JPanel quickAssetRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        quickAssetRow.add(new JLabel(I18n.pick("Быстрая вставка предмета:", "Quick Item Insert:")));
        quickAssetRow.add(dlgQuickAssetField);
        JButton insertGiveBtn = new JButton("giveitemstack");
        JButton insertTakeBtn = new JButton("takefrominventory");
        quickAssetRow.add(insertGiveBtn);
        quickAssetRow.add(insertTakeBtn);
        cg.gridy = 6;
        cg.gridx = 0;
        cg.gridwidth = 4;
        cg.weightx = 1.0;
        compForm.add(quickAssetRow, cg);

        JButton applyCompBtn = new JButton(I18n.pick("Применить поля узла", "Apply Node Fields"));
        cg.gridy = 7;
        cg.gridx = 0;
        cg.gridwidth = 4;
        cg.fill = GridBagConstraints.NONE;
        cg.anchor = GridBagConstraints.EAST;
        compForm.add(applyCompBtn, cg);
        detailContainer.add(compForm);
        detailContainer.add(Box.createVerticalStrut(4));

        // setVariables & triggerdata JSON boxes side by side
        JPanel jsonBoxes = new JPanel(new GridLayout(1, 2, 6, 0));
        JPanel setVarsPanel = new JPanel(new BorderLayout(2, 2));
        setVarsPanel.setBorder(BorderFactory.createTitledBorder("setVariables (JSON)"));
        JScrollPane svScroll = new JScrollPane(dlgSetVarsArea);
        svScroll.setPreferredSize(new Dimension(220, 72));
        setVarsPanel.add(svScroll, BorderLayout.CENTER);

        JPanel trigDataPanel = new JPanel(new BorderLayout(2, 2));
        trigDataPanel.setBorder(BorderFactory.createTitledBorder("triggerdata (JSON)"));
        JScrollPane tdScroll = new JScrollPane(dlgTriggerDataArea);
        tdScroll.setPreferredSize(new Dimension(220, 72));
        trigDataPanel.add(tdScroll, BorderLayout.CENTER);
        jsonBoxes.add(setVarsPanel);
        jsonBoxes.add(trigDataPanel);
        detailContainer.add(jsonBoxes);
        detailContainer.add(Box.createVerticalStrut(4));

        // Dialogue text lines section
        JPanel linesPanel = new JPanel(new BorderLayout(4, 4));
        linesPanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Реплики и варианты ответа (text[])", "Dialogue Lines & Choices (text[])")));
        dlgLinesTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        dlgLinesTable.setRowHeight(21);
        JScrollPane linesScroll = new JScrollPane(dlgLinesTable);
        linesScroll.setPreferredSize(new Dimension(460, 100));
        linesPanel.add(linesScroll, BorderLayout.CENTER);

        JPanel lineEditor = new JPanel(new GridBagLayout());
        GridBagConstraints lg = gbc();
        addFormRowSingle(lineEditor, lg, 0, "value:", dlgLineValueField);
        addFormRow(lineEditor, lg, 1, "jumpTo:", dlgLineJumpField, "condition JSON:", dlgLineConditionField);
        JPanel lineBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 2));
        JButton addLineBtn = new JButton(I18n.pick("+ Реплика", "+ Add Line"));
        JButton updLineBtn = new JButton(I18n.pick("Обновить", "Update Line"));
        JButton upLineBtn = new JButton("↑");
        JButton downLineBtn = new JButton("↓");
        JButton remLineBtn = new JButton(I18n.pick("Удалить", "Remove Line"));
        lineBtns.add(addLineBtn);
        lineBtns.add(updLineBtn);
        lineBtns.add(upLineBtn);
        lineBtns.add(downLineBtn);
        lineBtns.add(remLineBtn);
        lg.gridy = 2;
        lg.gridx = 0;
        lg.gridwidth = 4;
        lg.weightx = 1.0;
        lineEditor.add(lineBtns, lg);
        linesPanel.add(lineEditor, BorderLayout.SOUTH);
        detailContainer.add(linesPanel);

        JScrollPane detailScroll = new JScrollPane(detailContainer);
        detailScroll.getVerticalScrollBar().setUnitIncrement(14);
        left.add(detailScroll, BorderLayout.CENTER);
        dialogueEditorPanel = left;

        // Autocomplete on quick asset field in Dialogue
        AssetAutoComplete.attach(dlgQuickAssetField, false, entry -> {
            if (entry != null) {
                lastDialoguePickedAssetType = "block".equalsIgnoreCase(entry.type()) ? "block" : "item";
                notifyExternalAsset(entry);
            }
        });

        // Right: Live JSON
        JPanel right = buildLiveJsonPanel(dlgJsonArea, () -> applyJsonToDoc(
                dlgJsonArea,
                json -> dialogueDoc.replaceFromJson(json),
                this::populateDialogueUi,
                dlgStatusLabel
        ));

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, right);
        split.setResizeWeight(0.62);
        root.add(split, BorderLayout.CENTER);

        // Listeners
        dlgFileCombo.addActionListener(e -> {
            if (loadingDialogue) return;
            Object sel = dlgFileCombo.getSelectedItem();
            if (sel instanceof FileItem fi && fi.path() != null) {
                openFile(fi.path());
            }
        });

        presetBtn.addActionListener(e -> {
            dialogueDoc = DialogueActivityDocument.createTraderDialogue("trader");
            dlgFileNameField.setText("custom-trader");
            populateDialogueUi();
            setStatus(dlgStatusLabel, I18n.pick("Загружен пресет диалога", "Trader dialogue preset loaded"), STATUS_OK);
        });

        dlgCompTable.getSelectionModel().addListSelectionListener(e -> {
            if (e.getValueIsAdjusting() || loadingDialogue) return;
            loadSelectedDialogueComponent();
        });

        addTalkBtn.addActionListener(e -> {
            int idx = dialogueDoc.addTalkComponent("node" + (dialogueDoc.getComponentCount() + 1), "trader", "Hello traveler!", "");
            populateDialogueUi(idx);
        });

        addCondBtn.addActionListener(e -> {
            int idx = dialogueDoc.addConditionComponent("cond" + (dialogueDoc.getComponentCount() + 1), "trader", "entity.flag", "true", "main", "main");
            populateDialogueUi(idx);
        });

        addTrigBtn.addActionListener(e -> {
            int idx = dialogueDoc.addTriggerComponent("trigger" + (dialogueDoc.getComponentCount() + 1), "trader", "opentrade", "");
            populateDialogueUi(idx);
        });

        upCompBtn.addActionListener(e -> {
            int row = dlgCompTable.getSelectedRow();
            if (row > 0) {
                dialogueDoc.moveComponent(row, row - 1);
                populateDialogueUi(row - 1);
            }
        });

        downCompBtn.addActionListener(e -> {
            int row = dlgCompTable.getSelectedRow();
            if (row >= 0 && row < dialogueDoc.getComponentCount() - 1) {
                dialogueDoc.moveComponent(row, row + 1);
                populateDialogueUi(row + 1);
            }
        });

        remCompBtn.addActionListener(e -> {
            int row = dlgCompTable.getSelectedRow();
            if (row >= 0) {
                dialogueDoc.removeComponent(row);
                populateDialogueUi(Math.max(0, row - 1));
            }
        });

        insertGiveBtn.addActionListener(e -> applyDialogueQuickItemTrigger("giveitemstack"));
        insertTakeBtn.addActionListener(e -> applyDialogueQuickItemTrigger("takefrominventory"));
        applyCompBtn.addActionListener(e -> commitSelectedDialogueComponent());

        dlgLinesTable.getSelectionModel().addListSelectionListener(e -> {
            if (e.getValueIsAdjusting() || loadingDialogueLine) return;
            int compIdx = dlgCompTable.getSelectedRow();
            int lineIdx = dlgLinesTable.getSelectedRow();
            if (compIdx < 0 || lineIdx < 0) return;
            List<DialogueActivityDocument.DialogueLine> lines = dialogueDoc.getDialogueLines(compIdx);
            if (lineIdx < lines.size()) {
                DialogueActivityDocument.DialogueLine line = lines.get(lineIdx);
                dlgLineValueField.setText(line.value());
                dlgLineJumpField.setText(line.jumpTo());
                dlgLineConditionField.setText(line.conditionJson().replace('\n', ' ').replaceAll("\\s+", " ").trim());
            }
        });

        addLineBtn.addActionListener(e -> {
            int compIdx = dlgCompTable.getSelectedRow();
            if (compIdx < 0) return;
            try {
                dialogueDoc.addDialogueLine(compIdx, new DialogueActivityDocument.DialogueLine(
                        dlgLineValueField.getText(),
                        dlgLineJumpField.getText(),
                        dlgLineConditionField.getText(),
                        ""
                ));
                populateDialogueUi(compIdx);
            } catch (Exception ex) {
                showError(I18n.pick("Ошибка в condition JSON реплики: ", "Invalid line condition JSON: ") + ex.getMessage());
            }
        });

        updLineBtn.addActionListener(e -> {
            int compIdx = dlgCompTable.getSelectedRow();
            int lineIdx = dlgLinesTable.getSelectedRow();
            if (compIdx < 0 || lineIdx < 0) return;
            List<DialogueActivityDocument.DialogueLine> existing = dialogueDoc.getDialogueLines(compIdx);
            String existingConditions = lineIdx < existing.size() ? existing.get(lineIdx).conditionsJson() : "";
            try {
                dialogueDoc.updateDialogueLine(compIdx, lineIdx, new DialogueActivityDocument.DialogueLine(
                        dlgLineValueField.getText(),
                        dlgLineJumpField.getText(),
                        dlgLineConditionField.getText(),
                        existingConditions
                ));
                populateDialogueUi(compIdx);
                if (lineIdx < dlgLinesTableModel.getRowCount()) {
                    dlgLinesTable.setRowSelectionInterval(lineIdx, lineIdx);
                }
            } catch (Exception ex) {
                showError(I18n.pick("Ошибка в condition JSON реплики: ", "Invalid line condition JSON: ") + ex.getMessage());
            }
        });

        upLineBtn.addActionListener(e -> {
            int compIdx = dlgCompTable.getSelectedRow();
            int lineIdx = dlgLinesTable.getSelectedRow();
            if (compIdx >= 0 && lineIdx > 0) {
                dialogueDoc.moveDialogueLine(compIdx, lineIdx, lineIdx - 1);
                populateDialogueUi(compIdx);
                dlgLinesTable.setRowSelectionInterval(lineIdx - 1, lineIdx - 1);
            }
        });

        downLineBtn.addActionListener(e -> {
            int compIdx = dlgCompTable.getSelectedRow();
            int lineIdx = dlgLinesTable.getSelectedRow();
            if (compIdx >= 0 && lineIdx >= 0 && lineIdx < dlgLinesTableModel.getRowCount() - 1) {
                dialogueDoc.moveDialogueLine(compIdx, lineIdx, lineIdx + 1);
                populateDialogueUi(compIdx);
                dlgLinesTable.setRowSelectionInterval(lineIdx + 1, lineIdx + 1);
            }
        });

        remLineBtn.addActionListener(e -> {
            int compIdx = dlgCompTable.getSelectedRow();
            int lineIdx = dlgLinesTable.getSelectedRow();
            if (compIdx >= 0 && lineIdx >= 0) {
                dialogueDoc.removeDialogueLine(compIdx, lineIdx);
                populateDialogueUi(compIdx);
            }
        });

        dlgSaveBtn.addActionListener(e -> saveDialogueAsync());

        return root;
    }

    private void populateDialogueUi() {
        populateDialogueUi(Math.max(0, dlgCompTable.getSelectedRow()));
    }

    private void populateDialogueUi(int selectIndex) {
        loadingDialogue = true;
        try {
            dlgCompTableModel.setRowCount(0);
            List<DialogueActivityDocument.DialogueComponentSummary> comps = dialogueDoc.getComponents();
            for (DialogueActivityDocument.DialogueComponentSummary c : comps) {
                dlgCompTableModel.addRow(new Object[]{c.code(), c.owner(), c.type(), c.jumpTo(), c.textCount()});
            }
            if (!comps.isEmpty()) {
                int idx = Math.max(0, Math.min(selectIndex, comps.size() - 1));
                dlgCompTable.setRowSelectionInterval(idx, idx);
            }
            updateDialogueJumpValidation();
            dlgJsonArea.setText(dialogueDoc.toPrettyJson());
            dlgJsonArea.setCaretPosition(0);
        } finally {
            loadingDialogue = false;
        }
        loadSelectedDialogueComponent();
    }

    private void loadSelectedDialogueComponent() {
        loadingDialogueComponent = true;
        loadingDialogueLine = true;
        try {
            int idx = dlgCompTable.getSelectedRow();
            DialogueActivityDocument.DialogueComponentSummary c = dialogueDoc.getComponent(idx);
            if (c == null) {
                dlgCodeField.setText("");
                dlgOwnerField.setText("");
                dlgTypeCombo.setSelectedItem("");
                dlgJumpToField.setText("");
                dlgSoundField.setText("");
                dlgTriggerCombo.setSelectedItem("");
                dlgVariableField.setText("");
                dlgIsValueField.setText("");
                dlgIsNotValueField.setText("");
                dlgThenJumpField.setText("");
                dlgElseJumpField.setText("");
                dlgSetVarsArea.setText("");
                dlgTriggerDataArea.setText("");
                dlgLinesTableModel.setRowCount(0);
                return;
            }
            dlgCodeField.setText(c.code());
            dlgOwnerField.setText(c.owner());
            dlgTypeCombo.setSelectedItem(c.type());
            dlgJumpToField.setText(c.jumpTo());
            dlgSoundField.setText(c.sound());
            dlgTriggerCombo.setSelectedItem(c.trigger());
            dlgVariableField.setText(c.variable());
            dlgIsValueField.setText(c.isValue());
            dlgIsNotValueField.setText(c.isNotValue());
            dlgThenJumpField.setText(c.thenJumpTo());
            dlgElseJumpField.setText(c.elseJumpTo());
            dlgSetVarsArea.setText(c.setVariablesJson());
            dlgSetVarsArea.setCaretPosition(0);
            dlgTriggerDataArea.setText(c.triggerDataJson());
            dlgTriggerDataArea.setCaretPosition(0);

            dlgLinesTableModel.setRowCount(0);
            List<DialogueActivityDocument.DialogueLine> lines = dialogueDoc.getDialogueLines(idx);
            for (DialogueActivityDocument.DialogueLine line : lines) {
                String condBadge = !line.conditionJson().isBlank() ? "{cond}" : (!line.conditionsJson().isBlank() ? "[conds]" : "");
                dlgLinesTableModel.addRow(new Object[]{line.value(), line.jumpTo(), condBadge});
            }
            if (!lines.isEmpty()) {
                dlgLinesTable.setRowSelectionInterval(0, 0);
                DialogueActivityDocument.DialogueLine first = lines.get(0);
                dlgLineValueField.setText(first.value());
                dlgLineJumpField.setText(first.jumpTo());
                dlgLineConditionField.setText(first.conditionJson().replace('\n', ' ').replaceAll("\\s+", " ").trim());
            } else {
                dlgLineValueField.setText("");
                dlgLineJumpField.setText("");
                dlgLineConditionField.setText("");
            }
        } finally {
            loadingDialogueComponent = false;
            loadingDialogueLine = false;
        }
    }

    private void commitSelectedDialogueComponent() {
        if (loadingDialogueComponent) return;
        int idx = dlgCompTable.getSelectedRow();
        if (idx < 0) return;
        try {
            dialogueDoc.updateComponent(
                    idx,
                    dlgCodeField.getText(),
                    dlgOwnerField.getText(),
                    comboText(dlgTypeCombo),
                    dlgJumpToField.getText(),
                    dlgVariableField.getText(),
                    dlgIsValueField.getText(),
                    dlgIsNotValueField.getText(),
                    dlgThenJumpField.getText(),
                    dlgElseJumpField.getText(),
                    dlgSoundField.getText(),
                    comboText(dlgTriggerCombo),
                    dlgTriggerDataArea.getText(),
                    dlgSetVarsArea.getText()
            );
            populateDialogueUi(idx);
            setStatus(dlgStatusLabel, I18n.pick("Узел обновлён", "Node updated"), STATUS_OK);
        } catch (Exception ex) {
            showError(I18n.pick("Ошибка JSON в setVariables / triggerdata: ", "JSON error in setVariables / triggerdata: ") + ex.getMessage());
        }
    }

    private void applyDialogueQuickItemTrigger(String triggerName) {
        int idx = dlgCompTable.getSelectedRow();
        if (idx < 0) {
            showError(I18n.pick("Выберите узел диалога.", "Select a dialogue node first."));
            return;
        }
        String code = dlgQuickAssetField.getText().trim();
        if (code.isEmpty()) {
            code = "game:stick";
        }
        JsonObject data = new JsonObject();
        data.addProperty("type", lastDialoguePickedAssetType);
        data.addProperty("code", code);
        data.addProperty("stacksize", 1);

        dlgTriggerCombo.setSelectedItem(triggerName);
        dlgTriggerDataArea.setText(VsJson.formatPretty(data));
        commitSelectedDialogueComponent();
    }

    private void updateDialogueJumpValidation() {
        List<String> broken = dialogueDoc.findBrokenJumpTargets();
        if (broken.isEmpty()) {
            setStatus(
                    dlgJumpValidationLabel,
                    I18n.pick("✓ Все ссылки jumpTo валидны", "✓ All jumpTo references are valid"),
                    STATUS_OK
            );
        } else {
            String preview = broken.size() <= 2
                    ? String.join(", ", broken)
                    : broken.get(0) + ", " + broken.get(1) + " (+" + (broken.size() - 2) + ")";
            setStatus(
                    dlgJumpValidationLabel,
                    I18n.pick("⚠ Битые jumpTo: ", "⚠ Broken jumpTo: ") + preview,
                    STATUS_WARN
            );
        }
    }

    private void saveDialogueAsync() {
        ModWorkspace ws = resolveWorkspace();
        if (ws == null) {
            showError(I18n.pick("Сначала откройте или создайте мод.", "Open or create a mod workspace first."));
            return;
        }
        Path target;
        try {
            target = resolveJsonTarget(ws.getAssetsDomainDir().resolve("config").resolve("dialogue"), dlgFileNameField.getText());
        } catch (IllegalArgumentException ex) {
            showError(ex.getMessage());
            return;
        }
        String payload = dialogueDoc.toPrettyJson() + System.lineSeparator();
        saveTextAsync(target, payload, dlgSaveBtn, dlgStatusLabel, () -> dialogueDoc.setFilePath(target));
    }

    // =========================================================================
    // Sub-Tab 3: NPC Activity Collections
    // =========================================================================

    private JPanel buildActivityPanel() {
        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        top.add(new JLabel(I18n.pick("Файл:", "File:")));
        actFileCombo.setPreferredSize(new Dimension(190, 26));
        top.add(actFileCombo);

        JButton presetBtn = new JButton(I18n.pick("Пресет NPC", "NPC Preset"));
        top.add(presetBtn);

        top.add(Box.createHorizontalStrut(6));
        top.add(new JLabel(I18n.pick("Имя:", "Name:")));
        top.add(actFileNameField);
        top.add(new JLabel(".json"));

        VsTheme.styleAccentButton(actSaveBtn);
        top.add(actSaveBtn);
        top.add(actStatusLabel);
        root.add(top, BorderLayout.NORTH);

        // Left editor
        JPanel left = new JPanel(new BorderLayout(6, 6));

        // Top: collection name + activities table
        JPanel topLeft = new JPanel(new BorderLayout(4, 4));
        JPanel nameRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        nameRow.add(new JLabel(I18n.pick("Имя коллекции (Name):", "Collection Name:")));
        nameRow.add(actCollectionNameField);
        topLeft.add(nameRow, BorderLayout.NORTH);

        JPanel actListPanel = new JPanel(new BorderLayout(4, 4));
        actListPanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Активности (Activities.$values)", "Activities (Activities.$values)")));
        actTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        actTable.setRowHeight(21);
        JScrollPane actScroll = new JScrollPane(actTable);
        actScroll.setPreferredSize(new Dimension(480, 125));
        actListPanel.add(actScroll, BorderLayout.CENTER);

        JPanel actBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 2));
        JButton addActBtn = new JButton(I18n.pick("+ Активность", "+ Add Activity"));
        JButton upActBtn = new JButton("↑");
        JButton downActBtn = new JButton("↓");
        JButton remActBtn = new JButton(I18n.pick("Удалить", "Remove"));
        actBtns.add(addActBtn);
        actBtns.add(upActBtn);
        actBtns.add(downActBtn);
        actBtns.add(remActBtn);
        actListPanel.add(actBtns, BorderLayout.SOUTH);
        topLeft.add(actListPanel, BorderLayout.CENTER);
        left.add(topLeft, BorderLayout.NORTH);

        // Center: selected activity metadata + templates + Conditions/Actions JSON
        JPanel detail = new JPanel(new BorderLayout(4, 4));
        JPanel metaPanel = new JPanel(new GridBagLayout());
        metaPanel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Параметры активности и шаблоны", "Activity Properties & Templates")));
        GridBagConstraints ag = gbc();
        addFormRow(metaPanel, ag, 0, "Code:", actCodeField, "Name:", actNameField);
        addFormRow(metaPanel, ag, 1, "Slot:", actSlotSpinner, "Priority:", actPrioritySpinner);
        JButton applyMetaBtn = new JButton(I18n.pick("Обновить параметры", "Update Metadata"));
        addFormRow(metaPanel, ag, 2, "ConditionsOp:", actCondOpCombo, "", applyMetaBtn);

        JPanel tplRow1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        tplRow1.add(new JLabel(I18n.pick("Условие:", "Condition:")));
        tplRow1.add(actCondTemplateCombo);
        JButton addCondTplBtn = new JButton("+ Condition");
        tplRow1.add(addCondTplBtn);
        tplRow1.add(Box.createHorizontalStrut(8));
        tplRow1.add(new JLabel(I18n.pick("Действие:", "Action:")));
        tplRow1.add(actActionTemplateCombo);
        JButton addActTplBtn = new JButton("+ Action");
        tplRow1.add(addActTplBtn);
        ag.gridy = 3;
        ag.gridx = 0;
        ag.gridwidth = 4;
        ag.weightx = 1.0;
        metaPanel.add(tplRow1, ag);

        JPanel tplRow2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        tplRow2.add(new JLabel(I18n.pick("Предмет (каталог):", "Item (catalog):")));
        tplRow2.add(actQuickAssetField);
        JButton addEquipBtn = new JButton("+ EquipAction");
        JButton addHeldBtn = new JButton("+ HeldCondition");
        tplRow2.add(addEquipBtn);
        tplRow2.add(addHeldBtn);
        ag.gridy = 4;
        metaPanel.add(tplRow2, ag);

        detail.add(metaPanel, BorderLayout.NORTH);

        // Conditions & Actions JSON editors
        JPanel jsonEditors = new JPanel(new GridLayout(1, 2, 6, 0));

        JPanel condJsonPanel = new JPanel(new BorderLayout(2, 2));
        condJsonPanel.setBorder(BorderFactory.createTitledBorder("Conditions ($values JSON)"));
        condJsonPanel.add(new JScrollPane(actConditionsArea), BorderLayout.CENTER);
        JButton applyCondsBtn = new JButton(I18n.pick("Применить Conditions", "Apply Conditions"));
        condJsonPanel.add(applyCondsBtn, BorderLayout.SOUTH);

        JPanel actionJsonPanel = new JPanel(new BorderLayout(2, 2));
        actionJsonPanel.setBorder(BorderFactory.createTitledBorder("Actions ($values JSON)"));
        actionJsonPanel.add(new JScrollPane(actActionsArea), BorderLayout.CENTER);
        JButton applyActionsBtn = new JButton(I18n.pick("Применить Actions", "Apply Actions"));
        actionJsonPanel.add(applyActionsBtn, BorderLayout.SOUTH);

        jsonEditors.add(condJsonPanel);
        jsonEditors.add(actionJsonPanel);
        detail.add(jsonEditors, BorderLayout.CENTER);
        left.add(detail, BorderLayout.CENTER);
        activityEditorPanel = left;

        AssetAutoComplete.attach(actQuickAssetField, false, entry -> {
            if (entry != null) {
                lastActivityPickedAssetType = "block".equalsIgnoreCase(entry.type()) ? "block" : "item";
                notifyExternalAsset(entry);
            }
        });

        // Right: Live JSON
        JPanel right = buildLiveJsonPanel(actJsonArea, () -> applyJsonToDoc(
                actJsonArea,
                json -> activityDoc.replaceFromJson(json),
                this::populateActivityUi,
                actStatusLabel
        ));

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, right);
        split.setResizeWeight(0.62);
        root.add(split, BorderLayout.CENTER);

        // Listeners
        actFileCombo.addActionListener(e -> {
            if (loadingActivity) return;
            Object sel = actFileCombo.getSelectedItem();
            if (sel instanceof FileItem fi && fi.path() != null) {
                openFile(fi.path());
            }
        });

        presetBtn.addActionListener(e -> {
            String stem = sanitizeStem(actFileNameField.getText(), "customnpc");
            activityDoc = DialogueActivityDocument.createNpcActivityCollection(stem);
            populateActivityUi();
            setStatus(actStatusLabel, I18n.pick("Загружен пресет активностей NPC", "NPC activity preset loaded"), STATUS_OK);
        });

        actCollectionNameField.getDocument().addDocumentListener(SimpleDocListener.of(() -> {
            if (loadingActivity) return;
            activityDoc.setCollectionName(actCollectionNameField.getText());
            actJsonArea.setText(activityDoc.toPrettyJson());
            actJsonArea.setCaretPosition(0);
        }));

        actTable.getSelectionModel().addListSelectionListener(e -> {
            if (e.getValueIsAdjusting() || loadingActivity) return;
            loadSelectedActivityDetail();
        });

        addActBtn.addActionListener(e -> {
            String code = "activity" + (activityDoc.getActivityCount() + 1);
            int idx = activityDoc.addActivity(code, code, 0, 5.0, 1);
            populateActivityUi(idx);
        });

        upActBtn.addActionListener(e -> {
            int row = actTable.getSelectedRow();
            if (row > 0) {
                activityDoc.moveActivity(row, row - 1);
                populateActivityUi(row - 1);
            }
        });

        downActBtn.addActionListener(e -> {
            int row = actTable.getSelectedRow();
            if (row >= 0 && row < activityDoc.getActivityCount() - 1) {
                activityDoc.moveActivity(row, row + 1);
                populateActivityUi(row + 1);
            }
        });

        remActBtn.addActionListener(e -> {
            int row = actTable.getSelectedRow();
            if (row >= 0) {
                activityDoc.removeActivity(row);
                populateActivityUi(Math.max(0, row - 1));
            }
        });

        applyMetaBtn.addActionListener(e -> {
            if (loadingActivityDetail) return;
            int idx = actTable.getSelectedRow();
            if (idx < 0) return;
            int condOp = actCondOpCombo.getSelectedIndex() == 1 ? 0 : 1;
            activityDoc.updateActivity(
                    idx,
                    actCodeField.getText(),
                    actNameField.getText(),
                    ((Number) actSlotSpinner.getValue()).intValue(),
                    ((Number) actPrioritySpinner.getValue()).doubleValue(),
                    condOp
            );
            populateActivityUi(idx);
        });

        addCondTplBtn.addActionListener(e -> {
            int idx = actTable.getSelectedRow();
            if (idx < 0) return;
            String tpl = String.valueOf(actCondTemplateCombo.getSelectedItem());
            activityDoc.addConditionTemplate(idx, tpl);
            populateActivityUi(idx);
        });

        addActTplBtn.addActionListener(e -> {
            int idx = actTable.getSelectedRow();
            if (idx < 0) return;
            String tpl = String.valueOf(actActionTemplateCombo.getSelectedItem());
            activityDoc.addActionTemplate(idx, tpl);
            populateActivityUi(idx);
        });

        addEquipBtn.addActionListener(e -> {
            int idx = actTable.getSelectedRow();
            if (idx < 0) return;
            String code = actQuickAssetField.getText().trim();
            activityDoc.addAction(idx, DialogueActivityDocument.createEquipActionForAsset(lastActivityPickedAssetType, code));
            populateActivityUi(idx);
        });

        addHeldBtn.addActionListener(e -> {
            int idx = actTable.getSelectedRow();
            if (idx < 0) return;
            String code = actQuickAssetField.getText().trim();
            activityDoc.addCondition(idx, DialogueActivityDocument.createHeldConditionForAsset(code));
            populateActivityUi(idx);
        });

        applyCondsBtn.addActionListener(e -> {
            int idx = actTable.getSelectedRow();
            if (idx < 0) return;
            try {
                activityDoc.setActivityConditionsJson(idx, actConditionsArea.getText());
                populateActivityUi(idx);
                setStatus(actStatusLabel, I18n.pick("Conditions обновлены", "Conditions updated"), STATUS_OK);
            } catch (Exception ex) {
                showError(I18n.pick("Ошибка в Conditions JSON: ", "Invalid Conditions JSON: ") + ex.getMessage());
            }
        });

        applyActionsBtn.addActionListener(e -> {
            int idx = actTable.getSelectedRow();
            if (idx < 0) return;
            try {
                activityDoc.setActivityActionsJson(idx, actActionsArea.getText());
                populateActivityUi(idx);
                setStatus(actStatusLabel, I18n.pick("Actions обновлены", "Actions updated"), STATUS_OK);
            } catch (Exception ex) {
                showError(I18n.pick("Ошибка в Actions JSON: ", "Invalid Actions JSON: ") + ex.getMessage());
            }
        });

        actSaveBtn.addActionListener(e -> saveActivityAsync());

        return root;
    }

    private void populateActivityUi() {
        populateActivityUi(Math.max(0, actTable.getSelectedRow()));
    }

    private void populateActivityUi(int selectIndex) {
        loadingActivity = true;
        try {
            actCollectionNameField.setText(activityDoc.getCollectionName());
            actTableModel.setRowCount(0);
            List<DialogueActivityDocument.ActivitySummary> list = activityDoc.getActivities();
            for (DialogueActivityDocument.ActivitySummary a : list) {
                actTableModel.addRow(new Object[]{
                        a.code(), a.name(), a.slot(), a.priority(), a.conditionsOp(), a.conditionCount(), a.actionCount()
                });
            }
            if (!list.isEmpty()) {
                int idx = Math.max(0, Math.min(selectIndex, list.size() - 1));
                actTable.setRowSelectionInterval(idx, idx);
            }
            actJsonArea.setText(activityDoc.toPrettyJson());
            actJsonArea.setCaretPosition(0);
        } finally {
            loadingActivity = false;
        }
        loadSelectedActivityDetail();
    }

    private void loadSelectedActivityDetail() {
        loadingActivityDetail = true;
        try {
            int idx = actTable.getSelectedRow();
            DialogueActivityDocument.ActivitySummary a = activityDoc.getActivity(idx);
            if (a == null) {
                actCodeField.setText("");
                actNameField.setText("");
                actSlotSpinner.setValue(0);
                actPrioritySpinner.setValue(1.0);
                actCondOpCombo.setSelectedIndex(0);
                actConditionsArea.setText("[]");
                actActionsArea.setText("[]");
                return;
            }
            actCodeField.setText(a.code());
            actNameField.setText(a.name());
            actSlotSpinner.setValue(a.slot());
            actPrioritySpinner.setValue(a.priority());
            actCondOpCombo.setSelectedIndex(a.conditionsOp() == 0 ? 1 : 0);
            actConditionsArea.setText(activityDoc.getActivityConditionsJson(idx));
            actConditionsArea.setCaretPosition(0);
            actActionsArea.setText(activityDoc.getActivityActionsJson(idx));
            actActionsArea.setCaretPosition(0);
        } finally {
            loadingActivityDetail = false;
        }
    }

    private void saveActivityAsync() {
        ModWorkspace ws = resolveWorkspace();
        if (ws == null) {
            showError(I18n.pick("Сначала откройте или создайте мод.", "Open or create a mod workspace first."));
            return;
        }
        Path target;
        try {
            target = resolveJsonTarget(ws.getAssetsDomainDir().resolve("config").resolve("activitycollections"), actFileNameField.getText());
        } catch (IllegalArgumentException ex) {
            showError(ex.getMessage());
            return;
        }
        String payload = activityDoc.toPrettyJson() + System.lineSeparator();
        saveTextAsync(target, payload, actSaveBtn, actStatusLabel, () -> activityDoc.setFilePath(target));
    }

    // =========================================================================
    // Shared Async I/O & UI Helpers
    // =========================================================================

    private void saveTextAsync(
            Path target,
            String payload,
            JButton saveButton,
            JLabel statusLabel,
            Runnable onSaved
    ) {
        saveButton.setEnabled(false);
        setStatus(statusLabel, I18n.pick("Сохранение…", "Saving…"), VsTheme.ACCENT_BRIGHT);

        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws IOException {
                Path parent = target.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                Files.writeString(target, payload, StandardCharsets.UTF_8);
                return null;
            }

            @Override
            protected void done() {
                saveButton.setEnabled(true);
                try {
                    get();
                    if (onSaved != null) {
                        onSaved.run();
                    }
                    setStatus(statusLabel, I18n.pick("Сохранено: ", "Saved: ") + target.getFileName(), STATUS_OK);
                    refreshFromWorkspace();
                    if (onWorkspaceChanged != null) {
                        onWorkspaceChanged.run();
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    setStatus(statusLabel, I18n.pick("Ошибка сохранения", "Save failed"), STATUS_ERR);
                    showError(I18n.pick("Не удалось сохранить файл: ", "Failed to save file: ") + cause.getMessage());
                }
            }
        }.execute();
    }

    private static void scanCategory(Path dir, String category, String labelPrefix, List<FileItem> out) {
        if (!Files.isDirectory(dir)) {
            return;
        }
        Path normBase = dir.toAbsolutePath().normalize();
        try (Stream<Path> stream = Files.walk(normBase)) {
            stream.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json"))
                    .sorted(Comparator.comparing(Path::toString))
                    .forEach(p -> {
                        String rel = normBase.relativize(p.toAbsolutePath().normalize()).toString().replace('\\', '/');
                        out.add(new FileItem(labelPrefix + rel, p, category));
                    });
        } catch (IOException ignored) {
        }
    }

    private void clearFileSelectors() {
        populateFileCombo(hlFileCombo, List.of(), null);
        populateFileCombo(tradeFileCombo, List.of(), null);
        populateFileCombo(dlgFileCombo, List.of(), null);
        populateFileCombo(actFileCombo, List.of(), null);
    }

    private void populateFileCombo(JComboBox<FileItem> combo, List<FileItem> items, Path selectedPath) {
        boolean prevHl = loadingHandbookLore;
        boolean prevTr = loadingTrade;
        boolean prevDlg = loadingDialogue;
        boolean prevAct = loadingActivity;
        loadingHandbookLore = true;
        loadingTrade = true;
        loadingDialogue = true;
        loadingActivity = true;
        try {
            DefaultComboBoxModel<FileItem> model = new DefaultComboBoxModel<>();
            model.addElement(new FileItem(I18n.pick("— Выбрать файл —", "— Select file —"), null, ""));
            int selectedIdx = 0;
            Path normSelected = selectedPath != null ? selectedPath.toAbsolutePath().normalize() : null;
            for (int i = 0; i < items.size(); i++) {
                FileItem item = items.get(i);
                model.addElement(item);
                if (normSelected != null && item.path() != null
                        && item.path().toAbsolutePath().normalize().equals(normSelected)) {
                    selectedIdx = i + 1;
                }
            }
            combo.setModel(model);
            combo.setSelectedIndex(selectedIdx);
        } finally {
            loadingHandbookLore = prevHl;
            loadingTrade = prevTr;
            loadingDialogue = prevDlg;
            loadingActivity = prevAct;
        }
    }

    private JPanel buildLiveJsonPanel(JTextArea jsonArea, Runnable onApply) {
        JPanel panel = new JPanel(new BorderLayout(4, 4));
        panel.setBorder(BorderFactory.createTitledBorder(I18n.pick("Живой JSON (lossless)", "Live JSON (lossless)")));
        panel.add(new JScrollPane(jsonArea), BorderLayout.CENTER);
        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 3));
        JButton applyBtn = new JButton(I18n.pick("Применить JSON", "Apply JSON"));
        applyBtn.addActionListener(e -> onApply.run());
        footer.add(applyBtn);
        panel.add(footer, BorderLayout.SOUTH);
        return panel;
    }

    private void applyJsonToDoc(
            JTextArea area,
            Consumer<String> parser,
            Runnable refreshUi,
            JLabel statusLabel
    ) {
        try {
            parser.accept(area.getText());
            refreshUi.run();
            setStatus(statusLabel, I18n.pick("JSON применён", "JSON applied"), STATUS_OK);
        } catch (Exception ex) {
            setStatus(statusLabel, I18n.pick("Ошибка JSON", "Invalid JSON"), STATUS_ERR);
            showError(I18n.pick("Некорректный JSON: ", "Invalid JSON: ") + ex.getMessage());
        }
    }

    private ModWorkspace resolveWorkspace() {
        if (hasExplicitWorkspace) {
            return explicitWorkspace;
        }
        return workspaceSupplier != null ? workspaceSupplier.get() : null;
    }

    private String currentModId() {
        ModWorkspace ws = resolveWorkspace();
        return ws != null ? ws.getModId() : "mymod";
    }

    private void notifyExternalAsset(ModAssetCatalog.CatalogEntry entry) {
        if (onExternalAssetPicked != null && entry != null) {
            onExternalAssetPicked.accept(entry);
        }
    }

    private String extractConfigRelativeStem(Path file, String configSubFolder) {
        ModWorkspace ws = resolveWorkspace();
        String rel;
        if (ws != null) {
            Path base = ws.getAssetsDomainDir().resolve("config").resolve(configSubFolder).toAbsolutePath().normalize();
            Path norm = file.toAbsolutePath().normalize();
            if (norm.startsWith(base)) {
                rel = base.relativize(norm).toString().replace('\\', '/');
            } else {
                rel = norm.getFileName().toString();
            }
        } else {
            rel = file.getFileName().toString();
        }
        if (rel.toLowerCase(Locale.ROOT).endsWith(".json")) {
            rel = rel.substring(0, rel.length() - 5);
        }
        return rel;
    }

    private static String detectCategoryFromPath(Path path) {
        String norm = path.toString().replace('\\', '/').toLowerCase(Locale.ROOT);
        if (norm.contains("/config/handbook/") || norm.contains("/handbook/")) return "handbook";
        if (norm.contains("/config/lore/") || norm.contains("/lore/")) return "lore";
        if (norm.contains("/config/tradelists/") || norm.contains("/tradelists/")) return "tradelists";
        if (norm.contains("/config/activitycollections/") || norm.contains("/activitycollections/")) return "activitycollections";
        if (norm.contains("/config/dialogue/") || norm.contains("/dialogue/")) return "dialogue";
        return null;
    }

    private static String detectCategoryFromJson(JsonObject obj) {
        if (obj == null) return "handbook";
        if (obj.has("selling") || obj.has("buying") || obj.has("money")) return "tradelists";
        if (obj.has("Activities") || VsJson.getString(obj, "$type", "").contains("EntityActivityCollection")) {
            return "activitycollections";
        }
        if (obj.has("components")) return "dialogue";
        if (obj.has("pieces")) return "lore";
        if (obj.has("pageCode")) return "handbook";
        if (obj.has("code") && !obj.has("text")) return "lore";
        return "handbook";
    }

    private static Path resolveJsonTarget(Path baseDir, String rawName) {
        String clean = rawName == null ? "" : rawName.trim().replace('\\', '/');
        while (clean.startsWith("/")) {
            clean = clean.substring(1);
        }
        if (clean.toLowerCase(Locale.ROOT).endsWith(".json")) {
            clean = clean.substring(0, clean.length() - 5);
        }
        if (clean.isEmpty() || clean.contains("..")) {
            throw new IllegalArgumentException(I18n.pick("Некорректное имя файла: ", "Invalid file name: ") + rawName);
        }
        Path normBase = baseDir.toAbsolutePath().normalize();
        Path target = normBase.resolve(clean + ".json").normalize();
        if (!target.startsWith(normBase)) {
            throw new IllegalArgumentException(I18n.pick("Некорректный путь файла: ", "Invalid file path: ") + rawName);
        }
        return target;
    }

    private static String sanitizeStem(String raw, String fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        String clean = raw.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]+", "-");
        return clean.isBlank() ? fallback : clean;
    }

    private static JSpinner createDoubleSpinner(double val, double min, double max, double step) {
        JSpinner sp = new JSpinner(new SpinnerNumberModel(val, min, max, step));
        sp.setPreferredSize(new Dimension(84, 24));
        return sp;
    }

    private static JTextArea createJsonArea() {
        JTextArea area = new JTextArea();
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        area.setBackground(VsTheme.BG_INPUT);
        area.setForeground(VsTheme.TEXT_PRIMARY);
        area.setCaretColor(VsTheme.ACCENT_BRIGHT);
        area.setTabSize(2);
        return area;
    }

    private static JLabel createStatusLabel() {
        JLabel label = new JLabel(" ");
        label.setForeground(VsTheme.TEXT_MUTED);
        label.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
        return label;
    }

    private static void setStatus(JLabel label, String text, Color color) {
        label.setText(text);
        label.setForeground(color);
    }

    private static String comboText(JComboBox<String> combo) {
        Object val = combo.isEditable() ? combo.getEditor().getItem() : combo.getSelectedItem();
        return val == null ? "" : val.toString().trim();
    }

    private static GridBagConstraints gbc() {
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(3, 4, 3, 4);
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.WEST;
        return g;
    }

    private static void addFormRow(
            JPanel parent,
            GridBagConstraints g,
            int row,
            String label1,
            JComponent comp1,
            String label2,
            JComponent comp2
    ) {
        g.gridy = row;
        g.gridwidth = 1;
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.WEST;

        g.gridx = 0;
        g.weightx = 0.0;
        parent.add(new JLabel(label1), g);

        g.gridx = 1;
        g.weightx = 0.5;
        parent.add(comp1, g);

        g.gridx = 2;
        g.weightx = 0.0;
        parent.add(new JLabel(label2), g);

        g.gridx = 3;
        g.weightx = 0.5;
        parent.add(comp2, g);
    }

    private static void addFormRowSingle(
            JPanel parent,
            GridBagConstraints g,
            int row,
            String label,
            JComponent comp
    ) {
        g.gridy = row;
        g.gridx = 0;
        g.gridwidth = 1;
        g.weightx = 0.0;
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.WEST;
        parent.add(new JLabel(label), g);

        g.gridx = 1;
        g.gridwidth = 3;
        g.weightx = 1.0;
        parent.add(comp, g);
        g.gridwidth = 1;
    }

    private void showError(String message) {
        JOptionPane.showMessageDialog(
                this,
                message,
                I18n.pick("Ошибка", "Error"),
                JOptionPane.ERROR_MESSAGE
        );
    }
}
