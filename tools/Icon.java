package app.pockethl2.desktop;
import java.io.*; import javax.imageio.ImageIO;
/** Writes the Windows icon file from the same drawing the window uses. */
public class Icon { public static void main(String[] a) throws Exception {
    int[] n = {16, 20, 24, 32, 48, 64, 128, 256}; byte[][] p = new byte[n.length][]; for (int i = 0; i < n.length; i++) { var o = new ByteArrayOutputStream(); ImageIO.write(Main.icon(n[i]), "png", o); p[i] = o.toByteArray(); }
    var b = new ByteArrayOutputStream(); s(b, 0); s(b, 1); s(b, n.length); int off = 6 + 16 * n.length;
    for (int i = 0; i < n.length; i++) { b.write(n[i] & 255); b.write(n[i] & 255); s(b, 0); s(b, 1); s(b, 32); s(b, p[i].length & 65535); s(b, p[i].length >> 16); s(b, off & 65535); s(b, off >> 16); off += p[i].length; }
    for (byte[] q : p) b.write(q); try (var f = new FileOutputStream(a[0])) { b.writeTo(f); } }
    static void s(OutputStream o, int v) throws IOException { o.write(v); o.write(v >> 8); } }
