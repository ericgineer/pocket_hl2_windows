package app.pockethl2.desktop;

import java.awt.*;
import java.awt.geom.*;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;

/** Minimal drawing and pointer toolkit, matching the phone app's look. Every widget is drawn and registered in one call. */
class Kit {
    static final int BG = 0xFF0B0E10, PANEL = 0xFF141A1E, RAISED = 0xFF212A30, HOVER = 0xFF2A353D, LINE = 0xFF33404A, TEXT = 0xFFECE9E1, DIM = 0xFF9AA6AD,
            AMBER = 0xFFFFB454, RED = 0xFFE8503F, RED_SOFT = 0xFFFF9A8C, GREEN = 0xFF74C691, INK = 0xFF17120A;

    interface Drag { void at(float x, float y, int phase); } // phase 0 down, 1 move, 2 up, 3 cancel
    static final class Hit {
        final Rectangle2D.Float r = new Rectangle2D.Float(); Runnable tap; Drag drag; DoubleConsumer wheel; boolean inBody; String label; int cursor = Cursor.HAND_CURSOR;
        Hit wheel(DoubleConsumer w) { wheel = w; return this; }
        Hit cursor(int c) { cursor = c; return this; }
    }

    Graphics2D g; float d = 1;
    final java.util.ArrayList<Hit> hits = new java.util.ArrayList<>();
    String pressed, hover; boolean inBody; float bodyScroll;
    static final Font regular = font("Regular"), medium = font("Medium"), light = font("Light");
    private static final java.awt.font.FontRenderContext FRC = new java.awt.font.FontRenderContext(null, true, true);
    private final java.util.HashMap<String, Float> widths = new java.util.HashMap<>();
    private final Path2D.Float path = new Path2D.Float();

    private static Font font(String w) {
        try (java.io.InputStream in = Kit.class.getResourceAsStream("/fonts/Roboto-" + w + ".ttf")) { return Font.createFont(Font.TRUETYPE_FONT, in); }
        catch (Exception e) { return new Font("Segoe UI", w.equals("Medium") ? Font.BOLD : Font.PLAIN, 12); }
    }

    void begin(Graphics2D q) {
        g = q;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        hits.clear(); inBody = false; if (widths.size() > 5000) widths.clear();
    }

    float dp(float v) { return v * d; }
    void color(int c) { g.setColor(new Color(c, true)); }

    void rect(float l, float t, float r, float b, float rad, int col) {
        color(col);
        if (rad <= 0) g.fill(new Rectangle2D.Float(l, t, r - l, b - t)); else g.fill(new RoundRectangle2D.Float(l, t, r - l, b - t, rad * 2, rad * 2));
    }
    void frame(float l, float t, float r, float b, float rad, float w, int col) { color(col); g.setStroke(new BasicStroke(w)); g.draw(new RoundRectangle2D.Float(l, t, r - l, b - t, rad * 2, rad * 2)); }
    void line(float x0, float y0, float x1, float y1, float w, int col) { color(col); g.setStroke(new BasicStroke(w)); g.draw(new Line2D.Float(x0, y0, x1, y1)); }
    void circle(float x, float y, float r, int col) { color(col); g.fill(new Ellipse2D.Float(x - r, y - r, 2 * r, 2 * r)); }

    float width(String s, float size, Font f) {
        String k = (f == regular ? "r" : f == medium ? "m" : "l") + size + s; Float w = widths.get(k);
        if (w == null) widths.put(k, w = (float) f.deriveFont(size).getStringBounds(s, FRC).getWidth());
        return w;
    }
    /** align: 0 left, 1 centre, 2 right. y is the vertical centre of the capitals. */
    void text(String s, float x, float y, float size, int col, int align, Font f) {
        if (s.isEmpty()) return;
        float w = align == 0 ? 0 : width(s, size, f);
        color(col); g.setFont(f.deriveFont(size)); g.drawString(s, x - (align == 1 ? w / 2 : align == 2 ? w : 0), y + size * 0.36f);
    }
    /** Shrinks text to fit, then shortens it if that would make it unreadable. */
    void fit(String s, float x, float y, float size, float max, int col, int align, Font f) {
        float w = width(s, size, f);
        if (w > max) {
            float q = Math.max(size * max / w, Math.min(size, dp(11))); size = q;
            if (width(s, size, f) > max + 1) { while (s.length() > 1 && width(s + "…", size, f) > max) s = s.substring(0, s.length() - 1); s += "…"; }
        }
        text(s, x, y, size, col, align, f);
    }
    /** Word-wrapped paragraph; returns the y below it. */
    float para(String s, float x, float y, float size, float max, int col) {
        StringBuilder ln = new StringBuilder(); float lh = size * 1.42f;
        for (String w : s.split(" ")) {
            String t = ln.length() == 0 ? w : ln + " " + w;
            if (width(t, size, regular) > max && ln.length() > 0) { text(ln.toString(), x, y + lh / 2, size, col, 0, regular); y += lh; ln.setLength(0); ln.append(w); }
            else { ln.setLength(0); ln.append(t); }
        }
        if (ln.length() > 0) { text(ln.toString(), x, y + lh / 2, size, col, 0, regular); y += lh; }
        return y;
    }

    Hit hit(float l, float t, float r, float b, String label, Runnable tap, Drag drag) {
        Hit h = new Hit(); h.r.setRect(l, t, r - l, b - t); h.label = label; h.tap = tap; h.drag = drag; h.inBody = inBody; hits.add(h); return h;
    }
    String key(String s, float l, float t) { return s + "@" + (int) l + "," + (int) (t + (inBody ? bodyScroll : 0)); }
    int face(String key, boolean on) { return on ? AMBER : key.equals(pressed) ? LINE : key.equals(hover) ? HOVER : RAISED; }

