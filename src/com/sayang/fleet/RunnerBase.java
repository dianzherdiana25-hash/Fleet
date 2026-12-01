package com.sayang.fleet;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.webkit.CookieManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * One runner process hosts ONE slot at a time (the slot named by its
 * assignment file). The WebView data directory belongs to the SLOT, so
 * logins survive runner changes.
 *
 * v1.2: fullscreen with NO top bar; an edge ribbon shows fleet signals
 * (breathing while generating, one green pulse when an answer completes,
 * position ticks after a switch); haptic language for done / limit /
 * crash; customisable gesture map; a fullscreen "watch layer" (YouTube)
 * that floats over the still-running AI page; cache-warm hand-off to the
 * next slot; per-slot cache trim command.
 */
public abstract class RunnerBase extends Activity {

    protected abstract int runnerIndex();

    private WebView web;
    private FrameLayout rootFrame;
    private LinearLayout holder;
    private View ribbon;
    private LinearLayout ticksBox;
    private SharedPreferences state;
    private Slots.Def def;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable autoSleep;
    private Runnable probeTick;
    private Runnable breatheTick;
    private boolean resumed = false;
    private boolean busyNow = false;
    private boolean trimPending = false;
    private ValueCallback<Uri[]> fileCallback;
    private float downX, downY;
    private long downT;
    private int maxPointers = 1;
    private long lastTopTap = 0;
    private boolean zoneDrag = false;
    private boolean grabbed = false;

    // Watch layer (YouTube over the live AI page)
    private FrameLayout watchLayer;
    private WebView watchWeb;
    private View watchCustomView;
    private WebChromeClient.CustomViewCallback watchCallback;

    private String key() { return def.key; }

