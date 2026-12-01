package com.sayang.fleet;

import android.content.Context;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Slots are DATA, not components — that is what makes them unlimited.
 * slots.txt lines: key|service|label|homeOverride
 * A fixed pool of runner processes (POOL) hosts whichever slots are open;
 * each slot keeps its own WebView data directory ("slot_<key>") forever,
 * so logins persist no matter which runner hosts the slot.
 */
class Slots {

    static final int POOL = 200;

    static class Def {
        String key, service, label, home;
        Def(String k, String s, String l, String h) { key = k; service = s; label = l; home = h; }
        String home() {
            if (home != null && !home.isEmpty()) return home;
            switch (service) {
                case "claude": return "https://claude.ai";
                case "gemini": return "https://gemini.google.com";
                case "aistudio": return "https://aistudio.google.com";
                case "antigravity": return "https://antigravity.google";
                default: return "https://muse.ai";
            }
        }
        String serviceName() {
            switch (service) {
                case "claude": return "Claude";
                case "gemini": return "Gemini";
                case "aistudio": return "AI Studio";
                case "antigravity": return "Antigravity";
                case "custom": return "Custom";
                default: return "Muse";
            }
        }
    }

    static List<Def> load(Context c) {
        List<Def> out = new ArrayList<>();
        String raw = Files2.read(c, "slots.txt");
        if (raw == null || raw.trim().isEmpty()) {
            // First run: one starter slot per main service.
            out.add(new Def("s1", "muse", "Muse 1", ""));
            out.add(new Def("s2", "claude", "Claude 1", ""));
            out.add(new Def("s3", "gemini", "Gemini 1", ""));
            save(c, out);
            Files2.write(c, "counter.txt", "3");
            return out;
        }
        for (String line : raw.split("\n")) {
            String[] p = line.split("\\|", -1);
            if (p.length >= 3) out.add(new Def(p[0], p[1], p[2], p.length > 3 ? p[3] : ""));
        }
        return out;
    }

    static void save(Context c, List<Def> defs) {
        StringBuilder sb = new StringBuilder();
        for (Def d : defs) {
            sb.append(d.key).append("|").append(d.service).append("|")
              .append(d.label.replace("|", " ")).append("|")
              .append(d.home == null ? "" : d.home).append("\n");
        }
        Files2.write(c, "slots.txt", sb.toString());
    }

    static Def byKey(Context c, String key) {
        if (key == null) return null;
        for (Def d : load(c)) if (d.key.equals(key)) return d;
        return null;
    }

    static Def add(Context c, String service, String label, String home) {
        List<Def> defs = load(c);
        int n = 3;
        String raw = Files2.read(c, "counter.txt");
        if (raw != null) { try { n = Integer.parseInt(raw.trim()); } catch (Exception ignored) {} }
        n++;
        Files2.write(c, "counter.txt", String.valueOf(n));
        Def d = new Def("s" + n, service, label, home == null ? "" : home);
        defs.add(d);
        save(c, defs);
        return d;
    }

    static int countOf(List<Def> defs, String service) {
        int n = 0;
        for (Def d : defs) if (d.service.equals(service)) n++;
        return n;
    }

