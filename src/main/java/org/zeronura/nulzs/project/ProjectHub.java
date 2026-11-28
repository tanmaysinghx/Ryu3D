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
import java.nio.file.Path;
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

    @Override
    public void start(Engine engine) {
        if (!System.getProperty("engine.window", "").matches("\\d+x\\d+")) {
            engine.window().maximize();
        }
        engine.setLauncher(this, hubConfig);
        engine.scenes().set(new HubScene());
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
        private String status;
        private Color statusColor = ERROR;
        private float scroll;
        private Texture dragon;
        private float previousScale = Float.NaN;
        private float previousTextScale = 3f;
        private float previousPadding = 16f;
        private float previousRadius = 12f;
        private final AppUpdater updater = new AppUpdater();
        private volatile UpdateChecker.ReleaseInfo availableUpdate;
        private volatile boolean updateModalOpen;
        private volatile boolean termsModalOpen;
        private volatile boolean quitRequested;
        private float notesScroll;
        private boolean viewingTerms;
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
            style.textScale = 1.65f;
            style.padding = 8f;
            style.radius = 6f;
            applyScale();
            dragon = Branding.loadMark();
            status = initialMessage;
            refresh();
            termsModalOpen = !TermsAgreement.isAccepted();
            updateTermsAccepted = TermsAgreement.isAccepted();
            if (UpdateChecker.isAutoCheckEnabled()) {
                UpdateChecker.checkAsync(false, result -> {
                    if (result.updateAvailable() != null) {
                        availableUpdate = result.updateAvailable();
                        if (!termsModalOpen) {
                            updateModalOpen = true;
                        }
                    }
                });
            }
        }

        @Override
        protected void onExit() {
            Gui.setFixedScale(previousScale);
            Gui.Style style = engine().gui().style();
            style.textScale = previousTextScale;
            style.padding = previousPadding;
            style.radius = previousRadius;
            if (dragon != null) dragon.delete();
        }

        private void applyScale() {
            int w = engine().width();
            int h = engine().height();
            if (w > 0 && h > 0) {
                float nativeScale = 1f + 0.6f * (Math.max(1f, engine().window().contentScale()) - 1f);
                float fit = Math.min(w / 1080f, h / 660f);
                Gui.setFixedScale(Math.max(0.5f, Math.min(nativeScale, fit)));
            }
        }

        private void refresh() {
            projects = Projects.list(projectsRoot);
            defaultProject = Projects.activeProject(Projects.SETTINGS_FILE).orElse(null);
        }

        @Override
        protected void onUpdate(float dt) {
            if (quitRequested) {
                quitRequested = false;
                engine().quit();
                return;
            }
            if (input().isKeyPressed(Key.ESCAPE) && !engine().gui().hasKeyboardFocus()) {
                if (updateModalOpen && !updater.busy()) {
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
            float margin = Math.max(24f, width * 0.025f);
            float titleX = margin;
            if (dragon != null) {
                gui.image(dragon, new Rect(margin, margin, 52f, 52f), Color.WHITE);
                titleX += 64f;
            }
            gui.text("Ryu3D", titleX, margin + 2f, 3.2f, Color.WHITE);
            gui.text("Project Hub  |  v" + EngineVersion.current(), titleX, margin + gui.textHeight(3.2f) + 8f, 1.65f, ACCENT);
            UpdateChecker.ReleaseInfo pendingUpdate = availableUpdate;
            if (pendingUpdate != null) {
                Rect updateBtn = new Rect(width - margin - 170f, margin + 8f, 170f, 36f);
                if (gui.button("hub-update", "Update " + pendingUpdate.tag(), updateBtn)) {
                    updateModalOpen = true;
                }
            }

            float top = margin + 74f;
            float listWidth = width * 0.58f - margin;
            Rect listPanel = new Rect(margin, top, listWidth, height - top - margin);
            gui.panel(listPanel, PANEL);
            drawProjectList(gui, listPanel);

            float sideX = margin + listWidth + 18f;
            float sideWidth = width - sideX - margin;
            Rect createPanel = new Rect(sideX, top, sideWidth, 212f);
            gui.panel(createPanel, PANEL);
            drawCreatePanel(gui, createPanel);

            Rect helpPanel = new Rect(sideX, top + 228f, sideWidth, height - top - 228f - margin);
            gui.panel(helpPanel, PANEL);
            drawHelp(gui, helpPanel);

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

            if (gui.button("hub-tab-notes", "Release Notes", new Rect(box.x() + pad, box.y() + pad + 52f, 130f, 28f))) {
                viewingTerms = false;
                notesScroll = 0f;
            }
            if (gui.button("hub-tab-terms", "Terms & License", new Rect(box.x() + pad + 138f, box.y() + pad + 52f, 140f, 28f))) {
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
                gui.text(fit(gui, msg, box.width() - 2f * pad - 150f, 1.45f),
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
                String label = (updateTermsAccepted ? "[x] " : "[ ] ") + "I agree to the Ryu3D License & Update Terms";
                if (gui.button("hub-terms-check", label, new Rect(box.x() + pad, checkY, 380f, 28f))) {
                    updateTermsAccepted = !updateTermsAccepted;
                    updateTermsWarning = false;
                }
                if (updateTermsWarning) {
                    gui.text("Required before updating", box.x() + pad + 390f, checkY + 6f, 1.4f, ERROR);
                }
            }

            float btnY = box.y() + box.height() - pad - 34f;
            if (updater.busy()) {
                if (gui.button("hub-update-cancel", "Cancel", new Rect(box.x() + box.width() - pad - 120f, btnY, 120f, 34f))) {
                    updater.cancel();
                }
            } else {
                if (gui.button("hub-update-now", "Update & Restart",
                        new Rect(box.x() + box.width() - pad - 160f, btnY, 160f, 34f))) {
                    if (!updateTermsAccepted) {
                        updateTermsWarning = true;
                    } else {
                        TermsAgreement.accept();
                        updater.start(release, List.of("hub"), () -> quitRequested = true);
                    }
                }
                if (gui.button("hub-update-later", "Later",
                        new Rect(box.x() + box.width() - pad - 280f, btnY, 110f, 34f))) {
                    updateModalOpen = false;
                }
                if (gui.button("hub-update-skip", "Skip Version",
                        new Rect(box.x() + pad, btnY, 130f, 34f))) {
                    UpdateChecker.skipVersion(release.version());
                    availableUpdate = null;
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
            float pad = 16f;
            gui.text("Projects", panel.x() + pad, panel.y() + pad, 2.2f, Color.WHITE);
            if (gui.button("Refresh", new Rect(panel.x() + panel.width() - pad - 104f, panel.y() + pad - 4f, 104f, 32f))) {
                refresh();
                status = null;
            }

            if (projects.isEmpty()) {
                gui.text("No projects yet. Create one on the right.", panel.x() + pad, panel.y() + 62f, 1.65f, style.mutedText);
                return;
            }

            float rowHeight = 68f;
            float listTop = panel.y() + 58f;
            float visibleHeight = panel.height() - 68f;
            int visibleRows = Math.max(1, (int) (visibleHeight / rowHeight));
            if (gui.hoveredButton(panel)) {
                scroll -= input().scroll();
            }
            scroll = Math.max(0f, Math.min(Math.max(0, projects.size() - visibleRows), scroll));
            int first = (int) scroll;

            for (int i = first; i < Math.min(projects.size(), first + visibleRows); i++) {
                ProjectInfo project = projects.get(i);
                float cardWidth = projects.size() > visibleRows ? panel.width() - 2f * pad - 12f : panel.width() - 2f * pad;
                Rect row = new Rect(panel.x() + pad, listTop + (i - first) * rowHeight, cardWidth, rowHeight - 8f);
                boolean rowHover = gui.hovered(row);
                gui.rounded(row, 6f, rowHover ? ROW_HOVER : ROW);
                boolean isDefault = project.name().equalsIgnoreCase(defaultProject);
                gui.roundedOutline(row, 6f, 1f, isDefault ? ACCENT.withAlpha(0.55f) : BORDER);
                gui.text(project.name() + (isDefault ? "  (default)" : ""), row.x() + 14f, row.y() + 10f, 1.9f,
                        isDefault ? ACCENT : Color.WHITE);
                String description = project.description().isEmpty() ? project.gameClass() : project.description();
                gui.text(fit(gui, description, Math.max(40f, row.width() - 320f), 1.35f), row.x() + 14f, row.y() + 36f, 1.35f,
                        style.mutedText);

                float buttonY = row.y() + (row.height() - 32f) * 0.5f;
                if (gui.button("play:" + project.name(), "Play", new Rect(row.x() + row.width() - 102f, buttonY, 90f, 32f))) {
                    play(project);
                }
                if (gui.button("edit:" + project.name(), "Edit", new Rect(row.x() + row.width() - 302f, buttonY, 90f, 32f))) {
                    engine().switchGame(new org.zeronura.nulzs.studio.Studio(project),
                            org.zeronura.nulzs.studio.Studio.configFor(project));
                }
                String defaultLabel = isDefault ? "Unset" : "Default";
                if (gui.button("default:" + project.name(), defaultLabel, new Rect(row.x() + row.width() - 202f, buttonY, 90f, 32f))) {
                    toggleDefault(project, isDefault);
                }
            }
            if (projects.size() > visibleRows) {
                float trackHeight = visibleRows * rowHeight - 8f;
                float thumbHeight = Math.max(24f, trackHeight * visibleRows / projects.size());
                float maxScroll = Math.max(1f, projects.size() - visibleRows);
                float thumbY = listTop + (trackHeight - thumbHeight) * (scroll / maxScroll);
                gui.rounded(new Rect(panel.x() + panel.width() - pad - 6f, thumbY, 4f, thumbHeight), 2f,
                        style.mutedText.withAlpha(0.45f));
            }
        }

        private void drawCreatePanel(Gui gui, Rect panel) {
            Gui.Style style = gui.style();
            float pad = 16f;
            gui.text("New project", panel.x() + pad, panel.y() + pad, 2.2f, Color.WHITE);
            gui.text("A blank project can grow into any 2D or 3D game.", panel.x() + pad, panel.y() + pad + 30f, 1.4f, style.mutedText);

            Rect field = new Rect(panel.x() + pad, panel.y() + 72f, panel.width() - 2f * pad, 36f);
            boolean wasFocused = gui.hasKeyboardFocus();
            newName = gui.textField("new-project", field, newName, 48);
            if (newName.isEmpty() && !gui.hasKeyboardFocus()) {
                gui.text("ProjectName", field.x() + style.padding, field.centerY() - gui.textHeight(1.65f) * 0.5f, 1.65f,
                        style.mutedText.withAlpha(0.5f));
            }
            if (gui.button("Create project", new Rect(panel.x() + pad, panel.y() + 120f, panel.width() - 2f * pad, 36f))
                    || (wasFocused && !gui.hasKeyboardFocus() && input().isKeyPressed(Key.ENTER))) {
                create();
            }
            if (status != null) {
                gui.text(fit(gui, status, panel.width() - 2f * pad, 1.4f), panel.x() + pad, panel.y() + 170f, 1.4f, statusColor);
            }
        }

        private void drawHelp(Gui gui, Rect panel) {
            Gui.Style style = gui.style();
            float pad = 16f;
            String[] lines = {
                    "From a terminal in the workspace folder:",
                    "",
                    "./engine editor MyGame   open in editor",
                    "./engine new MyGame      create project",
                    "./engine run MyGame      compile and play",
                    "./engine list            list projects",
                    "./engine default MyGame  set default",
                    "./engine hub             open this hub",
                    "",
                    "In game: F3 stats, F11 fullscreen, F12 screenshot.",
            };
            gui.text("Command line", panel.x() + pad, panel.y() + pad, 2.2f, Color.WHITE);
            float y = panel.y() + pad + 34f;
            for (String line : lines) {
                if (y + 18f > panel.y() + panel.height() - 8f) {
                    break;
                }
                gui.text(fit(gui, line, panel.width() - 2f * pad, 1.4f), panel.x() + pad, y, 1.4f, style.mutedText);
                y += 19f;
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
                report(isDefault ? "The hub will open on launch." : project.name() + " will launch by default.", true);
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
                ProjectInfo project = new ProjectCreator(projectsRoot, null).createSceneProject(candidate, "");
                report("Created " + project.name() + ". Click Edit to open it in Ryu3D Studio.", true);
                newName = "";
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
