package org.zeronura.nulzs.project;

import org.zeronura.nulzs.core.AppUpdater;
import org.zeronura.nulzs.core.Engine;
import org.zeronura.nulzs.core.EngineVersion;
import org.zeronura.nulzs.core.Branding;
import org.zeronura.nulzs.core.TermsAgreement;
import org.zeronura.nulzs.core.UpdateChecker;
import org.zeronura.nulzs.render.Texture;
import org.zeronura.nulzs.core.EngineConfig;
import org.zeronura.nulzs.core.Game;
import org.zeronura.nulzs.graphics2d.Color;
import org.zeronura.nulzs.gui.Gui;
import org.zeronura.nulzs.input.Key;
import org.zeronura.nulzs.scene.Scene;
import org.zeronura.nulzs.ui.Rect;
import org.zeronura.nulzs.ui.Typeface;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Locale;
import org.lwjgl.system.MemoryUtil;
import java.util.List;

/**
 * The screen shown when the engine starts without a project: lists projects to play, creates new blank
 * projects, and sets which project launches by default. Games started from here return to it through
 * {@link Engine#exitToLauncher()}.
 */
public final class ProjectHub implements Game {

    private final Path projectsRoot;
    private final EngineConfig hubConfig;
    private final String initialMessage;

    public ProjectHub(Path projectsRoot, EngineConfig hubConfig, String initialMessage) {
        this.projectsRoot = projectsRoot;
        this.hubConfig = hubConfig;
        this.initialMessage = initialMessage;
    }

    public static EngineConfig config() {
        return EngineConfig.defaults().withTitle("Ryu3D - Project Hub").withSize(960, 600);
    }

    @Override
    public void configureWindow(Engine engine) {
        engine.settings().setFullscreen(false);
        engine.settings().setWindowSize(hubConfig.width(), hubConfig.height());
        engine.applySettings();
        if (!System.getProperty("engine.window", "").matches("\\d+x\\d+")) {
            engine.window().fitPrimaryWorkArea(hubConfig.width(), hubConfig.height());
        }
        engine.window().setResizable(false);
    }

    @Override
    public void start(Engine engine) {
        engine.setLauncher(this, hubConfig);
        engine.scenes().set(new HubScene());
    }

    @Override
    public void stop(Engine engine) {
        engine.window().setResizable(true);
    }

    private final class HubScene extends Scene {

        private static final Color ERROR = Color.rgb(0xF07178);
        private static final Color SUCCESS = Color.rgb(0x7EE787);
        private static final Color ACCENT = Color.rgb(0x6EA8FF);
        private static final Color PRIMARY_TOP = Color.rgb(0x4D8BFF);
        private static final Color PRIMARY_BOTTOM = Color.rgb(0x316CE6);
        private static final Color SURFACE_TOP = Color.rgb(0x181D26);
        private static final Color SURFACE_BOTTOM = Color.rgb(0x13171F);
        private static final Color SURFACE_RECESSED = Color.rgb(0x0E1218);
        private static final Color PANEL = Color.rgb(0x171C25);
        private static final Color ROW = Color.rgb(0x1D232E);
        private static final Color ROW_HOVER = Color.rgb(0x232B38);
        private static final Color BORDER = Color.rgb(0x262F3D);
        private static final Color BORDER_STRONG = Color.rgb(0x364256);

        private enum HelpTab { LEARN, COMMANDS, TOOLS }

        private List<ProjectInfo> projects = List.of();
        private String defaultProject;
        private String newName = "";
        private boolean thirdPerson = true;
        private String status;
        private Color statusColor = ERROR;
        private float scroll;
        private Texture dragon;
        private Texture workshopPreview;
        private HelpTab helpTab = HelpTab.LEARN;
        private boolean sortDefaultFirst = true;
        private String copiedToast;
        private double copiedToastUntil;
        private String filter = "";
        private List<ProjectInfo> filteredProjects = List.of();
        private float previousScale = Float.NaN;
        private float previousTextScale = 3f;
        private float previousPadding = 16f;
        private float previousRadius = 12f;
        private Color previousField;
        private Color previousAccent;
        private Color previousButton;
        private Color previousButtonHover;
        private Color previousButtonPressed;
        private Color previousOutline;
        private Gui.ButtonPainter previousButtonPainter;
        private final AppUpdater updater = new AppUpdater();
        private volatile UpdateChecker.ReleaseInfo availableUpdate;
        private volatile boolean updateModalOpen;
        private volatile boolean termsModalOpen;
        private volatile boolean quitRequested;
        private volatile boolean checkingUpdates;
        private volatile String updateStatusText = "";
        private volatile Color updateStatusColor = ACCENT;
        private float notesScroll;
        private boolean readingAcceptedTerms;
        private boolean viewingTerms;
        private boolean updateLinkCopied;
        private boolean updateTermsAccepted;
        private boolean updateTermsWarning;

        @Override
        protected void onStart() {
            setBackgroundColor(Color.rgb(0x0E1117));
            previousScale = Gui.fixedScale();
            Gui.Style style = engine().gui().style();
            previousTextScale = style.textScale;
            previousPadding = style.padding;
            previousRadius = style.radius;
            previousField = style.field;
            previousAccent = style.accent;
            previousButton = style.button;
            previousButtonHover = style.buttonHover;
            previousButtonPressed = style.buttonPressed;
            previousOutline = style.outline;
            previousButtonPainter = style.buttonPainter;

            style.textScale = 1.75f;
            style.padding = 10f;
            style.radius = 7f;
            style.field = SURFACE_RECESSED;
            style.accent = ACCENT;
            style.button = Color.rgb(0x1F2632);
            style.buttonHover = Color.rgb(0x283140);
            style.buttonPressed = Color.rgb(0x323E52);
            style.outline = BORDER_STRONG;
            style.buttonPainter = (g, r, label, hover, held) -> {
                Color top = held ? style.buttonPressed : hover ? style.buttonHover : Color.rgb(0x242C3A);
                Color bottom = held ? style.buttonPressed : hover ? Color.rgb(0x212836) : style.button;
                g.rounded(r, style.radius, top, bottom);
                g.roundedOutline(r, style.radius, 1f, hover ? ACCENT.withAlpha(0.65f) : BORDER_STRONG);
                g.textCentered(label, r, 1.55f, hover ? Color.WHITE : Color.rgb(0xDDE3EE));
            };
            applyScale();
            dragon = Branding.loadMark();
            try (var stream = ProjectHub.class.getResourceAsStream("/samples/Skyglass/preview.jpg")) {
                if (stream != null) {
                    byte[] bytes = stream.readAllBytes();
                    ByteBuffer encoded = MemoryUtil.memAlloc(bytes.length);
                    try {
                        workshopPreview = Texture.fromMemory(encoded.put(bytes).flip());
                    } finally {
                        MemoryUtil.memFree(encoded);
                    }
                }
            } catch (IOException | RuntimeException ex) {
                System.err.println("[Hub] Could not load workshop preview: " + ex.getMessage());
            }
            status = initialMessage;
            refresh();
            termsModalOpen = !TermsAgreement.isAccepted();
            updateTermsAccepted = TermsAgreement.isAccepted();
            if (UpdateChecker.isAutoCheckEnabled()) {
                runUpdateCheck(false, false);
            }
        }

