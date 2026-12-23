package app.pockethl2.desktop;

import app.pockethl2.core.*;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.geom.Rectangle2D;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** The whole window: layout, drawing, mouse and keyboard. */
final class DesktopUi extends Kit {
    final Engine e; final Main app; final Panadapter pan;
    List<Protocol.Found> found = new java.util.ArrayList<>(); boolean scanning; String scanNote;
    float w, h, zoom = 1; String tab = "sound", page = "setup";
    private float scroll, maxScroll, meter = -127, meterPk = -127, txPk; private final Rectangle2D.Float bodyR = new Rectangle2D.Float();
    private boolean editMem, latched; private String toast; private long toastEnd;
    private List<String> outs = new java.util.ArrayList<>(), ins = new java.util.ArrayList<>();

    DesktopUi(Engine e, Main app) { this.e = e; this.app = app; pan = new Panadapter(this, e); }

    void load(String s) {
        if (s == null) return;
        try { String[] q = s.split(","); pan.viewHz = Double.parseDouble(q[0]); pan.range = Double.parseDouble(q[1]); pan.palette = Integer.parseInt(q[2]); pan.speed = Integer.parseInt(q[3]); pan.autoFloor = Boolean.parseBoolean(q[4]); pan.manualFloor = Double.parseDouble(q[5]); zoom = Float.parseFloat(q[6]); tab = q[7]; pan.split = Double.parseDouble(q[8]); } catch (RuntimeException ignored) { }
    }
    String saved() { return pan.viewHz + "," + pan.range + "," + pan.palette + "," + pan.speed + "," + pan.autoFloor + "," + pan.manualFloor + "," + zoom + "," + tab + "," + pan.split; }

    void message(String s) { toast = s; toastEnd = System.currentTimeMillis() + 3800; }
    /** Shows a side panel tab, or a page inside Setup. */
    void open(String s) {
        scroll = 0;
        if (java.util.Arrays.asList(TABS).contains(s)) { tab = s; page = "setup"; } else { tab = "setup"; page = s; if (s.equals("devices")) refreshDevices(); }
        if (!tab.equals("tx")) app.micTest(false);
    }
    private void refreshDevices() { new Thread(() -> { List<String> a = Audio.devices(true), b = Audio.devices(false); EventQueue.invokeLater(() -> { outs = a; ins = b; }); }, "devices").start(); }

    // ============================ layout ====================================

    void draw(Graphics2D q, float width, float height) {
        w = width; h = height; d = zoom; begin(q); pan.pull();
        rect(0, 0, w, h, 0, BG);
        if (latched && !e.transmitting) latched = false;
        float col = dp(352), m = w - col, y = 0; boolean live = e.link != Engine.Link.OFF;
        header(0, y, m, y + dp(36)); y += dp(36);
        tuning(dp(14), y, m - dp(10), y + dp(82)); y += dp(88);
        float rowH = dp(36), gap = dp(6), bot = h - dp(8) - 2 * rowH - gap;
        if (live) panArea(0, y, m, bot - dp(8)); else welcome(0, y, m, bot - dp(8));
        bands(dp(8), bot, m - dp(8), bot + rowH); modes(dp(8), bot + rowH + gap, m - dp(8), bot + 2 * rowH + gap);
        side(m, 0, w, h);
        toast(m);
        if (ask != null) prompt();
    }

    private void toast(float m) {
        if (toast == null || System.currentTimeMillis() > toastEnd) return;
        float tw = Math.min(m - dp(40), width(toast, dp(14.5f), medium) + dp(32)), y = dp(134);
        rect(m / 2 - tw / 2, y, m / 2 + tw / 2, y + dp(40), dp(8), TEXT);
        fit(toast, m / 2, y + dp(20), dp(14.5f), tw - dp(24), INK, 1, medium);
    }

    private void header(float l, float t, float r, float b) {
        float cy = (t + b) / 2; Engine.Link k = e.link;
        circle(l + dp(20), cy, dp(5), k == Engine.Link.ON ? GREEN : k == Engine.Link.OFF ? DIM : AMBER);
        String s = k == Engine.Link.ON ? e.radioName + (app.wifi ? " over Wi-Fi" : "") : k == Engine.Link.OFF ? scanning ? "Looking for the radio" : "Not connected" : k == Engine.Link.LOST ? "Radio lost, retrying" : "Connecting";
        text(s, l + dp(33), cy, dp(14), "conn".equals(hover) ? AMBER : TEXT, 0, regular);
        hit(l, t, l + dp(44) + width(s, dp(14), regular), b, "conn", () -> open("connect"), null);
        float x = r - dp(12);
        String utc = java.time.ZonedDateTime.now(java.time.ZoneOffset.UTC).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss")) + " UTC";
        text(utc, x, cy, dp(13), DIM, 2, regular); x -= dp(92);
        if (k == Engine.Link.ON) {
            double c1 = e.status.celsius();
            if (e.status.temperature > 0) { text(String.format("%.0f °C", c1), x, cy, dp(13), c1 > 50 ? RED_SOFT : DIM, 2, regular); x -= dp(54); }
            if (e.overload) { rect(x - dp(66), cy - dp(10), x, cy + dp(10), dp(5), RED); text("Overload", x - dp(33), cy, dp(12), TEXT, 1, medium); }
        }
    }

    private void tuning(float l, float t, float r, float b) {
        float ctl = Math.min(dp(430), (r - l) * 0.5f), x1 = r - ctl, rh = (b - t - dp(6)) / 2;
        vfo(l, t, x1 - dp(12), b);
        float g = dp(5), bw = (ctl - 4 * g) / 5, y = t;
        String[] n = {"B " + Engine.fmt(e.vfoB)};
        text(n[0], x1 + dp(2), y + rh / 2, dp(15), e.split ? RED_SOFT : DIM, 0, medium);
        float bx = x1 + width("B 88.888.888", dp(15), medium) + dp(10), sw = (r - bx - 3 * g) / 4;
        button(bx, y, bx + sw, y + rh, "Swap", false, e::swapVfo);
        button(bx + sw + g, y, bx + 2 * sw + g, y + rh, "A to B", false, () -> { if (!e.transmitting) { e.vfoB = e.vfoA; e.apply(); } });
        button(bx + 2 * (sw + g), y, bx + 3 * sw + 2 * g, y + rh, "Split", e.split, () -> e.setSplit(!e.split));
        button(bx + 3 * (sw + g), y, r, y + rh, "RIT", e.ritOn, () -> { e.ritOn = !e.ritOn; e.apply(); if (e.ritOn) { open("sound"); message("Set the offset at the top of Sound, or with the wheel over RIT"); } }).wheel(v -> { e.rit = (int) Math.max(-1000, Math.min(1000, e.rit + v * 10)); e.ritOn = true; e.apply(); });
        y += rh + dp(6);
        button(x1, y, x1 + bw, y + rh, "Seek ‹", e.seeking() && seekDir < 0, () -> seek(-1));
        repeat(x1 + bw + g, y, x1 + 2 * bw + g, y + rh, "–", -1);
        button(x1 + 2 * (bw + g), y, x1 + 3 * bw + 2 * g, y + rh, step(e.step), false, () -> nextStep(1)).wheel(v -> nextStep(v > 0 ? 1 : -1));
        repeat(x1 + 3 * (bw + g), y, x1 + 4 * bw + 3 * g, y + rh, "+", 1);
        button(x1 + 4 * (bw + g), y, r, y + rh, "Seek ›", e.seeking() && seekDir > 0, () -> seek(1));
    }
    private int seekDir;
    private void seek(int dir) { if (e.seeking()) e.stopSeek(); else if (e.link != Engine.Link.ON) message("Connect a radio first"); else { seekDir = dir; e.seek(dir); } }
    private static final int[] STEPS = {1, 10, 50, 100, 500, 1000, 5000, 10000};
    private void nextStep(int dir) { int i = 0; while (i < STEPS.length - 1 && STEPS[i] < e.step) i++; e.step = STEPS[(i + dir + STEPS.length) % STEPS.length]; e.apply(); }
    private static String step(int s) { return s >= 1000 ? s / 1000 + " kHz" : s + " Hz"; }

