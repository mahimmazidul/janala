package net.janala.app;

import android.app.ActivityManager;
import android.app.UiModeManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebSettings;
import android.webkit.WebView;
import com.getcapacitor.BridgeActivity;
import com.getcapacitor.WebViewListener;

/**
 * The Android app's start: shows the web app, registers our own plugins, tells it when this is a TV,
 * and builds the page again if Android ends it (pageEnded).
 * নতুন plugin বানালে এখানে registerPlugin(...) লাগবে, না হলে অ্যাপ সেটা পাবে না।
 */
public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        ProblemLog.install(this); // before anything else, so a crash at start is kept too
        registerPlugin(ProblemsPlugin.class);
        registerPlugin(ExternalPlayerPlugin.class);
        registerPlugin(NativePlayerPlugin.class);
        registerPlugin(ScreenPlugin.class);
        registerPlugin(ApkUpdatePlugin.class);
        registerPlugin(DownloadsPlugin.class);
        registerPlugin(MatchNotifyPlugin.class);
        registerPlugin(QrScanPlugin.class);
        super.onCreate(savedInstanceState);
        NativePlayerPlugin.captureVideoIntent(this, getIntent());
        this.bridge.addWebViewListener(new WebViewListener() {
            @Override public boolean onRenderProcessGone(WebView w, RenderProcessGoneDetail d) { return pageEnded(d.didCrash()); }
        });
        // intro sound + auto-play next video without an extra tap
        WebSettings ws = this.bridge.getWebView().getSettings();
        ws.setMediaPlaybackRequiresUserGesture(false);
        // Android TV boxes and budget AOSP TVs (e.g. Pentanik) often look like phones to the web app
        // and omit LEANBACK: check touchscreen/D-pad + 32-bit/low-RAM so they always get TV + Lite mode
        UiModeManager ui = (UiModeManager) getSystemService(UI_MODE_SERVICE);
        PackageManager pm = getPackageManager();
        boolean hasTouch = pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN);
        boolean hasPhone = pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY);
        boolean dpad = getResources().getConfiguration().navigation == Configuration.NAVIGATION_DPAD;
        boolean tv = (ui != null && ui.getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION)
            || pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
            || pm.hasSystemFeature(PackageManager.FEATURE_TELEVISION)
            || !hasTouch
            || (dpad && !hasPhone);
        boolean lowRam = false;
        try {
            ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            if (am != null) am.getMemoryInfo(mi);
            boolean is32BitOnly = Build.SUPPORTED_64_BIT_ABIS.length == 0;
            lowRam = (am != null && am.isLowRamDevice()) || is32BitOnly || (mi.totalMem > 0 && mi.totalMem <= 2650L * 1024L * 1024L);
        } catch (Throwable ignored) {}
        String ua = ws.getUserAgentString();
        String nextUa = ua;
        if (tv && !nextUa.contains("Android TV")) nextUa += " Android TV";
        if (lowRam && !nextUa.contains("LowRam")) nextUa += " LowRam";
        if (!nextUa.equals(ua)) {
            ws.setUserAgentString(nextUa);
            this.bridge.getWebView().reload();
        }
    }

    // ── the page's own process ended ──
    // Android runs the page in a process of its own and ends it when memory is short, mostly while a player is on top of it;
    // it can also crash. Unless the app says that it copes, Android then closes the whole app, the playing video too.
    /** the page is dead and has to be built again */
    boolean pageGone = false;
    private boolean resumed = false;
    private static long lastEnd = -60_000;

    private boolean pageEnded(boolean crashed) {
        JanalaVlcActivity a = JanalaVlcActivity.front.get();
        boolean video = a != null && !a.isFinishing();
        // out of memory while in the background is normal
        if (crashed || resumed || video) ProblemLog.note(this, "crash", crashed ? "android: the page's process crashed" : "android: the page's process closed, memory full", "");
        long now = SystemClock.elapsedRealtime();
        boolean again = resumed && now - lastEnd < 20_000; // it dies at every start: no endless loop, the app closes as before
        lastEnd = now;
        if (again) return false;
        pageGone = true;
        if (resumed) getWindow().getDecorView().post(this::newPage);
        return true;
    }

    private void newPage() {
        if (pageGone && !isFinishing() && !isDestroyed()) recreate();
    }

    @Override public void onResume() {
        super.onResume();
        resumed = true;
        // a player was on top: only now, so the video is never disturbed (LastSpot keeps its place for the new page)
        if (pageGone) getWindow().getDecorView().post(this::newPage);
    }

    @Override public void onPause() {
        resumed = false;
        super.onPause();
    }

    /** "Open with Janala" while the app is already running */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        NativePlayerPlugin.captureVideoIntent(this, intent);
    }
}
