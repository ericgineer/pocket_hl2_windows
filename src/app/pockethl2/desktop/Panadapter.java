package app.pockethl2.desktop;

import app.pockethl2.core.*;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.*;
import java.util.Locale;

/** Spectrum trace and scrolling waterfall. */
final class Panadapter {
    static final int ROWS = 1400;
    private static final class Row { byte[] v; double center, span; }

    private final Kit k; private final Engine e;
    private final Row[] rows = new Row[ROWS];
    private int head, count, drawnVis;
    private BufferedImage bmp; private int[] px; private int bw; private final int[] lut = new int[256];
    private float[] trace; private double trCenter, trSpan; private boolean trTx;
    double viewHz = 96000; private double drawnCenter = -1, drawnView = -1, drawnLow = -999, drawnRange;
    double floor = -125, range = 55, manualFloor = -125, split = 0.38; boolean autoFloor = true; int palette, speed = 1, drawnPal = -1; private int skip;
    float l, t, r, b, sb, wt; // area; bottom of the trace; top of the waterfall
    /** Mouse position over the display, or -1. */
    float mx = -1, my = -1;
    private final Path2D.Float path = new Path2D.Float();

    Panadapter(Kit k, Engine e) { this.k = k; this.e = e; }

    void clear() { count = 0; trace = null; drawnView = -1; }

    /** Takes new spectrum frames from the engine. */
    void pull() {
        Spectrum.Frame f;
        while ((f = e.frames.poll()) != null) {
            double alpha = trace != null && trace.length == f.db.length && trCenter == f.centerHz && trSpan == f.spanHz && trTx == f.tx ? 0.45 : 1;
            if (alpha == 1) trace = f.db.clone();
            else for (int i = 0; i < trace.length; i++) trace[i] += (float) ((f.db[i] - trace[i]) * alpha);
            trCenter = f.centerHz; trSpan = f.spanHz; trTx = f.tx;
            if (!f.tx) estimateFloor(f);
            if (++skip < speed) continue;
            skip = 0;
            Row w = rows[head = (head + ROWS - 1) % ROWS];
            if (w == null) w = rows[head] = new Row();
            int g = Math.max(1, f.db.length / 8192), n = f.db.length / g;
            if (w.v == null || w.v.length != n) w.v = new byte[n];
            double off = f.tx ? low() + range : 0; // show our own signal on the same colour scale
            for (int i = 0; i < n; i++) { float m = -999; for (int j = 0; j < g; j++) m = Math.max(m, f.db[i * g + j]); w.v[i] = (byte) Math.max(0, Math.min(255, (m + off + 160) * 1.6)); }
            w.center = f.centerHz; w.span = f.spanHz;
            count = Math.min(ROWS, count + 1);
            if (bmp != null && drawnView > 0) renderRow(head);
        }
    }

    private void estimateFloor(Spectrum.Frame f) {
        int st = Math.max(1, f.db.length / 512), n = 0; float[] s = new float[f.db.length / st];
        for (int i = f.db.length / 10; i < f.db.length * 9 / 10 && n < s.length; i += st) s[n++] = f.db[i];
        java.util.Arrays.sort(s, 0, n);
        double q = s[n * 4 / 10];
        floor += (q - floor) * (Math.abs(q - floor) > 15 ? 0.5 : 0.05);
    }

    double low() { return (autoFloor ? floor : manualFloor) - 4; }
    double viewCenter() { return e.transmitting ? e.txDial() : e.rxDial(); }
    float xOf(double hz) { return (float) ((l + r) / 2 + (hz - viewCenter()) * (r - l) / viewHz); }
    double hzAt(float x) { return viewCenter() + (x - (l + r) / 2) * viewHz / (r - l); }
    void zoom(double hz) { viewHz = Math.max(3000, Math.min(e.rate, hz)); }