    private long repAt; private int repDir; private boolean repOn;
    private void repeat(float l, float t, float r, float b, String s, int dir) {
        String key = "rep" + dir; boolean dn = repOn && repDir == dir; rect(l, t, r, b, dp(7), face(key, false)); text(s, (l + r) / 2, (t + b) / 2, dp(20), TEXT, 1, regular);
        hit(l, t, r, b, key, null, (x, y, ph) -> { if (ph == 0) { e.stopSeek(); repOn = true; repDir = dir; repAt = System.currentTimeMillis() + 400; e.stepBy(dir, e.step); } else if (ph >= 2) repOn = false; });
        if (dn && System.currentTimeMillis() > repAt) { repAt = System.currentTimeMillis() + 60; e.stepBy(dir, e.step); }
    }

    private float digY; private int digAcc; private boolean digMoved;
    private void vfo(float l, float t, float r, float b) {
        String s = Engine.fmt(e.transmitting ? e.txDial() : e.vfoA); float side = dp(58), max = r - l - side - dp(10), size = Math.min(dp(74), (b - t) * 0.95f), tw = width(s, size, light);
        if (tw > max) { size *= max / tw; tw = width(s, size, light); }
        int col = e.transmitting ? RED : AMBER, k = 0; float x = l, cy = (t + b) / 2 - dp(2); for (char ch : s.toCharArray()) if (ch != '.') k++;
        for (char ch : s.toCharArray()) {
            String q = String.valueOf(ch); float cw = width(q, size, light);
            if (ch != '.') {
                long place = 1; for (int i = 1; i < k; i++) place *= 10; k--; final long pl = place; final float mid = cy; String key = "d" + pl;
                if (key.equals(hover) && !e.transmitting) line(x + dp(3), b - dp(4), x + cw - dp(3), b - dp(4), dp(2), AMBER);
                hit(x, t, x + cw, b, key, null, (px, py, ph) -> {
                    if (ph == 0) { digY = py; digAcc = 0; digMoved = false; e.stopSeek(); }
                    else if (ph == 1) { int n = (int) ((digY - py) / dp(14)); if (n != digAcc) { e.tuneBy((n - digAcc) * pl); digAcc = n; digMoved = true; } }
                    else if (ph == 2 && !digMoved) e.tuneBy(py < mid ? pl : -pl);
                }).wheel(v -> { e.stopSeek(); e.tuneBy((long) v * pl); });
            }
            text(q, x, cy, size, ch == '.' ? DIM : col, 0, light); x += cw;
        }
        x = l + tw + dp(10);
        text(e.mode.label(), x, cy - dp(11), dp(17), TEXT, 0, medium);
        text(e.ritOn ? String.format("RIT %+d", e.rit) : e.split ? "Split" : "MHz", x, cy + dp(12), dp(12.5f), e.split || e.ritOn ? RED_SOFT : DIM, 0, regular);
        hit(x, t, x + side, b, "typef", this::askFreq, null);
    }

    // ---- spectrum with mouse control ------------------------------------------
    private float gx; private long gVfo; private boolean gMove; private int edge;
    private void panArea(float l, float t, float r, float b) {
        pan.draw(l, t, r, b);
        hit(l, t, r, b, "pan", null, (x, y, ph) -> {
            if (ph == 0) { gx = x; gVfo = e.vfoA; gMove = false; }
            else if (ph == 1) {
                if (!gMove && Math.abs(x - gx) < dp(4)) return;
                if (!gMove) { gMove = true; gx = x; e.stopSeek(); }
                long g = e.mode.cw() ? 10 : e.mode.side() == 0 ? 100 : 50; double f = gVfo - (x - gx) * pan.viewHz / (pan.r - pan.l);
                long nf = Math.round(f / g) * g; if (nf != e.vfoA) e.setFreq(nf);
            } else if (ph == 2 && !gMove) { e.stopSeek(); e.setFreq(pan.snap(x)); }
        }).wheel(this::wheelTune).cursor(Cursor.CROSSHAIR_CURSOR);
        // Drag the edges of the pass band to change the filter width.
        double[] pb = e.passband(); double dial = pan.viewCenter();
        if (!e.transmitting && pan.xOf(dial + pb[1]) - pan.xOf(dial + pb[0]) > dp(14)) for (int i = 0; i < 2; i++) {
            float x = pan.xOf(dial + pb[i]); if (x < l || x > r || (e.mode.side() != 0 && !e.mode.cw() && (i == 0) == (e.mode.side() > 0))) continue; // the edge next to the dial is fixed
            hit(x - dp(4), t, x + dp(4), b, "edge" + i, null, (px, py, ph) -> {
                if (ph != 1) return; double off = Math.abs(pan.hzAt(px) - pan.viewCenter()), lo = Math.min(Math.abs(pb[0]), Math.abs(pb[1]));
                double nw = e.mode.cw() || e.mode.side() == 0 ? off * 2 : off - lo; int[] o = e.mode.widths();
                e.setWidth((int) Math.max(o[0] * 0.5, Math.min(o[o.length - 1] * 1.2, Math.round(nw / 10) * 10)));
            }).wheel(this::wheelTune).cursor(Cursor.E_RESIZE_CURSOR);
        }
        // Drag the frequency scale to share the space between trace and waterfall.
        hit(l, pan.sb, r, pan.wt, "divide", null, (x, y, ph) -> { if (ph == 1) pan.split = Math.max(0.12, Math.min(0.85, (y - dp(11) - pan.t) / (pan.b - pan.t))); }).cursor(Cursor.N_RESIZE_CURSOR);
        float s = dp(32), y = t + dp(8), x = r - dp(8);
        round(x - s, y, s, "+", () -> pan.zoom(pan.viewHz / 2)); round(x - 2 * s - dp(5), y, s, "–", () -> pan.zoom(pan.viewHz * 2));
    }
    private void round(float x, float y, float s, String t, Runnable tap) { String key = "z" + t; rect(x, y, x + s, y + s, dp(7), key.equals(pressed) ? LINE : key.equals(hover) ? 0xEE2A353D : 0xCC212A30); text(t, x + s / 2, y + s / 2, dp(20), TEXT, 1, regular); hit(x, y, x + s, y + s, key, tap, null); }
    private boolean shift;
    private void wheelTune(double v) { e.stopSeek(); long st = e.step * (shift ? 10L : 1), n = Math.abs((long) v); for (int i = 0; i < Math.min(n, 20); i++) e.stepBy(v > 0 ? 1 : -1, st); }

