package app.pockethl2.desktop;

/** Windows services provided by the launcher. They do nothing when the jar is run on its own. */
final class Sys {
    private static native void awake0(boolean on);
    /** Keeps the PC from going to sleep while a radio is running. */
    static void awake(boolean on) { try { awake0(on); } catch (UnsatisfiedLinkError ignored) { } }
}
