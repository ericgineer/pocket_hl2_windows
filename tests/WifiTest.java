import app.pockethl2.core.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/** Runs the engine against the simulated radio through a relay that behaves like busy Wi-Fi: stalls, bursts and lost packets. */
public class WifiTest {
    static volatile boolean stall; static volatile double loss = 0.003;
    static final class Pipe extends Thread { // releases packets in order, holding everything while the link is stalled
        final LinkedBlockingQueue<DatagramPacket> q = new LinkedBlockingQueue<>(); final DatagramSocket out; final Random r = new Random(1); Pipe(DatagramSocket o) { out = o; setDaemon(true); }
        public void run() { try { while (true) { DatagramPacket p = q.take(); while (stall) Thread.sleep(1); if (r.nextDouble() > loss || p.getLength() != 1032) out.send(p); } } catch (Exception e) { } }
    }
    static class H implements Engine.Host {
        volatile long played; final List<String> msg = new CopyOnWriteArrayList<>();
        public Engine.AudioOut openAudioOut() { return new Engine.AudioOut() { long t0 = System.nanoTime(), k; public void write(double[] m, int c) { double p = 0; for (int i = 0; i < c; i++) p += Math.abs(m[i]); if (p == 0) silent++; k += c; played = k; long d = t0 + k * 1000000000L / 48000 - System.nanoTime(); if (d > 0) try { Thread.sleep(d / 1000000, (int) (d % 1000000)); } catch (InterruptedException e) { } } public void close() { } }; }
        volatile int silent;
        public Engine.AudioIn openAudioIn() { return new Engine.AudioIn() { long t0 = System.nanoTime(), k; public boolean read(double[] m, int c) { for (int i = 0; i < c; i++, k++) m[i] = 0.2 * Math.sin(2 * Math.PI * 1000 * k / 48000.); long d = t0 + k * 1000000000L / 48000 - System.nanoTime(); if (d > 0) try { Thread.sleep(d / 1000000); } catch (InterruptedException e) { } return true; } public void close() { } }; }
        public void changed() { } public void message(String s) { msg.add(s); } public void save(Map<String, String> m) { }
    }
    public static void main(String[] a) throws Exception {
        boolean ok = true;
        for (boolean deep : new boolean[]{false, true}) ok &= run(deep) || !deep;
        System.out.println(ok ? "PASS" : "FAIL"); System.exit(ok ? 0 : 1);
    }
    static boolean run(boolean deep) throws Exception {
        stall = false;
        InetAddress lo = InetAddress.getByName("127.0.0.1"), rel = InetAddress.getByName("127.0.0.2");
        Sim sim = new Sim(); sim.signals = new Sim.Sig[]{new Sim.Sig(14251000, -73, 0)}; sim.fwd = 2600; sim.rev = 200; sim.start(1024);
        DatagramSocket front = new DatagramSocket(1024, rel), back = new DatagramSocket(0, lo); front.setReceiveBufferSize(1 << 20); back.setReceiveBufferSize(1 << 20);
        final SocketAddress[] pc = {null}; Pipe up = new Pipe(back), down = new Pipe(front); up.start(); down.start();
        // Model of the radio's transmit FIFO: filled by arriving packets, drained at 48 kHz once the set delay has passed.
        final double[] fifo = {0, 0}; final long[] ft = {0}; final int[] dry = {0}, over = {0}; final int pre = (deep ? 60 : 40);
        Thread t1 = new Thread(() -> { try { while (true) { DatagramPacket p = new DatagramPacket(new byte[1100], 1100); front.receive(p); pc[0] = p.getSocketAddress(); p.setSocketAddress(new InetSocketAddress(lo, 1024)); up.q.add(p); } } catch (Exception e) { } }); t1.setDaemon(true); t1.start();
        Thread t2 = new Thread(() -> { try { while (true) { DatagramPacket p = new DatagramPacket(new byte[1100], 1100); back.receive(p); if (pc[0] == null) continue; p.setSocketAddress(pc[0]); down.q.add(p); } } catch (Exception e) { } }); t2.setDaemon(true); t2.start();
        Thread jam = new Thread(() -> { Random r = new Random(3); try { while (true) { Thread.sleep(150 + r.nextInt(500)); stall = true; Thread.sleep(8 + r.nextInt(38)); stall = false; } } catch (InterruptedException e) { } }); jam.setDaemon(true);
        H h = new H(); Engine e = new Engine(h); Map<String, String> m = new HashMap<>(); m.put("a", "14250000"); m.put("mode", "USB"); m.put("tx", "true"); m.put("autoGain", "false"); e.load(m); e.deepBuffers = deep;
        e.connect(new DatagramSocket(), rel, "relay"); Thread.sleep(2500); jam.start(); h.silent = 0; long p0 = h.played; Thread.sleep(12000); int gaps = h.silent; double sec = (h.played - p0) / 48000.0;
        e.ptt(true); while (sim.txN < 126) Thread.sleep(1); long s0 = System.nanoTime(); int n0 = sim.txN, used = 0; boolean run = false; long go = s0 + pre * 1000000L; double drained = 0;
        while (System.nanoTime() - s0 < 8_000_000_000L) { long now = System.nanoTime(); double have = sim.txN; if (now > go) { double want = (now - go) * 48e-6; double lvl = have - want + drained; if (lvl < 0) { dry[0]++; drained += -lvl; } if (lvl > 4096) { over[0]++; drained -= lvl - 4096; } } Thread.sleep(0, 500000); }
        double rate = (sim.txN - n0) / ((System.nanoTime() - s0) / 1e9); boolean on = e.transmitting; e.ptt(false); int lost = e.lostPackets; e.disconnect(); sim.stop(); front.close(); back.close(); jam.interrupt(); stall = false; Thread.sleep(300);
        System.out.printf("%-6s buffers: receive gaps %d in %.0f s, transmit gaps %d, overflows %d, transmit rate %.0f/s, lost %d, still on air %b %s%n", deep ? "Wi-Fi" : "Cable", gaps, sec, dry[0], over[0], rate, lost, on, h.msg);
        return gaps == 0 && dry[0] <= 2 && over[0] == 0 && on;
    }
}