    private void welcome(float l, float t, float r, float b) {
        rect(l, t, r, b, 0, PANEL);
        float cw = Math.min(dp(560), r - l - dp(48)), x = (l + r) / 2 - cw / 2, y = t + Math.max(dp(20), (b - t) / 2 - dp(170));
        text(scanning ? "Looking for your Hermes Lite 2" : "Connect your Hermes Lite 2", x, y + dp(12), dp(24), TEXT, 0, medium); y += dp(40);
        String[][] s = {{"Through a router", "Cable the radio to your router. This PC can be on the same router by cable or by Wi-Fi."}, {"Straight to this PC", "Run a network cable from the radio to the PC. Allow up to a minute after power-up for both ends to settle on an address."}};
        for (String[] q : s) { text(q[0], x, y + dp(10), dp(15), AMBER, 0, medium); y = para(q[1], x, y + dp(24), dp(14.5f), cw, TEXT) + dp(12); }
        if (scanNote != null && !scanning) y = para(scanNote, x, y, dp(14), cw, RED_SOFT) + dp(12);
        y += dp(6); float g = dp(8), bw = (cw - 2 * g) / 3;
        button(x, y, x + bw, y + dp(44), scanning ? "Searching" : "Find radio", true, () -> { app.scan(); open("connect"); });
        button(x + bw + g, y, x + 2 * bw + g, y + dp(44), "Enter address", false, this::askIp);
        button(x + 2 * (bw + g), y, x + cw, y + dp(44), "Try demo", false, app::demo);
    }

    private void bands(float l, float t, float r, float b) {
        BandPlan.Band[] a = BandPlan.BANDS; BandPlan.Band cur = BandPlan.at(e.vfoA); float g = dp(5), fw = dp(86), bw = (r - l - fw - g * a.length) / a.length;
        for (int i = 0; i < a.length; i++) { BandPlan.Band q = a[i]; float x = l + i * (bw + g); button(x, t, x + bw, b, bw > dp(52) && q.ham ? q.name + " m" : q.name, q == cur, () -> e.goBand(q)); }
        button(r - fw, t, r, b, "Type MHz", false, this::askFreq);
    }

    private static final Mode[] MODES = {Mode.LSB, Mode.USB, Mode.CWU, Mode.CWL, Mode.AM, Mode.SAM, Mode.FM, Mode.DIGU, Mode.DIGL};
    private void modes(float l, float t, float r, float b) {
        int[] o = e.mode.widths(); float g = dp(5), sep = dp(16), bw = (r - l - sep - g * (MODES.length + o.length - 2)) / (MODES.length + o.length), x = l;
        for (Mode m : MODES) { button(x, t, x + bw, b, m.label(), m == e.mode, () -> e.setMode(m)); x += bw + g; }
        x += sep - g;
        for (int i = 0; i < o.length; i++) { int v = o[i]; button(x, t, x + bw, b, v >= 1000 ? (v % 1000 == 0 ? v / 1000 : v / 1000.0) + "k" : v + "", v == e.width, () -> e.setWidth(v)); x += bw + g; }
    }

    // ============================ right column ==============================

    private static final String[] TABS = {"sound", "tx", "cw", "saved", "display", "setup"}, TAB_NAMES = {"Sound", "Transmit", "CW", "Saved", "Display", "Setup"};

    private void side(float l, float t, float r, float b) {
        rect(l, t, r, b, 0, PANEL);
        float x0 = l + dp(14), x1 = r - dp(14), y = t + dp(10);
        smeter(x0, y, x1, y + dp(36)); y += dp(44);
        rect(x0, y, x0 + dp(44), y + dp(34), dp(7), e.muted ? RED : face("mute", false)); speaker(x0 + dp(21), y + dp(17), e.muted); hit(x0, y, x0 + dp(44), y + dp(34), "mute", () -> e.setMuted(!e.muted), null);
        track(x0 + dp(56), y, x1, y + dp(34), "vol", e.volume, this::volume).wheel(v -> volume(e.volume + v * 0.04)); y += dp(44);
        float tx = x0 - dp(6); // tabs sized to their labels
        float tot = 0; for (String n : TAB_NAMES) tot += width(n, dp(13.5f), medium); float pad = (x1 - x0 + dp(12) - tot) / TABS.length;
        for (int i = 0; i < TABS.length; i++) {
            String id = TABS[i]; float tw = width(TAB_NAMES[i], dp(13.5f), medium) + pad; boolean on = id.equals(tab); String key = "tab" + id;
            text(TAB_NAMES[i], tx + tw / 2, y + dp(15), dp(13.5f), on ? AMBER : key.equals(hover) ? TEXT : DIM, 1, medium);
            if (on) line(tx + pad / 2 - dp(2), y + dp(31), tx + tw - pad / 2 + dp(2), y + dp(31), dp(2), AMBER);
            hit(tx, y, tx + tw, y + dp(32), key, () -> open(id), null); tx += tw;
        }
        y += dp(32); line(l, y, r, y, 1, LINE);
        float ptt = dp(72), pt = b - ptt - dp(10), bb = pt - dp(10);
        bodyR.setRect(l, y + 1, r - l, bb - y - 1);
        hit(l, y, r, bb, "body", null, null).cursor(Cursor.DEFAULT_CURSOR);
        Shape clip = g.getClip(); g.clip(bodyR); inBody = true; bodyScroll = scroll;
        float y0 = y + dp(16) - scroll, end = body(x0, y0, x1);
        inBody = false; bodyScroll = 0; g.setClip(clip);
        maxScroll = Math.max(0, end - y0 + dp(20) - (bb - y)); scroll = Math.max(0, Math.min(scroll, maxScroll));
        if (maxScroll > 0) {
            float th = bb - y - dp(8), bh = th * th / (th + maxScroll), by = y + dp(4) + (th - bh) * scroll / maxScroll; boolean hot = "bar".equals(hover) || "bar".equals(pressed);
            rect(r - dp(hot ? 7 : 5), by, r - dp(2), by + bh, dp(2), hot ? DIM : LINE);
            float yy = y; hit(r - dp(10), y, r, bb, "bar", null, (px, py, ph) -> { if (ph < 2) scroll = Math.max(0, Math.min(maxScroll, (py - yy - bh / 2) / (th - bh) * maxScroll)); }).cursor(Cursor.DEFAULT_CURSOR);
        }
        line(l, bb, r, bb, 1, LINE);
        pttRow(x0, pt, x1, pt + ptt);
    }
    private void volume(double v) { e.volume = Math.max(0, Math.min(1, v)); if (e.muted) e.setMuted(false); e.apply(); }

