package app.pockethl2.desktop;

import app.pockethl2.core.Protocol;
import java.net.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Finds the radio on every network connection at once, and opens the socket on the connection that reaches it. */
final class Net {
    private static final class Port { InterfaceAddress a; NetworkInterface nif; boolean wifi; }
    /** Which of this PC's addresses each radio answered on. */
    private final Map<String, InetAddress> route = new ConcurrentHashMap<>();

    /** Undoes the IPv6 form, with a scope, in which Windows can report an IPv4 address on a direct cable. */
    static InetAddress plain(InetAddress a) { try { return InetAddress.getByAddress(a.getAddress()); } catch (UnknownHostException e) { return a; } }

    private static boolean wifi(NetworkInterface n) {
        String s = (n.getName() + " " + n.getDisplayName()).toLowerCase(Locale.ROOT);
        return s.startsWith("wl") || s.contains("wireless") || s.contains("wi-fi") || s.contains("wifi") || s.contains("802.11") || s.contains("wlan");
    }

    private static List<Port> ports() {
        List<Port> l = new ArrayList<>();
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) try {
                if (!n.isUp() || n.isLoopback()) continue;
                for (InterfaceAddress a : n.getInterfaceAddresses()) {
                    if (!(a.getAddress() instanceof Inet4Address)) continue;
                    Port p = new Port(); p.a = a; p.nif = n; p.wifi = wifi(n);
                    if (p.wifi) l.add(p); else l.add(0, p); // cable first
                }
            } catch (SocketException ignored) { }
        } catch (Exception ignored) { }
        return l;
    }

    private static DatagramSocket open(InetAddress local) throws Exception {
        DatagramSocket s = new DatagramSocket(new InetSocketAddress(local, 0));
        s.setReceiveBufferSize(1 << 20);
        return s;
    }

    DatagramSocket socketFor(InetAddress ip) throws Exception {
        InetAddress a = route.get(ip.getHostAddress());
        if (a != null) try { return open(a); } catch (Exception gone) { route.remove(ip.getHostAddress()); }
        for (Port p : ports()) if (same(p.a.getAddress().getAddress(), ip.getAddress(), p.a.getNetworkPrefixLength())) return open(p.a.getAddress());
        return new DatagramSocket(); // on another network: let Windows route it
    }

    /** True when this PC reaches the address through its own Wi-Fi adapter. */
    boolean overWifi(InetAddress ip) {
        try {
            InetAddress a = route.get(ip.getHostAddress());
            if (a == null) try (DatagramSocket s = new DatagramSocket()) { s.connect(ip, Protocol.PORT); a = s.getLocalAddress(); }
            NetworkInterface n = NetworkInterface.getByInetAddress(a);
            return n != null && wifi(n);
        } catch (Exception e) { return false; }
    }

    static boolean same(byte[] a, byte[] b, int bits) {
        if (a.length != b.length) return false;
        for (int i = 0; i < bits; i++) if (((a[i / 8] ^ b[i / 8]) & (0x80 >> (i % 8))) != 0) return false;
        return true;
    }

    List<Protocol.Found> discover() {
        Map<String, Protocol.Found> hit = new LinkedHashMap<>(); Map<String, Integer> rank = new HashMap<>();
        List<Thread> work = new ArrayList<>(); List<Port> ports = ports();
        for (int i = 0; i < ports.size(); i++) {
            final Port p = ports.get(i); final int order = i;
            Thread t = new Thread(() -> probe(p, order, hit, rank), "find-" + i); t.setDaemon(true); t.start(); work.add(t);
        }
        for (Thread t : work) try { t.join(4000); } catch (InterruptedException e) { break; }
        synchronized (hit) { return new ArrayList<>(hit.values()); }
    }

    private void probe(Port p, int order, Map<String, Protocol.Found> hit, Map<String, Integer> rank) {
        byte[] q = Protocol.discovery();
        try (DatagramSocket s = open(p.a.getAddress())) {
            s.setBroadcast(true); s.setSoTimeout(150);
            List<InetAddress> to = new ArrayList<>();
            if (p.a.getBroadcast() != null) to.add(p.a.getBroadcast());
            to.add(InetAddress.getByAddress(new byte[]{-1, -1, -1, -1}));
            byte[] b = new byte[256];
            long end = System.currentTimeMillis() + 1600, next = 0;
            while (System.currentTimeMillis() < end) {
                if (System.currentTimeMillis() > next) {
                    next = System.currentTimeMillis() + 400;
                    for (InetAddress a : to) try { s.send(new DatagramPacket(q, q.length, a, Protocol.PORT)); } catch (Exception ignored) { }
                }
                DatagramPacket d = new DatagramPacket(b, b.length);
                try { s.receive(d); } catch (SocketTimeoutException e) { continue; }
                Protocol.Found f = Protocol.parseDiscovery(b, d.getLength());
                if (f == null) continue;
                f.ip = plain(d.getAddress()).getHostAddress();
                synchronized (hit) {
                    if (rank.getOrDefault(f.mac, 999) < order) continue; // already found over a better connection
                    rank.put(f.mac, order); hit.put(f.mac, f); route.put(f.ip, p.a.getAddress());
                }
            }
        } catch (Exception ignored) { }
    }

    /** Says what is wrong in terms of what the user can do about it. */
    String explain() {
        boolean direct = false, lan = false;
        for (Port p : ports()) { if (p.a.getAddress().isLinkLocalAddress()) direct |= !p.wifi; else lan = true; }
        if (direct) return "No radio answered yet. With a cable straight to the radio, both ends can take up to a minute after power-up to settle on an address. Wait, then search again.";
        if (lan) return "No radio answered. Check that the radio is powered and its network cable goes to the same router as this PC, not a guest network. If the router was restarted, turn the radio off and on so it asks for a new address.";
        return "This PC has no network connection. Plug in the network cable or join your Wi-Fi, then search again.";
    }
}