    void draw(float l, float t, float r, float b) {
        Graphics2D g = k.g; Shape clip = g.getClip(); this.l = l; this.t = t; this.r = r; this.b = b;
        k.rect(l, t, r, b, 0, 0xFF050708);
        sb = Math.round(t + (b - t) * (float) split); wt = sb + k.dp(22); float sh = sb - t;
        viewHz = Math.min(viewHz, e.rate);
        double dev = Math.max(1, g.getTransform().getScaleX());
        int want = Math.max(64, (int) Math.min(4096, (r - l) * dev));
        if (bmp == null || bw != want) { bw = want; bmp = new BufferedImage(bw, ROWS, BufferedImage.TYPE_INT_RGB); px = ((DataBufferInt) bmp.getRaster().getDataBuffer()).getData(); drawnView = -1; }
        int vis = Math.min(count, (int) Math.ceil(b - wt));
        double cen = viewCenter(), lo = low();
        if (palette != drawnPal) buildLut();
        if (cen != drawnCenter || viewHz != drawnView || Math.abs(lo - drawnLow) > 1.5 || range != drawnRange || palette != drawnPal || vis > drawnVis + 12) {
            drawnCenter = cen; drawnView = viewHz; drawnLow = lo; drawnRange = range; drawnPal = palette;
            for (int i = 0; i < vis; i++) renderRow((head + i) % ROWS);
        }
        drawnVis = vis;

        // Waterfall: the image is a ring, so draw it in up to two pieces.
        g.clip(new Rectangle2D.Float(l, wt, r - l, b - wt));
        int first = Math.min(vis, ROWS - head), il = (int) l, ir = (int) r, iw = (int) wt;
        if (first > 0) g.drawImage(bmp, il, iw, ir, iw + first, 0, head, bw, head + first, null);
        if (vis > first) g.drawImage(bmp, il, iw + first, ir, iw + vis, 0, 0, bw, vis - first, null);
        g.setClip(clip); g.clip(new Rectangle2D.Float(l, t, r - l, b - t));

        // Grid with level labels.
        double hiDb = lo + range; int stepDb = range > 70 ? 20 : 10;
        if (!trTx) for (double q = Math.ceil(lo / stepDb) * stepDb; q < hiDb; q += stepDb) {
            float y = (float) (sb - (q - lo) / range * sh);
            k.line(l, y, r, y, 1, 0x1CFFFFFF);
            if (y > t + k.dp(14) && y < sb - k.dp(8)) k.text(String.valueOf((int) q), l + k.dp(6), y - k.dp(7), k.dp(11), 0xAA9AA6AD, 0, Kit.regular);
        }
        // Pass band.
        double[] pb = e.passband(); double dial = viewCenter(); float p0 = xOf(dial + pb[0]), p1 = Math.max(xOf(dial + pb[1]), p0 + 2);
        k.rect(p0, t, p1, b, 0, e.transmitting ? 0x44E8503F : 0x33FFB454);
        BandPlan.Band band = BandPlan.at(e.vfoA);
        if (band != null && band.ham) for (long ed : new long[]{band.lo, band.hi}) { float x = xOf(ed); if (x > l && x < r) { k.line(x, t, x, sb, k.dp(1.5f), 0xCCE8503F); k.text("band edge", x + (ed == band.lo ? -k.dp(5) : k.dp(5)), t + k.dp(12), k.dp(11), Kit.RED_SOFT, ed == band.lo ? 2 : 0, Kit.regular); } }
        drawTrace(l, t, r, sb, lo);
        k.line(xOf(dial), t, xOf(dial), b, k.dp(1.5f), e.transmitting ? Kit.RED : Kit.AMBER);
        if (e.split && !e.transmitting) { float x = xOf(e.vfoB); k.line(x, t, x, b, k.dp(1.5f), Kit.RED); k.text("TX", x + k.dp(4), t + k.dp(28), k.dp(11), Kit.RED_SOFT, 0, Kit.medium); }

        // Frequency scale.
        k.rect(l, sb, r, wt, 0, Kit.PANEL);
        double st = 100; double[] nice = {100, 200, 500, 1000, 2000, 5000, 10000, 20000, 50000, 100000};
        for (double n : nice) { st = n; if (n / viewHz * (r - l) > k.dp(72)) break; }
        for (double f = Math.ceil(hzAt(l) / st) * st; f < hzAt(r); f += st) {
            float x = xOf(f); k.line(x, sb, x, sb + k.dp(4), 1, Kit.DIM);
            if (x > l + k.dp(26) && x < r - k.dp(26)) k.text(String.format(Locale.US, st >= 1000 ? "%.3f" : "%.4f", f / 1e6), x, sb + k.dp(13), k.dp(11.5f), Kit.DIM, 1, Kit.regular);
        }
        if (mx >= 0 && !e.transmitting) { // frequency under the mouse
            k.line(mx, t, mx, b, 1, 0x66ECE9E1);
            String s = Engine.fmt(snap(mx)); float w = k.width(s, k.dp(12), Kit.medium) + k.dp(12), x = mx + k.dp(8) + w > r ? mx - k.dp(8) - w : mx + k.dp(8), y = Math.max(t + k.dp(4), Math.min(b - k.dp(24), my - k.dp(28)));
            k.rect(x, y, x + w, y + k.dp(20), k.dp(4), 0xE0212A30); k.text(s, x + w / 2, y + k.dp(10), k.dp(12), Kit.TEXT, 1, Kit.medium);
        }
        g.setClip(clip);
    }