    private void smeter(float l, float t, float r, float b) {
        float right = r - dp(76), bt = t + dp(3), bb = t + dp(13);
        rect(l, bt, right, bb, dp(3), RAISED);
        if (e.transmitting) {
            double pw = e.status.forwardW(), sw = e.status.swr(); txPk = Math.max((float) pw, txPk * 0.95f);
            rect(l, bt, l + Math.min(1, txPk / 6) * (right - l), bb, dp(3), RED);
            for (int i = 0; i <= 6; i++) text(i + "", l + i * (right - l) / 6 + (i == 0 ? dp(3) : i == 6 ? -dp(3) : 0), b - dp(6), dp(11), DIM, 1, regular);
            text(String.format("%.1f W", txPk), r, t + dp(9), dp(15), TEXT, 2, medium);
            text(pw < 0.05 ? "SWR –" : String.format("SWR %.1f", sw), r, b - dp(6), dp(12), sw > 2.5 ? RED_SOFT : DIM, 2, regular);
            if (!e.tuning && !e.mode.cw()) { float m = (float) Math.max(0, Math.min(1, (e.tx.micPeakDb + 50) / 50)); rect(l, bb + dp(2), l + m * (right - l), bb + dp(4.5f), dp(1), GREEN); }
            return;
        }
        txPk = 0;
        boolean on = e.link == Engine.Link.ON; float lv = on ? (float) Math.max(-127, e.levelDbm) : -127;
        meter += (lv - meter) * (lv > meter ? 0.7f : 0.25f); meterPk = Math.max(meter, meterPk - 0.7f);
        float x9 = l + frac(-73) * (right - l), x = l + frac(meter) * (right - l);
        if (x > l + dp(2)) rect(l, bt, Math.min(x, x9), bb, dp(3), 0xFFB9C7CD);
        if (x > x9) rect(x9, bt, x, bb, dp(3), AMBER);
        if (on) { float xp = l + frac(meterPk) * (right - l); rect(xp - dp(1), bt, xp + dp(1), bb, 0, TEXT); }
        for (int i = 1; i <= 9; i += 2) text(i == 1 ? "S1" : "" + i, l + frac(-73 - (9 - i) * 6) * (right - l), b - dp(6), dp(11), DIM, 1, regular);
        for (int i = 20; i <= 60; i += 20) text("+" + i, l + frac(-73 + i) * (right - l) - (i == 60 ? dp(9) : 0), b - dp(6), dp(11), AMBER, 1, regular);
        text(on ? Engine.sUnits(meter) : "–", r, t + dp(9), dp(15), TEXT, 2, medium);
        text(on ? String.format("%.0f dBm", meter) : "", r, b - dp(6), dp(12), DIM, 2, regular);
    }
    private static float frac(double dbm) { return (float) Math.max(0, Math.min(1, (dbm + 127) / 114)); }

    private void pttRow(float l, float t, float r, float b) {
        float g = dp(7), sw = dp(68); boolean cw = e.mode.cw(), tn = e.tuning;
        rect(l, t, l + sw, b, dp(10), tn ? RED : face("tune", false)); text("Tune", l + sw / 2, (t + b) / 2, dp(15), TEXT, 1, medium);
        hit(l, t, l + sw, b, "tune", () -> { if (tn) e.tune(false); else if (gate()) e.tune(true); }, null);
        float x0 = l + sw + g, x1 = r - sw - g; boolean on = e.transmitting && !tn, okTx = e.txEnabled && e.txBlocked == null && e.link == Engine.Link.ON;
        rect(x0, t, x1, b, dp(12), on ? RED : "ptt".equals(hover) ? RAISED : BG); if (!on) frame(x0 + dp(1), t + dp(1), x1 - dp(1), b - dp(1), dp(11), dp(2), okTx ? RED : LINE);
        String big = on ? "On air" : cw ? "Key" : e.latchPtt ? "Talk" : "Hold to talk";
        String sm = on ? (e.latchPtt && !cw ? "click or Space to stop" : null) : !e.txEnabled ? "transmit is off" : e.txBlocked != null ? e.txBlocked : cw ? "or hold Space" : e.latchPtt ? "click or Space" : "or hold Space";
        float cy = (t + b) / 2;
        fit(big, (x0 + x1) / 2, sm == null ? cy : cy - dp(9), dp(20), x1 - x0 - dp(16), on || okTx ? TEXT : DIM, 1, medium);
        if (sm != null) fit(sm, (x0 + x1) / 2, cy + dp(14), dp(12), x1 - x0 - dp(14), on ? TEXT : DIM, 1, regular);
        hit(x0, t, x1, b, "ptt", null, (x, y, ph) -> pttTouch(ph));
        if (cw) button(r - sw, t, r, b, e.wpm + " wpm", "CW text", false, () -> open("cw")); else button(r - sw, t, r, b, e.power + " %", "Power", false, () -> open("tx")).wheel(v -> { e.power = (int) Math.max(0, Math.min(100, e.power + v * 5)); e.apply(); });
    }

    private boolean gate() {
        if (e.link != Engine.Link.ON) { message("Connect a radio first"); return false; }
        if (!e.txEnabled) { open("tx"); message("Turn on Transmit here first"); return false; }
        return true;
    }
    private boolean pttDown;
    private void pttTouch(int ph) {
        if (e.mode.cw()) { if (ph == 0) { if (gate()) { pttDown = true; e.cwKey(true); } } else if (ph >= 2 && pttDown) { pttDown = false; e.cwKey(false); } return; }
        if (ph == 0) {
            if (e.tuning) { e.tune(false); return; }
            if (e.latchPtt && e.transmitting) { latched = false; e.ptt(false); return; }
            if (!gate()) return;
            app.micTest(false); e.ptt(true); pttDown = !e.latchPtt; latched = e.latchPtt;
        } else if (ph >= 2 && pttDown) { pttDown = false; e.ptt(false); }
    }

