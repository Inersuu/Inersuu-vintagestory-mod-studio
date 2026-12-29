package at.vintagestory.modelcreator.modstudio.gui;

import at.vintagestory.modelcreator.modstudio.I18n;

import javax.swing.*;
import java.awt.*;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Area;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * GlassPane spotlight coach-mark tutorial:
 * - Dims the window with a glowing warm-brass cutout around the exact active parameter.
 * - Positions a floating callout card right next to the highlighted control.
 * - Animates explanation text smoothly letter-by-letter with per-character alpha fade-in.
 * - Provides 3 clear controls: Back, Next, and Close (X).
 */
public class TutorialOverlayPanel extends JPanel {

    private static final int TIMER_MS = 16;
    private static final float CHAR_STEP_MS = 17f;
    private static final float CHAR_FADE_MS = 170f;
    private static final float SPOT_MOVE_MS = 220f;
    private static final int CALLOUT_WIDTH = 430;
    private static final int SPOT_PAD = 6;
    private static final int GAP = 14;

    private enum Placement { BELOW, ABOVE, RIGHT, LEFT, FLOATING }

    private final List<TutorialStep> steps;
    private final IntConsumer onSelectTab;
    private final Runnable onClose;

    private int currentStepIndex = 0;
    private long textStartNanos = 0L;
    private long spotStartNanos = 0L;

    private Rectangle prevSpotRect = null;
    private Rectangle targetSpotRect = null;
    private Rectangle renderedSpotRect = null;
    private Placement currentPlacement = Placement.BELOW;

    private final Timer animTimer;

    // Floating Callout Card
    private final JPanel calloutCard;
    private final JLabel stepBadge = new JLabel();
    private final JLabel paramTitleLabel = new JLabel();
    private final JButton backBtn = new JButton();
    private final JButton chaptersBtn = new JButton();
    private final JButton nextBtn = new JButton();
    private final JToggleButton instantTextBtn = new JToggleButton("⚡");
    private final JButton closeBtn = new JButton("✕");
    private final JComponent progressBar;
    private final LetterFadeCanvas textCanvas = new LetterFadeCanvas();
    private boolean instantText = false;

    public record ChapterInfo(String title, int startStepIndex, int endStepIndex) {}

    private final List<ChapterInfo> chapters = new ArrayList<>();

