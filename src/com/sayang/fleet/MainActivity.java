package com.sayang.fleet;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Fleet — unlimited AI slots.
 * Slots are data; a pool of runner processes hosts the open ones.
 * Compact list UI, English, same clean rules as AI Multi v2.2.
 */
public class MainActivity extends Activity {

    private final Handler statusHandler = new Handler(Looper.getMainLooper());
    private Runnable statusTick;
    private boolean foreground = false;
    private final List<TextView> badges = new ArrayList<>();
    private final List<String> badgeKeys = new ArrayList<>();

    static GradientDrawable rounded(int color, int radius, int strokeColor) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        if (strokeColor != 0) g.setStroke(2, strokeColor);
        return g;
    }

    static Class<?> runnerClass(int r) {
        try { return Class.forName("com.sayang.fleet.R" + r); }
        catch (Exception e) { return R0.class; }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        purgeOldTrash();
        buildUi();
        handleIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleIntent(intent);
    }

    private void handleIntent(Intent intent) {
        if (intent == null) return;
        String openKey = intent.getStringExtra("openKey");
        if (openKey != null) {
            openSlot(openKey, null);
            return;
        }
        if (Intent.ACTION_VIEW.equals(intent.getAction())) {
            Uri data = intent.getData();
            if (data == null || data.getHost() == null) return;
            String host = data.getHost();
            String service = null;
            if (host.contains("muse.ai")) service = "muse";
            else if (host.contains("claude.ai")) service = "claude";
            else if (host.contains("gemini.google")) service = "gemini";
            else if (host.contains("aistudio.google")) service = "aistudio";
            if (service == null) return;
            final String url = data.toString();
            List<Slots.Def> defs = new ArrayList<>();
            for (Slots.Def d : Slots.load(this)) if (d.service.equals(service)) defs.add(d);
            if (defs.isEmpty()) {
                Toast.makeText(this, "No slot for that service yet — add one first.", Toast.LENGTH_LONG).show();
                return;
            }
            String[] names = new String[defs.size()];
            for (int i = 0; i < defs.size(); i++) names[i] = defs.get(i).label;
            new AlertDialog.Builder(this)
                    .setTitle("Open link in which slot?")
                    .setItems(names, (d, w) -> openSlot(defs.get(w).key, url))
                    .setNegativeButton("Cancel", null)
                    .show();
        }
    }

    /** Open a slot: reuse its runner if it has one; otherwise take a free
     *  or least-recently-used runner. Reassignment needs the old runner
     *  process gone (a WebView data directory is fixed per process), so
     *  background processes are killed and the launch is briefly delayed. */
    void openSlot(final String key, final String targetUrl) {
        Slots.Def def = Slots.byKey(this, key);
        if (def == null) return;
        File data = Slots.dataDir(this, key);
        File trash = Slots.trashDir(this, key);
        if (trash.exists() && !data.exists()) trash.renameTo(data);
        int r = Slots.runnerFor(this, key);
        boolean reset = false;
        if (r < 0) {
            r = Slots.pickRunner(this);
            String prev = Slots.assignment(this, r);
            Slots.assign(this, r, key);
            reset = prev != null && !prev.equals(key);
        }
        Slots.touch(this, r);
        if (reset) {
            try {
                ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
                if (am != null) am.killBackgroundProcesses(getPackageName());
            } catch (Exception ignored) {}
        }
        final int runner = r;
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            try {
                Intent in = new Intent(this, runnerClass(runner));
                in.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                if (targetUrl != null) in.putExtra("targetUrl", targetUrl);
                startActivity(in);
            } catch (Exception e) {
                Toast.makeText(this, "Could not open that slot.", Toast.LENGTH_SHORT).show();
            }
        }, reset ? 450 : 0);
    }

    private void purgeOldTrash() {
        long now = System.currentTimeMillis();
        List<String[]> entries = Slots.trashEntries(this);
        List<String[]> keep = new ArrayList<>();
        for (String[] p : entries) {
            long when = 0;
            try { when = Long.parseLong(p[4].trim()); } catch (Exception ignored) {}
            if (when > 0 && now - when > 7L * 24 * 3600 * 1000) {
                Slots.deleteRecursive(Slots.trashDir(this, p[0]));
            } else {
                keep.add(p);
            }
        }
        if (keep.size() != entries.size()) Slots.saveTrashEntries(this, keep);
    }

    // ------------------------------------------------------------ UI (design v5)
    private void buildUi() {
        int ink = Theme.ink(this);
        int sub = Theme.sub(this);
        int card = Theme.card(this);
        int stroke = Theme.stroke(this);
        int accent = Theme.accent(this);
        boolean night = Theme.isNight(this);

        FrameLayout frame = new FrameLayout(this);
        if (night) {
            frame.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0xFF181426, 0xFF0D0B15}));
        } else {
            frame.setBackgroundColor(Theme.bg(this));
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 96));

        List<Slots.Def> defs = Slots.load(this);
        int inTotal = 0, sleepTotal = 0;
        for (Slots.Def d : defs) {
            String st = Slots.status(this, d.key);
            if (st.equals("in")) inTotal++;
            else if (st.equals("sleep")) sleepTotal++;
        }

        // Header: constellation mark + wordmark + summary chip.
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LogoMark mark = new LogoMark(this);
        mark.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 26), Ui.dp(this, 26)));
        header.addView(mark);
        TextView title = new TextView(this);
        title.setText("Fleet");
        title.setTextSize(21);
        title.setTypeface(Fonts.extra(this));
        title.setTextColor(ink);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.setMargins(Ui.dp(this, 8), 0, 0, 0);
        title.setLayoutParams(tlp);
        header.addView(title);
        View spacer = new View(this);
        header.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        TextView chip = new TextView(this);
        chip.setText(defs.size() + " slots · " + inTotal + " in");
        chip.setTextSize(9.5f);
        chip.setTypeface(Fonts.medium(this));
        chip.setTextColor(sub);
        chip.setPadding(Ui.dp(this, 10), Ui.dp(this, 5), Ui.dp(this, 10), Ui.dp(this, 5));
        chip.setBackground(Ui.rounded(0, Ui.dp(this, 12), stroke));
        header.addView(chip);
        root.addView(header);

        // Hero: the fleet ring.
        if (!defs.isEmpty()) {
            LinearLayout hero = new LinearLayout(this);
            hero.setOrientation(LinearLayout.HORIZONTAL);
            hero.setGravity(Gravity.CENTER_VERTICAL);
            hero.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
            hero.setBackground(Ui.rounded(card, Ui.dp(this, 18), stroke));
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hlp.setMargins(0, Ui.dp(this, 12), 0, 0);
            hero.setLayoutParams(hlp);
            RingView ring = new RingView(this);
            ring.setCounts(inTotal, sleepTotal, defs.size() - inTotal - sleepTotal);
            ring.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 76), Ui.dp(this, 76)));
            hero.addView(ring);
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            clp.setMargins(Ui.dp(this, 14), 0, 0, 0);
            col.setLayoutParams(clp);
            TextView ht = new TextView(this);
            ht.setText("Your fleet at a glance");
            ht.setTextSize(13.5f);
            ht.setTypeface(Fonts.semi(this));
            ht.setTextColor(ink);
            col.addView(ht);
            LinearLayout legend = new LinearLayout(this);
            legend.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            llp.setMargins(0, Ui.dp(this, 6), 0, 0);
            legend.setLayoutParams(llp);
            legend.addView(legendItem(inTotal + " signed in", 0xFF36C97E));
            legend.addView(legendItem(sleepTotal + " sleeping", 0xFF9C88FC));
            legend.addView(legendItem((defs.size() - inTotal - sleepTotal) + " out", 0xFF5A5470));
            col.addView(legend);
            TextView warm = new TextView(this);
            warm.setText("●  Neighbours warm automatically — switching feels instant");
            warm.setTextSize(10);
            warm.setTypeface(Fonts.regular(this));
            warm.setTextColor(0xFFFFB020);
            LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            wlp.setMargins(0, Ui.dp(this, 6), 0, 0);
            warm.setLayoutParams(wlp);
            col.addView(warm);
            hero.addView(col);
            root.addView(hero);
        }

        badges.clear(); badgeKeys.clear();
        String lastKey = Files2.read(this, "lastkey.txt");
        lastKey = lastKey == null ? "" : lastKey.trim();
        String[] order = {"muse", "claude", "gemini", "aistudio", "antigravity", "custom"};
        for (String svc : order) {
            List<Slots.Def> group = new ArrayList<>();
            for (Slots.Def d : defs) if (d.service.equals(svc)) group.add(d);
            if (!group.isEmpty()) buildGroup(root, group, lastKey);
        }
        if (defs.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("No slots yet — tap + Slot to add your first one.");
            empty.setTextSize(13);
            empty.setTypeface(Fonts.regular(this));
            empty.setTextColor(sub);
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            elp.setMargins(0, Ui.dp(this, 24), 0, 0);
            empty.setLayoutParams(elp);
            root.addView(empty);
        }

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        frame.addView(scroll);

        // Floating pill.
        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
        pill.setBackground(Ui.rounded(night ? 0xFF1F1B30 : 0xFFFFFFFF, Ui.dp(this, 27), stroke));
        pill.setElevation(Ui.dp(this, 10));
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        plp.bottomMargin = Ui.dp(this, 14);
        pill.setLayoutParams(plp);
        TextView add = pillBtn("+ Slot", Color.WHITE);
        add.setBackground(Ui.rounded(accent, Ui.dp(this, 19), 0));
        add.setOnClickListener(v -> addSlot());
        pill.addView(add);
        TextView board = pillBtn("Board", ink);
        board.setOnClickListener(v -> Board.show(this));
        pill.addView(board);
        TextView settings = pillBtn("Settings", ink);
        settings.setOnClickListener(v -> settingsMenu());
        pill.addView(settings);
        frame.addView(pill);

        setContentView(frame);
        refreshStatus();
    }

    private LinearLayout legendItem(String text, int color) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.setMargins(0, 0, Ui.dp(this, 12), 0);
        box.setLayoutParams(blp);
        TextView dot = new TextView(this);
        dot.setText("●");
        dot.setTextSize(7);
        dot.setTextColor(color);
        box.addView(dot);
        TextView label = new TextView(this);
        label.setText(text);
        label.setTextSize(10);
        label.setTypeface(Fonts.medium(this));
        label.setTextColor(Theme.sub(this));
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.setMargins(Ui.dp(this, 4), 0, 0, 0);
        label.setLayoutParams(llp);
        box.addView(label);
        return box;
    }

    private TextView pillBtn(String text, int textColor) {
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextSize(12.5f);
        b.setTypeface(Fonts.semi(this));
        b.setTextColor(textColor);
        b.setGravity(Gravity.CENTER);
        b.setPadding(Ui.dp(this, 16), Ui.dp(this, 9), Ui.dp(this, 16), Ui.dp(this, 9));
        return b;
    }

    private void buildGroup(LinearLayout root, List<Slots.Def> group, String lastKey) {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.setMargins(Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 6));
        header.setLayoutParams(hlp);
        TextView name = new TextView(this);
        name.setText(group.get(0).serviceName().toUpperCase());
        name.setTextSize(10);
        name.setTypeface(Fonts.semi(this));
        name.setTextColor(Theme.sub(this));
        header.addView(name);
        View sp = new View(this);
        header.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
        TextView count = new TextView(this);
        count.setText(String.valueOf(group.size()));
        count.setTextSize(10);
        count.setTypeface(Fonts.semi(this));
        count.setTextColor(Theme.sub(this));
        header.addView(count);
        root.addView(header);

        LinearLayout cardBox = new LinearLayout(this);
        cardBox.setOrientation(LinearLayout.VERTICAL);
        cardBox.setBackground(Ui.rounded(Theme.card(this), Ui.dp(this, 16), Theme.stroke(this)));
        for (int i = 0; i < group.size(); i++) {
            cardBox.addView(cardRow(group.get(i), lastKey));
            if (i < group.size() - 1) {
                View div = new View(this);
                div.setBackgroundColor(Theme.isNight(this) ? 0xFF2F2944 : 0xFFEAE2D2);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, 1);
                dlp.setMargins(Ui.dp(this, 78), 0, Ui.dp(this, 12), 0);
                div.setLayoutParams(dlp);
                cardBox.addView(div);
            }
        }
        root.addView(cardBox);
    }

    private LinearLayout cardRow(final Slots.Def def, String lastKey) {
        int ink = Theme.ink(this);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 12), Ui.dp(this, 9), Ui.dp(this, 10), Ui.dp(this, 9));
        if (def.key.equals(lastKey)) {
            View bar = new View(this);
            bar.setBackground(Ui.rounded(Theme.accent(this), Ui.dp(this, 2), 0));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(Ui.dp(this, 3), Ui.dp(this, 40));
            blp.setMargins(0, 0, Ui.dp(this, 9), 0);
            bar.setLayoutParams(blp);
            row.addView(bar);
        }
        row.addView(Ui.tile(this, def, 38));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clp.setMargins(Ui.dp(this, 12), 0, 0, 0);
        col.setLayoutParams(clp);
        TextView name = new TextView(this);
        name.setText(def.label);
        name.setTextSize(13.5f);
        name.setTypeface(Fonts.semi(this));
        name.setTextColor(ink);
        col.addView(name);
        TextView host = new TextView(this);
        String h = Uri.parse(def.home()).getHost();
        host.setText(h == null ? def.home() : h);
        host.setTextSize(10);
        host.setTypeface(Fonts.regular(this));
        host.setTextColor(Theme.sub(this));
        col.addView(host);
        row.addView(col);
        TextView badge = Ui.badge(this);
        badges.add(badge); badgeKeys.add(def.key);
        row.addView(badge);
        TextView menu = new TextView(this);
        menu.setText("⋯");
        menu.setTextSize(15);
        menu.setTypeface(Fonts.semi(this));
        menu.setTextColor(Theme.sub(this));
        menu.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 2), Ui.dp(this, 6));
        menu.setOnClickListener(v -> cardMenu(def));
        row.addView(menu);
        row.setOnClickListener(v -> openSlot(def.key, null));
        return row;
    }

    private void refreshStatus() {
        for (int i = 0; i < badges.size(); i++) {
            Ui.paintBadge(this, badges.get(i), Slots.status(this, badgeKeys.get(i)));
        }
    }

    // ------------------------------------------------------------ actions
    private void cardMenu(final Slots.Def def) {
        String[] items = {"Rename", "Move up", "Move down", "Trim cache (keep login)", "Remove slot"};
        new AlertDialog.Builder(this)
                .setTitle(def.label)
                .setItems(items, (d, w) -> {
                    switch (w) {
                        case 0: renameSlot(def); break;
                        case 1: moveSlot(def, -1); break;
                        case 2: moveSlot(def, 1); break;
                        case 3:
                            Slots.sendCmd(this, def.key, "trimcache");
                            Toast.makeText(this, "Cache trim queued — it runs when the slot is opened.",
                                    Toast.LENGTH_LONG).show();
                            break;
                        case 4: removeSlot(def); break;
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void renameSlot(final Slots.Def def) {
        final EditText input = new EditText(this);
        input.setText(def.label);
        input.setSingleLine(true);
        new AlertDialog.Builder(this)
                .setTitle("Slot name")
                .setView(input)
                .setPositiveButton("Save", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (!name.isEmpty()) {
                        List<Slots.Def> defs = Slots.load(this);
                        for (Slots.Def x : defs) if (x.key.equals(def.key)) x.label = name;
                        Slots.save(this, defs);
                        buildUi();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void moveSlot(Slots.Def def, int dir) {
        List<Slots.Def> defs = Slots.load(this);
        int idx = -1;
        for (int i = 0; i < defs.size(); i++) if (defs.get(i).key.equals(def.key)) idx = i;
        if (idx < 0) return;
        int swap = idx + dir;
        // Only swap within the same service group.
        if (swap < 0 || swap >= defs.size()) return;
        if (!defs.get(swap).service.equals(def.service)) return;
        Slots.Def tmp = defs.get(idx);
        defs.set(idx, defs.get(swap));
        defs.set(swap, tmp);
        Slots.save(this, defs);
        buildUi();
    }

    private void removeSlot(final Slots.Def def) {
        new AlertDialog.Builder(this)
                .setTitle("Remove " + def.label + "?")
                .setMessage("Its login data moves to the trash (restorable for 7 days).")
                .setPositiveButton("Remove", (d, w) -> {
                    Slots.removeToTrash(this, def);
                    buildUi();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void addSlot() {
        final String[] services = {"muse", "claude", "gemini", "aistudio", "antigravity", "custom"};
        final String[] names = {"Muse", "Claude", "Gemini", "AI Studio", "Antigravity", "Custom URL…"};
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
        TextView title = new TextView(this);
        title.setText("New slot");
        title.setTextSize(17);
        title.setTypeface(Fonts.semi(this));
        title.setTextColor(Theme.ink(this));
        LinearLayout.LayoutParams ttlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ttlp.setMargins(0, Ui.dp(this, 12), 0, 0);
        title.setLayoutParams(ttlp);
        sheet.addView(title);
        TextView sub = new TextView(this);
        sub.setText("Pick a service — logins stay separate and saved.");
        sub.setTextSize(11);
        sub.setTypeface(Fonts.regular(this));
        sub.setTextColor(Theme.sub(this));
        sheet.addView(sub);
        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(3);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        glp.setMargins(0, Ui.dp(this, 14), 0, 0);
        grid.setLayoutParams(glp);
        int cellW = (getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 40)) / 3;
        for (int i = 0; i < services.length; i++) {
            final String svc = services[i];
            final String nm = names[i];
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
            GridLayout.LayoutParams cellLp = new GridLayout.LayoutParams();
            cellLp.width = cellW;
            cell.setLayoutParams(cellLp);
            cell.addView(Ui.tile(this, new Slots.Def("", svc, nm, ""), 56));
            TextView label = new TextView(this);
            label.setText(nm);
            label.setTextSize(11.5f);
            label.setTypeface(Fonts.semi(this));
            label.setTextColor(Theme.ink(this));
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            llp.setMargins(0, Ui.dp(this, 8), 0, 0);
            label.setLayoutParams(llp);
            cell.addView(label);
            cell.setOnClickListener(v -> {
                dlg.dismiss();
                if (svc.equals("custom")) {
                    customSlotDialog();
                } else {
                    List<Slots.Def> defs = Slots.load(this);
                    String label2 = nm + " " + (Slots.countOf(defs, svc) + 1);
                    Slots.add(this, svc, label2, "");
                    buildUi();
                    Toast.makeText(this, "Added: " + label2, Toast.LENGTH_SHORT).show();
                }
            });
            grid.addView(cell);
        }
        sheet.addView(grid);
        dlg.setContentView(sheet);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setGravity(Gravity.BOTTOM);
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }
        dlg.show();
    }

    private void customSlotDialog() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(40, 10, 40, 0);
        final EditText nameIn = new EditText(this);
        nameIn.setHint("Name (e.g. Perplexity)");
        nameIn.setSingleLine(true);
        final EditText urlIn = new EditText(this);
        urlIn.setHint("https://…");
        urlIn.setSingleLine(true);
        col.addView(nameIn);
        col.addView(urlIn);
        new AlertDialog.Builder(this)
                .setTitle("Custom slot")
                .setView(col)
                .setPositiveButton("Add", (d, w) -> {
                    String url = urlIn.getText().toString().trim();
                    String name = nameIn.getText().toString().trim();
                    if (url.isEmpty()) {
                        Toast.makeText(this, "URL is required.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (!url.startsWith("http")) url = "https://" + url;
                    if (name.isEmpty()) name = url.replace("https://", "").replace("http://", "");
                    Slots.add(this, "custom", name, url);
                    buildUi();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void settingsMenu() {
        String[] items = {"Gestures", "Accent theme", "Trash", "Keep-alive tips (HyperOS)"};
        new AlertDialog.Builder(this)
                .setTitle("Settings")
                .setItems(items, (d, w) -> {
                    switch (w) {
                        case 0: gesturesMenu(); break;
                        case 1: accentTheme(); break;
                        case 2: trashList(); break;
                        case 3: tipsHyperos(); break;
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void accentTheme() {
        String cur = Theme.accentKey(this);
        String[] names = new String[Theme.ACCENT_NAMES.length];
        for (int i = 0; i < names.length; i++)
            names[i] = Theme.ACCENT_NAMES[i] + (Theme.ACCENT_KEYS[i].equals(cur) ? "  (current)" : "");
        new AlertDialog.Builder(this)
                .setTitle("Accent theme")
                .setItems(names, (d, w) -> {
                    Theme.setAccent(this, Theme.ACCENT_KEYS[w]);
                    buildUi();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void trashList() {
        List<String[]> entries = Slots.trashEntries(this);
        if (entries.isEmpty()) {
            Toast.makeText(this, "Trash is empty.", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] names = new String[entries.size()];
        for (int i = 0; i < entries.size(); i++) names[i] = entries.get(i)[2];
        new AlertDialog.Builder(this)
                .setTitle("Trash — tap a slot")
                .setItems(names, (d, w) -> {
                    final String[] entry = entries.get(w);
                    new AlertDialog.Builder(this)
                            .setTitle(entry[2])
                            .setItems(new String[]{"Restore slot", "Delete permanently"}, (d2, w2) -> {
                                List<String[]> es = Slots.trashEntries(this);
                                es.removeIf(p -> p[0].equals(entry[0]));
                                Slots.saveTrashEntries(this, es);
                                if (w2 == 0) {
                                    List<Slots.Def> defs = Slots.load(this);
                                    defs.add(new Slots.Def(entry[0], entry[1], entry[2], entry[3]));
                                    Slots.save(this, defs);
                                    Toast.makeText(this, "Restored — open it to bring its data back.",
                                            Toast.LENGTH_LONG).show();
                                } else {
                                    Slots.deleteRecursive(Slots.trashDir(this, entry[0]));
                                    Toast.makeText(this, "Deleted permanently.", Toast.LENGTH_SHORT).show();
                                }
                                buildUi();
                            })
                            .setNegativeButton("Back", null)
                            .show();
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void gesturesMenu() {
        new AlertDialog.Builder(this)
                .setTitle("Assign gestures to…")
                .setItems(GestureMap.ACTION_NAMES, (d, w) -> {
                    final String action = GestureMap.ACTIONS[w];
                    String cur = GestureMap.load(this).get(action);
                    String[] names = new String[GestureMap.GESTURES.length];
                    for (int i = 0; i < names.length; i++)
                        names[i] = GestureMap.GESTURE_NAMES[i]
                                + (GestureMap.GESTURES[i].equals(cur) ? "  (current)" : "");
                    new AlertDialog.Builder(this)
                            .setTitle(GestureMap.ACTION_NAMES[w])
                            .setItems(names, (d2, w2) -> {
                                GestureMap.set(this, action, GestureMap.GESTURES[w2]);
                                Toast.makeText(this, "Gesture updated.", Toast.LENGTH_SHORT).show();
                            })
                            .setNegativeButton("Cancel", null)
                            .show();
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void tipsHyperos() {
        new AlertDialog.Builder(this)
                .setTitle("Keep Fleet alive on HyperOS")
                .setMessage("1. Recent apps → long-press Fleet → Lock.\n"
                        + "2. App info → Battery → No restrictions.\n"
                        + "3. App info → Autostart → ON.\n\n"
                        + "Slots sleep on their own to save RAM and wake with the login intact. "
                        + "Up to " + Slots.POOL + " slots can be open at once; opening more reuses "
                        + "the longest-idle runner — logins are never touched.")
                .setPositiveButton("OK", null)
                .show();
    }

    void warmSlot(String slotKey) {
        int r = Slots.runnerFor(this, slotKey);
        if (r < 0) return;
        try {
            Intent i = new Intent();
            i.setComponent(new android.content.ComponentName(this, Class.forName(getPackageName() + ".S" + r)));
            startService(i);
        } catch (Exception ignored) {}
    }

    @Override
    protected void onResume() {
        super.onResume();
        buildUi();
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            String last = Files2.read(this, "lastkey.txt");
            if (last == null) return;
            last = last.trim();
            Slots.Def def = Slots.byKey(this, last);
            if (def == null) return;
            warmSlot(last);
            java.util.List<Slots.Def> same = new java.util.ArrayList<>();
            for (Slots.Def d : Slots.load(this)) if (d.service.equals(def.service)) same.add(d);
            for (int i = 0; i < same.size(); i++) {
                if (same.get(i).key.equals(last)) {
                    for (int d = 1; d <= 3; d++) {
                        if (i + d < same.size()) warmSlot(same.get(i + d).key);
                        if (i - d >= 0) warmSlot(same.get(i - d).key);
                    }
                }
            }
        }, 900);
        foreground = true;
        if (statusTick != null) statusHandler.removeCallbacks(statusTick);
        statusTick = new Runnable() {
            @Override public void run() {
                if (!foreground) return;
                refreshStatus();
                statusHandler.postDelayed(this, 3000);
            }
        };
        statusHandler.postDelayed(statusTick, 3000);
    }

    @Override
    protected void onPause() {
        super.onPause();
        foreground = false;
        if (statusTick != null) statusHandler.removeCallbacks(statusTick);
    }
}