    private void vibrate(long[] pattern) {
        try {
            Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null) return;
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createWaveform(pattern, -1));
            else v.vibrate(pattern, -1);
        } catch (Exception ignored) {}
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String assigned = Slots.assignment(this, runnerIndex());
        def = assigned == null ? null : Slots.byKey(this, assigned);
        rootFrame = new FrameLayout(this);
        rootFrame.setBackgroundColor(Theme.bg(this));
        holder = new LinearLayout(this);
        holder.setOrientation(LinearLayout.VERTICAL);
        holder.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        rootFrame.addView(holder);
        ribbon = new View(this);
        FrameLayout.LayoutParams rlp = new FrameLayout.LayoutParams(6, ViewGroup.LayoutParams.MATCH_PARENT);
        rlp.gravity = Gravity.LEFT;
        ribbon.setLayoutParams(rlp);
        ribbon.setBackgroundColor(Theme.accent(this));
        ribbon.setAlpha(0f);
        rootFrame.addView(ribbon);
        ticksBox = new LinearLayout(this);
        ticksBox.setOrientation(LinearLayout.VERTICAL);
        ticksBox.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.gravity = Gravity.RIGHT | Gravity.CENTER_VERTICAL;
        tlp.rightMargin = 10;
        ticksBox.setLayoutParams(tlp);
        ticksBox.setVisibility(View.GONE);
        rootFrame.addView(ticksBox);
        setContentView(rootFrame);
        if (def == null) {
            showPlaceholder("No slot assigned to this runner.", false);
            return;
        }
        state = getSharedPreferences("state_" + key(), MODE_PRIVATE);
        Files2.write(this, "lastkey.txt", key());
        if ("trimcache".equals(Slots.readCmd(this, key()))) {
            Slots.clearCmd(this, key());
            trimPending = true;
        }
        startWebView(savedInstanceState);
        showTicks();
        showChip();
    }

    /** Design v5: a floating identity chip (logo tile + name + status)
     *  fades in for ~1.4s whenever a slot is entered, then leaves the
     *  screen entirely to the page. */
    private void showChip() {
        if (def == null) return;
        LinearLayout chip = new LinearLayout(this);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 14), Ui.dp(this, 6));
        chip.setBackground(Ui.rounded(Theme.isNight(this) ? 0xFF1E1A2F : 0xFFFFFFFF,
                Ui.dp(this, 24), Theme.stroke(this)));
        chip.setElevation(Ui.dp(this, 8));
        chip.addView(Ui.tile(this, def, 30));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.setMargins(Ui.dp(this, 8), 0, 0, 0);
        col.setLayoutParams(clp);
        TextView name = new TextView(this);
        name.setText(def.label);
        name.setTextSize(12.5f);
        name.setTypeface(Fonts.semi(this));
        name.setTextColor(Theme.ink(this));
        col.addView(name);
        String st = Slots.status(this, key());
        TextView status = new TextView(this);
        status.setText(st.equals("in") ? "signed in" : st.equals("sleep") ? "sleeping" : "signed out");
        status.setTextSize(9.5f);
        status.setTypeface(Fonts.regular(this));
        status.setTextColor(Brand.statusColor(st));
        col.addView(status);
        chip.addView(col);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.topMargin = Ui.dp(this, 14);
        rootFrame.addView(chip, lp);
        chip.setAlpha(0f);
        chip.animate().alpha(1f).setDuration(150).start();
        handler.postDelayed(() -> chip.animate().alpha(0f).setDuration(300)
                .withEndAction(() -> rootFrame.removeView(chip)).start(), 1400);
    }

    // ------------------------------------------------------------ ribbon & ticks
    private void showTicks() {
        List<Slots.Def> same = new ArrayList<>();
        for (Slots.Def d : Slots.load(this)) if (d.service.equals(def.service)) same.add(d);
        ticksBox.removeAllViews();
        if (same.size() < 2) return;
        int idx = 0;
        for (int i = 0; i < same.size(); i++) if (same.get(i).key.equals(key())) idx = i;
        if (same.size() <= 12) {
            for (int i = 0; i < same.size(); i++) {
                TextView t = new TextView(this);
                t.setText("●");
                t.setTextSize(8);
                t.setTextColor(i == idx ? Theme.accent(this) : 0x88FFFFFF);
                ticksBox.addView(t);
            }
        } else {
            TextView t = new TextView(this);
            t.setText((idx + 1) + "/" + same.size());
            t.setTextSize(9);
            t.setTextColor(Theme.accent(this));
            ticksBox.addView(t);
        }
        ticksBox.setVisibility(View.VISIBLE);
        handler.postDelayed(() -> ticksBox.setVisibility(View.GONE), 900);
    }

    private void setBusy(boolean busy, boolean limit) {
        Slots.setBusy(this, key(), busy);
        if (busy && !busyNow) {
            busyNow = true;
            ribbon.setBackgroundColor(Theme.accent(this));
            startBreathing();
        } else if (!busy && busyNow) {
            busyNow = false;
            stopBreathing();
            // Answer finished (or a limit page appeared): green pulse + haptics.
            ribbon.setBackgroundColor(limit ? 0xFFE05252 : 0xFF2FBF71);
            ribbon.setAlpha(1f);
            handler.postDelayed(() -> ribbon.setAlpha(0f), 1400);
            vibrate(limit ? new long[]{0, 220} : new long[]{0, 40, 60, 40});
            warmNext();
        }
    }

    private void startBreathing() {
        stopBreathing();
        breatheTick = new Runnable() {
            boolean up = false;
            @Override public void run() {
                if (!busyNow) return;
                ribbon.setAlpha(up ? 1f : 0.3f);
                up = !up;
                handler.postDelayed(this, 650);
            }
        };
        handler.post(breatheTick);
    }
    private void stopBreathing() {
        if (breatheTick != null) handler.removeCallbacks(breatheTick);
        breatheTick = null;
    }

    private void startProbe() {
        stopProbe();
        probeTick = new Runnable() {
            @Override public void run() {
                if (!resumed || web == null) return;
                web.evaluateJavascript(PROBE, v -> {
                    if (v != null) {
                        boolean g = v.contains("g");
                        boolean l = v.contains("l");
                        if (g != busyNow) setBusy(g, l);
                        else if (g) Slots.setBusy(RunnerBase.this, key(), true);
                    }
                });
                handler.postDelayed(this, 4000);
            }
        };
        handler.postDelayed(probeTick, 4000);
    }
    private void stopProbe() {
        if (probeTick != null) handler.removeCallbacks(probeTick);
        probeTick = null;
    }

    private static final String PROBE =
            "(function(){var c=document.querySelector('textarea,[contenteditable=\"true\"]')?'c':'';"
            + "var b=document.querySelector('button[aria-label*=\"Stop\"],button[aria-label*=\"stop\"]');"
            + "var t=document.body?document.body.innerText:'';"
            + "var g=(b||t.indexOf('Stop generating')>=0)?'g':'';"
            + "var l=(/usage limit|rate limit|limit reached|too many requests/i.test(t))?'l':'';"
            + "return c+g+l})()";

    /** Warm the ±3 neighbourhood of this slot in its service (cache
     *  preload via each runner's warm-up service) once an answer is
     *  done, so switching in either direction feels instant. */
    private void warmNext() {
        List<Slots.Def> same = new ArrayList<>();
        for (Slots.Def d : Slots.load(this)) if (d.service.equals(def.service)) same.add(d);
        if (same.size() < 2) return;
        int idx = -1;
        for (int i = 0; i < same.size(); i++) if (same.get(i).key.equals(key())) idx = i;
        if (idx < 0) return;
        int n = same.size();
        for (int d = 1; d <= 3; d++) {
            warmSlot(same.get((idx + d) % n).key);
            warmSlot(same.get(((idx - d) % n + n) % n).key);
        }
    }

    void warmSlot(String slotKey) {
        int r = Slots.runnerFor(this, slotKey);
        if (r < 0 || r == runnerIndex()) return;
        try {
            Intent i = new Intent();
            i.setComponent(new ComponentName(this, Class.forName(getPackageName() + ".S" + r)));
            startService(i);
        } catch (Exception ignored) {}
    }

    // ------------------------------------------------------------ web view
    private void startWebView(Bundle savedInstanceState) {
        if (Build.VERSION.SDK_INT >= 28) SuffixGuard.ensure("slot_" + key());
        holder.removeAllViews();
        web = new WebView(this);
        web.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        if (def.service.equals("gemini") || def.service.equals("aistudio")) {
            s.setUserAgentString("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36");
        }
        if (Build.VERSION.SDK_INT >= 33) {
            try { s.setAlgorithmicDarkeningAllowed(Theme.isNight(this)); } catch (Throwable ignored) {}
        }
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, true);

        web.setDownloadListener((url, userAgent, contentDisposition, mimeType, contentLength) -> {
            try {
                String name = android.webkit.URLUtil.guessFileName(url, contentDisposition, mimeType);
                android.app.DownloadManager.Request req = new android.app.DownloadManager.Request(Uri.parse(url));
                req.setMimeType(mimeType);
                req.addRequestHeader("User-Agent", userAgent);
                String cookies = CookieManager.getInstance().getCookie(url);
                if (cookies != null) req.addRequestHeader("Cookie", cookies);
                req.setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                req.setDestinationInExternalPublicDir(android.os.Environment.DIRECTORY_DOWNLOADS, name);
                ((android.app.DownloadManager) getSystemService(DOWNLOAD_SERVICE)).enqueue(req);
                Toast.makeText(this, "Downloading " + name, Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(this, "Download failed to start.", Toast.LENGTH_SHORT).show();
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView wv, ValueCallback<Uri[]> callback,
                                             FileChooserParams params) {
                fileCallback = callback;
                try {
                    Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    startActivityForResult(Intent.createChooser(i, "Choose a file to upload"), 4411);
                    return true;
                } catch (Exception e) {
                    fileCallback = null;
                    return false;
                }
            }
        });

        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                Files2.write(RunnerBase.this, "crash_" + key() + ".txt", "0");
                Slots.touch(RunnerBase.this, runnerIndex());
                if (trimPending) {
                    trimPending = false;
                    view.clearCache(true);
                    Toast.makeText(RunnerBase.this, "Cache trimmed. Login kept.", Toast.LENGTH_SHORT).show();
                }
                if (url == null) return;
                if (url.contains("login") || url.contains("auth") || url.contains("signin")
                        || url.contains("accounts.google")) {
                    Files2.write(RunnerBase.this, "status_" + key() + ".txt", "out");
                    Slots.setBusy(RunnerBase.this, key(), false);
                    return;
                }
                view.evaluateJavascript(PROBE, value -> {
                    if (value == null) return;
                    if (value.contains("c")) Files2.write(RunnerBase.this, "status_" + key() + ".txt", "in");
                    boolean g = value.contains("g");
                    if (g != busyNow) setBusy(g, value.contains("l"));
                    else Slots.setBusy(RunnerBase.this, key(), g);
                });
            }

            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                int crashes = 0;
                String raw = Files2.read(RunnerBase.this, "crash_" + key() + ".txt");
                if (raw != null) { try { crashes = Integer.parseInt(raw.trim()); } catch (Exception ignored) {} }
                crashes++;
                Files2.write(RunnerBase.this, "crash_" + key() + ".txt", String.valueOf(crashes));
                if (crashes >= 3) {
                    Slots.setSleeping(RunnerBase.this, key(), true);
                    vibrate(new long[]{0, 30, 40, 30, 40, 30});
                    Toast.makeText(RunnerBase.this,
                            "This slot kept crashing and was put to sleep. Open it again later.",
                            Toast.LENGTH_LONG).show();
                    finish();
                } else {
                    Toast.makeText(RunnerBase.this, "Slot engine restarted.", Toast.LENGTH_SHORT).show();
                    recreate();
                }
                return true;
            }
        });

        web.setOnTouchListener((v, ev) -> {
            int action = ev.getActionMasked();
            float density = getResources().getDisplayMetrics().density;
            if (action == MotionEvent.ACTION_DOWN) {
                downX = ev.getX(); downY = ev.getY(); downT = System.currentTimeMillis();
                maxPointers = 1;
                // Design v5: the outer 28dp on both sides are dedicated
                // switch handles — drags starting there move the page
                // itself and never fight the page's own scrolling.
                zoneDrag = downX <= 28 * density || downX >= v.getWidth() - 28 * density;
                grabbed = false;
                if (downY <= 56 * density) {
                    long now = System.currentTimeMillis();
                    if (now - lastTopTap < 350) {
                        lastTopTap = 0;
                        dispatchGesture("doubletap", 0);
                    } else {
                        lastTopTap = now;
                    }
                }
            } else if (action == MotionEvent.ACTION_POINTER_DOWN) {
                maxPointers = Math.max(maxPointers, ev.getPointerCount());
            } else if (action == MotionEvent.ACTION_MOVE) {
                if (zoneDrag && web != null) {
                    float dx = ev.getX() - downX;
                    if (Math.abs(dx) > 24 && !grabbed) {
                        grabbed = true;
                        vibrate(new long[]{0, 12});
                    }
                    if (grabbed) {
                        web.setTranslationX(dx * 0.55f);
                        if (!busyNow) ribbon.setAlpha(Math.min(0.9f, Math.abs(dx) / 300f));
                    }
                }
            } else if (action == MotionEvent.ACTION_UP) {
                float dx = ev.getX() - downX;
                float dy = ev.getY() - downY;
                long dt = System.currentTimeMillis() - downT;
                float edge = 56 * density;
                int h = v.getHeight();
                if (zoneDrag && grabbed && web != null) {
                    zoneDrag = false;
                    grabbed = false;
                    if (!busyNow) ribbon.setAlpha(0f);
                    if (Math.abs(dx) > v.getWidth() * 0.25f) {
                        final int dir = dx < 0 ? 1 : -1;
                        web.animate().translationX(Math.signum(dx) * v.getWidth()).setDuration(140)
                                .withEndAction(() -> {
                                    if (web != null) web.setTranslationX(0);
                                    switchSlot(dir);
                                }).start();
                    } else {
                        web.animate().translationX(0).setDuration(150).start();
                    }
                    return false;
                }
                zoneDrag = false;
                grabbed = false;
                if (dt < 600) {
                    if (maxPointers >= 2 && dy > 110 && Math.abs(dx) < 90) dispatchGesture("twofinger", 0);
                    else if (downY <= edge && dy > 110 && Math.abs(dx) < 90) dispatchGesture("topdown", 0);
                    else if (downY >= h - edge && dy < -110 && Math.abs(dx) < 90) dispatchGesture("bottomup", 0);
                    else if (Math.abs(dx) > 150 && Math.abs(dy) < 70) dispatchGesture("flick", dx < 0 ? 1 : -1);
                }
            }
            return false;
        });

        holder.addView(web);
        Slots.setSleeping(this, key(), false);

        String target = getIntent() != null ? getIntent().getStringExtra("targetUrl") : null;
        if (savedInstanceState != null) {
            web.restoreState(savedInstanceState);
            if (target != null) web.loadUrl(target);
        } else if (target != null) {
            web.loadUrl(target);
        } else {
            String last = state.getString("url", null);
            web.loadUrl(last != null ? last : def.home());
        }
    }

    private void dispatchGesture(String gesture, int dir) {
        String act = GestureMap.actionFor(this, gesture);
        if (act == null) return;
        switch (act) {
            case "switch": if (dir != 0) switchSlot(dir); break;
            case "list": openList(); break;
            case "menu": showGestureMenu(); break;
            case "board": Board.show(this); break;
            case "reload": if (web != null) web.reload(); break;
        }
    }

    private void openList() {
        Intent i = new Intent(this, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        startActivity(i);
    }

    private TextView sheetSection(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(9.5f);
        t.setTypeface(Fonts.semi(this));
        t.setTextColor(Theme.sub(this));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, Ui.dp(this, 12), 0, Ui.dp(this, 6));
        t.setLayoutParams(lp);
        return t;
    }

    private LinearLayout sheetRow(View iconTile, String label, final Dialog dlg, final Runnable act) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        row.setBackground(Ui.rounded(Ui.blend(Theme.card(this), Theme.ink(this), 0.05f),
                Ui.dp(this, 13), 0));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, Ui.dp(this, 8));
        row.setLayoutParams(lp);
        row.addView(iconTile);
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(13.5f);
        t.setTypeface(Fonts.medium(this));
        t.setTextColor(Theme.ink(this));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.setMargins(Ui.dp(this, 10), 0, 0, 0);
        t.setLayoutParams(tlp);
        row.addView(t);
        row.setOnClickListener(v -> { dlg.dismiss(); act.run(); });
        return row;
    }

    private FrameLayout glyphTile(String glyph, int brandColor) {
        FrameLayout t = new FrameLayout(this);
        t.setBackground(Ui.rounded(Ui.blend(Theme.card(this), brandColor, 0.22f), Ui.dp(this, 9), 0));
        t.setLayoutParams(new FrameLayout.LayoutParams(Ui.dp(this, 30), Ui.dp(this, 30)));
        TextView tv = new TextView(this);
        tv.setText(glyph);
        tv.setTextSize(14);
        tv.setTextColor(Theme.sub(this));
        tv.setGravity(Gravity.CENTER);
        tv.setLayoutParams(new FrameLayout.LayoutParams(Ui.dp(this, 30), Ui.dp(this, 30)));
        t.addView(tv);
        return t;
    }

    /** Design v5: the slot menu is a bottom sheet — grouped rows with
     *  icon tiles, the slot's own logo and status in the header. */
    private void showGestureMenu() {
        final Dialog dlg = new Dialog(this);
        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(Ui.dp(this, 20), Ui.dp(this, 10), Ui.dp(this, 20), Ui.dp(this, 24));
        sheet.setBackground(Ui.roundedTop(Theme.card(this), Ui.dp(this, 28)));
        View handle = new View(this);
        handle.setBackground(Ui.rounded(Theme.sub(this), Ui.dp(this, 2), 0));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(Ui.dp(this, 50), Ui.dp(this, 5));
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        handle.setLayoutParams(hlp);
        sheet.addView(handle);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams headLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headLp.setMargins(0, Ui.dp(this, 14), 0, 0);
        head.setLayoutParams(headLp);
        head.addView(Ui.tile(this, def, 44));
        LinearLayout hcol = new LinearLayout(this);
        hcol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams hclp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hclp.setMargins(Ui.dp(this, 12), 0, 0, 0);
        hcol.setLayoutParams(hclp);
        TextView hname = new TextView(this);
        hname.setText(def.label);
        hname.setTextSize(15.5f);
        hname.setTypeface(Fonts.semi(this));
        hname.setTextColor(Theme.ink(this));
        hcol.addView(hname);
        String st = Slots.status(this, key());
        String host = Uri.parse(def.home()).getHost();
        TextView hstatus = new TextView(this);
        hstatus.setText((st.equals("in") ? "signed in" : st.equals("sleep") ? "sleeping" : "signed out")
                + (host == null ? "" : " · " + host));
        hstatus.setTextSize(10.5f);
        hstatus.setTypeface(Fonts.regular(this));
        hstatus.setTextColor(Brand.statusColor(st));
        hcol.addView(hstatus);
        head.addView(hcol);
        sheet.addView(head);

        sheet.addView(sheetSection("NAVIGATE"));
        sheet.addView(sheetRow(glyphTile("☰", Theme.accent(this)), "Open the slot list", dlg, this::openList));
        sheet.addView(sheetRow(glyphTile("▣", Theme.accent(this)), "Shared Board", dlg, () -> Board.show(this)));
        FrameLayout ytTile = new FrameLayout(this);
        ytTile.setBackground(Ui.rounded(Ui.blend(Theme.card(this), 0xFFFF0000, 0.30f), Ui.dp(this, 9),
                Ui.blend(Theme.stroke(this), 0xFFFF0000, 0.45f)));
        ytTile.setLayoutParams(new FrameLayout.LayoutParams(Ui.dp(this, 30), Ui.dp(this, 30)));
        android.graphics.Bitmap ytb = Ui.logo(this, "logos/youtube.png");
        if (ytb != null) {
            android.widget.ImageView iv = new android.widget.ImageView(this);
            FrameLayout.LayoutParams ivlp = new FrameLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20));
            ivlp.gravity = Gravity.CENTER;
            iv.setLayoutParams(ivlp);
            iv.setImageBitmap(ytb);
            ytTile.addView(iv);
        }
        sheet.addView(sheetRow(ytTile, "Watch something (YouTube)", dlg, this::showWatch));
        sheet.addView(sheetSection("THIS SLOT"));
        sheet.addView(sheetRow(glyphTile("↻", Theme.accent(this)), "Reload page", dlg,
                () -> { if (web != null) web.reload(); }));
        sheet.addView(sheetRow(glyphTile("⌂", Theme.accent(this)), "Go to start page", dlg,
                () -> { if (web != null) web.loadUrl(def.home()); }));
        sheet.addView(sheetRow(glyphTile("☾", Theme.accent(this)), "Sleep this slot", dlg, this::sleepNow));

        dlg.setContentView(sheet);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setGravity(Gravity.BOTTOM);
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }
        dlg.show();
    }

    private void switchSlot(int dir) {
        List<Slots.Def> same = new ArrayList<>();
        for (Slots.Def d : Slots.load(this)) if (d.service.equals(def.service)) same.add(d);
        if (same.size() < 2) return;
        int idx = -1;
        for (int i = 0; i < same.size(); i++) if (same.get(i).key.equals(key())) idx = i;
        if (idx < 0) return;
        Slots.Def target = same.get(((idx + dir) % same.size() + same.size()) % same.size());
        Intent i = new Intent(this, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        i.putExtra("openKey", target.key);
        startActivity(i);
    }

    // ------------------------------------------------------------ watch layer
    private void showWatch() {
        if (watchLayer == null) {
            watchLayer = new FrameLayout(this);
            watchLayer.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            watchLayer.setBackgroundColor(0xFF000000);
            watchWeb = new WebView(this);
            watchWeb.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            WebSettings s = watchWeb.getSettings();
            s.setJavaScriptEnabled(true);
            s.setDomStorageEnabled(true);
            s.setMediaPlaybackRequiresUserGesture(false);
            watchWeb.setWebChromeClient(new WebChromeClient() {
                @Override
                public void onShowCustomView(View view, CustomViewCallback callback) {
                    watchCustomView = view;
                    watchCallback = callback;
                    watchLayer.addView(view, new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                }
                @Override
                public void onHideCustomView() {
                    if (watchCustomView != null) {
                        watchLayer.removeView(watchCustomView);
                        watchCustomView = null;
                    }
                    if (watchCallback != null) watchCallback.onCustomViewHidden();
                }
            });
            watchWeb.setWebViewClient(new WebViewClient());
            final float[] wDown = new float[2];
            final long[] wT = new long[1];
            watchWeb.setOnTouchListener((v, ev) -> {
                if (ev.getAction() == MotionEvent.ACTION_DOWN) {
                    wDown[0] = ev.getX(); wDown[1] = ev.getY(); wT[0] = System.currentTimeMillis();
                } else if (ev.getAction() == MotionEvent.ACTION_UP) {
                    float dy = ev.getY() - wDown[1];
                    float dx = ev.getX() - wDown[0];
                    float density = getResources().getDisplayMetrics().density;
                    if (wDown[1] <= 56 * density && dy > 110 && Math.abs(dx) < 90
                            && System.currentTimeMillis() - wT[0] < 600) hideWatch();
                }
                return false;
            });
            watchLayer.addView(watchWeb);
            String last = state.getString("watchurl", "https://www.youtube.com");
            watchWeb.loadUrl(last);
            rootFrame.addView(watchLayer);
        } else {
            watchLayer.setVisibility(View.VISIBLE);
            if (watchWeb != null) watchWeb.onResume();
        }
    }

    private void hideWatch() {
        if (watchLayer == null) return;
        if (watchWeb != null) {
            state.edit().putString("watchurl", watchWeb.getUrl() != null ? watchWeb.getUrl() : "https://www.youtube.com").apply();
            watchWeb.evaluateJavascript(
                    "(function(){document.querySelectorAll('video').forEach(function(v){v.pause()})})()", null);
            watchWeb.onPause();
        }
        watchLayer.setVisibility(View.GONE);
    }

    private boolean watchVisible() {
        return watchLayer != null && watchLayer.getVisibility() == View.VISIBLE;
    }

    // ------------------------------------------------------------ lifecycle
    private void showPlaceholder(String msg, boolean canWake) {
        holder.removeAllViews();
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(48, 120, 48, 48);
        if (def != null) col.addView(Ui.tile(this, def, 56));
        TextView t = new TextView(this);
        t.setText(msg);
        t.setTextSize(15);
        t.setTypeface(Fonts.medium(this));
        t.setTextColor(Theme.ink(this));
        t.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.setMargins(0, Ui.dp(this, 16), 0, 0);
        t.setLayoutParams(tlp);
        col.addView(t);
        if (canWake) {
            Button wake = new Button(this);
            wake.setText("Wake this slot");
            wake.setTextColor(Color.WHITE);
            wake.setTypeface(Fonts.semi(this));
            wake.setBackground(Ui.rounded(Theme.accent(this), Ui.dp(this, 19), 0));
            LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            wlp.setMargins(0, Ui.dp(this, 16), 0, 0);
            wake.setLayoutParams(wlp);
            wake.setOnClickListener(v -> startWebView(null));
            col.addView(wake);
        }
        holder.addView(col);
    }

    public void sleepNow() {
        if (web != null) {
            if (web.getUrl() != null && state != null) state.edit().putString("url", web.getUrl()).apply();
            web.stopLoading();
            holder.removeView(web);
            web.destroy();
            web = null;
        }
        stopProbe();
        stopBreathing();
        busyNow = false;
        ribbon.setAlpha(0f);
        Slots.setSleeping(this, key(), true);
        Slots.setBusy(this, key(), false);
        showPlaceholder("Sleeping. RAM freed, login kept.", true);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        Files2.write(this, "alive_r" + runnerIndex() + ".txt", String.valueOf(System.currentTimeMillis()));
        if (autoSleep != null) handler.removeCallbacks(autoSleep);
        if (def == null) return;
        String now = Slots.assignment(this, runnerIndex());
        if (!key().equals(now) || Slots.byKey(this, key()) == null) {
            if (web != null && web.getUrl() != null && state != null) {
                state.edit().putString("url", web.getUrl()).apply();
            }
            finish();
            android.os.Process.killProcess(android.os.Process.myPid());
            return;
        }
        if (web != null) startProbe();
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        stopProbe();
        if (web != null && web.getUrl() != null && state != null) {
            state.edit().putString("url", web.getUrl()).apply();
        }
        if (def == null) return;
        if (autoSleep != null) handler.removeCallbacks(autoSleep);
        autoSleep = () -> {
            if (resumed || web == null) return;
            web.evaluateJavascript(PROBE, v -> {
                if (!resumed && web != null) {
                    if (v != null && v.contains("g")) handler.postDelayed(autoSleep, 60000);
                    else sleepNow();
                }
            });
        };
        handler.postDelayed(autoSleep, 90000);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (web != null) web.saveState(outState);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 4411 && fileCallback != null) {
            Uri[] result = null;
            if (resultCode == RESULT_OK && data != null) {
                if (data.getClipData() != null) {
                    ClipData cd = data.getClipData();
                    result = new Uri[cd.getItemCount()];
                    for (int i = 0; i < cd.getItemCount(); i++) result[i] = cd.getItemAt(i).getUri();
                } else if (data.getData() != null) {
                    result = new Uri[]{data.getData()};
                }
            }
            fileCallback.onReceiveValue(result);
            fileCallback = null;
        }
    }

    @Override
    public void onBackPressed() {
        if (watchVisible()) {
            if (watchCustomView != null && watchWeb != null) {
                watchWeb.getWebChromeClient().onHideCustomView();
            } else {
                hideWatch();
            }
            return;
        }
        if (web != null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }
}
