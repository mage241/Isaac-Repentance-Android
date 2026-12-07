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
import android.widget.Toast;
import com.mage.isaacnative.core.Game;
import java.io.PrintWriter;
import java.io.StringWriter;

public class MainActivity extends Activity {
    private static final int REQ_ZIP = 1;
    private TextView status;
    private boolean inGame;
    private Game currentGame;
    private int currentSlot = 1;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Build.VERSION.SDK_INT >= 28) {
            getWindow().getAttributes().layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        showMenu();
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    private void showMenu() {
        inGame = false;
        currentGame = null;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(28, 22, 28, 22);

        TextView title = new TextView(this);
        title.setText("THE BINDING OF ISAAC\nISAAC NATIVE");
        title.setTextSize(25);
        title.setGravity(Gravity.CENTER);
        root.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView subtitle = new TextView(this);
        subtitle.setText("SELECT A SAVE FILE");
        subtitle.setTextSize(14);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setPadding(0, 14, 0, 10);
        root.addView(subtitle);

        status = new TextView(this);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, 4, 0, 12);
        root.addView(status);

        boolean ready = AssetStore.isReady(this);
        for (int slot = 1; slot <= 3; slot++) {
            final int selected = slot;
            LinearLayout panel = new LinearLayout(this);
            panel.setOrientation(LinearLayout.VERTICAL);
            panel.setPadding(12, 8, 12, 8);
            TextView label = new TextView(this);
            label.setText("FILE " + slot + "\n" + SaveManager.summary(this, slot));
            label.setTextSize(15);
            label.setGravity(Gravity.CENTER);
            panel.addView(label, new LinearLayout.LayoutParams(-1, -2));

            LinearLayout actions = new LinearLayout(this);
            actions.setGravity(Gravity.CENTER);
            Button cont = new Button(this);
            cont.setText("Continue");
            cont.setEnabled(ready && SaveManager.hasRun(this, slot));
            cont.setOnClickListener(v -> continueRun(selected));
            actions.addView(cont, new LinearLayout.LayoutParams(0, -2, 1));

            Button fresh = new Button(this);
            fresh.setText("New Run");
            fresh.setEnabled(ready);
            fresh.setOnClickListener(v -> confirmNewRun(selected));
            actions.addView(fresh, new LinearLayout.LayoutParams(0, -2, 1));

            Button delete = new Button(this);
            delete.setText("Delete");
            delete.setEnabled(SaveManager.hasData(this, slot));
            delete.setOnClickListener(v -> confirmDelete(selected));
            actions.addView(delete, new LinearLayout.LayoutParams(0, -2, 1));
            panel.addView(actions);
            root.addView(panel, new LinearLayout.LayoutParams(-1, -2));
        }

        Button imp = new Button(this);
        imp.setText(ready ? "Re-import game graphics ZIP" : "Import game graphics ZIP");
        imp.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("application/zip");
            startActivityForResult(i, REQ_ZIP);
        });
        root.addView(imp);

        Button delAssets = new Button(this);
        delAssets.setText("Delete imported graphics");
        delAssets.setOnClickListener(v -> new AlertDialog.Builder(this)
            .setTitle("Delete imported graphics?")
            .setMessage("Your three save slots will be kept.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete", (d, w) -> { AssetStore.clear(this); showMenu(); })
            .show());
        root.addView(delAssets);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
        status.setText(ready
            ? "Graphics imported. Saves stay in this app's private storage."
            : "Import the ZIP containing resources/gfx and resources/font.");
    }

    private void confirmNewRun(int slot) {
        if (SaveManager.hasRun(this, slot)) {
            new AlertDialog.Builder(this).setTitle("Start a new run?")
                .setMessage("This replaces the unfinished run in File " + slot + ".")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Start", (d, w) -> startNewRun(slot)).show();
        } else startNewRun(slot);
    }

    private void confirmDelete(int slot) {
        new AlertDialog.Builder(this).setTitle("Delete File " + slot + "?")
            .setMessage("This permanently deletes this slot's progress and unfinished run.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete", (d, w) -> {
                SaveManager.deleteSlot(this, slot);
                showMenu();
            }).show();
    }

    private void startNewRun(int slot) {
        try {
            AssetStore store = new AssetStore(this);
            currentSlot = slot;
            currentGame = new Game(store, System.nanoTime());
            SaveManager.recordRunStarted(this, slot);
            SaveManager.saveRun(this, slot, currentGame);
            inGame = true;
            setContentView(new GameView(this, currentGame, store));
        } catch (Throwable t) {
            inGame = false;
            showMenu();
            status.setText("Could not start:\n" + trace(t));
        }
    }

    private void continueRun(int slot) {
        try {
            AssetStore store = new AssetStore(this);
            currentSlot = slot;
            currentGame = SaveManager.loadRun(this, slot, store);
            inGame = true;
            setContentView(new GameView(this, currentGame, store));
        } catch (Throwable t) {
            Toast.makeText(this, "Could not load save: " + t.getMessage(), Toast.LENGTH_LONG).show();
            showMenu();
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_ZIP || res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        status.setText("Importing... this can take a minute.");
        new Thread(() -> {
            try {
                int n = AssetStore.importZip(this, uri, (files, cur) ->
                    runOnUiThread(() -> status.setText("Importing... " + files + " files\n" + cur)));
                runOnUiThread(() -> { showMenu(); Toast.makeText(this, "Imported " + n + " graphics files.", Toast.LENGTH_LONG).show(); });
            } catch (Throwable t) {
                runOnUiThread(() -> status.setText("Import failed:\n" + trace(t)));
            }
        }).start();
    }

    @Override protected void onPause() {
        if (inGame && currentGame != null) {
            try { SaveManager.saveRun(this, currentSlot, currentGame); }
            catch (Throwable t) { Toast.makeText(this, "Save failed: " + t.getMessage(), Toast.LENGTH_LONG).show(); }
        }
        super.onPause();
    }

    @Override public void onBackPressed() {
        if (inGame) {
            try { if (currentGame != null) SaveManager.saveRun(this, currentSlot, currentGame); }
            catch (Throwable ignored) {}
            showMenu();
        } else super.onBackPressed();
    }

    private static String trace(Throwable t) {
        StringWriter sw = new StringWriter();
        t.printStackTrace(new PrintWriter(sw));
        String s = sw.toString();
        return s.length() > 1500 ? s.substring(0, 1500) : s;
    }
}