    Hit button(float l, float t, float r, float b, String s, boolean on, Runnable tap) { return button(l, t, r, b, s, null, on, tap); }
    Hit button(float l, float t, float r, float b, String s, String sub, boolean on, Runnable tap) {
        String key = key(sub == null ? s : sub, l, t);
        rect(l, t, r, b, dp(7), face(key, on));
        int col = on ? INK : TEXT; float cx = (l + r) / 2, cy = (t + b) / 2, m = r - l - dp(8);
        if (sub == null) fit(s, cx, cy, dp(14), m, col, 1, medium);
        else { fit(s, cx, cy + dp(7), dp(15), m, col, 1, medium); fit(sub, cx, cy - dp(11), dp(11.5f), m, on ? 0xFF5A3C0C : DIM, 1, regular); }
        return hit(l, t, r, b, key, tap, null);
    }

    /** Labelled slider. Returns the y below it. */
    float slider(float l, float y, float r, String name, String val, double frac, DoubleConsumer set) {
        text(name, l, y + dp(10), dp(13.5f), TEXT, 0, regular);
        text(val, r, y + dp(10), dp(13.5f), AMBER, 2, medium);
        track(l, y + dp(18), r, y + dp(44), name, frac, set);
        return y + dp(52);
    }
    Hit track(float l, float t, float r, float b, String key, double frac, DoubleConsumer set) {
        String id = "s:" + key; float cy = (t + b) / 2, k = dp(id.equals(hover) || id.equals(pressed) ? 9 : 8), e = dp(8), a = l + e, w = r - l - 2 * e;
        float x = a + (float) Math.max(0, Math.min(1, frac)) * w;
        rect(l, cy - dp(2), r, cy + dp(2), dp(2), LINE);
        rect(l, cy - dp(2), x, cy + dp(2), dp(2), AMBER);
        circle(x, cy, k, TEXT);
        return hit(l - dp(4), t, r + dp(4), b, id, null, (px, py, ph) -> { if (ph < 3) set.accept(Math.max(0, Math.min(1, (px - a) / w))); });
    }

    /** Row of mutually exclusive choices. Returns the y below it. */
    float choice(float l, float y, float r, String name, String[] opts, int sel, IntConsumer set) {
        if (name != null) { text(name, l, y + dp(10), dp(13.5f), TEXT, 0, regular); y += dp(23); }
        float gap = dp(5), w = (r - l - gap * (opts.length - 1)) / opts.length;
        for (int i = 0; i < opts.length; i++) { int k = i; float x = l + i * (w + gap); button(x, y, x + w, y + dp(34), opts[i], i == sel, () -> set.accept(k)); }
        return y + dp(47);
    }

    float toggle(float l, float y, float r, String name, String note, boolean on, Runnable flip) {
        float w = r - l - dp(56), y0 = y; String key = "t:" + name;
        text(name, l, y + dp(12), dp(13.5f), TEXT, 0, regular);
        float e = note == null ? y + dp(24) : para(note, l, y + dp(23), dp(12), w, DIM), cy = y0 + dp(13);
        rect(r - dp(42), cy - dp(11), r, cy + dp(11), dp(11), on ? AMBER : key.equals(hover) ? 0xFF43525D : LINE);
        circle(on ? r - dp(12) : r - dp(30), cy, dp(8), on ? INK : TEXT);
        float h = Math.max(e + dp(4), y0 + dp(30)); hit(l, y0, r, h, key, flip, null);
        return h + dp(9);
    }

    float heading(float l, float y, String s) { text(s, l, y + dp(12), dp(13), AMBER, 0, medium); return y + dp(28); }

    /** Two-line row that opens something or picks an item. Returns the y below it. */
    float row(float l, float y, float r, String name, String sub, String right, boolean on, Runnable tap) {
        String key = key(name, l, y); float h = dp(sub == null ? 38 : 50), m = r - l - dp(24) - (right == null ? 0 : width(right, dp(13.5f), medium) + dp(10));
        rect(l, y, r, y + h, dp(7), on ? 0xFF33302A : face(key, false));
        fit(name, l + dp(12), y + (sub == null ? h / 2 : dp(17)), dp(14), m, TEXT, 0, medium);
        if (sub != null) fit(sub, l + dp(12), y + dp(35), dp(12), m, DIM, 0, regular);
        if (right != null) text(right, r - dp(12), y + h / 2, dp(13.5f), AMBER, 2, medium);
        hit(l, y, r, y + h, key, tap, null);
        return y + h + dp(6);
    }

    void speaker(float x, float y, boolean off) {
        path.reset(); path.moveTo(x - dp(10), y - dp(4)); path.lineTo(x - dp(5), y - dp(4)); path.lineTo(x + dp(1), y - dp(9)); path.lineTo(x + dp(1), y + dp(9)); path.lineTo(x - dp(5), y + dp(4)); path.lineTo(x - dp(10), y + dp(4)); path.closePath();
        color(TEXT); g.fill(path);
        if (off) { line(x + dp(5), y - dp(4), x + dp(13), y + dp(4), dp(2), TEXT); line(x + dp(13), y - dp(4), x + dp(5), y + dp(4), dp(2), TEXT); }
        else { line(x + dp(6), y - dp(4), x + dp(6), y + dp(4), dp(2), TEXT); line(x + dp(11), y - dp(7), x + dp(11), y + dp(7), dp(2), TEXT); }
    }
}
