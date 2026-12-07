package com.mage.isaacnative;

import android.app.Activity;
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
import java.io.PrintWriter;
import java.io.StringWriter;

public class MainActivity extends Activity {
    private static final int REQ_ZIP = 1;
    private TextView status;
    private Button playBtn;
    private boolean inGame;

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
                | View.SYSTEM_UI_FLAG_LAYOUT_FULL_SCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }

    private void showMenu() {
        inGame = false;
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
        playBtn.setText("Play");
        playBtn.setOnClickListener(v -> startGame());
        root.addView(playBtn);

        Button imp = new Button(this);
        imp.setText("Import resources zip");
        imp.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, REQ_ZIP);
        });
        root.addView(imp);

        Button del = new Button(this);
        del.setText("Delete imported files");
        del.setOnClickListener(v -> { AssetStore.clear(this); refreshStatus(); });
        root.addView(del);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
        refreshStatus();
    }

    private void refreshStatus() {
        boolean ready = AssetStore.isReady(this);
        playBtn.setEnabled(ready);
        status.setText(ready
            ? "Game files imported (kept private inside this app)."
            : "Pick the zip you extracted from your own copy (the one containing resources/gfx).");
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_ZIP || res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        status.setText("Importing... this can take a minute.");
        playBtn.setEnabled(false);
        new Thread(() -> {
            try {
                int n = AssetStore.importZip(this, uri, (files, cur) ->
                    runOnUiThread(() -> status.setText("Importing... " + files + " files\n" + cur)));
                runOnUiThread(() -> { status.setText("Imported " + n + " files."); refreshStatus(); });
            } catch (Throwable t) {
                runOnUiThread(() -> { status.setText("Import failed:\n" + trace(t)); playBtn.setEnabled(false); });
            }
        }).start();
    }

    private void startGame() {
        try {
            AssetStore store = new AssetStore(this);
            Game game = new Game(store, System.nanoTime());
            inGame = true;
            setContentView(new GameView(this, game, store));
        } catch (Throwable t) {
            status.setText("Could not start:\n" + trace(t));
        }
    }

    @Override
    public void onBackPressed() {
        if (inGame) showMenu(); else super.onBackPressed();
    }

    private static String trace(Throwable t) {
        StringWriter sw = new StringWriter();
        t.printStackTrace(new PrintWriter(sw));
        String s = sw.toString();
        return s.length() > 1500 ? s.substring(0, 1500) : s;
    }
}