        private void runUpdateCheck(boolean ignoreSkipped, boolean openDialogOnUpdate) {
            if (checkingUpdates) {
                return;
            }
            checkingUpdates = true;
            updateStatusText = "Checking for updates...";
            updateStatusColor = ACCENT;
            UpdateChecker.checkAsync(ignoreSkipped, result -> {
                checkingUpdates = false;
                if (result.error() != null) {
                    updateStatusText = "Update check failed";
                    updateStatusColor = ERROR;
                    return;
                }
                if (result.updateAvailable() != null) {
                    availableUpdate = result.updateAvailable();
                    updateStatusText = "Update " + availableUpdate.tag() + " available";
                    updateStatusColor = ACCENT;
                    if (!termsModalOpen && (openDialogOnUpdate || !ignoreSkipped)) {
                        updateModalOpen = true;
                    }
                } else {
                    availableUpdate = null;
                    updateStatusText = "Up to date (v" + EngineVersion.current() + ")";
                    updateStatusColor = SUCCESS;
                }
            });
        }

        @Override
        protected void onExit() {
            Gui.setFixedScale(previousScale);
            Gui.Style style = engine().gui().style();
            style.textScale = previousTextScale;
            style.padding = previousPadding;
            style.radius = previousRadius;
            style.field = previousField;
            style.accent = previousAccent;
            style.button = previousButton;
            style.buttonHover = previousButtonHover;
            style.buttonPressed = previousButtonPressed;
            style.outline = previousOutline;
            style.buttonPainter = previousButtonPainter;
            if (dragon != null) dragon.delete();
            if (workshopPreview != null) workshopPreview.delete();
        }

        private void applyScale() {
            int w = engine().width();
            int h = engine().height();
            if (w > 0 && h > 0) {
                // Framebuffer dimensions already include the display pixel density.
                Gui.setFixedScale(Math.min(w / 1152f, h / 720f));
            }
        }

        private void refresh() {
            projects = Projects.list(projectsRoot);
            defaultProject = Projects.activeProject(Projects.SETTINGS_FILE).orElse(null);
            filterProjects();
        }

        private void filterProjects() {
            String query = filter.strip().toLowerCase(Locale.ROOT);
            filteredProjects = projects.stream()
                    .filter(p -> query.isEmpty() || p.name().toLowerCase(Locale.ROOT).contains(query))
                    .sorted((a, b) -> {
                        if (sortDefaultFirst && defaultProject != null) {
                            boolean ad = a.name().equalsIgnoreCase(defaultProject);
                            boolean bd = b.name().equalsIgnoreCase(defaultProject);
                            if (ad != bd) return ad ? -1 : 1;
                        }
                        return String.CASE_INSENSITIVE_ORDER.compare(a.name(), b.name());
                    })
                    .toList();
            scroll = 0f;
        }

        @Override
        protected void onUpdate(float dt) {
            if (quitRequested) {
                quitRequested = false;
                engine().quit();
                return;
            }
            if (input().isKeyPressed(Key.ESCAPE) && !engine().gui().hasKeyboardFocus()) {
                if (termsModalOpen && readingAcceptedTerms) {
                    termsModalOpen = false;
                } else if (updateModalOpen && !updater.busy()) {
                    updateModalOpen = false;
                } else if (!updateModalOpen) {
                    engine().quit();
                }
            }
        }

