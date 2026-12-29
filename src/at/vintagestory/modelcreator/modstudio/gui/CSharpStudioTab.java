package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.ModelCreator;
import at.vintagestory.modelcreator.modstudio.I18n;
import at.vintagestory.modelcreator.modstudio.ModStudioContext;
import at.vintagestory.modelcreator.modstudio.codegen.CSharpScaffoldGenerator;
import at.vintagestory.modelcreator.modstudio.project.ModWorkspace;

import javax.swing.*;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * C# Code-Mod Studio tab for Vintage Story 1.22.7 (.NET 10).
 * Provides scaffolding, class generation, source editing, asynchronous {@code dotnet build},
 * and one-click build &amp; deploy to the game's Mods folder.
 */
public class CSharpStudioTab extends JPanel {

    private static final String[] CLASS_KINDS = {"Item", "Block", "BlockEntity", "ModSystem"};

    private final Supplier<ModWorkspace> workspaceSupplier;
    private final Runnable onWorkspaceChanged;

    private final JButton initProjectBtn;
    private final JButton newClassBtn;
    private final JButton saveFileBtn;
    private final JButton buildBtn;
    private final JButton buildDeployBtn;
    private final JButton cancelBuildBtn;

    private final JTextField gamePathField;
    private final JLabel editorFileLabel;

    private final DefaultListModel<Path> fileListModel = new DefaultListModel<>();
    private final JList<Path> fileList = new JList<>(fileListModel);

    private final JTextArea codeEditor = new JTextArea();
    private final JTextArea buildConsole = new JTextArea();

    private Path currentFile;
    private boolean dirty;
    private boolean suppressDirty;
    private boolean suppressListSelection;

    private SwingWorker<Integer, String> activeBuildWorker;
    private volatile Process activeBuildProcess;

    // Spotlight tutorial targets
    private final JPanel scaffoldToolbarPanel;
    private final JSplitPane codeEditorPanel;
    private final JPanel buildDeployPanel;

