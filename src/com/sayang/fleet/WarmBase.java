package com.sayang.fleet;

import android.app.Service;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

/**
 * Cache warmer (feature: preload). Runs in the SAME process as its runner
 * (process :rN) and briefly loads the assigned slot's last page with a
 * throwaway WebView, so the network cache and cookies are warm when the
 * user actually opens the slot. It only ever warms the slot assigned to
 * its own runner, and SuffixGuard stops it if the process already belongs
 * to a different slot.
 */
public abstract class WarmBase extends Service {

    protected abstract int runnerIndex();

    private WebView web;

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String key = Slots.assignment(this, runnerIndex());
        Slots.Def def = key == null ? null : Slots.byKey(this, key);
        if (def == null) { stopSelf(); return START_NOT_STICKY; }
        // Skip if the runner activity is alive right now.
        String alive = Files2.read(this, "alive_r" + runnerIndex() + ".txt");
        long aliveAt = 0;
        if (alive != null) { try { aliveAt = Long.parseLong(alive.trim()); } catch (Exception ignored) {} }
        if (System.currentTimeMillis() - aliveAt < 20000) { stopSelf(); return START_NOT_STICKY; }
        if (Build.VERSION.SDK_INT >= 28 && !SuffixGuard.ensure("slot_" + key)) {
            stopSelf(); return START_NOT_STICKY;
        }
        try {
            web = new WebView(getApplicationContext());
            WebSettings s = web.getSettings();
            s.setJavaScriptEnabled(true);
            s.setDomStorageEnabled(true);
            s.setDatabaseEnabled(true);
            if (def.service.equals("gemini") || def.service.equals("aistudio")) {
                s.setUserAgentString("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 "
                        + "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36");
            }
            CookieManager cm = CookieManager.getInstance();
            cm.setAcceptCookie(true);
            cm.setAcceptThirdPartyCookies(web, true);
            final String slotKey = key;
            web.setWebViewClient(new WebViewClient() {
                @Override public void onPageFinished(WebView v, String url) { cleanup(slotKey); }
            });
            String last = getSharedPreferences("state_" + key, MODE_PRIVATE).getString("url", null);
            web.loadUrl(last != null ? last : def.home());
            new Handler(Looper.getMainLooper()).postDelayed(() -> cleanup(slotKey), 20000);
        } catch (Throwable t) {
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    private void cleanup(String key) {
        try {
            if (web != null) {
                web.stopLoading();
                web.destroy();
                web = null;
                Slots.touch(this, runnerIndex());
            }
        } catch (Throwable ignored) {}
        stopSelf();
    }
}