        @Override
        protected void onGui(Gui gui) {
            applyScale();
            float width = gui.width();
            float height = gui.height();
            float outerPad = Math.max(28f, width * 0.032f);
            float containerW = Math.min(1140f, width - 2f * outerPad);
            float cx = (width - containerW) * 0.5f;
            float cy = Math.max(24f, height * 0.035f);

            // Subtle ambient studio glow behind the header
            gui.circle(cx + 80f, cy + 28f, 220f, ACCENT.withAlpha(0.045f));
            gui.circle(cx + containerW - 120f, cy + 20f, 180f, Color.rgb(0x4C8DFF).withAlpha(0.035f));

            boolean modal = termsModalOpen || (updateModalOpen && availableUpdate != null);
            if (modal) {
                gui.clearFocus();
                gui.setPointerBlocked(true);
            }
            // Header bar
            float logoSize = 54f;
            Rect logoBox = new Rect(cx, cy, logoSize, logoSize);
            gui.glow(logoBox, 12f, 10f, ACCENT.withAlpha(0.10f));
            gui.rounded(logoBox, 12f, Color.rgb(0x1B2330), Color.rgb(0x131821));
            gui.roundedOutline(logoBox, 12f, 1f, BORDER_STRONG);
            float titleX = cx + logoSize + 16f;
            if (dragon != null) {
                gui.image(dragon, new Rect(cx + 7f, cy + 7f, logoSize - 14f, logoSize - 14f), Color.WHITE);
            }
            float titleScale = 3.2f;
            float subtitleScale = 1.48f;
            gui.text("Ryu3D", titleX, cy + 4f, titleScale, Color.WHITE, Color.rgb(0xD3E3FF), Typeface.HEADING);
            float subY = cy + gui.textHeight(titleScale) + 12f;
            gui.text("Project Hub", titleX, subY, subtitleScale, gui.style().mutedText);
            float verX = titleX + gui.textWidth("Project Hub", subtitleScale) + 10f;
            String verText = "v" + EngineVersion.current();
            float verW = gui.textWidth(verText, 1.28f) + 14f;
            Rect verPill = new Rect(verX, subY - 3f, verW, 20f);
            gui.rounded(verPill, 10f, ACCENT.withAlpha(0.12f));
            gui.roundedOutline(verPill, 10f, 1f, ACCENT.withAlpha(0.32f));
            gui.textCentered(verText, verPill, 1.28f, ACCENT);

            UpdateChecker.ReleaseInfo pendingUpdate = availableUpdate;
            // Update button + status pill aligned to right of header, vertically centered with logo
            float headerCY = cy + logoSize * 0.5f;
            float actionW = 188f;
            float actionH = 34f;
            Rect checkBtn = new Rect(cx + containerW - actionW, headerCY - actionH * 0.5f, actionW, actionH);
            if (pendingUpdate != null) {
                if (primaryButton(gui, "hub-update", "Update " + pendingUpdate.tag(), checkBtn)) {
                    if (!updateModalOpen && updater.state() == AppUpdater.State.FAILED) updater.reset();
                    updateModalOpen = true;
                }
            } else {
                String label = checkingUpdates ? "Checking..." : "Check for Updates";
                if (gui.button("hub-check-updates", label, checkBtn)) {
                    runUpdateCheck(true, true);
                }
            }
            if (pendingUpdate == null && !checkingUpdates && !updateStatusText.isEmpty()) {
                float pillScale = 1.38f;
                float statusW = gui.textWidth(updateStatusText, pillScale);
                Rect pill = new Rect(checkBtn.x() - statusW - 40f, headerCY - 14f, statusW + 28f, 28f);
                gui.rounded(pill, 14f, updateStatusColor.withAlpha(0.12f));
                gui.roundedOutline(pill, 14f, 1f, updateStatusColor.withAlpha(0.38f));
                gui.circle(pill.x() + 12f, pill.centerY(), 3.2f, updateStatusColor);
                gui.text(updateStatusText, pill.x() + 20f, pill.centerY() - gui.textHeight(pillScale) * 0.5f,
                        pillScale, updateStatusColor);
            }

            float top = cy + logoSize + 22f;
            float bottomMargin = Math.max(24f, height * 0.04f);
            float bodyH = Math.max(360f, height - top - bottomMargin);
            float gap = 20f;
            float listWidth = Math.round(containerW * 0.57f);
            Rect listPanel = new Rect(cx, top, listWidth, bodyH);
            drawCard(gui, listPanel);
            drawProjectList(gui, listPanel);

            float sideX = cx + listWidth + gap;
            float sideWidth = containerW - listWidth - gap;
            float createH = 246f;
            Rect createPanel = new Rect(sideX, top, sideWidth, createH);
            drawCard(gui, createPanel);
            drawCreatePanel(gui, createPanel);

            Rect helpPanel = new Rect(sideX, top + createH + gap, sideWidth, bodyH - createH - gap);
            drawCard(gui, helpPanel);
            drawHelp(gui, helpPanel);

            if (modal) gui.setPointerBlocked(false);
            if (termsModalOpen) {
                drawTermsModal(gui, width, height);
            } else if (updateModalOpen && pendingUpdate != null) {
                drawUpdateModal(gui, pendingUpdate, width, height);
            }
        }

        private void drawCard(Gui gui, Rect rect) {
            gui.rounded(rect, 10f, SURFACE_TOP, SURFACE_BOTTOM);
            gui.roundedOutline(rect, 10f, 1f, BORDER);
        }

        private boolean primaryButton(Gui gui, String id, String label, Rect rect) {
            boolean hover = gui.hovered(rect);
            boolean clicked = gui.clicked(id, rect);
            Color top = hover ? PRIMARY_TOP.lerp(Color.WHITE, 0.12f) : PRIMARY_TOP;
            Color bottom = hover ? PRIMARY_BOTTOM.lerp(Color.WHITE, 0.08f) : PRIMARY_BOTTOM;
            gui.glow(rect, 7f, hover ? 8f : 4f, PRIMARY_TOP.withAlpha(hover ? 0.28f : 0.14f));
            gui.rounded(rect, 7f, top, bottom);
            gui.roundedOutline(rect, 7f, 1f, Color.WHITE.withAlpha(hover ? 0.28f : 0.14f));
            gui.textCentered(label, rect, 1.55f, Color.WHITE);
            return clicked;
        }

        private boolean ghostButton(Gui gui, String id, String label, Rect rect) {
            boolean hover = gui.hovered(rect);
            boolean clicked = gui.clicked(id, rect);
            if (hover) {
                gui.rounded(rect, 6f, Color.rgb(0x222936));
            }
            gui.textCentered(label, rect, 1.42f, hover ? Color.WHITE : gui.style().mutedText);
            return clicked;
        }

        private void drawTermsModal(Gui gui, float width, float height) {
            gui.rect(new Rect(0f, 0f, width, height), new Color(0f, 0f, 0f, 0.65f));
            float mw = Math.min(560f, width - 60f);
            float mh = Math.min(410f, height - 60f);
            Rect box = new Rect((width - mw) * 0.5f, (height - mh) * 0.5f, mw, mh);
            gui.panel(box, PANEL);
            gui.roundedOutline(box, 8f, 1.5f, ACCENT.withAlpha(0.55f));
            float pad = 18f;
            gui.text("Ryu3D License & Terms Agreement", box.x() + pad, box.y() + pad, 2.0f, Color.WHITE);
            Rect notesBox = new Rect(box.x() + pad, box.y() + pad + 34f, box.width() - 2f * pad,
                    box.height() - 2f * pad - 84f);
            drawScrollableText(gui, notesBox, TermsAgreement.TEXT);
            float btnY = box.y() + box.height() - pad - 34f;
            if (readingAcceptedTerms) {
                if (gui.button("hub-terms-close", "Done", new Rect(box.x() + box.width() - pad - 100f, btnY, 100f, 34f))) {
                    termsModalOpen = false;
                }
                return;
            }
            if (gui.button("hub-terms-decline", "Decline & Quit", new Rect(box.x() + pad, btnY, 140f, 34f))) {
                engine().quit();
            }
            if (gui.button("hub-terms-accept", "I Accept", new Rect(box.x() + box.width() - pad - 120f, btnY, 120f, 34f))) {
                TermsAgreement.accept();
                updateTermsAccepted = true;
                termsModalOpen = false;
                if (availableUpdate != null) {
                    updateModalOpen = true;
                }
            }
        }

