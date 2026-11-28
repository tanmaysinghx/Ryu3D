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
            if (dragon != null) dragon.delete();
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
            float width = gui.width();
            float height = gui.height();
            float margin = Math.max(40f, width * 0.04f);
            float titleX = margin;
            if (dragon != null) {
                gui.image(dragon, new Rect(margin, margin, 94f, 94f), Color.WHITE);
                titleX += 112f;
            }
            gui.text("Ryu3D", titleX, margin + 4f, 6f, Color.WHITE);
            gui.text("Project Hub  |  v" + EngineVersion.current(), titleX, margin + gui.textHeight(6f) + 16f, 3f, ACCENT);
            UpdateChecker.ReleaseInfo pendingUpdate = availableUpdate;
            if (pendingUpdate != null) {
                Rect updateBtn = new Rect(width - margin - 260f, margin + 12f, 260f, 56f);
                if (gui.button("hub-update", "Update " + pendingUpdate.tag(), updateBtn)) {
                    updateModalOpen = true;
                }
            }

            float top = margin + 170f;
            float listWidth = width * 0.58f - margin;
            Rect listPanel = new Rect(margin, top, listWidth, height - top - margin);
            gui.panel(listPanel, PANEL);
            drawProjectList(gui, listPanel);

            float sideX = margin + listWidth + 32f;
            float sideWidth = width - sideX - margin;
            Rect createPanel = new Rect(sideX, top, sideWidth, 340f);
            gui.panel(createPanel, PANEL);
            drawCreatePanel(gui, createPanel);

            Rect helpPanel = new Rect(sideX, top + 372f, sideWidth, height - top - 372f - margin);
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
            float mw = Math.min(680f, width - 120f);
            float mh = Math.min(480f, height - 120f);
            Rect box = new Rect((width - mw) * 0.5f, (height - mh) * 0.5f, mw, mh);
            gui.panel(box, PANEL);
            gui.roundedOutline(box, 10f, 1.5f, ACCENT.withAlpha(0.55f));
            float pad = 22f;
            gui.text("Ryu3D License & Terms Agreement", box.x() + pad, box.y() + pad, 2.5f, Color.WHITE);
            Rect notesBox = new Rect(box.x() + pad, box.y() + pad + 44f, box.width() - 2f * pad,
                    box.height() - 2f * pad - 106f);
            drawScrollableText(gui, notesBox, TermsAgreement.TEXT);
            float btnY = box.y() + box.height() - pad - 42f;
            if (gui.button("hub-terms-decline", "Decline & Quit", new Rect(box.x() + pad, btnY, 175f, 42f))) {
                engine().quit();
            }
            if (gui.button("hub-terms-accept", "I Accept", new Rect(box.x() + box.width() - pad - 160f, btnY, 160f, 42f))) {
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
            float mw = Math.min(680f, width - 120f);
            float mh = Math.min(520f, height - 120f);
            Rect box = new Rect((width - mw) * 0.5f, (height - mh) * 0.5f, mw, mh);
            gui.panel(box, PANEL);
            gui.roundedOutline(box, 10f, 1.5f, ACCENT.withAlpha(0.55f));
            float pad = 22f;
            gui.text("Software Update - Ryu3D " + release.tag(), box.x() + pad, box.y() + pad, 2.5f, Color.WHITE);
            gui.text("Current: v" + EngineVersion.current() + "   ->   New: " + release.tag(),
                    box.x() + pad, box.y() + pad + 36f, 1.75f, ACCENT);

            if (gui.button("hub-tab-notes", "Release Notes", new Rect(box.x() + pad, box.y() + pad + 64f, 160f, 34f))) {
                viewingTerms = false;
                notesScroll = 0f;
            }
            if (gui.button("hub-tab-terms", "Terms & License", new Rect(box.x() + pad + 170f, box.y() + pad + 64f, 170f, 34f))) {
                viewingTerms = true;
                notesScroll = 0f;
            }

            float footerReserve = updater.busy() || updater.state() == AppUpdater.State.FAILED ? 116f : 104f;
            Rect notesBox = new Rect(box.x() + pad, box.y() + pad + 108f, box.width() - 2f * pad,
                    Math.max(120f, box.height() - 2f * pad - 108f - footerReserve));
            drawScrollableText(gui, notesBox, viewingTerms ? TermsAgreement.TEXT : release.notes());

            if (updater.busy() || updater.state() == AppUpdater.State.FAILED) {
                float barY = notesBox.y() + notesBox.height() + 14f;
                String msg = updater.state() == AppUpdater.State.FAILED
                        ? "Update failed: " + updater.errorMessage() : updater.statusText();
                gui.text(fit(gui, msg, box.width() - 2f * pad - 180f, 1.7f),
                        box.x() + pad, barY, 1.7f, updater.state() == AppUpdater.State.FAILED ? ERROR : Color.WHITE);
                if (updater.state() == AppUpdater.State.DOWNLOADING && updater.totalBytes() > 0) {
                    int pct = Math.round(updater.progress() * 100f);
                    String sz = AppUpdater.formatBytes(updater.downloadedBytes()) + " / "
                            + AppUpdater.formatBytes(updater.totalBytes()) + " (" + pct + "%)";
                    gui.text(sz, box.x() + box.width() - pad - gui.textWidth(sz, 1.7f), barY, 1.7f, ACCENT);
                }
                Rect bar = new Rect(box.x() + pad, barY + 28f, box.width() - 2f * pad, 12f);
                gui.rounded(bar, 6f, Color.rgb(0x191D23));
                if (updater.progress() > 0f) {
                    gui.rounded(new Rect(bar.x(), bar.y(), bar.width() * updater.progress(), bar.height()), 6f, ACCENT);
                }
            } else {
                float checkY = notesBox.y() + notesBox.height() + 12f;
                String label = (updateTermsAccepted ? "[x] " : "[ ] ") + "I agree to the Ryu3D License & Update Terms";
                if (gui.button("hub-terms-check", label, new Rect(box.x() + pad, checkY, 460f, 34f))) {
                    updateTermsAccepted = !updateTermsAccepted;
                    updateTermsWarning = false;
                }
                if (updateTermsWarning) {
                    gui.text("Required before updating", box.x() + pad + 472f, checkY + 8f, 1.65f, ERROR);
                }
            }

            float btnY = box.y() + box.height() - pad - 42f;
            if (updater.busy()) {
                if (gui.button("hub-update-cancel", "Cancel", new Rect(box.x() + box.width() - pad - 140f, btnY, 140f, 42f))) {
                    updater.cancel();
                }
            } else {
                if (gui.button("hub-update-now", "Update & Restart",
                        new Rect(box.x() + box.width() - pad - 190f, btnY, 190f, 42f))) {
                    if (!updateTermsAccepted) {
                        updateTermsWarning = true;
                    } else {
                        TermsAgreement.accept();
                        updater.start(release, List.of("hub"), () -> quitRequested = true);
                    }
                }
                if (gui.button("hub-update-later", "Later",
                        new Rect(box.x() + box.width() - pad - 340f, btnY, 140f, 42f))) {
                    updateModalOpen = false;
                }
                if (gui.button("hub-update-skip", "Skip Version",
                        new Rect(box.x() + pad, btnY, 160f, 42f))) {
                    UpdateChecker.skipVersion(release.version());
                    availableUpdate = null;
                    updateModalOpen = false;
                }
            }
        }

        private void drawScrollableText(Gui gui, Rect notesBox, String rawText) {
            gui.rounded(notesBox, 8f, Color.rgb(0x191D23));
            gui.roundedOutline(notesBox, 8f, 1f, BORDER);
            String text = (rawText == null || rawText.isBlank()) ? "No release notes provided." : rawText;
            java.util.List<String> wrapped = new java.util.ArrayList<>();
            float textMaxW = notesBox.width() - 40f;
            float bodyScale = 1.65f;
            float headingScale = 1.9f;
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
            float lineH = 24f;
            int visibleLines = Math.max(1, (int) ((notesBox.height() - 20f) / lineH));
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
                gui.text(shown, notesBox.x() + 14f, notesBox.y() + 10f + (i - first) * lineH,
                        heading ? headingScale : bodyScale, heading ? Color.WHITE : gui.style().mutedText);
            }
            if (maxScroll > 0f) {
                float trackH = notesBox.height() - 16f;
                float thumbH = Math.max(24f, trackH * visibleLines / wrapped.size());
                float thumbY = notesBox.y() + 8f + (trackH - thumbH) * (notesScroll / maxScroll);
                gui.rounded(new Rect(notesBox.x() + notesBox.width() - 10f, thumbY, 5f, thumbH), 2.5f,
                        gui.style().mutedText.withAlpha(0.45f));
            }
        }

        private void drawProjectList(Gui gui, Rect panel) {
            Gui.Style style = gui.style();
            float pad = style.padding * 1.5f;
            gui.text("Projects", panel.x() + pad, panel.y() + pad, 4f, Color.WHITE);
            if (gui.button("Refresh", new Rect(panel.x() + panel.width() - pad - 180f, panel.y() + pad - 6f, 180f, 52f))) {
                refresh();
                status = null;
            }

            if (projects.isEmpty()) {
                gui.text("No projects yet. Create one on the right.", panel.x() + pad, panel.y() + 110f, 3f, style.mutedText);
                return;
            }

            float rowHeight = 112f;
            float listTop = panel.y() + 100f;
            float visibleHeight = panel.height() - 110f;
            int visibleRows = Math.max(1, (int) (visibleHeight / rowHeight));
            if (gui.hoveredButton(panel)) {
                scroll -= input().scroll();
            }
            scroll = Math.max(0f, Math.min(Math.max(0, projects.size() - visibleRows), scroll));
            int first = (int) scroll;

            for (int i = first; i < Math.min(projects.size(), first + visibleRows); i++) {
                ProjectInfo project = projects.get(i);
                float cardWidth = projects.size() > visibleRows ? panel.width() - 2f * pad - 16f : panel.width() - 2f * pad;
                Rect row = new Rect(panel.x() + pad, listTop + (i - first) * rowHeight, cardWidth, rowHeight - 12f);
                boolean rowHover = gui.hovered(row);
                gui.rounded(row, 8f, rowHover ? ROW_HOVER : ROW);
                boolean isDefault = project.name().equalsIgnoreCase(defaultProject);
                gui.roundedOutline(row, 8f, 1f, isDefault ? ACCENT.withAlpha(0.55f) : BORDER);
                gui.text(project.name() + (isDefault ? "  (default)" : ""), row.x() + 20f, row.y() + 18f, 3.5f,
                        isDefault ? ACCENT : Color.WHITE);
                String description = project.description().isEmpty() ? project.gameClass() : project.description();
                gui.text(fit(gui, description, row.width() - 670f, 2f), row.x() + 20f, row.y() + 62f, 2f, style.mutedText);

                float buttonY = row.y() + (row.height() - 56f) * 0.5f;
                if (gui.button("play:" + project.name(), "Play", new Rect(row.x() + row.width() - 200f, buttonY, 180f, 56f))) {
                    play(project);
                }
                if (gui.button("edit:" + project.name(), "Edit", new Rect(row.x() + row.width() - 600f, buttonY, 180f, 56f))) {
                    engine().switchGame(new org.zeronura.nulzs.studio.Studio(project),
                            org.zeronura.nulzs.studio.Studio.configFor(project));
                }
                String defaultLabel = isDefault ? "Unset" : "Default";
                if (gui.button("default:" + project.name(), defaultLabel, new Rect(row.x() + row.width() - 400f, buttonY, 180f, 56f))) {
                    toggleDefault(project, isDefault);
                }
            }
            if (projects.size() > visibleRows) {
                float trackHeight = visibleRows * rowHeight - 12f;
                float thumbHeight = Math.max(40f, trackHeight * visibleRows / projects.size());
                float maxScroll = Math.max(1f, projects.size() - visibleRows);
                float thumbY = listTop + (trackHeight - thumbHeight) * (scroll / maxScroll);
                gui.rounded(new Rect(panel.x() + panel.width() - pad - 8f, thumbY, 6f, thumbHeight), 3f,
                        style.mutedText.withAlpha(0.45f));
            }
        }

        private void drawCreatePanel(Gui gui, Rect panel) {
            Gui.Style style = gui.style();
            float pad = style.padding * 1.5f;
            gui.text("New blank project", panel.x() + pad, panel.y() + pad, 4f, Color.WHITE);
            gui.text("A blank project can grow into any 2D or 3D game.", panel.x() + pad, panel.y() + pad + 56f, 2f, style.mutedText);

            Rect field = new Rect(panel.x() + pad, panel.y() + 130f, panel.width() - 2f * pad, 64f);
            boolean wasFocused = gui.hasKeyboardFocus();
            newName = gui.textField("new-project", field, newName, 48);
            if (newName.isEmpty() && !gui.hasKeyboardFocus()) {
                gui.text("ProjectName", field.x() + style.padding, field.centerY() - gui.textHeight(3f) * 0.5f, 3f,
                        style.mutedText.withAlpha(0.5f));
            }
            if (gui.button("Create project", new Rect(panel.x() + pad, panel.y() + 214f, panel.width() - 2f * pad, 64f))
                    || (wasFocused && !gui.hasKeyboardFocus() && input().isKeyPressed(Key.ENTER))) {
                create();
            }
            if (status != null) {
                gui.text(fit(gui, status, panel.width() - 2f * pad, 2f), panel.x() + pad, panel.y() + 306f, 2f, statusColor);
            }
        }

        private void drawHelp(Gui gui, Rect panel) {
            Gui.Style style = gui.style();
            float pad = style.padding * 1.5f;
            String[] lines = {
                    "From a terminal in the games' folder:",
                    "",
                    "./engine editor MyGame   open it in the editor",
                    "./engine new MyGame      create a blank project",
                    "./engine run MyGame      compile and play it",
                    "./engine list            list projects",
                    "./engine default MyGame  launch it by default",
                    "./engine hub             open this hub",
                    "",
                    "In any game: F3 stats, F11 fullscreen,",
                    "F12 screenshot, Esc to leave.",
            };
            gui.text("Command line", panel.x() + pad, panel.y() + pad, 4f, Color.WHITE);
            float y = panel.y() + pad + 70f;
            for (String line : lines) {
                gui.text(fit(gui, line, panel.width() - 2f * pad, 2f), panel.x() + pad, y, 2f, style.mutedText);
                y += 28f;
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
            String problem = ProjectCreator.validateName(newName);
            if (problem != null) {
                report(problem, false);
                return;
            }
            try {
                ProjectInfo project = ProjectCreator.forWorkingDirectory().createBlank(newName, "");
                report("Created " + project.name() + ". Compile and open it with: ./engine run " + project.name(), true);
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
