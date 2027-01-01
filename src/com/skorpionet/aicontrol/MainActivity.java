package com.skorpionet.aicontrol;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.drawable.GradientDrawable;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyPermanentlyInvalidatedException;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.List;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONObject;

/**
 * AI Control as an app: its own window for the dashboard that runs in Termux on this phone
 * (127.0.0.1:8766), with Ultron's full page (127.0.0.1:8770, through the ASUS tunnel) on top of it.
 * Nothing else ever loads in here: every other link opens in the browser.
 */
public class MainActivity extends Activity {
    private static final String ULTRON = "http://127.0.0.1:8770";
    private static final int RETRY_MS = 3000;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private FrameLayout root;
    private Page main, ultron;
    private LinearLayout message;
    private TextView title, text;
    private String home;
    private boolean full, light, started;
    private int back;
    private volatile String insets = "[0,0,false]";
    private PermissionRequest asking;

    /* ---------- the two pages ---------- */
    private class Page extends WebView {
        final boolean isUltron;
        final String start;
        boolean failed;

        Page(boolean isUltron, String start) {
            super(MainActivity.this);
            this.isUltron = isUltron;
            this.start = start;
            WebSettings s = getSettings();
            s.setJavaScriptEnabled(true);
            s.setDomStorageEnabled(true);
            s.setMediaPlaybackRequiresUserGesture(false);
            s.setAllowFileAccess(false);
            s.setAllowContentAccess(false);
            s.setTextZoom(100);   // AI Control has its own text size setting
            s.setUserAgentString(s.getUserAgentString() + " AIControlApp/1");
            setBackgroundColor(isUltron ? Color.BLACK : back);
            setOverScrollMode(OVER_SCROLL_NEVER);
            setWebViewClient(new Client());
            setWebChromeClient(new Chrome());
            if (!isUltron) addJavascriptInterface(new Bridge(), "AIControlApp");
        }
    }

    private static String origin(Uri u) { return u.getScheme() + "://" + u.getAuthority(); }

