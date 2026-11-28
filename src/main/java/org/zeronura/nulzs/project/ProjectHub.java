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

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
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
        private static final Color SUCCESS = Color.rgb(0xA3D977);
        private static final Color ACCENT = Color.rgb(0x99B9FF);
        private static final Color PANEL = Color.rgb(0x232830);
        private static final Color ROW = Color.rgb(0x2E353F);
        private static final Color ROW_HOVER = Color.rgb(0x363F4B);
        private static final Color BORDER = Color.rgb(0x121519);

        private List<ProjectInfo> projects = List.of();
        private String defaultProject;
        private String newName = "";
        private boolean thirdPerson = true;
        private String status;
        private Color statusColor = ERROR;
        private float scroll;
        private Texture dragon;
        private Texture workshopPreview;
        private boolean quickReference;
        private String filter = "";
        private List<ProjectInfo> filteredProjects = List.of();
        private float previousScale = Float.NaN;
        private float previousTextScale = 3f;
        private float previousPadding = 16f;
        private float previousRadius = 12f;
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
            setBackgroundColor(Color.rgb(0x15181D));
            previousScale = Gui.fixedScale();
            Gui.Style style = engine().gui().style();
            previousTextScale = style.textScale;
            previousPadding = style.padding;
            previousRadius = style.radius;
            style.textScale = 1.8f;
            style.padding = 8f;
            style.radius = 6f;
            style.button = Color.rgb(0x2D3440);
            style.buttonHover = Color.rgb(0x384150);
            style.buttonPressed = Color.rgb(0x465266);
            style.outline = Color.rgb(0x3B4453);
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
            filterProjects();
            defaultProject = Projects.activeProject(Projects.SETTINGS_FILE).orElse(null);
        }

        private void filterProjects() {
            String query = filter.strip().toLowerCase(Locale.ROOT);
            filteredProjects = query.isEmpty() ? projects : projects.stream()
                    .filter(p -> p.name().toLowerCase(Locale.ROOT).contains(query)).toList();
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
            float outerPad = Math.max(24f, width * 0.03f);
            float containerW = Math.min(1140f, width - 2f * outerPad);
            float cx = (width - containerW) * 0.5f;
            float cy = Math.max(22f, height * 0.035f);

            boolean modal = termsModalOpen || (updateModalOpen && availableUpdate != null);
            if (modal) {
                gui.clearFocus();
                gui.setPointerBlocked(true);
            }
            // Header bar
            float logoSize = 56f;
            float titleX = cx;
            if (dragon != null) {
                gui.image(dragon, new Rect(cx, cy, logoSize, logoSize), Color.WHITE);
                titleX += logoSize + 14f;
            }
            float titleScale = 3.6f;
            float subtitleScale = 1.65f;
            gui.text("Ryu3D", titleX, cy + 4f, titleScale, Color.WHITE);
            gui.text("Project Hub  |  v" + EngineVersion.current(), titleX, cy + gui.textHeight(titleScale) + 14f, subtitleScale, ACCENT);

            UpdateChecker.ReleaseInfo pendingUpdate = availableUpdate;
            // Update button + status pill aligned to right of header, vertically centered with logo
            float headerCY = cy + logoSize * 0.5f;
            float actionW = 196f;
            float actionH = 36f;
            Rect checkBtn = new Rect(cx + containerW - actionW, headerCY - actionH * 0.5f, actionW, actionH);
            if (pendingUpdate != null) {
                if (gui.button("hub-update", "Update " + pendingUpdate.tag(), checkBtn)) {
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
                float pillScale = 1.5f;
                float statusW = gui.textWidth(updateStatusText, pillScale);
                Rect pill = new Rect(checkBtn.x() - statusW - 36f, headerCY - 15f, statusW + 24f, 30f);
                gui.rounded(pill, 15f, updateStatusColor.withAlpha(0.15f));
                gui.roundedOutline(pill, 15f, 1f, updateStatusColor.withAlpha(0.5f));
                gui.text(updateStatusText, pill.x() + 12f, pill.centerY() - gui.textHeight(pillScale) * 0.5f,
                        pillScale, updateStatusColor);
            }

            float top = cy + logoSize + 20f;
            float bottomMargin = Math.max(22f, height * 0.04f);
            float bodyH = Math.max(360f, height - top - bottomMargin);
            float gap = 20f;
            float listWidth = Math.round(containerW * 0.58f);
            Rect listPanel = new Rect(cx, top, listWidth, bodyH);
            gui.panel(listPanel, PANEL);
            gui.roundedOutline(listPanel, gui.style().radius, 1f, BORDER);
            drawProjectList(gui, listPanel);

            float sideX = cx + listWidth + gap;
            float sideWidth = containerW - listWidth - gap;
            float createH = 240f;
            Rect createPanel = new Rect(sideX, top, sideWidth, createH);
            gui.panel(createPanel, PANEL);
            gui.roundedOutline(createPanel, gui.style().radius, 1f, BORDER);
            drawCreatePanel(gui, createPanel);

            Rect helpPanel = new Rect(sideX, top + createH + gap, sideWidth, bodyH - createH - gap);
            gui.panel(helpPanel, PANEL);
            gui.roundedOutline(helpPanel, gui.style().radius, 1f, BORDER);
            drawHelp(gui, helpPanel);

            if (modal) gui.setPointerBlocked(false);
            if (termsModalOpen) {
                drawTermsModal(gui, width, height);
            } else if (updateModalOpen && pendingUpdate != null) {
                drawUpdateModal(gui, pendingUpdate, width, height);
            }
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
            float pad = 20f;
            float headerH = 54f;
            Rect header = new Rect(panel.x(), panel.y(), panel.width(), headerH);
            gui.rect(header, Color.rgb(0x1E222A));
            gui.rect(new Rect(header.x(), header.y() + header.height() - 1f, header.width(), 1f), BORDER);
            gui.text("Projects", header.x() + pad, header.centerY() - gui.textHeight(2.4f) * 0.5f, 2.4f, Color.WHITE);
            if (gui.button("Refresh", new Rect(header.x() + header.width() - pad - 100f, header.centerY() - 17f, 100f, 34f))) {
                refresh();
                status = null;
            }

            float searchY = panel.y() + headerH + 12f;
            Rect search = new Rect(panel.x() + pad, searchY, panel.width() - 2 * pad - (filter.isEmpty() ? 0 : 70), 32f);
            String query = gui.textField("project-filter", search, filter, 80);
            if (query.isEmpty() && !gui.fieldFocused("project-filter")) {
                gui.text("Filter projects", search.x() + style.padding, search.centerY() - gui.textHeight(1.6f) / 2,
                        1.6f, style.mutedText);
            }
            if (!filter.isEmpty() && gui.button("clear-filter", "Clear",
                    new Rect(search.x() + search.width() + 6, searchY, 64, 32))) query = "";
            if (!filter.equals(query)) {
                filter = query;
                filterProjects();
            }
            if (filteredProjects.isEmpty()) {
                float emptyY = searchY + 52f;
                if (!projects.isEmpty()) {
                    gui.text("No matching projects", panel.x() + pad, emptyY, 2f, style.mutedText);
                    return;
                }
                gui.text("No projects yet.", panel.x() + pad, emptyY, 2.0f, style.mutedText);
                gui.text("Create one on the right to get started.", panel.x() + pad, emptyY + gui.textHeight(2.0f) + 6f, 1.6f, style.mutedText.withAlpha(0.6f));
                return;
            }

            float rowHeight = 116f;
            float listTop = searchY + 46f;
            float visibleHeight = panel.y() + panel.height() - listTop;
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
                gui.rounded(row, 7f, rowHover ? ROW_HOVER : ROW);
                boolean isDefault = project.name().equalsIgnoreCase(defaultProject);
                gui.roundedOutline(row, 7f, 1f, isDefault ? ACCENT.withAlpha(0.6f) : BORDER);
                if (isDefault) {
                    gui.rounded(new Rect(row.x() + 1f, row.y() + 10f, 3f, row.height() - 20f), 1.5f, ACCENT);
                }
                float textWidth = row.width() - 32f;
                String title = fit(gui, project.name(), textWidth - (isDefault ? 77f : 0f), 2.1f);
                gui.text(title, row.x() + 16f, row.y() + 12f, 2.1f, isDefault ? ACCENT : Color.WHITE);
                if (isDefault) {
                    float nx = row.x() + 16f + gui.textWidth(title, 2.1f) + 12f;
                    Rect tag = new Rect(nx, row.y() + 12f, 70f, 20f);
                    gui.rounded(tag, 10f, ACCENT.withAlpha(0.18f));
                    gui.textCentered("DEFAULT", tag, 1.2f, ACCENT);
                }
                String description = project.description().isEmpty() ? project.gameClass() : project.description();

                gui.text(fit(gui, description, textWidth, 1.45f),
                        row.x() + 16f, row.y() + 39f, 1.45f, style.mutedText);

                float buttonY = row.y() + row.height() - 40f;
                if (gui.button("play:" + project.name(), "Play", new Rect(row.x() + 171f, buttonY, 64f, 30f))) {
                    play(project);
                }
                String defaultLabel = isDefault ? "Clear default" : "Set default";
                if (gui.button("default:" + project.name(), defaultLabel, new Rect(row.x() + row.width() - 145f, buttonY, 132f, 30f))) {
                    toggleDefault(project, isDefault);
                }
                if (gui.button("edit:" + project.name(), "Open in Studio", new Rect(row.x() + 14f, buttonY, 150f, 30f))) {
                    engine().switchGame(new org.zeronura.nulzs.studio.Studio(project),
                            org.zeronura.nulzs.studio.Studio.configFor(project), true);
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
            float pad = 20f;
            float headerH = 54f;
            Rect header = new Rect(panel.x(), panel.y(), panel.width(), headerH);
            gui.rect(header, Color.rgb(0x1E222A));
            gui.rect(new Rect(header.x(), header.y() + header.height() - 1f, header.width(), 1f), BORDER);
            gui.text("New project", header.x() + pad, header.centerY() - gui.textHeight(2.2f) * 0.5f, 2.2f, Color.WHITE);

            thirdPerson = gui.toggle("Third-person starter", new Rect(panel.x() + pad, panel.y() + headerH + 10f,
                    panel.width() - 2f * pad, 26f), thirdPerson);

            Rect field = new Rect(panel.x() + pad, panel.y() + headerH + 48f, panel.width() - 2f * pad, 38f);
            boolean wasFocused = gui.fieldFocused("new-project");
            newName = gui.textField("new-project", field, newName, 48);
            if (newName.isEmpty() && !gui.fieldFocused("new-project")) {
                gui.text("Project name (e.g. SpaceRacer)", field.x() + style.padding,
                        field.centerY() - gui.textHeight(1.65f) * 0.5f, 1.65f, style.mutedText);
            }
            Rect createBtn = new Rect(panel.x() + pad, panel.y() + headerH + 100f, panel.width() - 2f * pad, 38f);
            if (gui.button("Create project", createBtn)
                    || (wasFocused && !gui.hasKeyboardFocus() && input().isKeyPressed(Key.ENTER))) {
                create();
            }
            if (status != null) {
                gui.text(fit(gui, status, panel.width() - 2f * pad, 1.4f), panel.x() + pad, panel.y() + headerH + 152f, 1.4f, statusColor);
            }
        }

        private void drawHelp(Gui gui, Rect panel) {
            Gui.Style style = gui.style();
            float pad = 20f;
            float headerH = 54f;
            Rect header = new Rect(panel.x(), panel.y(), panel.width(), headerH);
            gui.rect(header, Color.rgb(0x1E222A));
            gui.rect(new Rect(header.x(), header.y() + header.height() - 1f, header.width(), 1f), BORDER);
            gui.text(quickReference ? "Quick reference" : "Learn Ryu3D", header.x() + pad,
                    header.centerY() - gui.textHeight(2.2f) * 0.5f, 2.2f, Color.WHITE);
            if (gui.button("hub-reference", quickReference ? "Tutorial" : "Quick reference",
                    new Rect(header.x() + header.width() - pad - 162, header.centerY() - 15, 162, 30))) {
                quickReference = !quickReference;
            }
            float x = panel.x() + pad;
            float w = panel.width() - 2f * pad;
            float y = panel.y() + headerH + 12f;
            float footer = panel.y() + panel.height() - 44f;
            if (quickReference) {
                drawQuickReference(gui, panel, y);
            } else {
                float imageHeight = Math.max(0, Math.min(146f, footer - y - 106f));
                if (workshopPreview != null && imageHeight > 0) {
                    // Crop the center of the game frame so its HUD does not compete with the Hub controls.
                    float vSpan = imageHeight / w * workshopPreview.getWidth() / workshopPreview.getHeight();
                    gui.image(workshopPreview, new Rect(x, y, w, imageHeight),
                            0, 0.48f - vSpan / 2, 1, 0.48f + vSpan / 2, Color.WHITE);
                    y += imageHeight + 10f;
                }
                gui.text("Skyglass Relay", x, y, 2.4f, Color.WHITE);
                gui.text("3 scenes   /   12 guided exercises", x, y + 25, 1.55f, style.mutedText);
                if (gui.button("skyglass-workshop", "Open tutorial in Studio", new Rect(x, y + 52, w, 34))) {
                    try {
                        ProjectInfo sample = SkyglassSample.open(projectsRoot);
                        refresh();
                        engine().switchGame(new org.zeronura.nulzs.studio.Studio(sample),
                                org.zeronura.nulzs.studio.Studio.configFor(sample), true);
                    } catch (IOException ex) {
                        report("Could not open Skyglass: " + ex.getMessage(), false);
                    }
                }
            }
            gui.rect(new Rect(x, footer - 5f, w, 1f), BORDER);
            if (gui.button("hub-view-terms", "License & Terms", new Rect(x, footer + 3, 155, 30))) {
                notesScroll = 0f;
                readingAcceptedTerms = true;
                termsModalOpen = true;
            }
        }

        private void drawQuickReference(Gui gui, Rect panel, float y) {
            Gui.Style style = gui.style();
            float pad = 20f;
            String[][] rows = {
                    {"./engine editor MyGame", "Open in Studio"},
                    {"./engine new MyGame", "Create a new project"},
                    {"./engine run MyGame", "Compile and launch"},
                    {"./engine hub", "Open Project Hub"},
                    {"F3", "Show stats"},
                    {"F12", "Take screenshot"},
            };
            float lineH = 28f;
            // Use most of the panel width for the left col so commands aren't truncated
            float colW = Math.min(panel.width() * 0.55f, 230f);
            float scale = 1.45f;
            for (String[] row : rows) {
                if (y + lineH > panel.y() + panel.height() - 56f) {
                    break;
                }
                gui.text(row[0], panel.x() + pad, y, scale, ACCENT);
                gui.text(fit(gui, row[1], panel.width() - 2f * pad - colW - 4f, scale),
                        panel.x() + pad + colW, y, scale, style.mutedText);
                y += lineH;
            }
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
