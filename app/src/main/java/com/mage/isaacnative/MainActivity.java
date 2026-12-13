package com.mage.isaacnative;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.mage.isaacnative.core.Game;
import com.mage.isaacnative.core.CharacterDefinition;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.List;

public class MainActivity extends Activity {
    private static final int REQ_ZIP = 1;
    private static final int REQ_MOD_ZIP = 2;\n    private static final int REQ_SFX_ZIP = 3;\n    private static final int REQ_MUSIC_ZIP = 4;
    private TextView status;
    private Button playBtn;
    private boolean inGame;
    private GameView gameView;
    private CharacterDefinition selectedCharacter = CharacterDefinition.isaac();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Build.VERSION.SDK_INT >= 28) {
            getWindow().getAttributes().layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        showMenu();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }

    private boolean french() { return "fr".equals(AssetStore.getLanguage(this)); }

    private void showMenu() {
        inGame = false;
        gameView = null;
        final boolean fr = french();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(48, 24, 48, 24);

        TextView title = new TextView(this);
        title.setText("Isaac Native");
        title.setTextSize(22);
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        status = new TextView(this);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, 16, 0, 16);
        root.addView(status);

        playBtn = new Button(this);
        playBtn.setText(fr ? "Jouer" : "Play");
        playBtn.setOnClickListener(v -> startGame());
        root.addView(playBtn);

        Button imp = new Button(this);
        imp.setText(fr ? "Importer les ressources (ZIP)" : "Import resources ZIP");
        imp.setOnClickListener(v -> pickZip(REQ_ZIP));
        root.addView(imp);

        Button modImport = new Button(this);
        modImport.setText(fr ? "Importer un mod (ZIP)" : "Import mod ZIP");
        modImport.setOnClickListener(v -> pickZip(REQ_MOD_ZIP));
        root.addView(modImport);

        Button sfxImport = new Button(this);
        sfxImport.setText(fr ? "Importer les effets sonores (sfx.zip)" : "Import sound effects (sfx.zip)");
        sfxImport.setOnClickListener(v -> pickZip(REQ_SFX_ZIP));
        root.addView(sfxImport);

        Button musicImport = new Button(this);
        musicImport.setText(fr ? "Importer la musique (music.zip)" : "Import music (music.zip)");
        musicImport.setOnClickListener(v -> pickZip(REQ_MUSIC_ZIP));
        root.addView(musicImport);

        Button mods = new Button(this);
        mods.setText(fr ? "Gérer les mods" : "Manage mods");
        mods.setOnClickListener(v -> showModsDialog());
        root.addView(mods);

        Button characters = new Button(this);
        characters.setText((fr ? "Personnage : " : "Character: ") + selectedCharacter.name);
        characters.setOnClickListener(v -> showCharactersDialog());
        root.addView(characters);

        Button language = new Button(this);
        language.setText(fr ? "Langue : Français" : "Language: English");
        language.setOnClickListener(v -> {
            AssetStore.setLanguage(this, fr ? "en" : "fr");
            showMenu();
        });
        root.addView(language);

        Button del = new Button(this);
        del.setText(fr ? "Supprimer les fichiers importés" : "Delete imported files");
        del.setOnClickListener(v -> new AlertDialog.Builder(this)
            .setMessage(fr ? "Supprimer les ressources et les mods importés ?" : "Delete imported resources and mods?")
            .setNegativeButton(fr ? "Annuler" : "Cancel", null)
            .setPositiveButton(fr ? "Supprimer" : "Delete", (d, w) -> {
                AssetStore.clear(this);
                refreshStatus();
            }).show());
        root.addView(del);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
        refreshStatus();
    }

    private void pickZip(int request) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        startActivityForResult(i, request);
    }

    private void showModsDialog() {
        List<ModManager.ModInfo> mods = ModManager.list(this);
        boolean fr = french();
        if (mods.isEmpty()) {
            new AlertDialog.Builder(this)
                .setMessage(fr ? "Aucun mod importé. Importe un ZIP contenant un dossier de mod." :
                    "No mods imported. Import a ZIP containing a mod folder first.")
                .setPositiveButton("OK", null).show();
            return;
        }
        String[] names = new String[mods.size()];
        boolean[] checked = new boolean[mods.size()];
        for (int i = 0; i < mods.size(); i++) {
            ModManager.ModInfo m = mods.get(i);
            names[i] = m.name;
            checked[i] = m.enabled;
        }
        new AlertDialog.Builder(this)
            .setTitle(fr ? "Mods graphiques" : "Resource mods")
            .setMultiChoiceItems(names, checked, (dialog, which, enabled) ->
                ModManager.setEnabled(this, mods.get(which).id, enabled))
            .setPositiveButton(fr ? "Terminé" : "Done", null)
            .show();
    }

    private void showCharactersDialog() {
        List<ModManager.CharacterInfo> available = ModManager.listCharacters(this);
        String[] names = new String[available.size()];
        int selected = 0;
        for (int i = 0; i < available.size(); i++) {
            names[i] = available.get(i).definition.name;
            if (available.get(i).definition.id.equals(selectedCharacter.id)) selected = i;
        }
        new AlertDialog.Builder(this)
            .setTitle(french() ? "Choisir un personnage" : "Choose a character")
            .setSingleChoiceItems(names, selected, (dialog, which) -> {
                selectedCharacter = available.get(which).definition;
                dialog.dismiss();
                showMenu();
            })
            .setNegativeButton(french() ? "Annuler" : "Cancel", null)
            .show();
    }

    private void refreshStatus() {
        boolean ready = AssetStore.isReady(this);
        playBtn.setEnabled(ready);
        int mods = ModManager.list(this).size();
        int sfx = AssetStore.importedAudioCount(this, "sfx");
        int music = AssetStore.importedAudioCount(this, "music");
        if (french()) {
            status.setText((ready ? "Ressources graphiques : importées" : "Ressources graphiques : manquantes")
                + "\\nEffets sonores : " + sfx + " fichiers"
                + "\\nMusique : " + music + " fichiers"
                + "\\nMods installés : " + mods);
        } else {
            status.setText((ready ? "Game resources: imported" : "Game resources: missing")
                + "\\nSound effects: " + sfx + " files"
                + "\\nMusic: " + music + " files"
                + "\\nInstalled mods: " + mods);
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if ((req != REQ_ZIP && req != REQ_MOD_ZIP && req != REQ_SFX_ZIP && req != REQ_MUSIC_ZIP)
                || res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        status.setText(french() ? "Importation en cours..." : "Importing...");
        playBtn.setEnabled(false);
        new Thread(() -> {
            try {
                if (req == REQ_SFX_ZIP || req == REQ_MUSIC_ZIP) {
                    String kind = req == REQ_SFX_ZIP ? "sfx" : "music";
                    int n = AssetStore.importAudioZip(this, uri, kind, (files, cur) ->
                        runOnUiThread(() -> status.setText((french() ? "Importation audio : " : "Importing audio: ") + files + "\\n" + cur)));
                    runOnUiThread(() -> {
                        status.setText((french() ? "Fichiers audio importés : " : "Audio files imported: ") + n);
                        refreshStatus();
                    });
                } else if (req == REQ_MOD_ZIP) {
                    int n = ModManager.importZip(this, uri);
                    runOnUiThread(() -> {
                        status.setText((french() ? "Fichiers de mod importés : " : "Mod files imported: ") + n);
                        refreshStatus();
                    });
                } else {
                    int n = AssetStore.importZip(this, uri, (files, cur) ->
                        runOnUiThread(() -> status.setText((french() ? "Importation : " : "Importing: ") + files + "\n" + cur)));
                    runOnUiThread(() -> {
                        status.setText((french() ? "Fichiers importés : " : "Imported files: ") + n);
                        refreshStatus();
                    });
                }
            } catch (Throwable t) {
                runOnUiThread(() -> {
                    status.setText((french() ? "Échec de l'importation :\n" : "Import failed:\n") + trace(t));
                    refreshStatus();
                });
            }
        }).start();
    }

    private void startGame() {
        try {
            boolean characterAvailable = false;
            for (ModManager.CharacterInfo info : ModManager.listCharacters(this)) {
                if (info.definition.id.equals(selectedCharacter.id)) {
                    selectedCharacter = info.definition;
                    characterAvailable = true;
                    break;
                }
            }
            if (!characterAvailable) selectedCharacter = CharacterDefinition.isaac();
            AssetStore store = new AssetStore(this);
            Game game = new Game(store, System.nanoTime(), selectedCharacter);
            inGame = true;
            gameView = new GameView(this, game, store);
            setContentView(gameView);
        } catch (Throwable t) {
            status.setText((french() ? "Impossible de démarrer :\n" : "Could not start:\n") + trace(t));
        }
    }

    @Override
    public void onBackPressed() {
        if (inGame && gameView != null) {
            gameView.togglePause();
        } else super.onBackPressed();
    }

    private static String trace(Throwable t) {
        StringWriter sw = new StringWriter();
        t.printStackTrace(new PrintWriter(sw));
        String s = sw.toString();
        return s.length() > 1500 ? s.substring(0, 1500) : s;
    }
}