    // ============================ panels ====================================

    private float body(float l, float y, float r) {
        switch (tab) {
            case "sound":
                if (e.ritOn) y = slider(l, y, r, "Receive offset (RIT)", String.format("%+d Hz", e.rit), (e.rit + 1000) / 2000.0, v -> { e.rit = (int) (Math.round((v * 2000 - 1000) / 10) * 10); e.apply(); }) + dp(4);
                y = choice(l, y, r, "Noise reduction", new String[]{"Off", "Light", "Medium", "Strong"}, e.nr, i -> { e.nr = i; e.apply(); });
                y = choice(l, y, r, "Noise blanker, for ignition and power-line clicks", new String[]{"Off", "Normal", "Strong"}, e.nb, i -> { e.nb = i; e.apply(); });
                y = toggle(l, y, r, "Auto notch", "Removes steady whistles. Not used in CW.", e.anf, () -> { e.anf = !e.anf; e.apply(); });
                { int[] o = e.mode.widths(); double lo = o[0] * 0.5, hi = o[o.length - 1] * 1.2; y = slider(l, y, r, "Filter width", e.width + " Hz", Math.log(e.width / lo) / Math.log(hi / lo), v -> e.setWidth((int) (Math.round(lo * Math.pow(hi / lo, v) / 10) * 10))); }
                y = slider(l, y, r, "Squelch", e.squelch <= -139 ? "Open" : Engine.sUnits(e.squelch) + "  " + (int) e.squelch + " dBm", (e.squelch + 140) / 90, v -> { e.squelch = Math.round(-140 + v * 90); e.apply(); });
                y = choice(l, y, r, "AGC speed", new String[]{"Off", "Long", "Slow", "Med", "Fast"}, e.agc, i -> { e.agc = i; e.apply(); });
                y = slider(l, y, r, "AGC gain limit", (int) e.agcMax + " dB", (e.agcMax - 30) / 90, v -> { e.agcMax = Math.round(30 + v * 90); e.apply(); });
                y = slider(l, y, r, "RF gain", e.effectiveGain == e.rfGain ? e.rfGain + " dB" : e.effectiveGain + " dB (auto)", (e.rfGain + 12) / 60.0, v -> { e.rfGain = (int) Math.round(-12 + v * 60); e.effectiveGain = e.rfGain; e.apply(); });
                y = toggle(l, y, r, "Protect from overload", "Turns RF gain down by itself when strong signals overload the radio.", e.autoGain, () -> { e.autoGain = !e.autoGain; e.apply(); });
                return row(l, y, r, "Speaker", dev(app.speaker), "Change", false, () -> open("devices"));
            case "tx":
                y = toggle(l, y, r, "Transmit", "Needs an amateur license. Stays inside the US ham bands; you are responsible for your own license class limits.", e.txEnabled, () -> { e.txEnabled = !e.txEnabled; if (!e.txEnabled) e.forceRx(null); e.apply(); });
                y = slider(l, y, r, "Power", e.power + " %", e.power / 100.0, v -> { e.power = (int) Math.round(v * 100); e.apply(); });
                y = slider(l, y, r, "Tune power", e.tunePower + " %", e.tunePower / 100.0, v -> { e.tunePower = (int) Math.round(v * 100); e.apply(); });
                y = row(l, y, r, "Microphone", dev(app.microphone), "Change", false, () -> open("devices")) + dp(4);
                y = slider(l, y, r, "Microphone gain", String.format("%+.0f dB", e.micGain), (e.micGain + 20) / 40, v -> { e.micGain = Math.round(v * 40 - 20); e.apply(); });
                button(l, y, l + dp(130), y + dp(32), app.testing ? "Stop checking" : "Check mic", app.testing, () -> { if (!e.transmitting) app.micTest(!app.testing); });
                if (app.testing) {
                    double lv = app.micDb + e.micGain; float a = l + dp(142), q = (float) Math.max(0, Math.min(1, (lv + 60) / 60)); rect(a, y + dp(6), r, y + dp(14), dp(3), RAISED); rect(a, y + dp(6), a + q * (r - a), y + dp(14), dp(3), lv > -3 ? RED : GREEN);
                    text(lv < -55 ? "Nothing heard" : lv < -32 ? "Quiet, raise the gain" : lv > -3 ? "Too loud, lower the gain" : "Good level", a, y + dp(26), dp(12), DIM, 0, regular);
                } else text("Nothing is transmitted", l + dp(142), y + dp(16), dp(12), DIM, 0, regular);
                y += dp(46);
                y = slider(l, y, r, "Speech compression", (int) e.comp + " dB", e.comp / 12, v -> { e.comp = Math.round(v * 12); e.apply(); });
                y = choice(l, y, r, "Voice tone", new String[]{"Natural", "Crisp"}, e.crisp ? 1 : 0, i -> { e.crisp = i == 1; e.apply(); });
                y = choice(l, y, r, "Talk button and Space bar", new String[]{"Hold", "Press on, press off"}, e.latchPtt ? 1 : 0, i -> { if (!e.transmitting) { e.latchPtt = i == 1; e.apply(); } });
                { int[] o = {60, 180, 300, 600}; int sel = -1; for (int i = 0; i < 4; i++) if (o[i] == e.timeoutSec) sel = i; y = choice(l, y, r, "Stop transmitting after", new String[]{"1 min", "3 min", "5 min", "10 min"}, sel, i -> { e.timeoutSec = o[i]; e.apply(); }); }
                return y;
            case "cw":
                if (!e.mode.cw()) y = para("Switch to CW mode to send.", l, y, dp(13), r - l, DIM) + dp(8);
                for (int i = 0; i < e.cwMemo.length; i++) { int k = i; button(l, y, r - dp(64), y + dp(38), "F" + (i + 1) + "   " + e.cwMemo[i], false, () -> memo(k)); button(r - dp(58), y, r, y + dp(38), "Edit", false, () -> ask("Message " + (k + 1), e.cwMemo[k], t -> { e.cwMemo[k] = t; e.apply(); })); y += dp(44); }
                { float hw = (r - l - dp(6)) / 2; button(l, y, l + hw, y + dp(38), "Type and send", false, () -> { if (gate()) ask("Send in CW", "", t -> e.cwSend(t)); }); button(l + hw + dp(6), y, r, y + dp(38), "Stop sending", e.transmitting, () -> e.forceRx(null)); y += dp(52); }
                y = slider(l, y, r, "Speed", e.wpm + " wpm", (e.wpm - 5) / 35.0, v -> { e.wpm = (int) Math.round(5 + v * 35); e.apply(); });
                y = slider(l, y, r, "Pitch", e.pitch + " Hz", (e.pitch - 300) / 700.0, v -> { e.pitch = (int) (Math.round((300 + v * 700) / 10) * 10); e.apply(); });
                return para("Windows adds a delay to the sidetone, so for hand sending use a key in the radio's jack.", l, y, dp(12), r - l, DIM);
            case "saved": {
                float g = dp(6), hw = (r - l - g) / 2;
                button(l, y, l + hw, y + dp(38), "Save current", false, this::saveMem);
                button(l + hw + g, y, r, y + dp(38), editMem ? "Stop deleting" : "Delete some", editMem, () -> editMem = !editMem); y += dp(48);
                for (Memory m : e.memories) y = row(l, y, r, m.name, m.mode.label(), editMem ? "Delete" : Engine.fmt(m.hz), m.hz == e.vfoA && m.mode == e.mode, () -> { if (editMem) { e.memories.remove(m); e.apply(); } else e.recall(m); });
                return y;
            }
            case "display": {
                int[] o = {48000, 96000, 192000, 384000}; int sel = 0; for (int i = 0; i < 4; i++) if (o[i] == e.rate) sel = i;
                y = choice(l, y, r, "Spectrum width", new String[]{"48k", "96k", "192k", "384k"}, sel, i -> { if (e.transmitting) return; e.setRate(o[i]); pan.clear(); pan.viewHz = o[i]; });
                if (app.wifi && e.rate == 384000) y = para("384k needs about 26 Mbit/s of steady Wi-Fi. Use 192k if you hear dropouts.", l, y - dp(6), dp(12), r - l, DIM) + dp(8);
                y = choice(l, y, r, "Waterfall colors", new String[]{"Blue", "Heat", "Grey"}, pan.palette, i -> pan.palette = i);
                y = choice(l, y, r, "Waterfall speed", new String[]{"Fast", "Medium", "Slow"}, pan.speed == 1 ? 0 : pan.speed == 2 ? 1 : 2, i -> pan.speed = i == 0 ? 1 : i == 1 ? 2 : 4);
                y = slider(l, y, r, "Contrast", (int) pan.range + " dB range", 1 - (pan.range - 25) / 75, v -> pan.range = Math.round(100 - v * 75));
                y = toggle(l, y, r, "Follow the noise level", "Keeps the picture balanced as you change bands.", pan.autoFloor, () -> { pan.manualFloor = Math.round(pan.floor); pan.autoFloor = !pan.autoFloor; });
                if (!pan.autoFloor) y = slider(l, y, r, "Bottom of scale", (int) pan.manualFloor + " dBm", (pan.manualFloor + 150) / 80, v -> pan.manualFloor = Math.round(-150 + v * 80));
                return choice(l, y, r, "Text and button size", new String[]{"Normal", "Large", "Larger"}, zoom < 1.05 ? 0 : zoom < 1.2 ? 1 : 2, i -> { zoom = i == 0 ? 1 : i == 1 ? 1.12f : 1.25f; app.minSize(); });
            }
            default: return setup(l, y, r);
        }
    }
    private static String dev(String s) { return s.isEmpty() ? "Windows default" : s; }
    private void memo(int k) { if (k < e.cwMemo.length && gate()) e.cwSend(e.cwMemo[k]); }
    private void saveMem() { ask("Name for " + Engine.fmt(e.vfoA), "", t -> { if (!t.trim().isEmpty()) { e.memories.add(new Memory(t.trim(), e.vfoA, e.mode)); e.apply(); open("saved"); } }); }

