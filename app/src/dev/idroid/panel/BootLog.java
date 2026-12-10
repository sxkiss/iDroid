// SPDX-License-Identifier: GPL-3.0-or-later

package dev.idroid.panel;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Debug builds: boot logs mirrored to the app's external files directory,
 * /storage/emulated/0/Android/data/dev.idroid.panel/files/ so they are reachable
 * without adb (a file manager sees them; no permission is needed for this path).
 * boot.log carries the app's own boot story; ikernel.log is ikernel's output
 * (a mirror of files/ikernel.log, read as it grows); gpu-host.log the GPU host's.
 */
final class BootLog {
    private static final String TAG = "iDroid";

    private BootLog() { }

    /** The external files directory (null: external storage not available). */
    static File dir(Context c) {
        File d = c.getExternalFilesDir(null);
        return d != null && (d.isDirectory() || d.mkdirs()) ? d : null;
    }

    /** A line with a timestamp into boot.log in the external files directory. */
    static synchronized void line(Context c, String text) {
        File d = dir(c);
        if (d == null) return;
        String stamp = new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(new Date());
        try (OutputStream out = new FileOutputStream(new File(d, "boot.log"), true)) {
            out.write((stamp + " " + text + "\n")
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (IOException e) {
            Log.w(TAG, "boot.log: " + e);
        }
    }

    /** Copies `from` into the external files directory as `name` (best effort). */
    static void mirror(Context c, File from, String name) {
        File d = dir(c);
        if (d == null || from == null || !from.exists()) return;
        try (InputStream in = new java.io.FileInputStream(from);
             OutputStream out = new FileOutputStream(new File(d, name))) {
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
        } catch (IOException e) {
            Log.w(TAG, "cannot mirror " + name + ": " + e);
        }
    }

    /**
     * A thread that copies a growing log file into the external files directory until
     * the process it belongs to is likely gone (the file has stopped growing for a
     * while): ikernel.log as iOS boots, so its output survives even when the boot hangs.
     */
    static Thread follow(final Context c, final File from, final String name) {
        Thread t = new Thread(() -> {
            long quiet = 0, told = -1;
            while (quiet < 200) {  // 200 quiet checks (ten minutes): the writer is gone
                try {
                    long size = from.exists() ? from.length() : 0;
                    if (size != told) {
                        if (size > told) mirror(c, from, name);
                        told = size;
                        quiet = 0;
                    } else {
                        quiet++;
                    }
                    Thread.sleep(3000);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }, "bootlog-" + name);
        t.setDaemon(true);
        t.start();
        return t;
    }
}