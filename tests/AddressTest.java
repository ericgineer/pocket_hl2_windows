package app.pockethl2.desktop;

import app.pockethl2.core.*;
import java.net.*;
import java.util.*;

/**
 * On a link-local network Windows can report an IPv4 radio as an IPv6 address with a scope, such as
 * 0:0:0:0:0:ffff:a9fe:13dd%11. The app must treat that as 169.254.19.221 when connecting and when receiving.
 */
public class AddressTest {
    static InetAddress scoped(InetAddress v4) throws Exception { byte[] b = new byte[16]; b[10] = b[11] = -1; System.arraycopy(v4.getAddress(), 0, b, 12, 4); return Inet6Address.getByAddress(null, b, 11); }
    public static void main(String[] a) throws Exception {
        boolean ok = true; InetAddress radio = InetAddress.getByName("169.254.19.221"), odd = scoped(radio);
        System.out.println("Windows form: " + odd.getHostAddress());
        String s = Net.plain(odd).getHostAddress(); ok &= s.equals("169.254.19.221"); System.out.println("becomes:      " + s);
        // A socket that reports every sender in the odd form, in front of the simulated radio.
        Sim sim = new Sim(); sim.signals = new Sim.Sig[]{new Sim.Sig(7199000, -73, 0)}; sim.start(1024); InetAddress lo = InetAddress.getByName("127.0.0.1");
        DatagramSocket k = new DatagramSocket() { @Override public void receive(DatagramPacket p) throws java.io.IOException { super.receive(p); try { p.setAddress(scoped(p.getAddress())); } catch (Exception e) { throw new java.io.IOException(e); } } };
        Engine e = new Engine(new Engine.Host() {
            public Engine.AudioOut openAudioOut() { return new Engine.AudioOut() { public void write(double[] m, int n) { try { Thread.sleep(n / 48); } catch (InterruptedException x) { } } public void close() { } }; }
            public Engine.AudioIn openAudioIn() { return null; } public void changed() { } public void message(String m) { } public void save(Map<String, String> m) { } });
        e.apply(); e.connect(k, lo, "sim"); Thread.sleep(2500); System.out.println("link " + e.link + ", level " + Math.round(e.levelDbm) + " dBm"); ok &= e.link == Engine.Link.ON && Math.abs(e.levelDbm + 73) < 1.5;
        e.disconnect(); sim.stop(); System.out.println(ok ? "PASS" : "FAIL"); System.exit(ok ? 0 : 1);
    }
}
