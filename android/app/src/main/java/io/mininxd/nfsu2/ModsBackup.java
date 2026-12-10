package io.mininxd.nfsu2;

import java.io.*;
import java.util.*;
import java.util.zip.*;

/** Transaction-safety helpers for the game's GLOBAL database folder. */
final class ModsBackup {
    private ModsBackup() {}

    static File directory(File gameRoot) {
        File dir = new File(new File(gameRoot, "Mods"), "Backups");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IllegalStateException("Cannot create backup folder: " + dir);
        return dir;
    }

    static File create(File gameRoot) throws Exception {
        File global = new File(gameRoot, "GLOBAL");
        if (!global.isDirectory()) throw new FileNotFoundException("GLOBAL folder not found.");
        String stamp = new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
        File target = new File(directory(gameRoot), "GLOBAL-" + stamp + ".zip");
        int[] count = {0};
        long[] total = {0};
        try (ZipOutputStream out = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(target)))) {
            addTree(global, global, out, count, total);
            if (count[0] == 0) throw new IOException("GLOBAL folder contains no files.");
            return target;
        } catch (Throwable error) {
            target.delete();
            throw error;
        }
    }

    private static void addTree(File root, File current, ZipOutputStream out, int[] count, long[] total) throws Exception {
        File[] children = current.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (child.isDirectory()) { addTree(root, child, out, count, total); continue; }
            if (!child.isFile()) continue;
            total[0] += child.length();
            if (total[0] > 2L * 1024 * 1024 * 1024) throw new IOException("GLOBAL folder exceeds 2 GB safety limit.");
            String path = root.toURI().relativize(child.toURI()).getPath();
            out.putNextEntry(new ZipEntry(path));
            try (InputStream in = new BufferedInputStream(new FileInputStream(child))) {
                byte[] buffer = new byte[32768]; int n;
                while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
            }
            out.closeEntry(); count[0]++;
        }
    }

    static int restore(File gameRoot, File archive) throws Exception {
        File global = new File(gameRoot, "GLOBAL");
        if (!global.isDirectory() && !global.mkdirs()) throw new IOException("Cannot create GLOBAL folder.");
        String root = global.getCanonicalPath() + File.separator;
        int count = 0; long total = 0;
        try (ZipInputStream in = new ZipInputStream(new BufferedInputStream(new FileInputStream(archive)))) {
            ZipEntry entry; byte[] buffer = new byte[32768];
            while ((entry = in.getNextEntry()) != null) {
                String name = entry.getName().replace('\\', '/');
                if (name.isEmpty() || name.startsWith("/") || name.matches("^[A-Za-z]:.*")
                        || name.equals("..") || name.startsWith("../") || name.contains("/../"))
                    throw new IOException("Unsafe path in backup: " + name);
                File output = new File(global, name);
                if (!output.getCanonicalPath().startsWith(root)) throw new IOException("Backup path escapes GLOBAL folder.");
                if (entry.isDirectory()) output.mkdirs();
                else {
                    File parent = output.getParentFile();
                    if (parent != null && !parent.mkdirs() && !parent.isDirectory()) throw new IOException("Cannot create " + parent);
                    try (OutputStream out = new BufferedOutputStream(new FileOutputStream(output))) {
                        int n;
                        while ((n = in.read(buffer)) != -1) {
                            total += n;
                            if (total > 2L * 1024 * 1024 * 1024) throw new IOException("Restore exceeds 2 GB safety limit.");
                            out.write(buffer, 0, n);
                        }
                    }
                    count++;
                }
                in.closeEntry();
            }
        }
        return count;
    }
}