    private void drawTrace(float l, float t, float r, float b, double lo) {
        if (trace == null) return;
        double top = trTx ? 0 : lo + range, bot = trTx ? -80 : lo; int n = trace.length; double hz = trSpan / n;
        path.reset(); boolean open = false; float lastX = l;
        for (float x = l; x <= r; x += 1) {
            double a = (hzAt(x) - trCenter) / hz + n / 2.0, z = (hzAt(x + 1) - trCenter) / hz + n / 2.0;
            int i0 = (int) Math.floor(a), i1 = Math.max(i0 + 1, (int) Math.floor(z));
            if (i0 < 0 || i1 > n - 1) continue;
            double m = -999;
            if (z - a < 1) { double fr = a - i0; m = trace[i0] * (1 - fr) + trace[Math.min(n - 1, i0 + 1)] * fr; } else for (int i = i0; i < i1; i++) m = Math.max(m, trace[i]);
            float y = (float) (b - Math.max(0, Math.min(1.05, (m - bot) / (top - bot))) * (b - t));
            if (!open) { path.moveTo(x, y); open = true; } else path.lineTo(x, y);
            lastX = x;
        }
        if (!open) return;
        k.color(trTx ? 0xFFFF7A6B : 0xFFD9E6EA); k.g.setStroke(new BasicStroke(k.dp(1.1f), BasicStroke.CAP_BUTT, BasicStroke.JOIN_BEVEL)); k.g.draw(path);
        Rectangle2D q = path.getBounds2D(); path.lineTo(lastX, b); path.lineTo((float) q.getX(), b); path.closePath();
        k.color(trTx ? 0x33E8503F : 0x2674B7CC); k.g.fill(path);
    }

    private void renderRow(int i) {
        Row w = rows[i]; int o = i * bw; if (w == null || w.v == null) return;
        double lo = drawnLow, sc = 255 / drawnRange; int n = w.v.length; double hz = w.span / n, per = drawnView / bw / hz, a = (drawnCenter - drawnView / 2 - w.center) / hz + n / 2.0;
        for (int x = 0; x < bw; x++, a += per) {
            int i0 = (int) Math.floor(a), i1 = (int) Math.floor(a + per);
            if (i0 < 0 || i0 >= n) { px[o + x] = 0x050708; continue; }
            int m = w.v[i0] & 255; for (int j = i0 + 1; j < i1 && j < n; j++) m = Math.max(m, w.v[j] & 255);
            int q = (int) ((m / 1.6 - 160 - lo) * sc);
            px[o + x] = lut[q < 0 ? 0 : q > 255 ? 255 : q];
        }
    }

    private void buildLut() {
        int[][] all = {
            {0x04070C, 0x0B1B3A, 0x154A86, 0x1C8FB8, 0x58C9A0, 0xE8D85C, 0xF58A34, 0xFFF4E2}, // blue
            {0x050308, 0x25104A, 0x641A6E, 0xA62B60, 0xDB4B3A, 0xF68B1F, 0xF9CF4A, 0xFDFDD0}, // heat
            {0x050706, 0x1C2422, 0x3A4643, 0x5F6D68, 0x8A9892, 0xB4C0BA, 0xDCE4DF, 0xFFFFFF}, // grey
        };
        int[] s = all[palette % all.length];
        for (int i = 0; i < 256; i++) {
            double f = i / 255.0 * (s.length - 1); int a = Math.min(s.length - 2, (int) f); f -= a; int c = 0;
            for (int sh = 16; sh >= 0; sh -= 8) c = c << 8 | (int) Math.round((s[a] >> sh & 255) * (1 - f) + (s[a + 1] >> sh & 255) * f);
            lut[i] = c;
        }
    }

    /** Dial frequency for a click: snaps to a sensible grid, or to the peak of a CW signal. */
    long snap(float x) {
        double f = hzAt(x); Mode m = e.mode;
        if (m.cw() && trace != null && !trTx) {
            int n = trace.length; double hz = trSpan / n, w = Math.max(60, viewHz / (r - l) * k.dp(8)); int best = -1;
            for (int i = (int) ((f - w - trCenter) / hz + n / 2.0); i <= (f + w - trCenter) / hz + n / 2.0; i++) if (i >= 0 && i < n && (best < 0 || trace[i] > trace[best])) best = i;
            if (best >= 0) return Math.round((trCenter + (best - n / 2) * hz) / 10) * 10;
        }
        long g = m.cw() ? 10 : m.side() == 0 ? 1000 : m == Mode.DIGU || m == Mode.DIGL ? 100 : 500;
        if (viewHz / (r - l) < 12 && m.side() != 0) g = Math.min(g, 100); // zoomed in: finer clicks
        return Math.round(f / g) * g;
    }
}