    // ---------- runner pool assignments ----------
    static String assignment(Context c, int runner) {
        String s = Files2.read(c, "assign_r" + runner + ".txt");
        return s == null ? null : s.trim();
    }
    static void assign(Context c, int runner, String key) {
        if (key == null) new File(c.getFilesDir(), "assign_r" + runner + ".txt").delete();
        else Files2.write(c, "assign_r" + runner + ".txt", key);
        touch(c, runner);
    }
    static void touch(Context c, int runner) {
        Files2.write(c, "used_r" + runner + ".txt", String.valueOf(System.currentTimeMillis()));
    }
    static long lastUsed(Context c, int runner) {
        String s = Files2.read(c, "used_r" + runner + ".txt");
        if (s == null) return 0;
        try { return Long.parseLong(s.trim()); } catch (Exception e) { return 0; }
    }
    static int runnerFor(Context c, String key) {
        for (int r = 0; r < POOL; r++) if (key.equals(assignment(c, r))) return r;
        return -1;
    }
    /** Free runner first; otherwise the least-recently-used one whose slot
     *  is not busy generating (busy runners are only taken if unavoidable). */
    static int pickRunner(Context c) {
        for (int r = 0; r < POOL; r++) if (assignment(c, r) == null) return r;
        int best = -1; long bestT = Long.MAX_VALUE;
        int bestBusy = -1; long bestBusyT = Long.MAX_VALUE;
        for (int r = 0; r < POOL; r++) {
            String key = assignment(c, r);
            boolean busy = key != null && isBusy(c, key);
            long t = lastUsed(c, r);
            if (!busy && t < bestT) { bestT = t; best = r; }
            if (t < bestBusyT) { bestBusyT = t; bestBusy = r; }
        }
        return best >= 0 ? best : bestBusy;
    }
    static boolean isBusy(Context c, String key) {
        String s = Files2.read(c, "busy_" + key + ".txt");
        return s != null && s.trim().equals("1");
    }
    static void setBusy(Context c, String key, boolean busy) {
        Files2.write(c, "busy_" + key + ".txt", busy ? "1" : "0");
    }
    static void sendCmd(Context c, String key, String cmd) {
        Files2.write(c, "cmd_" + key + ".txt", cmd);
    }
    static String readCmd(Context c, String key) {
        String s = Files2.read(c, "cmd_" + key + ".txt");
        return s == null ? null : s.trim();
    }
    static void clearCmd(Context c, String key) {
        new File(c.getFilesDir(), "cmd_" + key + ".txt").delete();
    }
    static boolean isSleeping(Context c, String key) {
        String s = Files2.read(c, "sleep_" + key + ".txt");
        return s != null && s.trim().equals("1");
    }
    static void setSleeping(Context c, String key, boolean v) {
        Files2.write(c, "sleep_" + key + ".txt", v ? "1" : "0");
    }
    static String status(Context c, String key) {
        if (isSleeping(c, key)) return "sleep";
        String s = Files2.read(c, "status_" + key + ".txt");
        return s != null && s.trim().equals("in") ? "in" : "out";
    }

    // ---------- data dirs & trash ----------
    static File dataDir(Context c, String key) {
        return new File(c.getDataDir(), "app_webview_slot_" + key);
    }
    static File trashDir(Context c, String key) {
        return new File(c.getFilesDir(), "trash_" + key);
    }
    static void deleteRecursive(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) deleteRecursive(k);
        }
        f.delete();
    }
    /** Remove a slot: entry → trashslots.txt (with timestamp), data dir → trash. */
    static void removeToTrash(Context c, Def def) {
        List<Def> defs = load(c);
        defs.removeIf(d -> d.key.equals(def.key));
        save(c, defs);
        String line = def.key + "|" + def.service + "|" + def.label + "|" + def.home
                + "|" + System.currentTimeMillis() + "\n";
        String old = Files2.read(c, "trashslots.txt");
        Files2.write(c, "trashslots.txt", (old == null ? "" : old) + line);
        File data = dataDir(c, def.key);
        File trash = trashDir(c, def.key);
        deleteRecursive(trash);
        if (data.exists()) data.renameTo(trash);
        for (int r = 0; r < POOL; r++) if (def.key.equals(assignment(c, r))) assign(c, r, null);
        setSleeping(c, def.key, false);
    }
    static List<String[]> trashEntries(Context c) {
        List<String[]> out = new ArrayList<>();
        String raw = Files2.read(c, "trashslots.txt");
        if (raw == null) return out;
        for (String line : raw.split("\n")) {
            String[] p = line.split("\\|", -1);
            if (p.length >= 5) out.add(p);
        }
        return out;
    }
    static void saveTrashEntries(Context c, List<String[]> entries) {
        StringBuilder sb = new StringBuilder();
        for (String[] p : entries) {
            for (int i = 0; i < p.length; i++) { if (i > 0) sb.append("|"); sb.append(p[i]); }
            sb.append("\n");
        }
        Files2.write(c, "trashslots.txt", sb.toString());
    }
}