    public CSharpStudioTab(Supplier<ModWorkspace> workspaceSupplier, Runnable onWorkspaceChanged) {
        this.workspaceSupplier = workspaceSupplier;
        this.onWorkspaceChanged = onWorkspaceChanged;

        setLayout(new BorderLayout(6, 6));
        setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        setBackground(VsTheme.BG_WINDOW);

        ModStudioContext.ensureDefaultGamePath();

        // --- Top toolbar (2 clean rows: actions + game path) ---
        scaffoldToolbarPanel = new JPanel(new BorderLayout(4, 4));
        JPanel topContainer = scaffoldToolbarPanel;
        topContainer.setBackground(VsTheme.BG_PANEL);
        topContainer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(VsTheme.BORDER),
                BorderFactory.createEmptyBorder(6, 8, 6, 8)
        ));

        JPanel actionsRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        actionsRow.setOpaque(false);

        initProjectBtn = new JButton(I18n.pick(
                "Инициализировать C# проект (.NET 10)",
                "Init C# Project (.NET 10)"));
        newClassBtn = new JButton(I18n.pick("+ Класс...", "+ New Class..."));
        saveFileBtn = new JButton(I18n.pick("Сохранить файл", "Save File"));
        buildBtn = new JButton(I18n.pick("Собрать (dotnet build)", "Build (dotnet build)"));
        buildDeployBtn = new JButton(I18n.pick("Собрать и в Mods игры", "Build & Deploy to Mods"));
        VsTheme.styleAccentButton(buildDeployBtn);

        initProjectBtn.addActionListener(e -> initCSharpProject());
        newClassBtn.addActionListener(e -> showNewClassDialog());
        saveFileBtn.addActionListener(e -> saveCurrentFile(true));
        buildBtn.addActionListener(e -> runDotnetBuild(false));
        buildDeployBtn.addActionListener(e -> runDotnetBuild(true));

        actionsRow.add(initProjectBtn);
        actionsRow.add(newClassBtn);
        actionsRow.add(saveFileBtn);
        actionsRow.add(Box.createHorizontalStrut(8));
        actionsRow.add(buildBtn);
        actionsRow.add(buildDeployBtn);

        JPanel gamePathRow = new JPanel(new BorderLayout(6, 0));
        gamePathRow.setOpaque(false);
        JLabel gamePathLabel = new JLabel(I18n.pick(
                "Путь к Vintage Story:",
                "Vintage Story Path:"));
        gamePathLabel.setForeground(VsTheme.TEXT_MUTED);

        String defaultGamePath = resolveConfiguredGamePath();
        gamePathField = new JTextField(defaultGamePath);
        gamePathField.setBackground(VsTheme.BG_INPUT);
        gamePathField.setForeground(VsTheme.TEXT_PRIMARY);
        gamePathField.setCaretColor(VsTheme.ACCENT_BRIGHT);

        JButton browseGameBtn = new JButton("...");
        browseGameBtn.setToolTipText(I18n.pick("Выбрать папку с игрой Vintage Story", "Browse Vintage Story install folder"));
        browseGameBtn.addActionListener(e -> browseGamePath());

        gamePathRow.add(gamePathLabel, BorderLayout.WEST);
        gamePathRow.add(gamePathField, BorderLayout.CENTER);
        gamePathRow.add(browseGameBtn, BorderLayout.EAST);

        topContainer.add(actionsRow, BorderLayout.NORTH);
        topContainer.add(gamePathRow, BorderLayout.SOUTH);

        // --- Left panel: C# source file list under src/ ---
        JPanel leftPanel = new JPanel(new BorderLayout(4, 4));
        leftPanel.setBackground(VsTheme.BG_PANEL);
        leftPanel.setBorder(BorderFactory.createTitledBorder(
                I18n.pick("Файлы C# (src/)", "C# Files (src/)")));
        leftPanel.setPreferredSize(new Dimension(240, 320));

        fileList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        fileList.setBackground(VsTheme.BG_INPUT);
        fileList.setForeground(VsTheme.TEXT_PRIMARY);
        fileList.setSelectionBackground(VsTheme.BG_SELECTION);
        fileList.setSelectionForeground(VsTheme.TEXT_PRIMARY);
        fileList.setFixedCellHeight(24);
        fileList.setCellRenderer(new SourceFileRenderer());
        fileList.addListSelectionListener(e -> {
            if (e.getValueIsAdjusting() || suppressListSelection) {
                return;
            }
            Path selected = fileList.getSelectedValue();
            if (selected != null && !selected.equals(currentFile)) {
                if (confirmDiscardOrSaveDirty()) {
                    openSourceFile(selected);
                } else {
                    restoreListSelection();
                }
            }
        });

        JButton refreshListBtn = new JButton(I18n.pick("Обновить список", "Refresh Files"));
        refreshListBtn.addActionListener(e -> refreshFiles());

        leftPanel.add(new JScrollPane(fileList), BorderLayout.CENTER);
        leftPanel.add(refreshListBtn, BorderLayout.SOUTH);

        // --- Center panel: Monospaced C# code editor ---
        JPanel editorPanel = new JPanel(new BorderLayout(4, 4));
        editorPanel.setBackground(VsTheme.BG_PANEL);
        editorPanel.setBorder(BorderFactory.createLineBorder(VsTheme.BORDER));

        JPanel editorHeader = new JPanel(new BorderLayout(6, 0));
        editorHeader.setBackground(VsTheme.BG_PANEL);
        editorHeader.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));

        editorFileLabel = new JLabel(I18n.pick("Файл не выбран", "No file selected"));
        editorFileLabel.setForeground(VsTheme.ACCENT_BRIGHT);
        editorFileLabel.setFont(editorFileLabel.getFont().deriveFont(Font.BOLD));
        editorHeader.add(editorFileLabel, BorderLayout.WEST);

        JLabel shortcutHint = new JLabel("Ctrl+S");
        shortcutHint.setForeground(VsTheme.TEXT_MUTED);
        editorHeader.add(shortcutHint, BorderLayout.EAST);

        codeEditor.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        codeEditor.setTabSize(4);
        codeEditor.setBackground(VsTheme.BG_INPUT);
        codeEditor.setForeground(VsTheme.TEXT_PRIMARY);
        codeEditor.setCaretColor(VsTheme.ACCENT_BRIGHT);
        codeEditor.setSelectionColor(VsTheme.BG_SELECTION);
        codeEditor.setSelectedTextColor(VsTheme.TEXT_PRIMARY);
        codeEditor.setMargin(new Insets(8, 10, 8, 10));
        codeEditor.setEnabled(false);

        codeEditor.getDocument().addDocumentListener(SimpleDocListener.of(() -> {
            if (!suppressDirty && currentFile != null && !dirty) {
                dirty = true;
                updateEditorHeader();
            }
        }));

        // Ctrl+S keybinding inside editor
        KeyStroke ctrlS = KeyStroke.getKeyStroke(KeyEvent.VK_S, Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx());
        codeEditor.getInputMap(JComponent.WHEN_FOCUSED).put(ctrlS, "saveCSharpFile");
        codeEditor.getActionMap().put("saveCSharpFile", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                saveCurrentFile(true);
            }
        });

        JScrollPane editorScroll = new JScrollPane(codeEditor);
        editorScroll.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, VsTheme.BORDER));

        editorPanel.add(editorHeader, BorderLayout.NORTH);
        editorPanel.add(editorScroll, BorderLayout.CENTER);

        // --- Horizontal split: Left files | Center editor ---
        codeEditorPanel = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftPanel, editorPanel);
        JSplitPane topSplit = codeEditorPanel;
        topSplit.setResizeWeight(0.22);
        topSplit.setDividerLocation(245);
        topSplit.setBorder(null);

        // --- Bottom panel: Build output console ---
        buildDeployPanel = new JPanel(new BorderLayout(4, 4));
        JPanel consolePanel = buildDeployPanel;
        consolePanel.setBackground(VsTheme.BG_PANEL);
        consolePanel.setBorder(BorderFactory.createLineBorder(VsTheme.BORDER));

        JPanel consoleHeader = new JPanel(new BorderLayout(6, 0));
        consoleHeader.setBackground(VsTheme.BG_PANEL);
        consoleHeader.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));

        JLabel consoleTitle = new JLabel(I18n.pick(
                "Консоль сборки (dotnet build — .NET 10 / VS 1.22.7)",
                "Build Output Console (dotnet build — .NET 10 / VS 1.22.7)"));
        consoleTitle.setForeground(VsTheme.ACCENT_BRIGHT);
        consoleTitle.setFont(consoleTitle.getFont().deriveFont(Font.BOLD));

        JPanel consoleBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        consoleBtns.setOpaque(false);
        cancelBuildBtn = new JButton(I18n.pick("Остановить", "Cancel"));
        cancelBuildBtn.setEnabled(false);
        cancelBuildBtn.addActionListener(e -> cancelRunningBuild());

        JButton clearConsoleBtn = new JButton(I18n.pick("Очистить", "Clear"));
        clearConsoleBtn.addActionListener(e -> buildConsole.setText(""));

        consoleBtns.add(cancelBuildBtn);
        consoleBtns.add(clearConsoleBtn);

        consoleHeader.add(consoleTitle, BorderLayout.WEST);
        consoleHeader.add(consoleBtns, BorderLayout.EAST);

        buildConsole.setEditable(false);
        buildConsole.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        buildConsole.setBackground(new Color(0x16, 0x13, 0x10));
        buildConsole.setForeground(VsTheme.TEXT_PRIMARY);
        buildConsole.setCaretColor(VsTheme.ACCENT_BRIGHT);
        buildConsole.setMargin(new Insets(6, 8, 6, 8));

        JScrollPane consoleScroll = new JScrollPane(buildConsole);
        consoleScroll.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, VsTheme.BORDER));

        consolePanel.add(consoleHeader, BorderLayout.NORTH);
        consolePanel.add(consoleScroll, BorderLayout.CENTER);

        // --- Vertical split: Top (Files + Editor) | Bottom (Build Console) ---
        JSplitPane mainSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, topSplit, consolePanel);
        mainSplit.setResizeWeight(0.70);
        mainSplit.setDividerLocation(420);
        mainSplit.setBorder(null);

        add(topContainer, BorderLayout.NORTH);
        add(mainSplit, BorderLayout.CENTER);

        updateEditorHeader();
    }

    public JComponent getScaffoldToolbarComponent() {
        return scaffoldToolbarPanel;
    }

    public JComponent getCodeEditorComponent() {
        return codeEditorPanel;
    }

    public JComponent getBuildDeployComponent() {
        return buildDeployPanel;
    }

    /**
     * Scans {@code workspace.getRootDir().resolve("src")} for {@code .csproj} and {@code .cs} files
     * (excluding {@code bin/} and {@code obj/} directories) and refreshes the left file list.
     */
    public void refreshFiles() {
        ModWorkspace ws = workspaceSupplier.get();
        suppressListSelection = true;
        try {
            fileListModel.clear();

            if (ws == null) {
                clearEditor();
                return;
            }

            if (ModelCreator.prefs != null) {
                String prefPath = ModelCreator.prefs.get("vsGamePath", "");
                if (!prefPath.isBlank() && gamePathField.getText().isBlank()) {
                    gamePathField.setText(prefPath);
                }
            }

            Path srcDir = ws.getRootDir().resolve("src");
            if (Files.isDirectory(srcDir)) {
                List<Path> found = listSourceFiles(srcDir);
                for (Path p : found) {
                    fileListModel.addElement(p);
                }
            }

            if (currentFile != null && !Files.isRegularFile(currentFile)) {
                clearEditor();
            }

            if (currentFile != null) {
                int idx = indexOfPath(currentFile);
                if (idx >= 0) {
                    fileList.setSelectedIndex(idx);
                }
            } else if (!fileListModel.isEmpty()) {
                Path preferred = chooseInitialFile();
                if (preferred != null) {
                    suppressListSelection = false;
                    openSourceFile(preferred);
                    return;
                }
            }
        } finally {
            suppressListSelection = false;
        }
        updateEditorHeader();
    }

    /**
     * Opens the specified C# or {@code .csproj} file in the monospaced code editor.
     */
    public void openSourceFile(Path path) {
        if (path == null) {
            return;
        }
        Path normalized = path.toAbsolutePath().normalize();
        if (currentFile != null && !currentFile.equals(normalized) && dirty) {
            if (!confirmDiscardOrSaveDirty()) {
                restoreListSelection();
                return;
            }
        }
        if (!Files.isRegularFile(normalized)) {
            appendConsole(I18n.pick("[Ошибка] Файл не существует: ", "[Error] File does not exist: ") + normalized);
            return;
        }

        try {
            String content = Files.readString(normalized, StandardCharsets.UTF_8);
            suppressDirty = true;
            try {
                currentFile = normalized;
                dirty = false;
                codeEditor.setEnabled(true);
                codeEditor.setText(content);
                codeEditor.setCaretPosition(0);
            } finally {
                suppressDirty = false;
            }

            suppressListSelection = true;
            try {
                int idx = indexOfPath(normalized);
                if (idx >= 0) {
                    fileList.setSelectedIndex(idx);
                    fileList.ensureIndexIsVisible(idx);
                }
            } finally {
                suppressListSelection = false;
            }
            updateEditorHeader();
        } catch (IOException ex) {
            appendConsole(I18n.pick("[Ошибка] Не удалось прочитать файл ", "[Error] Failed to read file ") + normalized + ": " + ex.getMessage());
            JOptionPane.showMessageDialog(
                    this,
                    I18n.pick("Не удалось открыть файл: ", "Failed to open file: ") + ex.getMessage(),
                    I18n.pick("Ошибка", "Error"),
                    JOptionPane.ERROR_MESSAGE
            );
        }
    }

    private void initCSharpProject() {
        ModWorkspace ws = requireWorkspace();
        if (ws == null) {
            return;
        }

        String gamePath = getEffectiveGamePath();
        saveGamePathToPrefs(gamePath);

        try {
            List<Path> created = CSharpScaffoldGenerator.scaffoldProject(ws, gamePath);
            appendConsole("============================================================");
            appendConsole(I18n.pick(
                    "[Init] Инициализирован C# проект (.NET 10 / VS 1.22.7) для мода '" + ws.getModId() + "':",
                    "[Init] Initialized C# project (.NET 10 / VS 1.22.7) for mod '" + ws.getModId() + "':"));
            for (Path p : created) {
                appendConsole("  + " + ws.getRootDir().relativize(p));
            }
            appendConsole("  * modinfo.json -> type = \"code\"");

            refreshFiles();

            // Open ModSystem.cs if generated, otherwise first file in created list
            Path toOpen = created.stream()
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".cs"))
                    .findFirst()
                    .orElse(created.isEmpty() ? null : created.get(0));
            if (toOpen != null) {
                openSourceFile(toOpen);
            }

            if (onWorkspaceChanged != null) {
                onWorkspaceChanged.run();
            }
        } catch (IOException ex) {
            appendConsole(I18n.pick("[Ошибка] Не удалось инициализировать проект: ", "[Error] Scaffold failed: ") + ex.getMessage());
            JOptionPane.showMessageDialog(
                    this,
                    I18n.pick("Ошибка инициализации C# проекта: ", "Failed to initialize C# project: ") + ex.getMessage(),
                    I18n.pick("Ошибка", "Error"),
                    JOptionPane.ERROR_MESSAGE
            );
        }
    }

    private void showNewClassDialog() {
        ModWorkspace ws = requireWorkspace();
        if (ws == null) {
            return;
        }

        JComboBox<String> kindCombo = new JComboBox<>(CLASS_KINDS);
        JTextField classNameField = new JTextField("CustomItem", 22);

        kindCombo.addActionListener(e -> {
            String kind = String.valueOf(kindCombo.getSelectedItem());
            String current = classNameField.getText().trim();
            if (current.isEmpty()
                    || current.equals("CustomItem")
                    || current.equals("CustomBlock")
                    || current.equals("CustomBlockEntity")
                    || current.endsWith("ModSystem")) {
                classNameField.setText(defaultClassNameForKind(ws, kind));
            }
        });

        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(4, 4, 4, 4);
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.WEST;

        g.gridx = 0; g.gridy = 0; g.weightx = 0;
        form.add(new JLabel(I18n.pick("Тип класса:", "Class Kind:")), g);
        g.gridx = 1; g.weightx = 1.0;
        form.add(kindCombo, g);

        g.gridx = 0; g.gridy = 1; g.weightx = 0;
        form.add(new JLabel(I18n.pick("Имя класса:", "Class Name:")), g);
        g.gridx = 1; g.weightx = 1.0;
        form.add(classNameField, g);

        int result = JOptionPane.showConfirmDialog(
                this,
                form,
                I18n.pick("Новый C# класс", "New C# Class"),
                JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE
        );
        if (result != JOptionPane.OK_OPTION) {
            return;
        }

        String kind = String.valueOf(kindCombo.getSelectedItem());
        String className = classNameField.getText().trim();
        if (className.isBlank()) {
            className = defaultClassNameForKind(ws, kind);
        }

        String sanitized = CSharpScaffoldGenerator.toPascalCase(
                className.toLowerCase(Locale.ROOT).endsWith(".cs") ? className.substring(0, className.length() - 3) : className
        );
        Path targetFile = ws.getRootDir().resolve("src").resolve(sanitized + ".cs");
        if (Files.exists(targetFile)) {
            int overwrite = JOptionPane.showConfirmDialog(
                    this,
                    I18n.pick("Файл уже существует:\n" + targetFile.getFileName() + "\nПерезаписать?",
                            "File already exists:\n" + targetFile.getFileName() + "\nOverwrite?"),
                    I18n.pick("Подтверждение перезаписи", "Confirm Overwrite"),
                    JOptionPane.YES_NO_OPTION,
                    JOptionPane.WARNING_MESSAGE
            );
            if (overwrite != JOptionPane.YES_OPTION) {
                return;
            }
        }

        if (!confirmDiscardOrSaveDirty()) {
            return;
        }

        try {
            Path created = CSharpScaffoldGenerator.createClassFile(ws, kind, className);
            appendConsole(I18n.pick(
                    "[Class] Создан файл: " + ws.getRootDir().relativize(created),
                    "[Class] Created file: " + ws.getRootDir().relativize(created)));
            refreshFiles();
            openSourceFile(created);
        } catch (Exception ex) {
            appendConsole(I18n.pick("[Ошибка] Не удалось создать C# класс: ", "[Error] Failed to create C# class: ") + ex.getMessage());
            JOptionPane.showMessageDialog(
                    this,
                    I18n.pick("Не удалось создать класс: ", "Failed to create class: ") + ex.getMessage(),
                    I18n.pick("Ошибка", "Error"),
                    JOptionPane.ERROR_MESSAGE
            );
        }
    }

    private boolean saveCurrentFile(boolean logSuccess) {
        if (currentFile == null) {
            return false;
        }
        try {
            Files.writeString(currentFile, codeEditor.getText(), StandardCharsets.UTF_8);
            dirty = false;
            updateEditorHeader();
            if (logSuccess) {
                appendConsole(I18n.pick(
                        "[Save] Сохранено: " + currentFile.getFileName(),
                        "[Save] Saved: " + currentFile.getFileName()));
            }
            return true;
        } catch (IOException ex) {
            appendConsole(I18n.pick("[Ошибка] Не удалось сохранить ", "[Error] Failed to save ") + currentFile + ": " + ex.getMessage());
            JOptionPane.showMessageDialog(
                    this,
                    I18n.pick("Ошибка сохранения файла: ", "Failed to save file: ") + ex.getMessage(),
                    I18n.pick("Ошибка", "Error"),
                    JOptionPane.ERROR_MESSAGE
            );
            return false;
        }
    }

    private void runDotnetBuild(boolean deployAfterBuild) {
        if (activeBuildWorker != null && !activeBuildWorker.isDone()) {
            appendConsole(I18n.pick(
                    "[Build] Сборка уже выполняется...",
                    "[Build] A build is already running..."));
            return;
        }

        ModWorkspace ws = requireWorkspace();
        if (ws == null) {
            return;
        }

        if (currentFile != null && dirty) {
            if (!saveCurrentFile(true)) {
                return;
            }
        }

        Optional<Path> csprojOpt = CSharpScaffoldGenerator.findCsproj(ws);
        if (csprojOpt.isEmpty()) {
            int choice = JOptionPane.showConfirmDialog(
                    this,
                    I18n.pick(
                            "Файл .csproj не найден в папке src/. Инициализировать C# проект (.NET 10) сейчас?",
                            "No .csproj file found under src/. Initialize a .NET 10 C# project now?"),
                    I18n.pick("Проект C# не найден", "C# Project Not Found"),
                    JOptionPane.YES_NO_OPTION
            );
            if (choice == JOptionPane.YES_OPTION) {
                initCSharpProject();
                csprojOpt = CSharpScaffoldGenerator.findCsproj(ws);
            }
            if (csprojOpt.isEmpty()) {
                return;
            }
        }

        Path csproj = csprojOpt.get().toAbsolutePath().normalize();
        String gamePath = trimTrailingSeparators(getEffectiveGamePath());
        saveGamePathToPrefs(gamePath);

        setBuildButtonsRunning(true);
        appendConsole("============================================================");
        appendConsole(I18n.pick(
                "[Build] Запуск: dotnet build \"" + csproj + "\" -c Release",
                "[Build] Running: dotnet build \"" + csproj + "\" -c Release"));
        appendConsole("[Build] VINTAGE_STORY = " + gamePath);

        SwingWorker<Integer, String> worker = new SwingWorker<>() {
            @Override
            protected Integer doInBackground() {
                List<String> command = new ArrayList<>();
                command.add("dotnet");
                command.add("build");
                command.add(csproj.toString());
                command.add("-c");
                command.add("Release");
                if (!gamePath.isBlank()) {
                    command.add("-p:VINTAGE_STORY=" + gamePath);
                }

                ProcessBuilder pb = new ProcessBuilder(command);
                pb.directory(csproj.getParent().toFile());
                pb.redirectErrorStream(true);

                int exitCode;
                try {
                    Process proc = pb.start();
                    activeBuildProcess = proc;

                    try (BufferedReader reader = new BufferedReader(
                            new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = reader.readLine()) != null) {
                            publish(line);
                            if (isCancelled()) {
                                proc.destroyForcibly();
                                return -1;
                            }
                        }
                    }

                    exitCode = proc.waitFor();
                } catch (IOException ioEx) {
                    publish(I18n.pick("[Ошибка] Не удалось запустить 'dotnet build': ", "[Error] Unable to execute 'dotnet build': ") + ioEx.getMessage());
                    publish(I18n.pick("[Подсказка] Убедитесь, что .NET 10 SDK установлен и 'dotnet' доступен в PATH.",
                            "[Hint] Ensure .NET 10 SDK is installed and 'dotnet' is available on PATH."));
                    return -1;
                } catch (InterruptedException intEx) {
                    Thread.currentThread().interrupt();
                    publish(I18n.pick("[Сборка] Отменено.", "[Build] Cancelled."));
                    return -1;
                } finally {
                    activeBuildProcess = null;
                }

                if (exitCode != 0) {
                    publish(I18n.pick("[Сборка] ОШИБКА (код возврата " + exitCode + ").",
                            "[Build] FAILED with exit code " + exitCode + "."));
                    return exitCode;
                }

                publish(I18n.pick("[Сборка] УСПЕШНО (код возврата 0).", "[Build] SUCCEEDED (exit code 0)."));

                if (deployAfterBuild) {
                    try {
                        deployBuiltCodeMod(ws, csproj, this::publish);
                    } catch (IOException deployEx) {
                        publish(I18n.pick("[Деплой] ОШИБКА: ", "[Deploy] FAILED: ") + deployEx.getMessage());
                        return -2;
                    }
                }

                return 0;
            }

            @Override
            protected void process(List<String> chunks) {
                for (String line : chunks) {
                    appendConsole(line);
                }
            }

            @Override
            protected void done() {
                setBuildButtonsRunning(false);
                activeBuildWorker = null;
                if (isCancelled()) {
                    appendConsole(I18n.pick("[Build] Сборка отменена пользователем.", "[Build] Build cancelled by user."));
                }
            }
        };

        activeBuildWorker = worker;
        worker.execute();
    }

    private void cancelRunningBuild() {
        Process proc = activeBuildProcess;
        if (proc != null && proc.isAlive()) {
            proc.destroyForcibly();
        }
        if (activeBuildWorker != null && !activeBuildWorker.isDone()) {
            activeBuildWorker.cancel(true);
        }
    }

    /**
     * Copies compiled {@code .dll} (and {@code .pdb} if present), {@code modinfo.json}, and {@code assets/}
     * into {@code ModWorkspace.defaultModsFolder().resolve(ws.getModId() + "_dev")}, logging every step.
     */
    private void deployBuiltCodeMod(ModWorkspace ws, Path csproj, java.util.function.Consumer<String> log) throws IOException {
        Path modsFolder = ModWorkspace.defaultModsFolder();
        Path targetDir = modsFolder.resolve(ws.getModId() + "_dev");

        log.accept("------------------------------------------------------------");
        log.accept(I18n.pick("[Деплой] Подготовка папки мода: ", "[Deploy] Preparing target mod folder: ") + targetDir);

        Files.createDirectories(modsFolder);
        if (Files.exists(targetDir)) {
            log.accept(I18n.pick("[Деплой] Очистка предыдущей сборки...", "[Deploy] Cleaning previous deployment directory..."));
            deleteRecursively(targetDir);
        }
        Files.createDirectories(targetDir);

        Path csprojDir = csproj.getParent();
        String expectedBaseName = stripExtension(csproj.getFileName().toString());
        Path primaryOutDir = csprojDir.resolve("bin").resolve("Release").resolve("mods").resolve("mod");
        Path fallbackOutDir = csprojDir.resolve("bin").resolve("Release");

        List<Path> compiledDlls = findBuiltAssemblies(primaryOutDir, ".dll", expectedBaseName);
        if (compiledDlls.isEmpty() && Files.isDirectory(fallbackOutDir)) {
            compiledDlls = findBuiltAssemblies(fallbackOutDir, ".dll", expectedBaseName);
        }
        if (compiledDlls.isEmpty()) {
            throw new IOException(I18n.pick(
                    "Скомпилированный .dll не найден в " + primaryOutDir + " (или " + fallbackOutDir + ").",
                    "No compiled .dll found in " + primaryOutDir + " (or " + fallbackOutDir + ")."));
        }

        for (Path dll : compiledDlls) {
            Path dstDll = targetDir.resolve(dll.getFileName());
            Files.copy(dll, dstDll, StandardCopyOption.REPLACE_EXISTING);
            log.accept(I18n.pick("[Деплой] Скопирован DLL: ", "[Deploy] Copied DLL: ") + dll.getFileName() + " -> " + dstDll);

            String pdbName = stripExtension(dll.getFileName().toString()) + ".pdb";
            Path pdb = dll.getParent().resolve(pdbName);
            if (Files.isRegularFile(pdb)) {
                Path dstPdb = targetDir.resolve(pdbName);
                Files.copy(pdb, dstPdb, StandardCopyOption.REPLACE_EXISTING);
                log.accept(I18n.pick("[Деплой] Скопирован PDB: ", "[Deploy] Copied PDB: ") + pdbName + " -> " + dstPdb);
            }
        }

        Path modInfoSrc = ws.getRootDir().resolve("modinfo.json");
        if (Files.isRegularFile(modInfoSrc)) {
            Path modInfoDst = targetDir.resolve("modinfo.json");
            Files.copy(modInfoSrc, modInfoDst, StandardCopyOption.REPLACE_EXISTING);
            log.accept(I18n.pick("[Деплой] Скопирован modinfo.json -> ", "[Deploy] Copied modinfo.json -> ") + modInfoDst);
        } else {
            log.accept(I18n.pick("[Деплой] Предупреждение: modinfo.json не найден: ", "[Deploy] Warning: modinfo.json not found at ") + modInfoSrc);
        }

        Path assetsSrc = ws.getRootDir().resolve("assets");
        if (Files.isDirectory(assetsSrc)) {
            Path assetsDst = targetDir.resolve("assets");
            int copiedAssets = copyDirectoryRecursively(assetsSrc, assetsDst);
            log.accept(I18n.pick("[Деплой] Скопирована папка assets/ (" + copiedAssets + " файлов) -> ",
                    "[Deploy] Copied assets/ (" + copiedAssets + " files) -> ") + assetsDst);
        } else {
            log.accept(I18n.pick("[Деплой] Папка assets/ отсутствует, пропуск.", "[Deploy] Note: no assets/ folder found, skipping assets copy."));
        }

        log.accept(I18n.pick("[Деплой] ГОТОВО! Код-мод развёрнут в: ", "[Deploy] DONE! Code mod deployed to: ") + targetDir);
    }

    private static List<Path> findBuiltAssemblies(Path outDir, String ext, String expectedBaseName) throws IOException {
        List<Path> results = new ArrayList<>();
        if (!Files.isDirectory(outDir)) {
            return results;
        }
        Path exact = outDir.resolve(expectedBaseName + ext);
        if (Files.isRegularFile(exact)) {
            results.add(exact);
            return results;
        }
        try (Stream<Path> walk = Files.walk(outDir)) {
            walk.filter(Files::isRegularFile)
                    .filter(p -> {
                        String name = p.getFileName().toString().toLowerCase(Locale.ROOT);
                        if (!name.endsWith(ext)) return false;
                        // Never deploy Vintage Story core assemblies
                        return !name.startsWith("vintagestory")
                                && !name.equals("vssurvivalmod.dll")
                                && !name.equals("vsessentials.dll")
                                && !name.equals("vscreative.dll");
                    })
                    .sorted(Comparator.comparing(Path::toString))
                    .forEach(results::add);
        }
        return results;
    }

    private static int copyDirectoryRecursively(Path sourceDir, Path targetDir) throws IOException {
        int count = 0;
        Files.createDirectories(targetDir);
        try (Stream<Path> walk = Files.walk(sourceDir)) {
            for (Path p : walk.toList()) {
                Path rel = sourceDir.relativize(p);
                Path dst = targetDir.resolve(rel);
                if (Files.isDirectory(p)) {
                    Files.createDirectories(dst);
                } else {
                    if (dst.getParent() != null) {
                        Files.createDirectories(dst.getParent());
                    }
                    Files.copy(p, dst, StandardCopyOption.REPLACE_EXISTING);
                    count++;
                }
            }
        }
        return count;
    }

    private static void deleteRecursively(Path dir) throws IOException {
        try (Stream<Path> walk = Files.walk(dir)) {
            for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(p);
            }
        }
    }

    private void browseGamePath() {
        String current = gamePathField.getText().trim();
        File initial = current.isBlank() ? new File(".") : new File(current);
        JFileChooser fc = new JFileChooser(initial.exists() ? initial : new File("."));
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        fc.setDialogTitle(I18n.pick("Выберите папку Vintage Story", "Select Vintage Story Folder"));
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            String chosen = fc.getSelectedFile().getAbsolutePath();
            gamePathField.setText(chosen);
            saveGamePathToPrefs(chosen);
        }
    }

    private String resolveConfiguredGamePath() {
        String path = ModelCreator.prefs != null
                ? ModelCreator.prefs.get("vsGamePath", CSharpScaffoldGenerator.DEFAULT_VS_GAME_PATH)
                : CSharpScaffoldGenerator.DEFAULT_VS_GAME_PATH;
        if (path == null || path.isBlank()) {
            return CSharpScaffoldGenerator.DEFAULT_VS_GAME_PATH;
        }
        return path;
    }

    private String getEffectiveGamePath() {
        String text = gamePathField.getText().trim();
        if (!text.isBlank()) {
            return text;
        }
        String fallback = resolveConfiguredGamePath();
        gamePathField.setText(fallback);
        return fallback;
    }

    private void saveGamePathToPrefs(String path) {
        if (ModelCreator.prefs != null && path != null && !path.isBlank()) {
            ModelCreator.prefs.put("vsGamePath", path.trim());
        }
    }

    private ModWorkspace requireWorkspace() {
        ModWorkspace ws = workspaceSupplier.get();
        if (ws == null) {
            JOptionPane.showMessageDialog(
                    this,
                    I18n.pick(
                            "Сначала откройте или создайте папку мода.",
                            "Please open or create a mod workspace first."),
                    I18n.pick("Нет активного мода", "No Active Mod"),
                    JOptionPane.WARNING_MESSAGE
            );
        }
        return ws;
    }

    private boolean confirmDiscardOrSaveDirty() {
        if (!dirty || currentFile == null) {
            return true;
        }
        int choice = JOptionPane.showConfirmDialog(
                this,
                I18n.pick(
                        "Сохранить изменения в файле " + currentFile.getFileName() + "?",
                        "Save changes to " + currentFile.getFileName() + "?"),
                I18n.pick("Несохранённые изменения", "Unsaved Changes"),
                JOptionPane.YES_NO_CANCEL_OPTION
        );
        if (choice == JOptionPane.YES_OPTION) {
            return saveCurrentFile(true);
        }
        if (choice == JOptionPane.NO_OPTION) {
            dirty = false;
            updateEditorHeader();
            return true;
        }
        return false;
    }

    private void restoreListSelection() {
        suppressListSelection = true;
        try {
            if (currentFile != null) {
                int idx = indexOfPath(currentFile);
                if (idx >= 0) {
                    fileList.setSelectedIndex(idx);
                } else {
                    fileList.clearSelection();
                }
            } else {
                fileList.clearSelection();
            }
        } finally {
            suppressListSelection = false;
        }
    }

    private void clearEditor() {
        suppressDirty = true;
        try {
            currentFile = null;
            dirty = false;
            codeEditor.setText("");
            codeEditor.setEnabled(false);
        } finally {
            suppressDirty = false;
        }
        updateEditorHeader();
    }

    private void updateEditorHeader() {
        if (currentFile == null) {
            editorFileLabel.setText(I18n.pick("Файл не выбран", "No file selected"));
            editorFileLabel.setForeground(VsTheme.TEXT_MUTED);
            saveFileBtn.setEnabled(false);
            return;
        }

        ModWorkspace ws = workspaceSupplier.get();
        String display = currentFile.getFileName().toString();
        if (ws != null && currentFile.startsWith(ws.getRootDir())) {
            display = ws.getRootDir().relativize(currentFile).toString().replace('\\', '/');
        }
        if (dirty) {
            display = display + "  * " + I18n.pick("(не сохранено)", "(unsaved)");
            editorFileLabel.setForeground(VsTheme.ACCENT_BRIGHT);
        } else {
            editorFileLabel.setForeground(VsTheme.TEXT_PRIMARY);
        }
        editorFileLabel.setText(display);
        saveFileBtn.setEnabled(true);
    }

    private void setBuildButtonsRunning(boolean running) {
        initProjectBtn.setEnabled(!running);
        newClassBtn.setEnabled(!running);
        buildBtn.setEnabled(!running);
        buildDeployBtn.setEnabled(!running);
        cancelBuildBtn.setEnabled(running);
    }

    private void appendConsole(String line) {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> appendConsole(line));
            return;
        }
        buildConsole.append(line + "\n");
        buildConsole.setCaretPosition(buildConsole.getDocument().getLength());
    }

    private List<Path> listSourceFiles(Path srcDir) {
        List<Path> results = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(srcDir)) {
            walk.filter(Files::isRegularFile)
                    .filter(p -> !isInsideBuildOutput(srcDir, p))
                    .filter(p -> {
                        String name = p.getFileName().toString().toLowerCase(Locale.ROOT);
                        return name.endsWith(".cs") || name.endsWith(".csproj");
                    })
                    .sorted((a, b) -> {
                        boolean aProj = a.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".csproj");
                        boolean bProj = b.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".csproj");
                        if (aProj != bProj) {
                            return aProj ? -1 : 1;
                        }
                        return a.toString().compareToIgnoreCase(b.toString());
                    })
                    .forEach(p -> results.add(p.toAbsolutePath().normalize()));
        } catch (IOException ignored) {
        }
        return results;
    }

    private static boolean isInsideBuildOutput(Path srcDir, Path file) {
        Path rel = srcDir.relativize(file);
        for (int i = 0; i < rel.getNameCount() - 1; i++) {
            String segment = rel.getName(i).toString().toLowerCase(Locale.ROOT);
            if ("bin".equals(segment) || "obj".equals(segment)) {
                return true;
            }
        }
        return false;
    }

    private int indexOfPath(Path target) {
        Path norm = target.toAbsolutePath().normalize();
        for (int i = 0; i < fileListModel.getSize(); i++) {
            if (fileListModel.getElementAt(i).equals(norm)) {
                return i;
            }
        }
        return -1;
    }

    private Path chooseInitialFile() {
        for (int i = 0; i < fileListModel.getSize(); i++) {
            Path p = fileListModel.getElementAt(i);
            if (p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".cs")) {
                return p;
            }
        }
        return fileListModel.isEmpty() ? null : fileListModel.getElementAt(0);
    }

    private static String defaultClassNameForKind(ModWorkspace ws, String kind) {
        return switch (kind) {
            case "Block" -> "CustomBlock";
            case "BlockEntity" -> "CustomBlockEntity";
            case "ModSystem" -> CSharpScaffoldGenerator.toPascalCase(ws.getModId()) + "ModSystem";
            default -> "CustomItem";
        };
    }

    private static String stripExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }

    private static String trimTrailingSeparators(String path) {
        String s = path;
        while (s.length() > 3 && (s.endsWith("\\") || s.endsWith("/"))) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    private final class SourceFileRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(
                JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
            JLabel label = (JLabel) super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
            if (value instanceof Path p) {
                ModWorkspace ws = workspaceSupplier.get();
                String text = p.getFileName().toString();
                if (ws != null) {
                    Path srcDir = ws.getRootDir().resolve("src").toAbsolutePath().normalize();
                    if (p.startsWith(srcDir)) {
                        text = srcDir.relativize(p).toString().replace('\\', '/');
                    }
                }
                label.setText(text);
                if (!isSelected) {
                    boolean isCsproj = text.toLowerCase(Locale.ROOT).endsWith(".csproj");
                    label.setForeground(isCsproj ? VsTheme.ACCENT_BRIGHT : VsTheme.TEXT_PRIMARY);
                }
            }
            label.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
            return label;
        }
    }
}