        private void drawUpdateModal(Gui gui, UpdateChecker.ReleaseInfo release, float width, float height) {
            gui.rect(new Rect(0f, 0f, width, height), new Color(0f, 0f, 0f, 0.58f));
            float mw = Math.min(580f, width - 60f);
            float mh = Math.min(450f, height - 60f);
            Rect box = new Rect((width - mw) * 0.5f, (height - mh) * 0.5f, mw, mh);
            gui.panel(box, PANEL);
            gui.roundedOutline(box, 8f, 1.5f, ACCENT.withAlpha(0.55f));
            float pad = 18f;
            gui.text("Software Update - Ryu3D " + release.tag(), box.x() + pad, box.y() + pad, 2.0f, Color.WHITE);
            gui.text("Current: v" + EngineVersion.current() + "   ->   New: " + release.tag(),
                    box.x() + pad, box.y() + pad + 28f, 1.45f, ACCENT);

            if (gui.button("hub-tab-notes", "Release Notes", new Rect(box.x() + pad, box.y() + pad + 52f, 146f, 28f))) {
                viewingTerms = false;
                notesScroll = 0f;
            }
            if (gui.button("hub-tab-terms", "Terms & License", new Rect(box.x() + pad + 154f, box.y() + pad + 52f, 164f, 28f))) {
                viewingTerms = true;
                notesScroll = 0f;
            }

            float footerReserve = updater.busy() || updater.state() == AppUpdater.State.FAILED ? 94f : 86f;
            Rect notesBox = new Rect(box.x() + pad, box.y() + pad + 88f, box.width() - 2f * pad,
                    Math.max(100f, box.height() - 2f * pad - 88f - footerReserve));
            drawScrollableText(gui, notesBox, viewingTerms ? TermsAgreement.TEXT : release.notes());

            if (updater.busy() || updater.state() == AppUpdater.State.FAILED) {
                float barY = notesBox.y() + notesBox.height() + 12f;
                String msg = updater.state() == AppUpdater.State.FAILED
                        ? "Update failed: " + updater.errorMessage() : updater.statusText();
                float statusWidth = box.width() - 2f * pad;
                if (updater.state() == AppUpdater.State.DOWNLOADING && updater.totalBytes() > 0) statusWidth -= 150f;
                gui.text(fit(gui, msg, statusWidth, 1.45f),
                        box.x() + pad, barY, 1.45f, updater.state() == AppUpdater.State.FAILED ? ERROR : Color.WHITE);
                if (updater.state() == AppUpdater.State.DOWNLOADING && updater.totalBytes() > 0) {
                    int pct = Math.round(updater.progress() * 100f);
                    String sz = AppUpdater.formatBytes(updater.downloadedBytes()) + " / "
                            + AppUpdater.formatBytes(updater.totalBytes()) + " (" + pct + "%)";
                    gui.text(sz, box.x() + box.width() - pad - gui.textWidth(sz, 1.45f), barY, 1.45f, ACCENT);
                }
                Rect bar = new Rect(box.x() + pad, barY + 22f, box.width() - 2f * pad, 10f);
                gui.rounded(bar, 5f, Color.rgb(0x191D23));
                if (updater.progress() > 0f) {
                    gui.rounded(new Rect(bar.x(), bar.y(), bar.width() * updater.progress(), bar.height()), 5f, ACCENT);
                }
            } else {
                float checkY = notesBox.y() + notesBox.height() + 10f;
                boolean accepted = gui.toggle("I agree to the update terms", new Rect(box.x() + pad, checkY, 300f, 28f), updateTermsAccepted);
                if (accepted != updateTermsAccepted) {
                    updateTermsAccepted = accepted;
                    updateTermsWarning = false;
                }
                if (updateTermsWarning) {
                    gui.text("Required before updating", box.x() + pad + 308f, checkY + 6f, 1.4f, ERROR);
                }
            }

            float btnY = box.y() + box.height() - pad - 34f;
            if (updater.busy()) {
                if (gui.button("hub-update-cancel", "Cancel", new Rect(box.x() + box.width() - pad - 120f, btnY, 120f, 34f))) {
                    updater.cancel();
                }
            } else {
                boolean failed = updater.state() == AppUpdater.State.FAILED;
                if (gui.button("hub-update-now", failed ? "Retry" : "Update & Restart",
                        new Rect(box.x() + box.width() - pad - 160f, btnY, 160f, 34f))) {
                    if (!updateTermsAccepted) {
                        updateTermsWarning = true;
                    } else {
                        updateLinkCopied = false;
                        TermsAgreement.accept();
                        updater.start(release, List.of("hub"), () -> quitRequested = true);
                    }
                }
                if (gui.button("hub-update-later", "Later",
                        new Rect(box.x() + box.width() - pad - 280f, btnY, 110f, 34f))) {
                    updateModalOpen = false;
                }
                if (failed) {
                    String label = updateLinkCopied ? "Link copied" : "Copy download link";
                    if (gui.button("hub-update-copy", label, new Rect(box.x() + pad, btnY, 182f, 34f))) {
                        input().setClipboard(release.manualDownloadUrl());
                        updateLinkCopied = true;
                    }
                } else if (gui.button("hub-update-skip", "Skip Version",
                        new Rect(box.x() + pad, btnY, 130f, 34f))) {
                    UpdateChecker.skipVersion(release.version());
                    availableUpdate = null;
                    updateStatusText = "";
                    updateModalOpen = false;
                }
            }
        }

