package com.termux.app;

import android.content.Context;
import android.system.Os;

import com.termux.shared.termux.TermuxConstants;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/** Copies the built-in commands (add-ons manager, language switch) into $PREFIX. */
final class TermuxExtras {

    private TermuxExtras() {}

    static void install(Context context) {
        String prefix = TermuxConstants.TERMUX_PREFIX_DIR_PATH;
        // Nothing to do until the bootstrap packages are installed.
        if (!new File(prefix, "bin/sh").exists()) return;
        try {
            copy(context, "extras/termux-addons", new File(prefix, "bin/termux-addons"), prefix);
            copy(context, "extras/termux-lang", new File(prefix, "bin/termux-lang"), prefix);
            copy(context, "extras/zz-extras.sh", new File(prefix, "etc/profile.d/zz-extras.sh"), prefix);
        } catch (Exception e) {
            // Extras are optional: never stop the terminal from starting.
        }
    }

    private static void copy(Context context, String asset, File target, String prefix) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (InputStream in = context.getAssets().open(asset)) {
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) != -1) bytes.write(buffer, 0, n);
        }
        // Android has no /bin/sh, so point the first line at the shell in $PREFIX.
        String text = bytes.toString("UTF-8").replaceFirst("^#!/bin/sh", "#!" + prefix + "/bin/sh");

        File parent = target.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) return;
        File temp = new File(target.getPath() + ".new");
        try (OutputStream out = new FileOutputStream(temp)) {
            out.write(text.getBytes("UTF-8"));
        }
        Os.chmod(temp.getPath(), 0700);
        Os.rename(temp.getPath(), target.getPath());
    }
}