    private float setup(float l, float y, float r) {
        if (!page.equals("setup")) { button(l, y, l + dp(70), y + dp(30), "Back", false, () -> open("setup")); String t = page.equals("connect") ? "Radio connection" : page.equals("devices") ? "Sound devices" : page.equals("radio") ? "Radio hardware" : page.equals("keys") ? "Mouse and keyboard" : "About"; text(t, l + dp(82), y + dp(15), dp(16), TEXT, 0, medium); y += dp(44); }
        switch (page) {
            case "connect": {
                float g = dp(6), hw = (r - l - g) / 2;
                if (e.link != Engine.Link.OFF) {
                    text(e.radioName, l, y + dp(10), dp(15), TEXT, 0, medium);
                    if (e.status.gateware > 0) text("Gateware " + e.status.gateware + ",  " + app.address, l, y + dp(30), dp(12.5f), DIM, 0, regular);
                    text(String.format(Locale.US, "%,d lost packets", e.lostPackets), l, y + dp(47), dp(12.5f), e.lostPackets > 100 ? RED_SOFT : DIM, 0, regular); y += dp(62);
                    button(l, y, r, y + dp(38), "Disconnect", false, () -> { app.disconnect(); pan.clear(); }); y += dp(52);
                } else {
                    button(l, y, r, y + dp(40), scanning ? "Searching" : "Find radio", true, app::scan); y += dp(48);
                    for (Protocol.Found f : found) y = row(l, y, r, f.hl2() ? "Hermes Lite 2" : "openHPSDR radio", f.ip + "   gateware " + f.gateware + "." + f.minor + (f.busy ? "   in use elsewhere" : ""), "Connect", false, () -> app.connect(f));
                    if (scanNote != null && !scanning) y = para(scanNote, l, y, dp(13), r - l, TEXT) + dp(8);
                    button(l, y, l + hw, y + dp(38), "Enter address", false, this::askIp); button(l + hw + g, y, r, y + dp(38), "Try demo", false, app::demo); y += dp(52);
                }
                y = toggle(l, y, r, "Connect at startup", "Finds the radio you used last time.", app.auto, () -> { app.auto = !app.auto; app.save(); });
                y = choice(l, y, r, "Network buffering", new String[]{"Automatic", "Cable", "Wi-Fi"}, app.buffering, i -> app.buffering(i));
                y = para("Wi-Fi buffering adds a little delay and rides out uneven timing. Automatic uses it when this PC is on Wi-Fi. Choose it yourself if a Wi-Fi bridge sits between the PC and the radio.", l, y - dp(4), dp(12), r - l, DIM) + dp(12);
                y = heading(l, y, "If the radio is not found");
                for (String q : new String[]{"The radio asks for an address only at power-up. If you change its cabling, turn it off and on.", "With a cable straight to the PC the radio is normally at 169.254.19.221. Try Enter address with that.", "If Windows asked about network access, it must be allowed for this app: Windows Security, Firewall, Allow an app.", "Close other radio programs such as Thetis. Only one can use the radio at a time."}) y = para(q, l, y, dp(12.5f), r - l, DIM) + dp(6);
                return y;
            }
            case "devices":
                y = heading(l, y, "Speaker");
                y = row(l, y, r, "Windows default", null, app.speaker.isEmpty() ? "In use" : null, app.speaker.isEmpty(), () -> app.device(true, ""));
                for (String s : outs) y = row(l, y, r, s, null, s.equals(app.speaker) ? "In use" : null, s.equals(app.speaker), () -> app.device(true, s));
                y = heading(l, y + dp(8), "Microphone");
                y = row(l, y, r, "Windows default", null, app.microphone.isEmpty() ? "In use" : null, app.microphone.isEmpty(), () -> app.device(false, ""));
                for (String s : ins) y = row(l, y, r, s, null, s.equals(app.microphone) ? "In use" : null, s.equals(app.microphone), () -> app.device(false, s));
                y = para("If the microphone stays silent, open Windows Settings, Privacy and security, Microphone, and turn on access for desktop apps.", l, y + dp(6), dp(12), r - l, DIM) + dp(10);
                button(l, y, r, y + dp(36), "Look for devices again", false, this::refreshDevices); return y + dp(44);
            case "radio":
                y = toggle(l, y, r, "N2ADR filter board", "Switches the band filters. Leave on for the usual Hermes Lite 2 build.", e.filterBoard, () -> { e.filterBoard = !e.filterBoard; e.apply(); });
                y = toggle(l, y, r, "PTT jack on the radio", "A switch in the KEY/PTT jack starts transmit, with audio from this PC's microphone.", e.jackPtt, () -> { e.jackPtt = !e.jackPtt; e.apply(); });
                y = slider(l, y, r, "Frequency correction", String.format("%+.2f ppm", e.ppm), (e.ppm + 5) / 10, v -> { e.ppm = Math.round((v * 10 - 5) * 20) / 20.0; e.apply(); });
                y = para("Tune WWV at 10 MHz in USB and adjust until the tone disappears at exactly 10.000.000.", l, y, dp(12), r - l, DIM) + dp(10);
                return slider(l, y, r, "S-meter correction", String.format("%+.0f dB", e.meterCal), (e.meterCal + 20) / 40, v -> { e.meterCal = Math.round(v * 40 - 20); e.apply(); });
            case "keys": {
                String[][] k = {{"Click the spectrum", "Tune there"}, {"Drag the spectrum", "Slide the band"}, {"Wheel", "Tune by one step"}, {"Shift + wheel", "Ten steps"}, {"Ctrl + wheel", "Zoom"}, {"Wheel on a digit", "Change that digit"}, {"Drag a filter edge", "Filter width"}, {"Drag the scale", "Trace and waterfall size"},
                    {"Space", "Talk, or key in CW"}, {"Esc", "Stop transmitting"}, {"0 to 9, or F", "Type a frequency"}, {"Left, Right", "Tune by one step"}, {"Down, Up", "Ten steps"}, {"Page Down, Page Up", "Change band"}, {"Ctrl + Left, Right", "Seek"}, {"+ and –", "Zoom"}, {"M", "Mute"}, {"N", "Noise reduction"}, {"F1 to F3", "Send CW message"}, {"Ctrl + S", "Save frequency"}, {"F11", "Full screen"}};
                for (String[] q : k) { text(q[0], l, y + dp(10), dp(13), TEXT, 0, medium); text(q[1], r, y + dp(10), dp(13), DIM, 2, regular); y += dp(25); }
                return y;
            }
            case "about":
                y = para("Pocket HL2 for Windows " + Main.VERSION, l, y, dp(15), r - l, TEXT) + dp(6);
                y = para("The desktop version of the Pocket HL2 phone app, sharing its radio engine. An independent app for the Hermes Lite 2, inspired by Thetis. It is not a Thetis release and is not affiliated with the Thetis, OpenHPSDR or Hermes Lite projects.", l, y, dp(13), r - l, DIM) + dp(8);
                y = para("Free software under the GNU General Public License, version 3 or later. It comes with no warranty.", l, y, dp(13), r - l, DIM) + dp(12);
                button(l, y, r, y + dp(38), "Read the license", false, app::license); return y + dp(48);
            default: {
                String[][] m = {{"Radio connection", e.link == Engine.Link.OFF ? "Not connected" : e.radioName, "connect"}, {"Sound devices", "Speaker and microphone", "devices"}, {"Radio hardware", "Filters, PTT jack, calibration", "radio"}, {"Mouse and keyboard", "All the shortcuts", "keys"}, {"About", "Version and license", "about"}};
                for (String[] q : m) y = row(l, y, r, q[0], q[1], "›", false, () -> open(q[2]));
                return y;
            }
        }
    }

