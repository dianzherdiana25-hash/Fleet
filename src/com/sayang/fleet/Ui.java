package com.sayang.fleet;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.HashMap;
import java.util.Map;

/** Design v5 UI kit (Fleet v1.3): Inter typefaces, official service
 *  logos, tinted tiles, status badges, the fleet ring and the
 *  constellation mark. All programmatic — no layout XML. */
class Fonts {
    private static Typeface regular, medium, semi, extra;
    static Typeface regular(Context c) {
        if (regular == null) regular = Typeface.createFromAsset(c.getAssets(), "fonts/Inter-Regular.ttf");
        return regular;
    }
    static Typeface medium(Context c) {
        if (medium == null) medium = Typeface.createFromAsset(c.getAssets(), "fonts/Inter-Medium.ttf");
        return medium;
    }
    static Typeface semi(Context c) {
        if (semi == null) semi = Typeface.createFromAsset(c.getAssets(), "fonts/Inter-SemiBold.ttf");
        return semi;
    }
    static Typeface extra(Context c) {
        if (extra == null) extra = Typeface.createFromAsset(c.getAssets(), "fonts/Inter-ExtraBold.ttf");
        return extra;
    }
}

class Brand {
    static String logoAsset(String service) {
        switch (service) {
            case "muse": return "logos/metaai.png";
            case "claude": return "logos/claude.png";
            case "gemini": return "logos/googlegemini.png";
            case "aistudio": return "logos/google.png";
            default: return null;
        }
    }
    static int color(String service) {
        switch (service) {
            case "muse": return 0xFF9844FF;
            case "claude": return 0xFFD97757;
            case "gemini": return 0xFF8E75B2;
            case "aistudio": return 0xFF4285F4;
            case "antigravity": return 0xFF3FB68B;
            default: return 0xFFB4A9D6;
        }
    }
    static String letter(Slots.Def def) {
        if (def.service.equals("antigravity")) return "A";
        String s = def.label == null ? "" : def.label.trim();
        return s.isEmpty() ? "?" : s.substring(0, 1).toUpperCase();
    }
    static int statusColor(String st) {
        switch (st) {
            case "in": return 0xFF36C97E;
            case "sleep": return 0xFF9C88FC;
            default: return 0xFF948EA6;
        }
    }
    static String statusWord(String st) {
        switch (st) {
            case "in": return "MASUK";
            case "sleep": return "TIDUR";
            default: return "KELUAR";
        }
    }
}

class Ui {
    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
    static GradientDrawable rounded(int color, int radiusPx, int strokeColor) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        if (strokeColor != 0) g.setStroke(2, strokeColor);
        return g;
    }
    static GradientDrawable roundedTop(int color, int radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadii(new float[]{radiusPx, radiusPx, radiusPx, radiusPx, 0, 0, 0, 0});
        return g;
    }
    static int blend(int c1, int c2, float a) {
        return Color.rgb(
                (int) (Color.red(c1) + (Color.red(c2) - Color.red(c1)) * a),
                (int) (Color.green(c1) + (Color.green(c2) - Color.green(c1)) * a),
                (int) (Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * a));
    }

    private static final Map<String, Bitmap> LOGO_CACHE = new HashMap<>();
    static Bitmap logo(Context c, String asset) {
        Bitmap b = LOGO_CACHE.get(asset);
        if (b == null) {
            try {
                b = BitmapFactory.decodeStream(c.getAssets().open(asset));
                if (b != null) LOGO_CACHE.put(asset, b);
            } catch (Exception ignored) {}
        }
        return b;
    }

    /** Tinted rounded tile carrying the service's official logo
     *  (or its letter for services without a brand mark). */
    static FrameLayout tile(Context c, Slots.Def def, int sizeDp) {
        int size = dp(c, sizeDp);
        FrameLayout t = new FrameLayout(c);
        int brand = Brand.color(def.service);
        t.setBackground(rounded(blend(Theme.card(c), brand, 0.30f), dp(c, sizeDp * 0.28f),
                blend(Theme.stroke(c), brand, 0.45f)));
        t.setLayoutParams(new FrameLayout.LayoutParams(size, size));
        String asset = Brand.logoAsset(def.service);
        Bitmap b = asset == null ? null : logo(c, asset);
        if (b != null) {
            ImageView iv = new ImageView(c);
            int inner = (int) (size * 0.66f);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(inner, inner);
            lp.gravity = Gravity.CENTER;
            iv.setLayoutParams(lp);
            iv.setImageBitmap(b);
            t.addView(iv);
        } else {
            TextView tv = new TextView(c);
            tv.setText(Brand.letter(def));
            tv.setTextColor(brand);
            tv.setTextSize(sizeDp * 0.42f);
            tv.setTypeface(Fonts.extra(c));
            tv.setGravity(Gravity.CENTER);
            tv.setLayoutParams(new FrameLayout.LayoutParams(size, size));
            t.addView(tv);
        }
        return t;
    }

    static TextView badge(Context c) {
        TextView b = new TextView(c);
        b.setTextSize(8);
        b.setTypeface(Fonts.semi(c));
        b.setPadding(dp(c, 7), dp(c, 3), dp(c, 7), dp(c, 3));
        return b;
    }
    static void paintBadge(Context c, TextView b, String st) {
        int col = Brand.statusColor(st);
        b.setText("● " + Brand.statusWord(st));
        b.setTextColor(col);
        b.setBackground(rounded(blend(Theme.card(c), col, 0.20f), dp(c, 8), 0));
    }
}

