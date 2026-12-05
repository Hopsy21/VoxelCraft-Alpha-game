package cz.voxelsoftworks.vcstudio;

/** The studio engine (C++, core/), through JNI. */
final class Core {
    static {
        System.loadLibrary("vcstudio");
    }

    private Core() {}

    /** Creates a new starter project in dir. Returns "" or an error. */
    static native String create(String dir, String namespace, String name);

    /** Problems, one per line: "E where: message" or "W where: message". Empty = all good. */
    static native String check(String dir);

    /** Validates and packs the project into a .vcaddon file. Returns "" or an error. */
    static native String build(String dir, String file);
}