        private void drawScrollableText(Gui gui, Rect notesBox, String rawText) {
            gui.rounded(notesBox, 6f, Color.rgb(0x191D23));
            gui.roundedOutline(notesBox, 6f, 1f, BORDER);
            String text = (rawText == null || rawText.isBlank()) ? "No release notes provided." : rawText;
            java.util.List<String> wrapped = new java.util.ArrayList<>();
            float textMaxW = notesBox.width() - 32f;
            float bodyScale = 1.42f;
            float headingScale = 1.62f;
            for (String raw : text.split("\n")) {
                String line = raw.trim();
                if (line.isEmpty()) {
                    wrapped.add("");
                    continue;
                }
                StringBuilder cur = new StringBuilder();
                for (String word : line.split(" ")) {
                    String tried = cur.isEmpty() ? word : cur + " " + word;
                    if (!cur.isEmpty() && gui.textWidth(tried, bodyScale) > textMaxW) {
                        wrapped.add(cur.toString());
                        cur.setLength(0);
                        cur.append(word);
                    } else {
                        cur.setLength(0);
                        cur.append(tried);
                    }
                }
                if (!cur.isEmpty()) wrapped.add(cur.toString());
            }
            float lineH = 20f;
            int visibleLines = Math.max(1, (int) ((notesBox.height() - 16f) / lineH));
            if (gui.hovered(notesBox)) {
                notesScroll -= input().scroll() * 2f;
            }
            float maxScroll = Math.max(0, wrapped.size() - visibleLines);
            notesScroll = Math.max(0f, Math.min(maxScroll, notesScroll));
            int first = (int) notesScroll;
            for (int i = first; i < Math.min(wrapped.size(), first + visibleLines); i++) {
                String line = wrapped.get(i);
                boolean heading = line.startsWith("#");
                String shown = heading ? line.replaceFirst("^#+\\s*", "") : line;
                gui.text(shown, notesBox.x() + 12f, notesBox.y() + 8f + (i - first) * lineH,
                        heading ? headingScale : bodyScale, heading ? Color.WHITE : gui.style().mutedText);
            }
            if (maxScroll > 0f) {
                float trackH = notesBox.height() - 12f;
                float thumbH = Math.max(20f, trackH * visibleLines / wrapped.size());
                float thumbY = notesBox.y() + 6f + (trackH - thumbH) * (notesScroll / maxScroll);
                gui.rounded(new Rect(notesBox.x() + notesBox.width() - 8f, thumbY, 4f, thumbH), 2f,
                        gui.style().mutedText.withAlpha(0.45f));
            }
        }

