package app.pockethl2.desktop;
import java.net.*;
/** Prints what discovery finds on this machine. */
public class NetTest { public static void main(String[] a) throws Exception { Net n = new Net(); long t = System.currentTimeMillis(); for (var f : n.discover()) { InetAddress i = InetAddress.getByName(f.ip); try (DatagramSocket s = n.socketFor(i)) { System.out.println("found " + f.ip + " " + f.mac + " hl2=" + f.hl2() + " from " + s.getLocalAddress().getHostAddress() + " wifi=" + n.overWifi(i)); } } System.out.println((System.currentTimeMillis() - t) + " ms; " + n.explain()); } }