    // ============================ text prompt ===============================

    private static final class Ask { String title; StringBuilder s; boolean fresh; Consumer<String> done; }
    private Ask ask;
    boolean asking() { return ask != null; }
    void ask(String title, String initial, Consumer<String> done) { cancel(); Ask a = new Ask(); a.title = title; a.s = new StringBuilder(initial); a.fresh = !initial.isEmpty(); a.done = done; ask = a; }
    private void askFreq() { askFreq(""); }
    private void askFreq(String first) { ask("Frequency in MHz or kHz", first, t -> { long hz = VoiceQuery.parseHz(t); if (hz > 0) { e.stopSeek(); e.setFreq(hz); } else message("That is not a frequency this radio covers"); }); ask.fresh = false; }
    private void askIp() { ask("Radio IP address", "", t -> app.connectIp(t.trim())); }
    private void answer() { Ask a = ask; ask = null; if (a != null) a.done.accept(a.s.toString()); }

    private void prompt() {
        rect(0, 0, w, h, 0, 0xA0000000); hit(0, 0, w, h, "veil", () -> ask = null, null).cursor(Cursor.DEFAULT_CURSOR);
        float bw = Math.min(dp(440), w - dp(40)), l = w / 2 - bw / 2, t = h / 2 - dp(95), r = l + bw, b = t + dp(178);
        rect(l, t, r, b, dp(12), PANEL); frame(l, t, r, b, dp(12), 1, LINE); hit(l, t, r, b, "box", null, null).cursor(Cursor.DEFAULT_CURSOR);
        text(ask.title, l + dp(20), t + dp(28), dp(16), TEXT, 0, medium);
        rect(l + dp(20), t + dp(50), r - dp(20), t + dp(94), dp(7), BG); frame(l + dp(20), t + dp(50), r - dp(20), t + dp(94), dp(7), dp(1.5f), AMBER);
        String s = ask.s.toString(); float sz = dp(18), max = bw - dp(68); while (width(s, sz, regular) > max) s = s.substring(1); float tw = width(s, sz, regular), x = l + dp(32), cy = t + dp(72);
        if (ask.fresh) rect(x - dp(2), cy - dp(12), x + tw + dp(2), cy + dp(12), 0, 0x66FFB454);
        text(s, x, cy, sz, TEXT, 0, regular); if (System.currentTimeMillis() / 500 % 2 == 0) line(x + tw + dp(2), cy - dp(11), x + tw + dp(2), cy + dp(11), dp(1.5f), AMBER);
        button(r - dp(110), b - dp(58), r - dp(20), b - dp(20), "OK", true, this::answer); button(r - dp(208), b - dp(58), r - dp(118), b - dp(20), "Cancel", false, () -> ask = null);
    }