        private void drawProjectList(Gui gui, Rect panel) {
            Gui.Style style = gui.style();
            float pad = 22f;
            float headerY = panel.y() + 18f;
            gui.text("Projects", panel.x() + pad, headerY + 4f, 2.25f, Color.WHITE);
            String countText = String.valueOf(projects.size());
            float countW = Math.max(24f, gui.textWidth(countText, 1.35f) + 14f);
            float countX = panel.x() + pad + gui.textWidth("Projects", 2.25f) + 10f;
            Rect countPill = new Rect(countX, headerY + 3f, countW, 22f);
            gui.rounded(countPill, 11f, Color.rgb(0x222936));
            gui.textCentered(countText, countPill, 1.35f, style.mutedText);

            if (gui.button("Refresh", new Rect(panel.x() + panel.width() - pad - 84f, headerY, 84f, 30f))) {
                refresh();
                status = null;
            }
            if (ghostButton(gui, "hub-open-root", "Folder", new Rect(panel.x() + panel.width() - pad - 156f, headerY, 64f, 30f))) {
                openInFileManager(projectsRoot);
            }
            if (projects.size() > 1 && ghostButton(gui, "hub-sort", sortDefaultFirst ? "Sort: Default" : "Sort: A-Z",
                    new Rect(panel.x() + panel.width() - pad - 270f, headerY, 108f, 30f))) {
                sortDefaultFirst = !sortDefaultFirst;
                filterProjects();
            }

            float searchY = headerY + 44f;
            Rect search = new Rect(panel.x() + pad, searchY, panel.width() - 2f * pad - (filter.isEmpty() ? 0f : 72f), 34f);
            String query = gui.textField("project-filter", search, filter, 80);
            if (query.isEmpty() && !gui.fieldFocused("project-filter")) {
                gui.text("Filter projects...", search.x() + style.padding, search.centerY() - gui.textHeight(1.55f) * 0.5f,
                        1.55f, style.mutedText.withAlpha(0.75f));
            }
            if (!filter.isEmpty() && gui.button("clear-filter", "Clear",
                    new Rect(search.x() + search.width() + 8f, searchY, 64f, 34f))) query = "";
            if (!filter.equals(query)) {
                filter = query;
                filterProjects();
            }
            if (filteredProjects.isEmpty()) {
                float emptyTop = searchY + 52f;
                Rect emptyBox = new Rect(panel.x() + pad, emptyTop, panel.width() - 2f * pad,
                        panel.y() + panel.height() - emptyTop - pad);
                gui.rounded(emptyBox, 10f, SURFACE_RECESSED);
                gui.roundedOutline(emptyBox, 10f, 1f, BORDER);
                float ecx = emptyBox.centerX();
                float ecy = emptyBox.centerY() - 32f;
                gui.circle(ecx, ecy - 18f, 28f, ACCENT.withAlpha(0.08f));
                gui.circle(ecx, ecy - 18f, 20f, Color.rgb(0x1A2230));
                if (dragon != null) {
                    gui.image(dragon, new Rect(ecx - 14f, ecy - 32f, 28f, 28f), ACCENT.withAlpha(0.7f));
                }
                if (!projects.isEmpty()) {
                    gui.textCentered("No matching projects",
                            new Rect(emptyBox.x() + 20f, ecy + 18f, emptyBox.width() - 40f, 26f), 1.9f, Color.WHITE);
                    gui.textCentered("Try clearing the filter or searching another name.",
                            new Rect(emptyBox.x() + 20f, ecy + 46f, emptyBox.width() - 40f, 22f),
                            1.42f, style.mutedText);
                    if (gui.button("empty-clear-filter", "Clear filter", new Rect(ecx - 70f, ecy + 80f, 140f, 32f))) {
                        filter = "";
                        filterProjects();
                    }
                    return;
                }
                gui.textCentered("No projects yet",
                        new Rect(emptyBox.x() + 20f, ecy + 18f, emptyBox.width() - 40f, 26f), 1.95f, Color.WHITE);
                gui.textCentered("Create a project on the right, or start with Skyglass Relay.",
                        new Rect(emptyBox.x() + 20f, ecy + 48f, emptyBox.width() - 40f, 22f),
                        1.42f, style.mutedText);
                if (gui.button("empty-open-skyglass", "Open Skyglass Tutorial", new Rect(ecx - 104f, ecy + 82f, 208f, 34f))) {
                    openSkyglassTutorial();
                }
                return;
            }

            float rowHeight = 120f;
            float listTop = searchY + 48f;
            float visibleHeight = panel.y() + panel.height() - listTop - 8f;
            int visibleRows = Math.max(1, (int) (visibleHeight / rowHeight));
            if (gui.hovered(panel)) {
                scroll -= input().scroll();
            }
            scroll = Math.max(0f, Math.min(Math.max(0, filteredProjects.size() - visibleRows), scroll));
            int first = (int) scroll;

            for (int i = first; i < Math.min(filteredProjects.size(), first + visibleRows); i++) {
                ProjectInfo project = filteredProjects.get(i);
                float cardWidth = filteredProjects.size() > visibleRows ? panel.width() - 2f * pad - 14f : panel.width() - 2f * pad;
                Rect row = new Rect(panel.x() + pad, listTop + (i - first) * rowHeight, cardWidth, rowHeight - 10f);
                boolean rowHover = gui.hovered(row);
                gui.rounded(row, 8f, rowHover ? ROW_HOVER : ROW, rowHover ? ROW : Color.rgb(0x181D27));
                boolean isDefault = project.name().equalsIgnoreCase(defaultProject);
                gui.roundedOutline(row, 8f, 1f, isDefault ? ACCENT.withAlpha(0.55f) : (rowHover ? BORDER_STRONG : BORDER));
                if (isDefault) {
                    gui.rounded(new Rect(row.x() + 1f, row.y() + 10f, 3f, row.height() - 20f), 1.5f, ACCENT);
                }
                float textWidth = row.width() - 32f;
                String resTag = project.width() + "x" + project.height();
                boolean compiled = Files.isDirectory(project.classesDirectory());
                String buildTag = compiled ? "Built" : "Not built";
                float rightMetaW = gui.textWidth(resTag, 1.2f) + gui.textWidth(buildTag, 1.2f) + 46f;
                String title = fit(gui, project.name(), textWidth - rightMetaW - (isDefault ? 82f : 0f), 2.0f);
                gui.text(title, row.x() + 16f, row.y() + 12f, 2.0f, isDefault ? ACCENT : Color.WHITE);
                if (isDefault) {
                    float nx = row.x() + 16f + gui.textWidth(title, 2.0f) + 10f;
                    Rect tag = new Rect(nx, row.y() + 12f, 68f, 20f);
                    gui.rounded(tag, 10f, ACCENT.withAlpha(0.16f));
                    gui.textCentered("DEFAULT", tag, 1.18f, ACCENT);
                }

                // Right-aligned build & resolution badges
                float resW = gui.textWidth(resTag, 1.2f) + 14f;
                Rect resPill = new Rect(row.x() + row.width() - 14f - resW, row.y() + 12f, resW, 20f);
                gui.rounded(resPill, 10f, Color.rgb(0x222936));
                gui.textCentered(resTag, resPill, 1.2f, style.mutedText);

                float buildW = gui.textWidth(buildTag, 1.2f) + 16f;
                Rect buildPill = new Rect(resPill.x() - 8f - buildW, row.y() + 12f, buildW, 20f);
                Color buildColor = compiled ? SUCCESS : style.mutedText;
                gui.rounded(buildPill, 10f, buildColor.withAlpha(0.12f));
                gui.textCentered(buildTag, buildPill, 1.2f, buildColor);

                String description = project.description().isEmpty() ? project.gameClass() : project.description();
                gui.text(fit(gui, description, textWidth, 1.42f),
                        row.x() + 16f, row.y() + 38f, 1.42f, style.mutedText);

                float buttonY = row.y() + row.height() - 38f;
                if (primaryButton(gui, "edit:" + project.name(), "Open in Studio", new Rect(row.x() + 14f, buttonY, 142f, 28f))) {
                    engine().switchGame(new org.zeronura.nulzs.studio.Studio(project),
                            org.zeronura.nulzs.studio.Studio.configFor(project), true);
                }
                if (gui.button("play:" + project.name(), "Play", new Rect(row.x() + 164f, buttonY, 60f, 28f))) {
                    play(project);
                }
                if (ghostButton(gui, "folder:" + project.name(), "Folder", new Rect(row.x() + 230f, buttonY, 64f, 28f))) {
                    openInFileManager(project.directory());
                }
                String defaultLabel = isDefault ? "Clear default" : "Set default";
                if (ghostButton(gui, "default:" + project.name(), defaultLabel, new Rect(row.x() + row.width() - 126f, buttonY, 112f, 28f))) {
                    toggleDefault(project, isDefault);
                }
            }
            if (filteredProjects.size() > visibleRows) {
                float trackHeight = visibleRows * rowHeight - 10f;
                float thumbHeight = Math.max(24f, trackHeight * visibleRows / filteredProjects.size());
                float maxScroll = Math.max(1f, filteredProjects.size() - visibleRows);
                float thumbY = listTop + (trackHeight - thumbHeight) * (scroll / maxScroll);
                gui.rounded(new Rect(panel.x() + panel.width() - pad - 6f, thumbY, 4f, thumbHeight), 2f,
                        style.mutedText.withAlpha(0.45f));
            }
        }

        private void drawCreatePanel(Gui gui, Rect panel) {
            Gui.Style style = gui.style();
            float pad = 22f;
            float x = panel.x() + pad;
            float w = panel.width() - 2f * pad;
            float y = panel.y() + 18f;
            gui.text("New project", x, y, 2.15f, Color.WHITE);
            y += 30f;

            // Segmented template selector
            float segGap = 8f;
            float segW = (w - segGap) * 0.5f;
            Rect thirdPersonRect = new Rect(x, y, segW, 32f);
            Rect blankRect = new Rect(x + segW + segGap, y, segW, 32f);
            drawTemplateOption(gui, "tpl-third-person", "Third-person", thirdPersonRect, thirdPerson);
            drawTemplateOption(gui, "tpl-blank", "Blank 3D", blankRect, !thirdPerson);
            if (gui.clicked("tpl-third-person", thirdPersonRect)) thirdPerson = true;
            if (gui.clicked("tpl-blank", blankRect)) thirdPerson = false;

            y += 39f;
            String tplHint = thirdPerson
                    ? "Player controller, orbit camera & starter arena"
                    : "Empty 3D scene with camera and directional light";
            gui.text(fit(gui, tplHint, w, 1.28f), x, y, 1.28f, style.mutedText);

            y += 22f;
            Rect field = new Rect(x, y, w, 36f);
            boolean wasFocused = gui.fieldFocused("new-project");
            newName = gui.textField("new-project", field, newName, 48);
            if (newName.isEmpty() && !gui.fieldFocused("new-project")) {
                gui.text("Project name (e.g. SpaceRacer)", field.x() + style.padding,
                        field.centerY() - gui.textHeight(1.5f) * 0.5f, 1.5f, style.mutedText.withAlpha(0.75f));
            }
            y += 46f;
            Rect createBtn = new Rect(x, y, w, 36f);
            if (primaryButton(gui, "Create project", "Create project", createBtn)
                    || (wasFocused && !gui.hasKeyboardFocus() && input().isKeyPressed(Key.ENTER))) {
                create();
            }
            if (status != null) {
                gui.text(fit(gui, status, w, 1.35f), x, y + 43f, 1.35f, statusColor);
            }
        }