    public TutorialOverlayPanel(List<TutorialStep> steps, IntConsumer onSelectTab, Runnable onClose) {
        this.steps = steps;
        this.onSelectTab = onSelectTab;
        this.onClose = onClose;

        setOpaque(false);
        setLayout(null);
        setVisible(false);

        // Absorb mouse clicks outside callout card so user focuses on walkthrough
        addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                e.consume();
            }
        });

        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                if (isVisible()) {
                    recomputeTargetBounds(false);
                }
            }
        });

        // Build floating callout card
        calloutCard = new JPanel(new BorderLayout(0, 8)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(new Color(0x2B, 0x25, 0x20, 248));
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
                g2.setColor(VsTheme.ACCENT);
                g2.setStroke(new BasicStroke(1.6f));
                g2.drawRoundRect(1, 1, getWidth() - 2, getHeight() - 2, 12, 12);
                g2.dispose();
            }
        };
        calloutCard.setOpaque(false);
        calloutCard.setBorder(BorderFactory.createEmptyBorder(11, 13, 11, 13));

        // Card header: badge + param title + Close X button
        JPanel header = new JPanel(new BorderLayout(8, 0));
        header.setOpaque(false);

        JPanel titleWrap = new JPanel(new BorderLayout(6, 0));
        titleWrap.setOpaque(false);

        stepBadge.setOpaque(true);
        stepBadge.setBackground(VsTheme.ACCENT_BTN_BG);
        stepBadge.setForeground(VsTheme.ACCENT_BTN_FG);
        stepBadge.setFont(stepBadge.getFont().deriveFont(Font.BOLD, 11f));
        stepBadge.setBorder(BorderFactory.createEmptyBorder(2, 7, 2, 7));

        paramTitleLabel.setForeground(VsTheme.ACCENT_BRIGHT);
        paramTitleLabel.setFont(paramTitleLabel.getFont().deriveFont(Font.BOLD, 13.5f));

        titleWrap.add(stepBadge, BorderLayout.WEST);
        titleWrap.add(paramTitleLabel, BorderLayout.CENTER);
        header.add(titleWrap, BorderLayout.CENTER);

        JPanel headerActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        headerActions.setOpaque(false);

        instantTextBtn.setFocusable(false);
        instantTextBtn.setFont(instantTextBtn.getFont().deriveFont(Font.BOLD, 12f));
        instantTextBtn.setMargin(new Insets(1, 6, 1, 6));
        instantTextBtn.setToolTipText(I18n.pick(
                "Мгновенный вывод текста (без анимации букв)",
                "Instant text (skip letter-by-letter animation)"
        ));
        instantTextBtn.addActionListener(e -> {
            instantText = instantTextBtn.isSelected();
            if (instantText) {
                textStartNanos -= 30_000_000_000L;
                textCanvas.repaint();
            }
        });

        closeBtn.setFocusable(false);
        closeBtn.setFont(closeBtn.getFont().deriveFont(Font.BOLD, 12f));
        closeBtn.setMargin(new Insets(1, 7, 1, 7));
        closeBtn.setToolTipText(I18n.pick("Закрыть обучение (Esc)", "Close tutorial (Esc)"));
        closeBtn.addActionListener(e -> stopAndClose());

        headerActions.add(instantTextBtn);
        headerActions.add(closeBtn);
        header.add(headerActions, BorderLayout.EAST);
        calloutCard.add(header, BorderLayout.NORTH);

        // Card body: letter-by-letter fading canvas
        textCanvas.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                // Click on text immediately completes letter reveal
                textStartNanos -= 30_000_000_000L;
                textCanvas.repaint();
            }
        });
        calloutCard.add(textCanvas, BorderLayout.CENTER);

        // Card footer: sleek warm-brass progress bar + Back & Next buttons (plus X in header = 3 controls)
        progressBar = new JComponent() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth();
                int h = getHeight();
                g2.setColor(new Color(0x46, 0x3D, 0x35));
                g2.fillRoundRect(0, 0, w, h, h, h);
                if (!steps.isEmpty()) {
                    float frac = Math.min(1f, Math.max(0f, (currentStepIndex + 1f) / steps.size()));
                    int fillW = Math.max(h, Math.round(w * frac));
                    g2.setColor(VsTheme.ACCENT_BRIGHT);
                    g2.fillRoundRect(0, 0, Math.min(w, fillW), h, h, h);
                }
                g2.dispose();
            }
        };
        progressBar.setOpaque(false);
        progressBar.setPreferredSize(new Dimension(CALLOUT_WIDTH - 26, 4));

        JPanel footer = new JPanel(new BorderLayout(0, 7));
        footer.setOpaque(false);
        footer.add(progressBar, BorderLayout.NORTH);

        JPanel footerBtns = new JPanel(new BorderLayout(8, 0));
        footerBtns.setOpaque(false);

        buildChapterIndex();

        backBtn.setText(I18n.pick("← Назад", "← Back"));
        backBtn.setFocusable(false);
        backBtn.addActionListener(e -> goToStep(currentStepIndex - 1));

        chaptersBtn.setText(I18n.pick("Главы ▾", "Chapters ▾"));
        chaptersBtn.setFocusable(false);
        chaptersBtn.setToolTipText(I18n.pick("Быстрый переход к нужному разделу обучения", "Jump directly to any tutorial chapter"));
        chaptersBtn.addActionListener(e -> showChaptersPopup());

        nextBtn.setText(I18n.pick("Далее →", "Next →"));
        nextBtn.setFocusable(false);
        VsTheme.styleAccentButton(nextBtn);
        nextBtn.addActionListener(e -> {
            if (currentStepIndex >= steps.size() - 1) {
                stopAndClose();
            } else {
                goToStep(currentStepIndex + 1);
            }
        });

        footerBtns.add(backBtn, BorderLayout.WEST);
        if (!chapters.isEmpty()) {
            JPanel centerWrap = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
            centerWrap.setOpaque(false);
            centerWrap.add(chaptersBtn);
            footerBtns.add(centerWrap, BorderLayout.CENTER);
        }
        footerBtns.add(nextBtn, BorderLayout.EAST);
        footer.add(footerBtns, BorderLayout.SOUTH);
        calloutCard.add(footer, BorderLayout.SOUTH);

        add(calloutCard);

        // Keyboard support
        registerKeyboardAction(e -> stopAndClose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), WHEN_IN_FOCUSED_WINDOW);
        registerKeyboardAction(e -> goToStep(currentStepIndex - 1), KeyStroke.getKeyStroke(KeyEvent.VK_LEFT, 0), WHEN_IN_FOCUSED_WINDOW);
        registerKeyboardAction(e -> {
            if (currentStepIndex >= steps.size() - 1) stopAndClose();
            else goToStep(currentStepIndex + 1);
        }, KeyStroke.getKeyStroke(KeyEvent.VK_RIGHT, 0), WHEN_IN_FOCUSED_WINDOW);

        animTimer = new Timer(TIMER_MS, e -> onAnimationTick());
    }

    public void start() {
        if (steps.isEmpty()) return;
        prevSpotRect = null;
        targetSpotRect = null;
        renderedSpotRect = null;
        setVisible(true);
        goToStep(0);
    }

    public void stopAndClose() {
        animTimer.stop();
        setVisible(false);
        if (onClose != null) {
            onClose.run();
        }
    }

    public int getStepCount() {
        return steps.size();
    }

    public int getCurrentStepIndex() {
        return currentStepIndex;
    }

    public List<ChapterInfo> getChapters() {
        return List.copyOf(chapters);
    }

    public void jumpToChapter(int chapterIndex) {
        if (chapterIndex >= 0 && chapterIndex < chapters.size()) {
            goToStep(chapters.get(chapterIndex).startStepIndex());
        }
    }

    public boolean isInstantTextEnabled() {
        return instantText;
    }

    public void setInstantTextEnabled(boolean enabled) {
        this.instantText = enabled;
        instantTextBtn.setSelected(enabled);
        if (enabled) {
            textStartNanos -= 30_000_000_000L;
            textCanvas.repaint();
        }
    }

    private void buildChapterIndex() {
        chapters.clear();
        if (steps == null || steps.isEmpty()) return;
        String currentName = null;
        int start = 0;
        for (int i = 0; i < steps.size(); i++) {
            String ch = steps.get(i).chapter();
            if (ch == null || ch.isBlank()) continue;
            if (currentName == null) {
                currentName = ch;
                start = i;
            } else if (!ch.equals(currentName)) {
                chapters.add(new ChapterInfo(currentName, start, i - 1));
                currentName = ch;
                start = i;
            }
        }
        if (currentName != null) {
            chapters.add(new ChapterInfo(currentName, start, steps.size() - 1));
        }
    }

    private void showChaptersPopup() {
        if (chapters.isEmpty()) return;
        JPopupMenu menu = new JPopupMenu();
        menu.setBackground(VsTheme.BG_PANEL);
        menu.setBorder(BorderFactory.createLineBorder(VsTheme.ACCENT, 1));
        for (int i = 0; i < chapters.size(); i++) {
            ChapterInfo ch = chapters.get(i);
            boolean active = currentStepIndex >= ch.startStepIndex() && currentStepIndex <= ch.endStepIndex();
            String prefix = active ? "● " : "   ";
            String range = " (" + (ch.startStepIndex() + 1) + "–" + (ch.endStepIndex() + 1) + ")";
            JMenuItem item = new JMenuItem(prefix + ch.title() + range);
            if (active) {
                item.setFont(item.getFont().deriveFont(Font.BOLD));
                item.setForeground(VsTheme.ACCENT_BRIGHT);
            }
            int targetStep = ch.startStepIndex();
            item.addActionListener(ev -> goToStep(targetStep));
            menu.add(item);
        }
        menu.show(chaptersBtn, 0, -menu.getPreferredSize().height - 4);
    }

    private int computeCardWidth() {
        int hostW = getWidth();
        if (hostW <= 0) return CALLOUT_WIDTH;
        return Math.min(CALLOUT_WIDTH, Math.max(290, hostW - 40));
    }

    public void goToStep(int index) {
        if (index < 0 || index >= steps.size()) {
            return;
        }
        currentStepIndex = index;
        TutorialStep step = steps.get(currentStepIndex);

        stepBadge.setText((currentStepIndex + 1) + " / " + steps.size());
        paramTitleLabel.setText(step.title());
        backBtn.setEnabled(currentStepIndex > 0);
        nextBtn.setText(currentStepIndex >= steps.size() - 1
                ? I18n.pick("Готово ✓", "Finish ✓")
                : I18n.pick("Далее →", "Next →"));

        if (step.tabIndex() >= 0 && onSelectTab != null) {
            onSelectTab.accept(step.tabIndex());
        }
        step.runBeforeShow();
        progressBar.repaint();

        textStartNanos = instantText ? (System.nanoTime() - 30_000_000_000L) : System.nanoTime();
        textCanvas.setText(step.text(), computeCardWidth() - 28);

        // Let Swing finish tab / sub-tab layout & scrolling before measuring exact component coordinates
        SwingUtilities.invokeLater(() -> {
            if (!isVisible()) return;
            JComponent target = step.resolveTarget();
            if (target != null) {
                Container rootAncestor = SwingUtilities.getWindowAncestor(target);
                if (rootAncestor != null) {
                    rootAncestor.validate();
                }
                if (target.isShowing()) {
                    target.scrollRectToVisible(new Rectangle(0, 0, target.getWidth(), target.getHeight()));
                    Container vp = SwingUtilities.getAncestorOfClass(JViewport.class, target);
                    if (vp != null) {
                        vp.revalidate();
                        vp.doLayout();
                    }
                }
            }
            SwingUtilities.invokeLater(() -> {
                if (!isVisible()) return;
                recomputeTargetBounds(true);
                animTimer.restart();
            });
        });
    }

    private void recomputeTargetBounds(boolean animateMove) {
        TutorialStep step = steps.get(currentStepIndex);
        JComponent target = step.resolveTarget();
        Rectangle nextRect = null;

        if (target != null && target.isShowing() && isShowing()) {
            Rectangle raw = SwingUtilities.convertRectangle(
                    target,
                    new Rectangle(0, 0, target.getWidth(), target.getHeight()),
                    this
            );
            // Clip to ancestor JViewport if inside a scroll pane
            Container vp = SwingUtilities.getAncestorOfClass(JViewport.class, target);
            if (vp instanceof JViewport viewport && viewport.isShowing()) {
                Rectangle vpRect = SwingUtilities.convertRectangle(
                        viewport,
                        new Rectangle(0, 0, viewport.getWidth(), viewport.getHeight()),
                        this
                );
                raw = raw.intersection(vpRect);
            }
            if (raw.width > 4 && raw.height > 4) {
                nextRect = raw;
            }
        }

        if (animateMove && renderedSpotRect != null && nextRect != null) {
            prevSpotRect = new Rectangle(renderedSpotRect);
            targetSpotRect = nextRect;
            spotStartNanos = System.nanoTime();
        } else {
            prevSpotRect = nextRect;
            targetSpotRect = nextRect;
            renderedSpotRect = nextRect;
        }
        positionCalloutCard(renderedSpotRect != null ? renderedSpotRect : targetSpotRect);
        repaint();
    }

    private void positionCalloutCard(Rectangle spot) {
        int cardW = computeCardWidth();
        TutorialStep activeStep = steps.get(currentStepIndex);
        textCanvas.setText(activeStep.text(), cardW - 28);
        int textH = textCanvas.getComputedHeight();
        int cardH = Math.max(138, textH + 108);

        int glassW = Math.max(cardW + 24, getWidth());
        int glassH = Math.max(cardH + 24, getHeight());

        if (spot == null) {
            currentPlacement = Placement.FLOATING;
            calloutCard.setBounds((glassW - cardW) / 2, (glassH - cardH) / 2, cardW, cardH);
            calloutCard.revalidate();
            return;
        }

        int padTop = spot.y - SPOT_PAD;
        int padBottom = spot.y + spot.height + SPOT_PAD;
        int padLeft = spot.x - SPOT_PAD;
        int padRight = spot.x + spot.width + SPOT_PAD;
        int spotCenterX = spot.x + spot.width / 2;
        int spotCenterY = spot.y + spot.height / 2;

        int x;
        int y;

        if (padBottom + GAP + cardH + 10 <= glassH) {
            currentPlacement = Placement.BELOW;
            x = clamp(spotCenterX - cardW / 2, 12, glassW - cardW - 12);
            y = padBottom + GAP;
        } else if (padTop - GAP - cardH >= 10) {
            currentPlacement = Placement.ABOVE;
            x = clamp(spotCenterX - cardW / 2, 12, glassW - cardW - 12);
            y = padTop - GAP - cardH;
        } else if (padRight + GAP + cardW + 10 <= glassW) {
            currentPlacement = Placement.RIGHT;
            x = padRight + GAP;
            y = clamp(spotCenterY - cardH / 2, 12, glassH - cardH - 12);
        } else if (padLeft - GAP - cardW >= 10) {
            currentPlacement = Placement.LEFT;
            x = padLeft - GAP - cardW;
            y = clamp(spotCenterY - cardH / 2, 12, glassH - cardH - 12);
        } else {
            currentPlacement = Placement.FLOATING;
            x = clamp(glassW - cardW - 18, 12, glassW - cardW - 12);
            y = clamp(glassH - cardH - 18, 12, glassH - cardH - 12);
        }

        calloutCard.setBounds(x, y, cardW, cardH);
        calloutCard.revalidate();
    }

    private void onAnimationTick() {
        boolean movingSpot = false;
        if (prevSpotRect != null && targetSpotRect != null) {
            float elapsedSpot = (System.nanoTime() - spotStartNanos) / 1_000_000f;
            float t = Math.min(1f, elapsedSpot / SPOT_MOVE_MS);
            float e = easeOutCubic(t);
            renderedSpotRect = new Rectangle(
                    lerp(prevSpotRect.x, targetSpotRect.x, e),
                    lerp(prevSpotRect.y, targetSpotRect.y, e),
                    lerp(prevSpotRect.width, targetSpotRect.width, e),
                    lerp(prevSpotRect.height, targetSpotRect.height, e)
            );
            positionCalloutCard(renderedSpotRect);
            movingSpot = t < 1f;
        }

        boolean fadingText = !textCanvas.isFullyRevealed();
        textCanvas.repaint();
        repaint();

        if (!movingSpot && !fadingText) {
            animTimer.stop();
        }
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        // Dimmed warm-dark backdrop with cutout around highlighted parameter
        Area scrim = new Area(new Rectangle(0, 0, getWidth(), getHeight()));
        if (renderedSpotRect != null) {
            RoundRectangle2D hole = new RoundRectangle2D.Double(
                    renderedSpotRect.x - SPOT_PAD,
                    renderedSpotRect.y - SPOT_PAD,
                    renderedSpotRect.width + SPOT_PAD * 2.0,
                    renderedSpotRect.height + SPOT_PAD * 2.0,
                    10, 10
            );
            scrim.subtract(new Area(hole));
            g2.setColor(new Color(14, 11, 9, 148));
            g2.fill(scrim);

            // Soft warm brass outer glow around the highlighted control
            for (int i = 3; i >= 1; i--) {
                g2.setColor(new Color(0xE6, 0xB5, 0x67, 36 - i * 8));
                g2.setStroke(new BasicStroke(i * 3.0f));
                g2.draw(new RoundRectangle2D.Double(
                        renderedSpotRect.x - SPOT_PAD - i,
                        renderedSpotRect.y - SPOT_PAD - i,
                        renderedSpotRect.width + (SPOT_PAD + i) * 2.0,
                        renderedSpotRect.height + (SPOT_PAD + i) * 2.0,
                        12, 12
                ));
            }
            // Crisp highlight ring
            g2.setColor(VsTheme.ACCENT_BRIGHT);
            g2.setStroke(new BasicStroke(2.2f));
            g2.draw(hole);

            // Pointer arrow from callout card toward the highlighted parameter
            drawPointerArrow(g2, renderedSpotRect);
        } else {
            g2.setColor(new Color(14, 11, 9, 148));
            g2.fill(scrim);
        }

        g2.dispose();
    }

    private void drawPointerArrow(Graphics2D g2, Rectangle spot) {
        Rectangle card = calloutCard.getBounds();
        if (card.width <= 0 || currentPlacement == Placement.FLOATING) return;

        int sx = spot.x + spot.width / 2;
        int sy = spot.y + spot.height / 2;
        int ax = clamp(sx, card.x + 22, card.x + card.width - 22);
        int ay = clamp(sy, card.y + 22, card.y + card.height - 22);

        Polygon tri = new Polygon();
        int sz = 9;
        switch (currentPlacement) {
            case BELOW -> {
                tri.addPoint(ax, card.y - sz);
                tri.addPoint(ax - sz, card.y + 1);
                tri.addPoint(ax + sz, card.y + 1);
            }
            case ABOVE -> {
                tri.addPoint(ax, card.y + card.height + sz);
                tri.addPoint(ax - sz, card.y + card.height - 1);
                tri.addPoint(ax + sz, card.y + card.height - 1);
            }
            case RIGHT -> {
                tri.addPoint(card.x - sz, ay);
                tri.addPoint(card.x + 1, ay - sz);
                tri.addPoint(card.x + 1, ay + sz);
            }
            case LEFT -> {
                tri.addPoint(card.x + card.width + sz, ay);
                tri.addPoint(card.x + card.width - 1, ay - sz);
                tri.addPoint(card.x + card.width - 1, ay + sz);
            }
            case FLOATING -> {
                return;
            }
        }
        g2.setColor(new Color(0x2B, 0x25, 0x20, 248));
        g2.fillPolygon(tri);
        g2.setColor(VsTheme.ACCENT);
        g2.setStroke(new BasicStroke(1.5f));
        g2.drawPolygon(tri);
    }

    private static float easeOutCubic(float t) {
        float c = Math.max(0f, Math.min(1f, t));
        float inv = 1f - c;
        return 1f - inv * inv * inv;
    }

    private static int lerp(int a, int b, float t) {
        return Math.round(a + (b - a) * t);
    }

    private static int clamp(int v, int min, int max) {
        if (max < min) return min;
        return Math.max(min, Math.min(max, v));
    }

    /**
     * Renders wrapped text with silky smooth per-letter alpha fade-in (and subtle 2px settle).
     */
    private final class LetterFadeCanvas extends JPanel {
        private final Font textFont = new Font(Font.SANS_SERIF, Font.PLAIN, 13);
        private List<String> wrappedLines = List.of();
        private int totalChars = 0;
        private int computedHeight = 48;

        LetterFadeCanvas() {
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }

        void setText(String text, int maxWidth) {
            FontMetrics fm = getFontMetrics(textFont);
            wrappedLines = wrap(text, fm, Math.max(220, maxWidth));
            totalChars = 0;
            for (String line : wrappedLines) {
                totalChars += line.length();
            }
            int lineH = Math.max(18, fm.getHeight() + 2);
            computedHeight = Math.max(42, wrappedLines.size() * lineH + 6);
            setPreferredSize(new Dimension(maxWidth, computedHeight));
            repaint();
        }

        int getComputedHeight() {
            return computedHeight;
        }

        boolean isFullyRevealed() {
            float elapsedMs = (System.nanoTime() - textStartNanos) / 1_000_000f;
            float endMs = 80f + totalChars * CHAR_STEP_MS + CHAR_FADE_MS + 30f;
            return elapsedMs >= endMs;
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (wrappedLines.isEmpty()) return;

            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setFont(textFont);
            FontMetrics fm = g2.getFontMetrics();
            int lineH = Math.max(18, fm.getHeight() + 2);

            float elapsedMs = (System.nanoTime() - textStartNanos) / 1_000_000f;
            int y = fm.getAscent() + 2;
            int globalIdx = 0;

            for (String line : wrappedLines) {
                // Find fully opaque prefix for fast crisp kerning
                int fullEnd = 0;
                while (fullEnd < line.length()) {
                    float charStart = 60f + (globalIdx + fullEnd) * CHAR_STEP_MS;
                    if ((elapsedMs - charStart) >= CHAR_FADE_MS) {
                        fullEnd++;
                    } else {
                        break;
                    }
                }

                int x = 0;
                if (fullEnd > 0) {
                    String prefix = line.substring(0, fullEnd);
                    g2.setComposite(AlphaComposite.SrcOver);
                    g2.setColor(VsTheme.TEXT_PRIMARY);
                    g2.drawString(prefix, x, y);
                    x += fm.stringWidth(prefix);
                }

                // Draw fading characters individually with smooth alpha + subtle 2px rise
                for (int i = fullEnd; i < line.length(); i++) {
                    float charStart = 60f + (globalIdx + i) * CHAR_STEP_MS;
                    float t = (elapsedMs - charStart) / CHAR_FADE_MS;
                    if (t <= 0f) {
                        break;
                    }
                    float alpha = easeOutCubic(t);
                    float yOff = (1f - alpha) * 2.5f;
                    String ch = String.valueOf(line.charAt(i));

                    g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
                    g2.setColor(VsTheme.TEXT_PRIMARY);
                    g2.drawString(ch, x, Math.round(y + yOff));
                    x += fm.stringWidth(ch);
                }

                globalIdx += line.length();
                y += lineH;
            }
            g2.dispose();
        }

        private List<String> wrap(String text, FontMetrics fm, int maxWidth) {
            List<String> lines = new ArrayList<>();
            if (text == null || text.isBlank()) return lines;
            String[] words = text.split("\\s+");
            StringBuilder cur = new StringBuilder();
            for (String w : words) {
                String cand = cur.isEmpty() ? w : cur + " " + w;
                if (fm.stringWidth(cand) <= maxWidth || cur.isEmpty()) {
                    cur.setLength(0);
                    cur.append(cand);
                } else {
                    lines.add(cur.toString());
                    cur.setLength(0);
                    cur.append(w);
                }
            }
            if (!cur.isEmpty()) lines.add(cur.toString());
            return lines;
        }
    }
}
