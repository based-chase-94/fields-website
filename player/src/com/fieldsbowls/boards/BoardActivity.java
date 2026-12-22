package com.fieldsbowls.boards;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * One menu board, full screen, for as long as the box is on.
 *
 * The page itself (fields-website site/screens/) does the real work: it scales the board,
 * plays the grass loop, checks for menu updates, and keeps an offline copy in its service
 * worker. This activity only has to open it, keep it open, and get it back after anything
 * goes wrong. Any button on the remote opens the board picker.
 */
public class BoardActivity extends Activity {
    private static final String TAG = "FieldsBoards";

    /** Back on screen this long after someone leaves the app with Home. */
    private static final long RELAUNCH_MS = 2 * 60 * 1000;
    /** "Exit for an hour" in the picker, for setup and box settings. */
    private static final long EXIT_MS = 60 * 60 * 1000;
    /** Picker closes itself after this long without a button press. */
    private static final long PICKER_TIMEOUT_MS = 30 * 1000;
    private static final long RETRY_MS = 15 * 1000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private FrameLayout root;
    private WebView web;
    private LinearLayout picker;
    private String url;
    private boolean exiting;

    private final Runnable hidePicker = new Runnable() {
        @Override public void run() { if (url != null) closePicker(); }
    };
    private final Runnable retry = new Runnable() {
        @Override public void run() { load(0); }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        // Keeps the display awake, so the box's screensaver and sleep never cover the board.
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        setContentView(root);
        WebView.setWebContentsDebuggingEnabled(true); // chrome://inspect over adb, for fault-finding

        applyIntent(getIntent());
        url = Boards.url(this);
        if (url == null) {
            openPicker();
        } else {
            showBoard();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (applyIntent(intent)) {
            url = Boards.url(this);
            closePicker();
            showBoard();
        }
    }

    /**
     * Lets setup choose the board over adb instead of with the remote:
     *   adb shell am start -n com.fieldsbowls.boards/.BoardActivity --es board house-bowls
     *   adb shell am start -n com.fieldsbowls.boards/.BoardActivity --es url https://…
     * Returns true if the choice changed.
     */
    private boolean applyIntent(Intent i) {
        if (i == null) return false;
        String chosen = null;
        String slug = i.getStringExtra("board");
        if (slug != null) {
            for (String s : Boards.SLUGS) if (s.equals(slug)) chosen = Boards.urlFor(s);
        }
        String custom = i.getStringExtra("url");
        if (custom != null && custom.startsWith("https://")) chosen = custom;
        if (chosen == null || chosen.equals(Boards.url(this))) return false;
        Boards.setUrl(this, chosen);
        return true;
    }

    @Override
    protected void onStart() {
        super.onStart();
        exiting = false;
        Boards.cancelRelaunch(this);
        if (web != null) web.onResume();
    }

    @Override
    protected void onStop() {
        super.onStop();
        // Leaving for any reason other than "Exit" in the picker: come back on our own.
        if (url != null) Boards.scheduleRelaunch(this, exiting ? EXIT_MS : RELAUNCH_MS);
        if (web != null) web.onPause();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemBars();
    }

    private void hideSystemBars() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    // ---- the board

    private void showBoard() {
        if (web == null) createWebView();
        load(0);
    }

    private void createWebView() {
        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        // Keys go to the activity (picker), never to the page.
        web.setFocusable(false);
        web.setFocusableInTouchMode(false);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);           // the page saves the loop position
        s.setMediaPlaybackRequiresUserGesture(false); // grass loop autoplays
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        // Shows up in the page's ?check readout and in Cloudflare logs.
        s.setUserAgentString(s.getUserAgentString() + " FieldsBoards/" + versionName());

        web.setWebViewClient(new WebViewClient() {
            @Override
            @SuppressWarnings("deprecation") // the request form is API 24; newer Android calls this one too
            public boolean shouldOverrideUrlLoading(WebView view, String link) {
                return false; // never hand a link to another app
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                // Only before the page's offline copy exists: after the first good load
                // the service worker answers even with no internet.
                if (request.isForMainFrame()) {
                    Log.w(TAG, "load failed: " + error.getDescription());
                    showWaiting();
                    handler.removeCallbacks(retry);
                    handler.postDelayed(retry, RETRY_MS);
                }
            }

            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                // The page's renderer crashed or was killed for memory. Without this the
                // whole app would close; instead start a fresh WebView and carry on.
                Log.w(TAG, "renderer gone, crashed=" + detail.didCrash());
                if (view == web) {
                    root.removeView(web);
                    web.destroy();
                    web = null;
                    handler.post(new Runnable() {
                        @Override public void run() { showBoard(); }
                    });
                }
                return true;
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public Bitmap getDefaultVideoPoster() {
                // WebView otherwise paints a grey play button over a <video> until it
                // starts. Transparent lets the page's still show through instead.
                return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
            }
        });

        root.addView(web, 0, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /** Loads the board, giving Wi-Fi up to 20 s to come up after a boot first. */
    private void load(final int attempt) {
        handler.removeCallbacks(retry);
        if (web == null || url == null) return;
        if (!online() && attempt < 10) {
            handler.postDelayed(new Runnable() {
                @Override public void run() { load(attempt + 1); }
            }, 2000);
            return;
        }
        Log.i(TAG, "loading " + url);
        web.loadUrl(url);
    }

    private void showWaiting() {
        String html = "<html><body style='margin:0;background:#000;color:#777;"
                + "font:16px sans-serif;display:flex;align-items:flex-end;justify-content:flex-end;"
                + "height:100vh'><p style='margin:24px'>Waiting for the internet. Trying again shortly.</p>"
                + "</body></html>";
        web.loadDataWithBaseURL(null, html, "text/html", "utf-8", null);
    }

    @SuppressWarnings("deprecation")
    private boolean online() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        NetworkInfo n = cm == null ? null : cm.getActiveNetworkInfo();
        return n != null && n.isConnected();
    }

    // ---- the picker: any remote button opens it

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (picker == null) {
            // Swallow the press that opens the picker, so Back never closes the app.
            if (event.getAction() == KeyEvent.ACTION_UP && opensPicker(event.getKeyCode())) {
                openPicker();
            }
            return opensPicker(event.getKeyCode()) || super.dispatchKeyEvent(event);
        }
        handler.removeCallbacks(hidePicker);
        handler.postDelayed(hidePicker, PICKER_TIMEOUT_MS);
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (event.getAction() == KeyEvent.ACTION_UP && url != null) closePicker();
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    private static boolean opensPicker(int key) {
        switch (key) {
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                return true;
            default:
                return false; // Home, volume, power and the app buttons keep their usual jobs
        }
    }

    private void openPicker() {
        if (picker != null) return;
        picker = new LinearLayout(this);
        picker.setOrientation(LinearLayout.VERTICAL);
        picker.setPadding(dp(32), dp(24), dp(32), dp(24));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF0181A17);
        bg.setCornerRadius(dp(16));
        picker.setBackground(bg);

        picker.addView(text("Which TV is this box on?", 22, Color.WHITE));
        int current = Boards.indexOf(url);
        Button focus = null;
        for (int i = 0; i < Boards.NAMES.length; i++) {
            final String choice = Boards.urlFor(Boards.SLUGS[i]);
            Button b = button((i == current ? "✓  " : "     ") + Boards.NAMES[i]);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { choose(choice); }
            });
            picker.addView(b);
            if (i == current || focus == null) focus = b;
        }
        if (url != null && current < 0) {
            picker.addView(text("Now showing a custom page:\n" + url, 14, 0xFFB0B0B0));
        }
        if (url != null) {
            Button exit = button("     Exit for an hour");
            exit.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { exiting = true; closePicker(); finish(); }
            });
            picker.addView(exit);
        }
        picker.addView(text(status(), 13, 0xFF9A9A9A));

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        root.addView(picker, lp);
        if (focus != null) focus.requestFocus();
        handler.postDelayed(hidePicker, PICKER_TIMEOUT_MS);
    }

    private void closePicker() {
        handler.removeCallbacks(hidePicker);
        if (picker != null) root.removeView(picker);
        picker = null;
    }

    private void choose(String choice) {
        boolean changed = !choice.equals(url);
        Boards.setUrl(this, choice);
        url = choice;
        closePicker();
        if (changed || web == null) showBoard();
    }

    private String status() {
        boolean autostart = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this);
        return "Fields Boards " + versionName() + "  ·  "
                + (autostart ? "Opens by itself after a restart."
                             : "Won't open by itself after a restart yet: see setup step 5.")
                + "\nPress Back to close this.";
    }

    private TextView text(String s, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setPadding(0, dp(8), 0, dp(8));
        return t;
    }

    private Button button(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        b.setFocusable(true);
        return b;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (web != null) web.destroy();
        super.onDestroy();
    }
}
