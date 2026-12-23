package app.pockethl2.desktop;

import app.pockethl2.core.Engine;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javax.sound.sampled.*;

/** Speaker and microphone at 48 kHz. An empty device name means the Windows default. */
final class Audio {
    private static AudioFormat fmt(int ch) { return new AudioFormat(48000, 16, ch, true, false); }

    static List<String> devices(boolean out) {
        List<String> l = new ArrayList<>();
        for (Mixer.Info m : AudioSystem.getMixerInfo()) try {
            if (m.getName().startsWith("Primary Sound") || m.getName().startsWith("Port ")) continue; // the default, listed separately
            Line.Info k = new Line.Info(out ? SourceDataLine.class : TargetDataLine.class);
            if (AudioSystem.getMixer(m).isLineSupported(k) && !l.contains(m.getName())) l.add(m.getName());
        } catch (RuntimeException ignored) { }
        return l;
    }

    private static Mixer.Info find(String name, boolean out) {
        if (name.isEmpty()) return null;
        for (Mixer.Info m : AudioSystem.getMixerInfo()) if (m.getName().equals(name)) try { if (AudioSystem.getMixer(m).isLineSupported(new Line.Info(out ? SourceDataLine.class : TargetDataLine.class))) return m; } catch (RuntimeException ignored) { }
        return null;
    }

    /** Keeps playing through unplugged devices and device changes; never stops the radio because of a sound problem. */
    static final class Out implements Engine.AudioOut {
        private static final int BUF = 3840 * 4; // 80 ms
        private final Main app; private final Consumer<String> say; private SourceDataLine t; private String name; private byte[] b = new byte[0]; private long retry; private boolean told;
        Out(Main app, Consumer<String> say) { this.app = app; this.say = say; }

        private void open() {
            name = app.speaker;
            try {
                Mixer.Info m = find(name, true);
                if (m == null && !name.isEmpty() && !told) { told = true; say.accept("Speaker not found, using the Windows default"); }
                t = m == null ? AudioSystem.getSourceDataLine(fmt(2)) : AudioSystem.getSourceDataLine(fmt(2), m);
                t.open(fmt(2), BUF); t.start();
            } catch (Exception e) {
                t = null; retry = System.currentTimeMillis() + 2000;
                if (!told) { told = true; say.accept("No working speaker. Check Setup, Sound devices"); }
            }
        }
        private void drop() { SourceDataLine x = t; t = null; if (x != null) shut(x); }

        @Override public void write(double[] m, int n) {
            if (!app.speaker.equals(name)) { drop(); told = false; retry = 0; }
            if (t == null && System.currentTimeMillis() >= retry) open();
            if (t == null) { nap(n / 48); return; }
            if (b.length < n * 4) b = new byte[n * 4];
            for (int i = 0; i < n; i++) { int v = (int) Math.max(-32767, Math.min(32767, m[i] * 32767)); b[4 * i] = b[4 * i + 2] = (byte) v; b[4 * i + 1] = b[4 * i + 3] = (byte) (v >> 8); }
            long t0 = System.currentTimeMillis();
            while (t.available() < n * 4) { if (System.currentTimeMillis() - t0 > 700) { drop(); retry = 0; return; } nap(2); } // stalled: the device went away
            t.write(b, 0, n * 4);
        }
        @Override public void close() { drop(); }
    }

    /**
     * Blocking reads run on their own thread, with a timeout on this side: Java can report nothing available until the
     * first read, and a read never returns once a microphone has been unplugged.
     */
    static final class In implements Engine.AudioIn {
        private static final int CHUNK = 240;
        private final TargetDataLine r; private final int ch; private final java.util.concurrent.ArrayBlockingQueue<double[]> q = new java.util.concurrent.ArrayBlockingQueue<>(40);
        private volatile boolean open = true; private double[] cur; // the first audio can take a while, for example from a Bluetooth headset
        private int pos;
        private In(TargetDataLine r, int ch) { this.r = r; this.ch = ch; Thread t = new Thread(this::pump, "mic-read"); t.setDaemon(true); t.setPriority(Thread.MAX_PRIORITY); t.start(); }

        static In open(String name) {
            Mixer.Info m = find(name, false);
            if (m == null && !name.isEmpty()) return null; // never fall back to a different live microphone
            for (int ch = 1; ch <= 2; ch++) {
                TargetDataLine r = null;
                try { r = m == null ? AudioSystem.getTargetDataLine(fmt(ch)) : AudioSystem.getTargetDataLine(fmt(ch), m); r.open(fmt(ch), 4800 * 2 * ch); r.start(); return new In(r, ch); }
                catch (Exception e) { if (r != null) shut(r); }
            }
            return null;
        }
        private void pump() {
            byte[] b = new byte[CHUNK * 2 * ch];
            while (open) {
                int have = 0;
                while (open && have < b.length) { // reads can come back short just after starting
                    int n; try { n = r.read(b, have, b.length - have); } catch (RuntimeException e) { return; }
                    if (n <= 0) nap(2); else have += n;
                }
                if (have < b.length) return;
                double[] m = new double[CHUNK];
                for (int i = 0; i < CHUNK; i++) { double v = 0; for (int c = 0; c < ch; c++) { int o = (i * ch + c) * 2; v += (short) (b[o] & 255 | b[o + 1] << 8); } m[i] = v / ch / 32768.0; }
                if (!q.offer(m)) { q.poll(); q.offer(m); }
            }
        }
        @Override public boolean read(double[] m, int n) {
            for (int i = 0; i < n; i++) {
                if (cur == null || pos == CHUNK) { try { cur = q.poll(cur == null ? 4000 : 1500, java.util.concurrent.TimeUnit.MILLISECONDS); } catch (InterruptedException e) { return false; } pos = 0; if (cur == null) return false; }
                m[i] = cur[pos++];
            }
            return true;
        }
        @Override public void close() { open = false; shut(r); }
    }

    /** Stopping a sound device that has just been unplugged can hang, so it is done on the side. */
    private static void shut(DataLine l) { Thread t = new Thread(() -> { try { l.stop(); l.close(); } catch (RuntimeException ignored) { } }, "sound-close"); t.setDaemon(true); t.start(); try { t.join(300); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }
    private static void nap(int ms) { try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }
}