/** The fleet ring: proportion of signed-in / sleeping / signed-out
 *  slots as three arcs with the signed-in count in the middle. */
class RingView extends View {
    private int in, sleep, out;
    RingView(Context c) { super(c); }
    void setCounts(int in, int sleep, int out) {
        this.in = in; this.sleep = sleep; this.out = out;
        invalidate();
    }
    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int total = in + sleep + out;
        float w = getWidth(), h = getHeight();
        float r = Math.min(w, h) / 2f - Ui.dp(getContext(), 5);
        RectF oval = new RectF(w / 2f - r, h / 2f - r, w / 2f + r, h / 2f + r);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Ui.dp(getContext(), 8));
        p.setStrokeCap(Paint.Cap.ROUND);
        if (total == 0) {
            p.setColor(0xFF3A3454);
            canvas.drawArc(oval, 0, 360, false, p);
        } else {
            float start = -90f;
            int[][] segs = {{in, 0xFF36C97E}, {sleep, 0xFF9C88FC}, {out, 0xFF5A5470}};
            for (int[] s : segs) {
                if (s[0] <= 0) continue;
                float sweep = 360f * s[0] / total;
                p.setColor(s[1]);
                canvas.drawArc(oval, start + 2f, Math.max(sweep - 4f, 1f), false, p);
                start += sweep;
            }
        }
        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
        t.setColor(Theme.ink(getContext()));
        t.setTypeface(Fonts.extra(getContext()));
        t.setTextSize(Ui.dp(getContext(), 15));
        t.setTextAlign(Paint.Align.CENTER);
        String mid = in + "/" + Math.max(total, 0);
        Paint.FontMetrics fm = t.getFontMetrics();
        canvas.drawText(mid, w / 2f, h / 2f - (fm.ascent + fm.descent) / 2f, t);
    }
}

/** Mini constellation-F mark (the locked Fleet icon geometry). */
class LogoMark extends View {
    LogoMark(Context c) { super(c); }
    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        float[][] pts = {{0.30f, 0.23f}, {0.30f, 0.77f}, {0.70f, 0.23f}, {0.59f, 0.50f}};
        Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        line.setColor(0xFFA89EF0);
        line.setStrokeWidth(Ui.dp(getContext(), 1.6f));
        int[][] edges = {{0, 2}, {0, 3}, {0, 1}};
        for (int[] e : edges) {
            canvas.drawLine(pts[e[0]][0] * w, pts[e[0]][1] * h,
                    pts[e[1]][0] * w, pts[e[1]][1] * h, line);
        }
        Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < pts.length; i++) {
            dot.setColor(i == 2 ? 0xFFFFB020 : 0xFFFFFFFF);
            float r = Ui.dp(getContext(), i == 2 ? 3.2f : 2.6f);
            canvas.drawCircle(pts[i][0] * w, pts[i][1] * h, r, dot);
        }
    }
}
