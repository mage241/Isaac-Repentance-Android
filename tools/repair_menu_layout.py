from pathlib import Path

path = Path("app/src/main/java/com/mage/isaacnative/MenuView.java")
source = path.read_text()

# Use the actual Repentance title-menu ANM2 instead of manually placing a cropped logo
# and a guessed "PRESS START" label over a partial background.
start = source.index("    final class PressStartScreen extends Screen {")
end = source.index("    /** Repentance's three-file selection", start)
title = """    final class PressStartScreen extends Screen {
        private Anm2Instance titleArt;
        PressStartScreen() {
            try {
                titleArt = new Anm2Instance(assets.anm2("ui/main menu/titlemenu.anm2"));
                titleArt.play("Idle", true);
            } catch (Exception ignored) { titleArt = null; }
        }
        @Override void draw(Gfx g, float t) {
            if (titleArt != null) {
                titleArt.update(0.5f);
                titleArt.draw(g, 0, 0, 1f);
            } else {
                UiKit.titleBackground(g);
            }
        }
        @Override void touch(float x, float y) { push(new FileSelectScreen()); }
    }

"""
source = source[:start] + title + source[end:]

# The previous implementation placed three copies of a 128x144 doodle in a vertical
# list. The real save selector is one 480x270 ANM2 with three horizontal file cards.
start = source.index("    final class FileSelectScreen extends Screen {")
end = source.index("    /** Main menu for the selected save file.", start)
file_select = """    final class FileSelectScreen extends Screen {
        private final SaveManager.Progress[] profiles = new SaveManager.Progress[SaveManager.SLOTS];
        private final SaveManager.Slot[] runs = new SaveManager.Slot[SaveManager.SLOTS];
        private Anm2Instance selectorArt;
        private static final float[] FILE_CENTERS = {94f, 252f, 390f};

        FileSelectScreen() {
            try {
                selectorArt = new Anm2Instance(assets.anm2("ui/main menu/saveselectmenu.anm2"));
                selectorArt.play("Idle", true);
            } catch (Exception ignored) { selectorArt = null; }
            for (int i = 0; i < SaveManager.SLOTS; i++) {
                profiles[i] = save.loadProgress(i);
                runs[i] = save.loadSlot(i);
            }
        }

        @Override void draw(Gfx g, float t) {
            if (selectorArt != null) selectorArt.draw(g, 0, 0, 1f);
            else UiKit.saveBackground(g);
            // Original art supplies the three cards, title, and delete control.
            // Only dynamic save information is drawn over the original layout.
            for (int i = 0; i < SaveManager.SLOTS; i++) {
                SaveManager.Progress profile = profiles[i];
                String status = profile != null && profile.hasData()
                    ? "DEATHS " + profile.deaths + "  BEST " + profile.bestFloor
                    : "NEW FILE";
                UiKit.textC(g, status, FILE_CENTERS[i], 214, 1.15f, UiKit.INK);
                if (runs[i] != null)
                    UiKit.textC(g, "CONTINUE", FILE_CENTERS[i], 226, 1.0f, UiKit.ACCENT);
            }
        }

        @Override void touch(float x, float y) {
            if (y < 24 || y > 232) return;
            int selected = -1;
            if (x >= 14 && x < 172) selected = 0;
            else if (x >= 172 && x < 310) selected = 1;
            else if (x >= 310 && x <= 466) selected = 2;
            if (selected < 0) return;
            settings.lastSlot = selected;
            save.saveSettings(settings);
            MenuView.this.progress = save.loadProgress(selected);
            push(new TitleScreen());
        }
    }

"""
source = source[:start] + file_select + source[end:]

# Use the original game-menu animation. Its actual clickable rows are laid out around
# the labels in GameMenu.png, not the previous centered generic text list.
start = source.index("    final class TitleScreen extends Screen {")
refresh = source.index("        private void refresh()", start)
fields = """    final class TitleScreen extends Screen {
        private final Btn cont = new Btn("CONTINUE", 160, 58, 180, 28);
        private final Btn newRun = new Btn("NEW RUN", 160, 30, 180, 28);
        private final Btn stats = new Btn("STATS", 160, 118, 180, 28);
        private final Btn opts = new Btn("OPTIONS", 160, 148, 180, 28);
        private final Anm2Instance menuArt;
        private SaveManager.Slot current;
        private long checked;
        TitleScreen() {
            Anm2Instance art;
            try {
                art = new Anm2Instance(assets.anm2("ui/main menu/gamemenu.anm2"));
                art.play("Idle", true);
            } catch (Exception ignored) { art = null; }
            menuArt = art;
        }
"""
source = source[:start] + fields + source[refresh:]

draw_start = source.index("        @Override void draw(Gfx g, float t) {", start)
touch_start = source.index("        @Override void touch(float x, float y) {", draw_start)
draw = """        @Override void draw(Gfx g, float t) {
            refresh();
            if (menuArt != null) menuArt.draw(g, 0, 0, 1f);
            else UiKit.background(g);
            cont.enabled = current != null;
        }
"""
source = source[:draw_start] + draw + source[touch_start:]

if "saveselectmenu_drawing.anm2" in source:
    raise SystemExit("Obsolete save-doodle animation is still referenced.")
if "UiKit.menuEntry(g, \"CONTINUE\"" in source:
    raise SystemExit("Generic title-menu labels are still being drawn.")
path.write_text(source)
print("Menu source now uses titlemenu.anm2, saveselectmenu.anm2, and gamemenu.anm2.")