    private class Client extends WebViewClient {
        @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
            if (!r.isForMainFrame()) return false;
            Page p = (Page) v;
            String to = origin(r.getUrl());
            if (to.equals(p.isUltron ? ULTRON : home)) return false;
            if (p.isUltron && to.equals(home)) closeUltron();
            else if (!p.isUltron && to.equals(ULTRON)) openUltron(r.getUrl().toString());
            else if (r.hasGesture() && to.matches("https?://.+")) openOutside(r.getUrl());
            return true;
        }
        @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
            if (r.isForMainFrame()) { ((Page) v).failed = true; refresh(); }
        }
        @Override public void onPageFinished(WebView v, String url) {
            Page p = (Page) v;
            ui.removeCallbacks(retry);
            CookieManager.getInstance().flush();   // keeps the key even if the app is killed right now
            if (p.failed) { if (started) ui.postDelayed(retry, RETRY_MS); } else if (p == main) sendInsets();
            refresh();
        }
        @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {   // Android took its memory back: start it again
            if (v == ultron) closeUltron();
            else if (v == main) { root.removeView(main); main.destroy(); openMain(home + "/"); }
            return true;
        }
    }

    private class Chrome extends WebChromeClient {
        @Override public void onPermissionRequest(PermissionRequest r) {
            if (asking != null) asking.deny();
            asking = r;
            List<String> need = new ArrayList<>();
            for (String a : wanted(r)) if (checkSelfPermission(a) != PackageManager.PERMISSION_GRANTED) need.add(a);
            if (need.isEmpty()) answer(); else requestPermissions(need.toArray(new String[0]), 1);
        }
        @Override public void onPermissionRequestCanceled(PermissionRequest r) { if (r == asking) asking = null; }
    }

    /** The microphone for both pages, the camera only for Ultron. Anything else is refused. */
    private List<String> wanted(PermissionRequest r) {
        List<String> out = new ArrayList<>();
        String from = origin(r.getOrigin()).replaceAll("/$", "");
        for (String x : r.getResources()) {
            if (x.equals(PermissionRequest.RESOURCE_AUDIO_CAPTURE) && (from.equals(home) || from.equals(ULTRON))) out.add(Manifest.permission.RECORD_AUDIO);
            if (x.equals(PermissionRequest.RESOURCE_VIDEO_CAPTURE) && from.equals(ULTRON)) out.add(Manifest.permission.CAMERA);
        }
        return out;
    }
    private void answer() {
        if (asking == null) return;
        List<String> give = new ArrayList<>();
        for (String a : wanted(asking)) if (checkSelfPermission(a) == PackageManager.PERMISSION_GRANTED)
            give.add(a.equals(Manifest.permission.CAMERA) ? PermissionRequest.RESOURCE_VIDEO_CAPTURE : PermissionRequest.RESOURCE_AUDIO_CAPTURE);
        if (give.isEmpty()) asking.deny(); else asking.grant(give.toArray(new String[0]));
        asking = null;
    }
    @Override public void onRequestPermissionsResult(int code, String[] names, int[] results) { answer(); }

    /** What AI Control's page may ask the app to do. Ultron's page doesn't get this. */
    private class Bridge {
        @JavascriptInterface public String insets() { return insets; }
        @JavascriptInterface public void theme(String color, boolean isLight) {
            ui.post(() -> {
                try { back = Color.parseColor(color); } catch (RuntimeException e) { return; }
                light = isLight;
                prefs.edit().putInt("back", back).putBoolean("light", light).apply();
                refresh();
            });
        }
        @JavascriptInterface public void awake(boolean on) {
            ui.post(() -> { if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); });
        }
        @JavascriptInterface public void full(boolean on) { ui.post(() -> { full = on; refresh(); }); }
        @JavascriptInterface public String finger() { return fingerState(); }
        @JavascriptInterface public void save(String pass) { ui.post(() -> askFinger(pass)); }
        @JavascriptInterface public void unlock() { ui.post(() -> askFinger(null)); }
        @JavascriptInterface public void forget() { forgetPass(); }
    }

    /* ---------- fingerprint: keeps the SSH passphrase ----------
       It's encrypted with a key that lives in Android's secure hardware and only works right after a
       fingerprint, once per use. Adding a new fingerprint to the phone destroys that key. */
    private static final String SLOT = "ssh-passphrase", AES = "AES/GCM/NoPadding";
    private boolean prompting;

    private String fingerState() {
        BiometricManager m = getSystemService(BiometricManager.class);
        if (m == null || m.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) != BiometricManager.BIOMETRIC_SUCCESS) return "off";
        return prefs.contains("pass") ? "saved" : "new";
    }
    private void forgetPass() {
        prefs.edit().remove("pass").remove("iv").commit();
        try { KeyStore k = KeyStore.getInstance("AndroidKeyStore"); k.load(null); k.deleteEntry(SLOT); } catch (Exception e) { /* nothing was there */ }
    }
    private void tell(String what, String words) {
        prompting = false;
        if (main != null) main.evaluateJavascript("window.appFinger && appFinger(" + JSONObject.quote(what) + "," + JSONObject.quote(words) + ")", null);
    }
    /** With a passphrase: store it. Without: read the stored one and hand it to AI Control's page. */
    private void askFinger(String pass) {
        if (prompting) return;
        prompting = true;
        boolean save = pass != null;
        Cipher c;
        try {
            c = Cipher.getInstance(AES);
            if (save) {
                forgetPass();
                KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
                g.init(new KeyGenParameterSpec.Builder(SLOT, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT).setKeySize(256)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setUserAuthenticationRequired(true).setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                    .setInvalidatedByBiometricEnrollment(true).build());
                c.init(Cipher.ENCRYPT_MODE, g.generateKey());
            } else {
                KeyStore k = KeyStore.getInstance("AndroidKeyStore");
                k.load(null);
                c.init(Cipher.DECRYPT_MODE, k.getKey(SLOT, null), new GCMParameterSpec(128, Base64.decode(prefs.getString("iv", ""), Base64.NO_WRAP)));
            }
        } catch (KeyPermanentlyInvalidatedException e) { forgetPass(); tell("changed", ""); return; }
        catch (Exception e) { forgetPass(); tell("error", "The fingerprint storage didn't work (" + e.getClass().getSimpleName() + "). Set it up again"); return; }
        new BiometricPrompt.Builder(this).setTitle(save ? "Lock the passphrase with your fingerprint" : "Unlock your SSH keys")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .setNegativeButton("Cancel", getMainExecutor(), (d, w) -> tell("cancelled", save ? "Your keys are unlocked, but the fingerprint wasn't set up" : ""))
            .build().authenticate(new BiometricPrompt.CryptoObject(c), new CancellationSignal(), getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult r) {
                    try {
                        Cipher open = r.getCryptoObject().getCipher();
                        if (save) {
                            byte[] out = open.doFinal(pass.getBytes(StandardCharsets.UTF_8));
                            prefs.edit().putString("pass", Base64.encodeToString(out, Base64.NO_WRAP)).putString("iv", Base64.encodeToString(open.getIV(), Base64.NO_WRAP)).commit();
                            tell("saved", "");
                        } else tell("pass", new String(open.doFinal(Base64.decode(prefs.getString("pass", ""), Base64.NO_WRAP)), StandardCharsets.UTF_8));
                    } catch (GeneralSecurityException | RuntimeException e) { forgetPass(); tell("error", "The fingerprint storage didn't work. Set it up again"); }
                }
                @Override public void onAuthenticationError(int code, CharSequence words) {
                    boolean quiet = code == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED || code == BiometricPrompt.BIOMETRIC_ERROR_CANCELED;
                    tell("cancelled", save ? "Your keys are unlocked, but the fingerprint wasn't set up" : quiet ? "" : words.toString());
                }
            });
    }

    private void openMain(String url) {
        full = false;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        main = new Page(false, home + "/");
        root.addView(main, 0, new FrameLayout.LayoutParams(-1, -1));
        main.loadUrl(url);
    }
    private void openUltron(String url) {
        closeUltron();
        ultron = new Page(true, url);
        root.addView(ultron, 1, new FrameLayout.LayoutParams(-1, -1));
        main.setVisibility(View.INVISIBLE);   // it rests, and keeps your conversation
        ultron.loadUrl(url);
        ultron.requestFocus();
        refresh();
    }
    private void closeUltron() {
        if (ultron == null) return;
        root.removeView(ultron);
        ultron.destroy();   // also closes its microphone and camera
        ultron = null;
        main.setVisibility(View.VISIBLE);
        refresh();
    }
    private void openOutside(Uri u) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (RuntimeException e) { Toast.makeText(this, "No app can open this link", Toast.LENGTH_SHORT).show(); }
    }

    /* ---------- "not running" message ---------- */
    private final Runnable retry = () -> { Page p = top(); if (started && p.failed) reload(p); };
    private Page top() { return ultron != null ? ultron : main; }
    private void reload(Page p) { p.failed = false; p.loadUrl(p.start); }

    private TextView label(float size, boolean bold) {
        TextView t = new TextView(this);
        t.setTextSize(size);
        t.setGravity(Gravity.CENTER);
        if (bold) t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        return t;
    }
    private TextView button(String name, int fill, int ink, Runnable act) {
        TextView t = label(16, true);
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(16));
        t.setText(name);
        t.setTextColor(ink);
        t.setBackground(g);
        t.setMinHeight(dp(52));
        t.setClickable(true);
        t.setFocusable(true);
        t.setOnClickListener(v -> act.run());
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(dp(260), -2);
        l.topMargin = dp(12);
        t.setLayoutParams(l);
        return t;
    }
    private void buildMessage() {
        message = new LinearLayout(this);
        message.setOrientation(LinearLayout.VERTICAL);
        message.setGravity(Gravity.CENTER);
        message.setPadding(dp(28), dp(28), dp(28), dp(28));
        message.setClickable(true);
        title = label(22, true);
        text = label(16, false);
        text.setPadding(0, dp(10), 0, dp(14));
        message.addView(title);
        message.addView(text);
        message.addView(button("Open Termux", 0xff8a5cff, Color.WHITE, () -> {
            Intent i = getPackageManager().getLaunchIntentForPackage("com.termux");
            if (i != null) startActivity(i); else Toast.makeText(this, "Termux isn't installed", Toast.LENGTH_SHORT).show();
        }));
        message.addView(button("Try again", 0x338a8a9a, 0xff8a5cff, () -> reload(top())));
        root.addView(message, new FrameLayout.LayoutParams(-1, -1));
    }
    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    /* ---------- colors and bars ---------- */
    private void refresh() {
        boolean dark = ultron != null || full || !light;
        int color = ultron != null || full ? Color.BLACK : back;
        root.setBackgroundColor(color);
        if (main != null) main.setBackgroundColor(back);
        if (top().failed) {
            title.setText(ultron != null ? "Ultron can't be reached" : "AI Control isn't running");
            text.setText(ultron != null ? "It lives on the ASUS and comes through the tunnel. In Termux, type:\n\nasus-tunnel restart" : "In Termux, type:\n\nstart-ai\n\nThis page opens by itself once it runs.");
            title.setTextColor(dark ? 0xfff1ecff : 0xff1b1428);
            text.setTextColor(dark ? 0xffc6bdde : 0xff564d69);
            message.setBackgroundColor(color);
            message.setVisibility(View.VISIBLE);
        } else if (top().getProgress() == 100) message.setVisibility(View.GONE);
        WindowInsetsController c = getWindow().getInsetsController();
        if (c != null) {
            int bars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            c.setSystemBarsAppearance(dark ? 0 : bars, bars);
            c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            if (full && ultron == null) c.hide(WindowInsets.Type.systemBars()); else c.show(WindowInsets.Type.systemBars());
        }
        root.requestApplyInsets();
    }

    /** AI Control draws behind the bars and keeps the space free itself. Ultron's page gets a plain edge. */
    private WindowInsets onInsets(View v, WindowInsets in) {
        Insets b = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
        int key = in.getInsets(WindowInsets.Type.ime()).bottom;
        boolean typing = key > b.bottom, edge = ultron != null;
        root.setPadding(b.left, edge ? b.top : 0, b.right, typing ? key : edge ? b.bottom : 0);
        float d = getResources().getDisplayMetrics().density;
        insets = "[" + Math.round(b.top / d) + "," + (typing ? 0 : Math.round(b.bottom / d)) + "," + typing + "]";
        sendInsets();
        return WindowInsets.CONSUMED;
    }
    private void sendInsets() { if (main != null) main.evaluateJavascript("window.appInsets && appInsets(..." + insets + ")", null); }

    /* ---------- the app itself ---------- */
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("app", MODE_PRIVATE);
        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        light = prefs.getBoolean("light", !night);
        back = prefs.getInt("back", getColor(R.color.back));
        home = "http://127.0.0.1:" + prefs.getInt("port", 8766);
        getWindow().setDecorFitsSystemWindows(false);
        root = new FrameLayout(this);
        root.setOnApplyWindowInsetsListener(this::onInsets);
        buildMessage();
        message.setVisibility(View.GONE);
        setContentView(root);
        if (!login(getIntent())) openMain(home + "/");
        refresh();
    }

    /** "aictl-open app" in Termux sends the AI Control key here once; the page keeps it as a cookie, like a browser does. */
    private boolean login(Intent i) {
        String key = i == null ? null : i.getStringExtra("key");
        if (key == null || !key.matches("[A-Za-z0-9_-]{20,200}")) return false;
        i.removeExtra("key");
        int port = i.getIntExtra("port", 8766) == 8765 ? 8765 : 8766;
        prefs.edit().putInt("port", port).apply();
        home = "http://127.0.0.1:" + port;
        closeUltron();
        if (main != null) { root.removeView(main); main.destroy(); main = null; }
        openMain(home + "/login?t=" + key);
        return true;
    }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); if (login(i)) refresh(); }

    @Override public void onBackPressed() {
        if (ultron != null) { closeUltron(); return; }
        if (main.failed) { moveTaskToBack(true); return; }
        main.evaluateJavascript("!!(window.appBack && appBack())", r -> { if (!"true".equals(r)) moveTaskToBack(true); });
    }
    @Override protected void onStart() {
        super.onStart();
        started = true;
        if (top().failed) reload(top());
    }
    @Override protected void onStop() {
        super.onStop();
        started = false;
        ui.removeCallbacks(retry);
        CookieManager.getInstance().flush();
    }
    @Override protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        closeUltron();
        root.removeView(main);
        main.destroy();
        super.onDestroy();
    }
}
