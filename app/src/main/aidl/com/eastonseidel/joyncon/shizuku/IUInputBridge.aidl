package com.eastonseidel.joyncon.shizuku;

import com.eastonseidel.joyncon.shizuku.IBridgeCallback;

interface IUInputBridge {
    void setCallback(IBridgeCallback callback);

    /** Scans /dev/input for both Joy-Cons without grabbing them; used by the remap screen's "detect raw codes" flow. */
    String scanRawDevices();

    /** Grabs whichever Joy-Con(s) are present, creates the merged /dev/uinput gamepad, and starts the read/merge loop. */
    boolean startMerge(String mappingJson);

    /** Pushes an updated mapping table to the running merge loop without restarting it. */
    void updateMapping(String mappingJson);

    /** Ungrabs all devices, destroys the virtual gamepad, stops the loop. Safe to call when not running. */
    void stopMerge();

    boolean isUinputWritable();
    boolean isEvdevReadable();

    void destroy();

    /** Live engine status JSON (grabs, uinput, profile, capture lock, lastRaw for guided setup). */
    String getStatusJson();

    /** Guided-setup capture lock. Must be re-sent at least every 10 s or it lifts by itself. */
    void setCaptureOnly(boolean on);

    /** Plain-text report of everything that decides whether the merge can work on this phone. */
    String diagnostics();

    /** The bridge's own log lines (it runs as shell, so the app can't read them itself). */
    String readLog(int lines);

    /** Clears the log buffer (shell can, the app can't). */
    void clearLog();

    /** Reads an NFC tag (and, if readData, the whole amiibo) on the right Joy-Con. Needs hidraw = root. Result JSON. */
    String nfcScan(int timeoutMs, boolean readData);

    /** Doze whitelist + background app-ops for the given package, so Android doesn't kill it. */
    String keepAlive(String packageName);

    /** Everything about the gyro chain: IMU nodes, what Android made of the virtual controller, layout files. */
    String gyroReport();
}
