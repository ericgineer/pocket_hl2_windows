package app.pockethl2.desktop;

import app.pockethl2.core.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import javax.swing.*;

/** Owns the window, the radio engine and the saved settings. */
public final class Main implements Engine.Host {
    static final String VERSION = "1.0.1";

    final Engine engine; final Net net = new Net(); final DesktopUi ui; final JFrame win = new JFrame("Pocket HL2");
    volatile String speaker = "", microphone = "", address = ""; volatile boolean wifi, testing; volatile double micDb = -90;
    boolean auto = true; int buffering; // 0 automatic, 1 cable, 2 Wi-Fi
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "worker"); t.setDaemon(true); return t; });
    private final Properties prefs = new Properties(); private final Path dir, file; private Sim sim; private boolean awake; private int scans; private Rectangle normal; private boolean full;

    public static void main(String[] a) {
        System.setProperty("java.net.preferIPv4Stack", "true"); // the radio speaks only IPv4; must be set before any networking
        Path dir = folder();
        Thread.setDefaultUncaughtExceptionHandler((t, x) -> log(dir, t, x));
        EventQueue.invokeLater(() -> new Main(dir, Arrays.asList(a)));
    }

    private static Path folder() {
        String s = System.getProperty("pockethl2.data"), b = System.getenv("APPDATA");
        return s != null ? Paths.get(s) : b != null ? Paths.get(b, "PocketHL2") : Paths.get(System.getProperty("user.home"), ".pockethl2");
    }
    private static synchronized void log(Path dir, Thread t, Throwable x) {
        try { Files.createDirectories(dir); Path f = dir.resolve("errors.txt"); if (Files.exists(f) && Files.size(f) > 300000) Files.delete(f);
            StringWriter s = new StringWriter(); x.printStackTrace(new PrintWriter(s)); Files.writeString(f, java.time.LocalDateTime.now() + " " + t.getName() + "\n" + s + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND); } catch (IOException ignored) { }
    }

    private Main(Path dir, List<String> args) {
        this.dir = dir; file = dir.resolve("settings.properties");
        try (InputStream in = Files.newInputStream(file)) { prefs.load(in); } catch (Exception ignored) { }
        engine = new Engine(this); ui = new DesktopUi(engine, this);
        Map<String, String> m = new HashMap<>(); for (String k : prefs.stringPropertyNames()) if (k.startsWith("e.")) m.put(k.substring(2), prefs.getProperty(k));
        if (m.isEmpty()) engine.apply(); else engine.load(m);
        speaker = prefs.getProperty("speaker", ""); microphone = prefs.getProperty("microphone", ""); auto = !"false".equals(prefs.getProperty("auto"));
        try { buffering = Integer.parseInt(prefs.getProperty("buffering", "0")); } catch (NumberFormatException ignored) { }
        ui.load(prefs.getProperty("ui"));
        window();
        if (args.contains("--demo")) demo(); else if (auto && prefs.containsKey("mac")) autoConnect();
    }

    // ======================== window ========================================

    private final class View extends JComponent {
        View() { setFocusable(true); setOpaque(true); setFocusTraversalKeysEnabled(false); }
        @Override protected void paintComponent(Graphics g) { Graphics2D q = (Graphics2D) g.create(); try { Main.this.ui.draw(q, getWidth(), getHeight()); } finally { q.dispose(); } }
    }

    private void window() {
        View v = new View(); win.setContentPane(v); win.setBackground(new Color(Kit.BG)); win.setIconImages(Arrays.asList(icon(16), icon(24), icon(32), icon(48), icon(64), icon(128), icon(256)));
        win.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        MouseAdapter mouse = new MouseAdapter() {
            @Override public void mousePressed(MouseEvent x) { v.requestFocusInWindow(); if (x.getButton() == 1) { ui.touch(x.getX(), x.getY(), 0); move(x); } }
            @Override public void mouseReleased(MouseEvent x) { if (x.getButton() == 1) { ui.touch(x.getX(), x.getY(), 2); move(x); } }
            @Override public void mouseDragged(MouseEvent x) { if ((x.getModifiersEx() & InputEvent.BUTTON1_DOWN_MASK) != 0) { ui.touch(x.getX(), x.getY(), 1); move(x); } }
            @Override public void mouseMoved(MouseEvent x) { move(x); }
            @Override public void mouseExited(MouseEvent x) { ui.hover(-1, -1); }
            @Override public void mouseWheelMoved(MouseWheelEvent x) { ui.wheel(x.getX(), x.getY(), x.getPreciseWheelRotation(), x.isControlDown(), x.isShiftDown()); v.repaint(); }
            private void move(MouseEvent x) { v.setCursor(Cursor.getPredefinedCursor(ui.hover(x.getX(), x.getY()))); v.repaint(); }
        };
        v.addMouseListener(mouse); v.addMouseMotionListener(mouse); v.addMouseWheelListener(mouse);
        v.addKeyListener(new KeyAdapter() {
            @Override public void keyPressed(KeyEvent x) { if (x.isAltDown()) return; ui.swallow = false; ui.keyDown(x.getKeyCode(), x.isControlDown(), x.isShiftDown()); v.repaint(); }
            @Override public void keyReleased(KeyEvent x) { ui.keyUp(x.getKeyCode()); }
            @Override public void keyTyped(KeyEvent x) { if (x.isAltDown() || x.isControlDown() && !x.isAltGraphDown()) return; if (ui.swallow) { ui.swallow = false; return; } ui.keyTyped(x.getKeyChar()); v.repaint(); }
        });
        win.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent x) { quit(); }
            @Override public void windowDeactivated(WindowEvent x) { ui.cancel(); } // releases a held talk button or key
            // Never leave the transmitter running from a window nobody can see. A hand mic on the radio is separate.
            @Override public void windowIconified(WindowEvent x) { ui.cancel(); if (engine.transmitting && !engine.status.ptt) engine.forceRx("Transmit stopped: window minimized"); }
        });
        systemEvents();
        minSize(); Rectangle r = new Rectangle(0, 0, 1360, 860); boolean placed = false;
        try { String[] s = prefs.getProperty("window", "").split(","); r = new Rectangle(Integer.parseInt(s[0]), Integer.parseInt(s[1]), Integer.parseInt(s[2]), Integer.parseInt(s[3])); placed = visible(r); } catch (RuntimeException ignored) { }
        if (!placed) { Rectangle s = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds(); r = new Rectangle(0, 0, Math.min(1360, s.width), Math.min(860, s.height)); r.x = s.x + (s.width - r.width) / 2; r.y = s.y + (s.height - r.height) / 2; }
        win.setBounds(r); normal = r; if ("true".equals(prefs.getProperty("max"))) win.setExtendedState(Frame.MAXIMIZED_BOTH);
        win.addComponentListener(new ComponentAdapter() { @Override public void componentResized(ComponentEvent x) { note(); } @Override public void componentMoved(ComponentEvent x) { note(); } private void note() { if (!full && win.getExtendedState() == Frame.NORMAL) normal = win.getBounds(); } });
        win.setVisible(true); v.requestFocusInWindow();
        new javax.swing.Timer(33, x -> { v.repaint(); boolean a = engine.running(); if (a != awake) { awake = a; Sys.awake(a); } }).start();
    }
    private static boolean visible(Rectangle r) { for (GraphicsDevice g : GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()) { Rectangle i = g.getDefaultConfiguration().getBounds().intersection(r); if (i.width > 200 && i.height > 100) return true; } return false; }
    void minSize() { Rectangle s = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds(); win.setMinimumSize(new Dimension(Math.min(s.width, (int) (1060 * ui.zoom)), Math.min(s.height, (int) (620 * ui.zoom)))); }

    void fullScreen() {
        if (engine.transmitting) return; // changing the window would briefly drop the talk button
        boolean max = win.getExtendedState() != Frame.NORMAL; full = !full; win.dispose(); win.setUndecorated(full);
        win.setExtendedState(full || wasMax ? Frame.MAXIMIZED_BOTH : Frame.NORMAL); if (full) { wasMax = max; win.setBounds(win.getGraphicsConfiguration().getBounds()); } else if (!wasMax) win.setBounds(normal);
        win.setVisible(true); win.getContentPane().requestFocusInWindow();
    }
    private boolean wasMax;

    /** Drops transmit when the PC is locked or about to sleep. */
    private void systemEvents() {
        try {
            Desktop k = Desktop.getDesktop();
            if (k.isSupported(Desktop.Action.APP_EVENT_USER_SESSION)) k.addAppEventListener(new java.awt.desktop.UserSessionListener() {
                @Override public void userSessionDeactivated(java.awt.desktop.UserSessionEvent e) { engine.forceRx("Transmit stopped: PC locked"); }
                @Override public void userSessionActivated(java.awt.desktop.UserSessionEvent e) { }
            });
            if (k.isSupported(Desktop.Action.APP_EVENT_SYSTEM_SLEEP)) k.addAppEventListener(new java.awt.desktop.SystemSleepListener() {
                @Override public void systemAboutToSleep(java.awt.desktop.SystemSleepEvent e) { engine.forceRx("Transmit stopped: PC sleeping"); }
                @Override public void systemAwoke(java.awt.desktop.SystemSleepEvent e) { }
            });
        } catch (RuntimeException ignored) { }
    }

    static BufferedImage icon(int n) {
        BufferedImage b = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB); Graphics2D g = b.createGraphics(); g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON); g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.scale(n / 80.0, n / 80.0); g.setColor(new Color(Kit.BG)); g.fill(new java.awt.geom.RoundRectangle2D.Float(1, 1, 78, 78, 20, 20)); g.translate(-14, -11);
        java.awt.geom.Path2D.Float p = new java.awt.geom.Path2D.Float(); float[] q = {22, 70, 36, 70, 41, 60, 46, 70, 49, 70, 54, 32, 59, 70, 63, 70, 68, 52, 73, 70, 86, 70}; p.moveTo(q[0], q[1]); for (int i = 2; i < q.length; i += 2) p.lineTo(q[i], q[i + 1]);
        g.setStroke(new BasicStroke(n < 40 ? 6 : 4, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)); g.setColor(new Color(Kit.AMBER)); g.draw(p); g.dispose(); return b;
    }

    void license() {
        String s; try (InputStream in = Main.class.getResourceAsStream("/COPYING")) { s = new String(in.readAllBytes(), "UTF-8"); } catch (Exception e) { s = "GNU General Public License version 3, https://www.gnu.org/licenses/gpl-3.0.html"; }
        JTextArea t = new JTextArea(s, 32, 84); t.setEditable(false); t.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12)); t.setCaretPosition(0); t.setBackground(new Color(Kit.PANEL)); t.setForeground(new Color(Kit.TEXT)); t.setMargin(new Insets(12, 12, 12, 12));
        JDialog d = new JDialog(win, "License", false); d.add(new JScrollPane(t)); d.pack(); d.setLocationRelativeTo(win); d.setVisible(true);
    }

    private void quit() {
        engine.forceRx(null); micTest(false); win.setVisible(false); store();
        Thread t = new Thread(() -> { try { engine.disconnect(); } finally { store(); Sys.awake(false); System.exit(0); } }, "quit"); t.start();
        Thread k = new Thread(() -> { try { Thread.sleep(5000); } catch (InterruptedException ignored) { } Runtime.getRuntime().halt(0); }, "quit-guard"); k.setDaemon(true); k.start();
    }

    // ======================== settings ======================================

    void save() { worker.execute(this::store); }
    private void store() {
        synchronized (prefs) {
            prefs.setProperty("ui", ui.saved()); prefs.setProperty("speaker", speaker); prefs.setProperty("microphone", microphone); prefs.setProperty("auto", "" + auto); prefs.setProperty("buffering", "" + buffering);
            Rectangle r = normal; if (r != null) prefs.setProperty("window", r.x + "," + r.y + "," + r.width + "," + r.height); prefs.setProperty("max", "" + (!full && (win.getExtendedState() & Frame.MAXIMIZED_BOTH) == Frame.MAXIMIZED_BOTH));
            try { Files.createDirectories(dir); Path t = dir.resolve("settings.tmp"); try (OutputStream o = Files.newOutputStream(t)) { prefs.store(o, "Pocket HL2"); } Files.move(t, file, StandardCopyOption.REPLACE_EXISTING); } catch (IOException e) { log(dir, Thread.currentThread(), e); }
        }
    }
    void device(boolean out, String s) { boolean t = testing; if (out) speaker = s; else { micTest(false); microphone = s; if (t) micTest(true); } save(); }

    // ======================== connecting ====================================

    private void find(java.util.function.Consumer<List<Protocol.Found>> cb) {
        final int id = ++scans; ui.scanning = true; ui.scanNote = null;
        worker.execute(() -> { List<Protocol.Found> l = net.discover(); String note = l.isEmpty() ? net.explain() : null; EventQueue.invokeLater(() -> { if (id != scans) return; ui.scanning = false; ui.found = l; ui.scanNote = note; cb.accept(l); }); });
    }
    /** The Find radio button: connects straight away when there is exactly one radio to choose. */
    void scan() { if (!ui.scanning) find(l -> { if (!engine.running() && l.size() == 1 && l.get(0).hl2() && !l.get(0).busy) connect(l.get(0)); }); }

    /** Finds the radio used last time, or the only one on the network, without any questions. */
    private void autoConnect() {
        find(l -> {
            if (engine.running()) return; String mac = prefs.getProperty("mac", ""); Protocol.Found pick = null; boolean busy = false;
            for (Protocol.Found f : l) { busy |= f.busy; if (!f.busy && f.hl2() && (pick == null || f.mac.equals(mac))) pick = f; }
            if (pick != null) connect(pick); else if (busy) ui.message("The radio is in use by another program");
        });
    }

    void connect(Protocol.Found f) {
        if (f.busy) { ui.message("The radio is in use by another program"); return; }
        synchronized (prefs) { prefs.setProperty("mac", f.mac); } open(f.ip, f.hl2() ? "Hermes Lite 2" : "openHPSDR radio");
    }
    void connectIp(String ip) { if (ip.matches("\\d{1,3}(\\.\\d{1,3}){3}")) open(ip, "Hermes Lite 2"); else ui.message("Enter an address such as 192.168.1.50"); }

    private void open(String ip, String name) {
        ui.scanNote = null;
        worker.execute(() -> {
            try {
                InetAddress a = InetAddress.getByName(ip); DatagramSocket s = net.socketFor(a);
                engine.disconnect(); stopSim(); address = ip; wifi = net.overWifi(a);
                engine.deepBuffers = buffering == 2 || buffering == 0 && wifi;
                engine.connect(s, a, name);
            } catch (Exception e) { message("Could not open " + ip); }
        });
    }
    void buffering(int i) { buffering = i; engine.deepBuffers = i == 2 || i == 0 && wifi; engine.apply(); save(); }

    void demo() {
        ++scans; ui.scanning = false; ui.scanNote = null;
        worker.execute(() -> {
            try {
                engine.disconnect(); stopSim(); wifi = false; engine.deepBuffers = buffering == 2; address = "simulated";
                Sim s = new Sim(); s.signals = Sim.demoBand(); s.fwd = 2850; s.rev = 210; s.start(Protocol.PORT); sim = s;
                engine.connect(new DatagramSocket(), InetAddress.getByName("127.0.0.1"), "Demo, no radio");
            } catch (Exception e) { message("The demo could not start"); }
        });
    }
    void disconnect() { worker.execute(() -> { engine.disconnect(); stopSim(); wifi = false; }); }
    private void stopSim() { if (sim != null) { sim.stop(); sim = null; } }

    // ======================== microphone check ==============================

    void micTest(boolean on) {
        if (on == testing) return; testing = on; if (!on) return; micDb = -90;
        Thread t = new Thread(() -> {
            Audio.In in = Audio.In.open(microphone); double[] x = new double[480]; boolean ok = in != null;
            while (ok && testing && !engine.transmitting) { ok = in.read(x, x.length); double p = 0; for (double v : x) p = Math.max(p, Math.abs(v)); micDb = Math.max(20 * Math.log10(p + 1e-5), micDb - 0.6); }
            if (in != null) in.close(); if (!ok) message(NO_MIC); testing = false;
        }, "mic-check"); t.setDaemon(true); t.start();
    }
    private static final String NO_MIC = "Microphone is not available. Check Setup, Sound devices";

    // ======================== Engine.Host ===================================

    @Override public Engine.AudioOut openAudioOut() { return new Audio.Out(this, this::message); }
    @Override public Engine.AudioIn openAudioIn() { return Audio.In.open(microphone); }
    @Override public void changed() { }
    @Override public void message(String s) { EventQueue.invokeLater(() -> ui.message(s.startsWith("Microphone is not") ? NO_MIC : s)); }
    @Override public void save(Map<String, String> m) {
        synchronized (prefs) { prefs.stringPropertyNames().stream().filter(k -> k.startsWith("e.")).forEach(prefs::remove); for (Map.Entry<String, String> x : m.entrySet()) prefs.setProperty("e." + x.getKey(), x.getValue()); }
        save();
    }
}