        private void drawTemplateOption(Gui gui, String id, String label, Rect rect, boolean selected) {
            boolean hover = gui.hovered(rect);
            Color fill = selected ? ACCENT.withAlpha(0.16f) : (hover ? ROW_HOVER : SURFACE_RECESSED);
            Color border = selected ? ACCENT.withAlpha(0.7f) : BORDER;
            gui.rounded(rect, 7f, fill);
            gui.roundedOutline(rect, 7f, 1f, border);
            gui.textCentered(label, rect, 1.42f, selected ? Color.WHITE : gui.style().mutedText);
        }

        private void drawHelp(Gui gui, Rect panel) {
            Gui.Style style = gui.style();
            float pad = 22f;
            float x = panel.x() + pad;
            float w = panel.width() - 2f * pad;
            float headerY = panel.y() + 18f;

            // Segmented tab bar: Learn | Commands | Tools
            float tabW = (w - 12f) / 3f;
            drawHelpTab(gui, "tab-learn", "Learn", new Rect(x, headerY, tabW, 28f), HelpTab.LEARN);
            drawHelpTab(gui, "tab-commands", "Commands", new Rect(x + tabW + 6f, headerY, tabW, 28f), HelpTab.COMMANDS);
            drawHelpTab(gui, "tab-tools", "Tools", new Rect(x + 2f * (tabW + 6f), headerY, tabW, 28f), HelpTab.TOOLS);

            float y = headerY + 40f;
            float footer = panel.y() + panel.height() - 38f;
            switch (helpTab) {
                case LEARN -> {
                    float imageHeight = Math.max(0f, Math.min(134f, footer - y - 102f));
                    if (workshopPreview != null && imageHeight > 0f) {
                        float vSpan = imageHeight / w * workshopPreview.getWidth() / workshopPreview.getHeight();
                        Rect imgRect = new Rect(x, y, w, imageHeight);
                        gui.image(workshopPreview, imgRect,
                                0f, 0.48f - vSpan * 0.5f, 1f, 0.48f + vSpan * 0.5f, Color.WHITE);
                        gui.roundedOutline(imgRect, 6f, 1.5f, BORDER_STRONG);
                        y += imageHeight + 12f;
                    }
                    gui.text("Skyglass Relay", x, y, 2.1f, Color.WHITE);
                    gui.text("3 scenes  ·  12 guided exercises", x, y + 25f, 1.42f, style.mutedText);
                    if (gui.button("skyglass-workshop", "Open tutorial in Studio", new Rect(x, y + 50f, w, 34f))) {
                        openSkyglassTutorial();
                    }
                }
                case COMMANDS -> drawQuickReference(gui, panel, y, footer);
                case TOOLS -> drawToolsTab(gui, x, y, w, footer);
            }

            gui.rect(new Rect(x, footer - 6f, w, 1f), BORDER);
            if (ghostButton(gui, "hub-view-terms", "License & Terms", new Rect(x, footer + 2f, 132f, 26f))) {
                notesScroll = 0f;
                readingAcceptedTerms = true;
                termsModalOpen = true;
            }
            if (copiedToast != null && org.lwjgl.glfw.GLFW.glfwGetTime() < copiedToastUntil) {
                gui.textRight(copiedToast, x + w, footer + 7f, 1.3f, SUCCESS);
            }
        }

        private void drawHelpTab(Gui gui, String id, String label, Rect rect, HelpTab tab) {
            boolean selected = helpTab == tab;
            boolean hover = gui.hovered(rect);
            Color fill = selected ? ACCENT.withAlpha(0.16f) : (hover ? ROW_HOVER : SURFACE_RECESSED);
            gui.rounded(rect, 7f, fill);
            gui.roundedOutline(rect, 7f, 1f, selected ? ACCENT.withAlpha(0.6f) : BORDER);
            gui.textCentered(label, rect, 1.38f, selected ? Color.WHITE : gui.style().mutedText);
            if (gui.clicked(id, rect)) {
                helpTab = tab;
            }
        }

        private void drawQuickReference(Gui gui, Rect panel, float y, float footer) {
            Gui.Style style = gui.style();
            float pad = 22f;
            float x = panel.x() + pad;
            float w = panel.width() - 2f * pad;
            String[][] rows = {
                    {"./engine editor MyGame", "Open in Studio"},
                    {"./engine new MyGame", "New project"},
                    {"./engine run MyGame", "Compile & play"},
                    {"./engine mcp", "Start MCP server"},
                    {"F3", "Stats overlay"},
                    {"F12", "Screenshot"},
            };
            float lineH = 30f;
            float colW = Math.min(w * 0.58f, 224f);
            float scale = 1.38f;
            for (int i = 0; i < rows.length; i++) {
                if (y + lineH > footer - 8f) {
                    break;
                }
                Rect rowRect = new Rect(x, y, w, lineH - 4f);
                boolean hover = gui.hovered(rowRect);
                if (hover) {
                    gui.rounded(rowRect, 5f, ROW_HOVER);
                }
                gui.text(rows[i][0], x + 6f, rowRect.centerY() - gui.textHeight(scale) * 0.5f, scale, ACCENT);
                gui.text(fit(gui, rows[i][1], w - colW - 8f, scale),
                        x + colW, rowRect.centerY() - gui.textHeight(scale) * 0.5f, scale, style.mutedText);
                if (rows[i][0].startsWith("./") && gui.clicked("cmd-copy-" + i, rowRect)) {
                    copyWithToast(rows[i][0], "Copied command");
                }
                y += lineH;
            }
        }