    // ============================ input =====================================

    private Hit active; private float dx, dy;

    private Hit at(float x, float y) { for (int i = hits.size() - 1; i >= 0; i--) { Hit q = hits.get(i); if (q.r.contains(x, y) && (!q.inBody || bodyR.contains(x, y))) return q; } return null; }

    /** phase: 0 down, 1 move, 2 up, 3 cancel. */
    void touch(float x, float y, int phase) {
        if (phase == 0) { active = at(x, y); dx = x; dy = y; if (active != null) { pressed = active.label; if (active.drag != null) active.drag.at(x, y, 0); } return; }
        if (active == null) return;
        if (phase == 1) { if (active.drag != null) active.drag.at(x, y, 1); return; }
        Hit q = active; active = null; pressed = null;
        if (q.drag != null) q.drag.at(x, y, phase); else if (phase == 2 && q.tap != null && q.r.contains(x, y)) q.tap.run();
    }

    /** Returns the mouse cursor to show. */
    int hover(float x, float y) {
        Hit q = active != null ? active : at(x, y); hover = q == null ? null : q.label;
        boolean over = q != null && (q.label.equals("pan") || q.label.startsWith("edge")) && active == null; pan.mx = over ? x : -1; pan.my = y;
        return q == null ? Cursor.DEFAULT_CURSOR : q.cursor;
    }

    private double wheelAcc;
    void wheel(float x, float y, double turns, boolean ctrl, boolean sh) {
        if (ask != null) return;
        if (bodyR.contains(x, y)) { scroll = Math.max(0, Math.min(maxScroll, scroll + (float) turns * dp(60))); return; }
        shift = sh; wheelAcc -= turns; int n = (int) wheelAcc; if (n == 0) return; wheelAcc -= n; // touchpads send fractions
        Hit q = at(x, y); if (q == null) return;
        if (ctrl && pan.r > 0 && x < pan.r) { pan.zoom(pan.viewHz * Math.pow(1.35, -n)); return; }
        if (q.wheel != null) q.wheel.accept(n); else if (q.label.startsWith("z")) wheelTune(n);
    }

    private boolean space;
    void keyTyped(char c) {
        if (ask != null) { if (c >= 32 && c != 127) { if (ask.fresh) { ask.s.setLength(0); ask.fresh = false; } if (ask.s.length() < 200) ask.s.append(c); } return; }
        if (c >= '0' && c <= '9') askFreq(String.valueOf(c));
        else if (c == '+' || c == '=') pan.zoom(pan.viewHz / 1.5); else if (c == '-' || c == '_') pan.zoom(pan.viewHz * 1.5);
    }

    void keyDown(int k, boolean ctrl, boolean sh) {
        if (ask != null) {
            if (k == KeyEvent.VK_ESCAPE) ask = null; else if (k == KeyEvent.VK_ENTER) answer();
            else if (k == KeyEvent.VK_BACK_SPACE) { if (ask.fresh) ask.s.setLength(0); else if (ask.s.length() > 0) ask.s.setLength(ask.s.length() - 1); ask.fresh = false; }
            else if (k == KeyEvent.VK_LEFT || k == KeyEvent.VK_RIGHT || k == KeyEvent.VK_END) ask.fresh = false;
            else if (ctrl && k == KeyEvent.VK_A) ask.fresh = true;
            else if (ctrl && k == KeyEvent.VK_V) try { String s = ((String) Toolkit.getDefaultToolkit().getSystemClipboard().getData(java.awt.datatransfer.DataFlavor.stringFlavor)).replaceAll("[\\r\\n\\t]+", " ").trim(); if (ask.fresh) ask.s.setLength(0); ask.fresh = false; ask.s.append(s, 0, Math.min(200, s.length())); } catch (Exception ignored) { }
            return;
        }
        switch (k) {
            case KeyEvent.VK_SPACE: if (!space) { space = true; pttTouch(0); } break;
            case KeyEvent.VK_ESCAPE: if (e.transmitting) { latched = pttDown = false; e.forceRx("Transmit stopped"); } else e.stopSeek(); break;
            case KeyEvent.VK_LEFT: if (ctrl) seek(-1); else { e.stopSeek(); e.stepBy(-1, sh ? e.step * 10L : e.step); } break;
            case KeyEvent.VK_RIGHT: if (ctrl) seek(1); else { e.stopSeek(); e.stepBy(1, sh ? e.step * 10L : e.step); } break;
            case KeyEvent.VK_DOWN: e.stopSeek(); e.stepBy(-1, e.step * 10L); break;
            case KeyEvent.VK_UP: e.stopSeek(); e.stepBy(1, e.step * 10L); break;
            case KeyEvent.VK_PAGE_UP: band(1); break;
            case KeyEvent.VK_PAGE_DOWN: band(-1); break;
            case KeyEvent.VK_F1: case KeyEvent.VK_F2: case KeyEvent.VK_F3: if (e.mode.cw()) memo(k - KeyEvent.VK_F1); else message("Switch to CW first"); break;
            case KeyEvent.VK_F11: app.fullScreen(); break;
            case KeyEvent.VK_M: if (!ctrl) e.setMuted(!e.muted); break;
            case KeyEvent.VK_N: if (!ctrl) { e.nr = (e.nr + 1) % 4; e.apply(); message("Noise reduction " + new String[]{"off", "light", "medium", "strong"}[e.nr]); } break;
            case KeyEvent.VK_F: if (!ctrl) { askFreq(); swallow = true; } break;
            case KeyEvent.VK_S: if (ctrl) saveMem(); break;
            default: break;
        }
    }
    /** The F that opened the prompt must not be typed into it. */
    boolean swallow;
    void keyUp(int k) { if (k == KeyEvent.VK_SPACE && space) { space = false; pttTouch(2); } }

    private void band(int dir) { // ham bands in order of frequency
        BandPlan.Band to = null;
        for (BandPlan.Band b : BandPlan.BANDS) if (b.ham) { if (dir > 0 && b.lo > e.vfoA && (to == null || b.lo < to.lo)) to = b; if (dir < 0 && b.hi < e.vfoA && (to == null || b.hi > to.hi)) to = b; }
        if (to != null) e.goBand(to);
    }

    /** Releases anything held down, for example when the window loses focus. */
    void cancel() { touch(0, 0, 3); repOn = false; space = false; if (pttDown) { pttDown = false; if (e.mode.cw()) e.cwKey(false); else e.ptt(false); } }
}
