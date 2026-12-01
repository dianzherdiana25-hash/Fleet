package com.sayang.fleet;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.Configuration;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;

class Theme {
    static boolean isNight(Context c) {
        int m = c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return m == Configuration.UI_MODE_NIGHT_YES;
    }
    static int bg(Context c)     { return isNight(c) ? 0xFF17141F : 0xFFF6F1EA; }
    static int card(Context c)   { return isNight(c) ? 0xFF262036 : 0xFFFFFFFF; }
    static int ink(Context c)    { return isNight(c) ? 0xFFF2EDFF : 0xFF2A2140; }
    static int sub(Context c)    { return isNight(c) ? 0xFFB4A9D6 : 0xFF6B6285; }
    static int stroke(Context c) { return isNight(c) ? 0xFF3A3157 : 0xFFE3DACA; }

    static final String[] ACCENT_KEYS  = {"purple", "blue", "green", "orange"};
    static final String[] ACCENT_NAMES = {"Purple", "Blue", "Green", "Orange"};
    static final int[]    ACCENT_VALS  = {0xFF5B4BB5, 0xFF2F6BFF, 0xFF1F9D66, 0xFFE86A17};

    static String accentKey(Context c) {
        String s = Files2.read(c, "accent.txt");
        s = s == null ? "purple" : s.trim();
        for (String k : ACCENT_KEYS) if (k.equals(s)) return s;
        return "purple";
    }
    static int accent(Context c) {
        String k = accentKey(c);
        for (int i = 0; i < ACCENT_KEYS.length; i++) if (ACCENT_KEYS[i].equals(k)) return ACCENT_VALS[i];
        return ACCENT_VALS[0];
    }
    static void setAccent(Context c, String key) { Files2.write(c, "accent.txt", key); }
}

class Files2 {
    static String read(Context c, String name) {
        try {
            File f = new File(c.getFilesDir(), name);
            FileInputStream in = new FileInputStream(f);
            byte[] b = new byte[(int) f.length()];
            int n = in.read(b); in.close();
            return new String(b, 0, Math.max(n, 0), "UTF-8");
        } catch (Exception e) { return null; }
    }
    static void write(Context c, String name, String text) {
        try {
            FileOutputStream out = new FileOutputStream(new File(c.getFilesDir(), name));
            out.write(text.getBytes("UTF-8")); out.close();
        } catch (Exception ignored) {}
    }
}

class Board {
    static String read(Context c) {
        String s = Files2.read(c, "shared_board.txt");
        return s == null ? "" : s;
    }    static void write(Context c, String text) { Files2.write(c, "shared_board.txt", text); }
    static void show(final android.app.Activity act) {
        final EditText input = new EditText(act);
        input.setText(read(act));
        input.setMinLines(3);
        input.setGravity(Gravity.TOP);
        input.setTypeface(Fonts.regular(act));
        input.setTextSize(13);
        input.setHint("Shared text for all slots…");
        new android.app.AlertDialog.Builder(act)
                .setTitle("Shared Board")
                .setView(input)
                .setPositiveButton("Save", (d, w) -> write(act, input.getText().toString()))
                .setNeutralButton("Copy all", (d, w) -> {
                    ClipboardManager cm = (ClipboardManager) act.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("board", input.getText().toString()));
                        Toast.makeText(act, "Copied.", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }
}

/** The WebView data-directory suffix may be set only once per process.
 *  Shared by the runner activity and the warm-up service of the same
 *  process so the two never fight over it. */
class SuffixGuard {
    private static String current = null;
    static synchronized boolean ensure(String suffix) {
        if (current == null) {
            try { android.webkit.WebView.setDataDirectorySuffix(suffix); } catch (Throwable ignored) {}
            current = suffix;
            return true;
        }
        return current.equals(suffix);
    }
}

/** Customisable gesture map (feature: gesture settings). Stored as
 *  action=gesture lines; assigning a gesture that another action uses
 *  swaps the two, so a gesture never fires two actions. */
class GestureMap {
    static final String[] ACTIONS = {"switch", "list", "menu", "board", "reload"};
    static final String[] ACTION_NAMES = {"Switch slot", "Open the slot list", "Slot menu", "Shared Board", "Reload page"};
    static final String[] GESTURES = {"flick", "topdown", "bottomup", "twofinger", "doubletap"};
    static final String[] GESTURE_NAMES = {"Flick left / right", "Flick down from top edge",
            "Flick up from bottom edge", "Two-finger swipe down", "Double-tap top edge"};

    static java.util.Map<String, String> load(android.content.Context c) {
        java.util.Map<String, String> m = new java.util.HashMap<>();
        m.put("switch", "flick"); m.put("list", "topdown"); m.put("menu", "bottomup");
        m.put("board", "twofinger"); m.put("reload", "doubletap");
        String raw = Files2.read(c, "gestures.txt");
        if (raw != null) {
            for (String line : raw.split("\n")) {
                String[] p = line.split("=", -1);
                if (p.length == 2 && m.containsKey(p[0].trim())) m.put(p[0].trim(), p[1].trim());
            }
        }
        return m;
    }
    static String actionFor(android.content.Context c, String gesture) {
        for (java.util.Map.Entry<String, String> e : load(c).entrySet()) {
            if (e.getValue().equals(gesture)) return e.getKey();
        }
        return null;
    }
    static void set(android.content.Context c, String action, String gesture) {
        java.util.Map<String, String> m = load(c);
        for (java.util.Map.Entry<String, String> e : m.entrySet()) {
            if (e.getValue().equals(gesture) && !e.getKey().equals(action)) {
                e.setValue(m.get(action));
            }
        }
        m.put(action, gesture);
        StringBuilder sb = new StringBuilder();
        for (String a : ACTIONS) sb.append(a).append("=").append(m.get(a)).append("\n");
        Files2.write(c, "gestures.txt", sb.toString());
    }
}