        private void drawToolsTab(Gui gui, float x, float y, float w, float footer) {
            Gui.Style style = gui.style();
            gui.text("Projects folder", x, y, 1.38f, style.mutedText);
            y += 18f;
            Rect pathBox = new Rect(x, y, w, 30f);
            gui.rounded(pathBox, 6f, SURFACE_RECESSED);
            gui.roundedOutline(pathBox, 6f, 1f, BORDER);
            gui.text(fit(gui, projectsRoot.toAbsolutePath().toString(), w - 16f, 1.28f),
                    pathBox.x() + 8f, pathBox.centerY() - gui.textHeight(1.28f) * 0.5f, 1.28f, Color.WHITE);
            y += 36f;

            float halfW = (w - 8f) * 0.5f;
            if (gui.button("tool-open-projects", "Open Folder", new Rect(x, y, halfW, 30f))) {
                openInFileManager(projectsRoot);
            }
            if (gui.button("tool-copy-projects", "Copy Path", new Rect(x + halfW + 8f, y, halfW, 30f))) {
                copyWithToast(projectsRoot.toAbsolutePath().toString(), "Copied path");
            }
            y += 40f;

            Path bugReports = org.zeronura.nulzs.core.WorkspacePaths.resolve("bug-reports");
            if (y + 30f <= footer - 46f) {
                if (gui.button("tool-sysinfo", "Copy System Info", new Rect(x, y, halfW, 30f))) {
                    String info = "Ryu3D v" + EngineVersion.current()
                            + " | Java " + System.getProperty("java.version")
                            + " | " + System.getProperty("os.name") + " " + System.getProperty("os.arch");
                    copyWithToast(info, "Copied system info");
                }
                if (gui.button("tool-bug-reports", "Crash Reports", new Rect(x + halfW + 8f, y, halfW, 30f))) {
                    openInFileManager(bugReports);
                }
                y += 40f;
            }

            if (defaultProject != null && y + 30f <= footer - 8f) {
                if (gui.button("tool-clear-default", "Clear Default (" + fit(gui, defaultProject, 90f, 1.3f) + ")",
                        new Rect(x, y, halfW, 30f))) {
                    try {
                        Projects.setActiveProject(Projects.SETTINGS_FILE, null);
                        refresh();
                        report("Default game cleared.", true);
                    } catch (IOException ex) {
                        report("Could not clear default: " + ex.getMessage(), false);
                    }
                }
                if (gui.button("tool-copy-mcp", "Copy MCP Config", new Rect(x + halfW + 8f, y, halfW, 30f))) {
                    copyMcpConfig();
                }
            } else if (y + 30f <= footer - 8f) {
                if (gui.button("tool-copy-mcp", "Copy MCP Config (Claude / AI)", new Rect(x, y, w, 30f))) {
                    copyMcpConfig();
                }
            }
        }

        private void copyMcpConfig() {
            String engineScript = org.zeronura.nulzs.core.WorkspacePaths.resolve("engine").toAbsolutePath().toString();
            String json = """
                    {
                      "mcpServers": {
                        "ryu3d": {
                          "command": "%s",
                          "args": ["mcp"]
                        }
                      }
                    }""".formatted(engineScript.replace("\\", "\\\\").replace("\"", "\\\""));
            copyWithToast(json, "Copied MCP config");
        }

        private void openSkyglassTutorial() {
            try {
                ProjectInfo sample = SkyglassSample.open(projectsRoot);
                refresh();
                engine().switchGame(new org.zeronura.nulzs.studio.Studio(sample),
                        org.zeronura.nulzs.studio.Studio.configFor(sample), true);
            } catch (IOException ex) {
                report("Could not open Skyglass: " + ex.getMessage(), false);
            }
        }

        private void openInFileManager(Path target) {
            try {
                Files.createDirectories(target);
                String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
                String cmd = os.contains("mac") ? "open" : os.contains("win") ? "explorer" : "xdg-open";
                new ProcessBuilder(cmd, target.toAbsolutePath().toString()).start();
            } catch (IOException ex) {
                copyWithToast(target.toAbsolutePath().toString(), "Copied path");
            }
        }

        private void copyWithToast(String text, String toast) {
            input().setClipboard(text);
            copiedToast = toast;
            copiedToastUntil = org.lwjgl.glfw.GLFW.glfwGetTime() + 2.2;
        }

        private void play(ProjectInfo project) {
            try {
                engine().switchGame(project.instantiate(), project.toConfig());
            } catch (ClassNotFoundException e) {
                report("'" + project.name() + "' is not compiled yet. Run: ./engine run " + project.name(), false);
            } catch (ReflectiveOperationException | ClassCastException e) {
                report("Could not start " + project.name() + ": " + e.getMessage(), false);
            }
        }

        private void toggleDefault(ProjectInfo project, boolean isDefault) {
            try {
                Projects.setActiveProject(Projects.SETTINGS_FILE, isDefault ? null : project.name());
                refresh();
                report(isDefault ? "Default game cleared." : "./engine run will play " + project.name() + ".", true);
            } catch (IOException e) {
                report("Could not save the default project: " + e.getMessage(), false);
            }
        }

        private void create() {
            String candidate = newName == null ? "" : newName.trim();
            if (!candidate.isEmpty() && Character.isLowerCase(candidate.charAt(0))) {
                candidate = Character.toUpperCase(candidate.charAt(0)) + candidate.substring(1);
            }
            String problem = ProjectCreator.validateName(candidate);
            if (problem != null) {
                report(problem, false);
                return;
            }
            try {
                var creator = new ProjectCreator(projectsRoot, null);
                ProjectInfo project = thirdPerson ? creator.createThirdPersonProject(candidate, "") : creator.createSceneProject(candidate, "");
                report("Created " + project.name() + ". Choose Open in Studio.", true);
                newName = "";
                filter = "";
                refresh();
            } catch (IOException | IllegalArgumentException e) {
                report("Could not create project: " + e.getMessage(), false);
            }
        }

        private void report(String message, boolean success) {
            status = message;
            statusColor = success ? SUCCESS : ERROR;
        }

        /** Truncates text with an ellipsis to fit a width. */
        private static String fit(Gui gui, String text, float maxWidth, float scale) {
            if (gui.textWidth(text, scale) <= maxWidth) {
                return text;
            }
            String trimmed = text;
            while (!trimmed.isEmpty() && gui.textWidth(trimmed + "...", scale) > maxWidth) {
                trimmed = trimmed.substring(0, trimmed.length() - 1);
            }
            return trimmed + "...";
        }
    }
}
