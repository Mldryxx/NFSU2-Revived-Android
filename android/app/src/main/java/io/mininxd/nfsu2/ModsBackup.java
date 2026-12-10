package io.mininxd.nfsu2;

import java.io.*;
import java.util.*;
import java.util.zip.*;

/** Snapshot helpers for the files touched by NFSU2 add-on car installation. */
final class ModsBackup {
    private static final long MAX_BYTES = 4L * 1024L * 1024L * 1024L;
    private static final String MARKER = "__NFSU2_MODS_BACKUP_V2__.txt";
    private static final String[] ROOTS = {"GLOBAL", "FRONTEND", "LANGUAGES", "CARS", "scripts/UnlimiterData"};

    private ModsBackup() {}

    static File directory(File gameRoot) {
        File dir = new File(new File(gameRoot, "Mods"), "Backups");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IllegalStateException("Cannot create backup folder: " + dir);
        return dir;
    }

    static File create(File gameRoot) throws Exception {
        if (gameRoot == null || !gameRoot.isDirectory()) throw new FileNotFoundException("Game folder not found.");
        requireDatabase(gameRoot, "GLOBAL", "GLOBALB.LZC", "GLOBALB.BUN");
        requireDatabase(gameRoot, "FRONTEND", "FRONTB.LZC", "FRONTB.BUN");
        requireDatabase(gameRoot, "LANGUAGES", "ENGLISH.BIN");

        String stamp = new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
        File target = new File(directory(gameRoot), "ADDON-" + stamp + ".zip");
        int[] count = {0};
        long[] total = {0};
        try (ZipOutputStream out = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(target)))) {
            out.putNextEntry(new ZipEntry(MARKER));
            out.write("NFSU2 Add-On backup v2\\nGLOBAL + FRONTEND + LANGUAGES + CARS + scripts/UnlimiterData\\n".getBytes("UTF-8"));
            out.closeEntry();
            for (String relative : ROOTS) {
                File root = new File(gameRoot, relative);
                if (root.isDirectory()) addTree(gameRoot, root, out, count, total);
            }
            if (count[0] < 3) throw new IOException("Required game database files were not backed up.");
            return target;
        } catch (Exception error) {
            target.delete();
            throw error;
        }
    }

    private static void requireDatabase(File gameRoot, String folder, String... names) throws IOException {
        File[] files = new File(gameRoot, folder).listFiles();
        if (files == null) throw new FileNotFoundException(folder + " folder not found.");
        for (File file : files) {
            if (!file.isFile()) continue;
            for (String name : names) if (file.getName().equalsIgnoreCase(name)) return;
        }
        throw new FileNotFoundException(folder + "/" + String.join(" or ", names) + " not found.");
    }
    private static void addTree(File gameRoot, File current, ZipOutputStream out, int[] count, long[] total) throws Exception {
        File[] children = current.listFiles();
        if (children == null) throw new IOException("Cannot read folder: " + current);
        for (File child : children) {
            if (child.isDirectory()) addTree(gameRoot, child, out, count, total);
            else if (child.isFile()) {
                total[0] += child.length();
                if (total[0] > MAX_BYTES) throw new IOException("Backup data exceeds 4 GB safety limit.");
                String path = child.getCanonicalPath().substring(gameRoot.getCanonicalPath().length() + 1).replace(File.separatorChar, '/');
                if (path.isEmpty() || path.startsWith("../")) throw new IOException("Invalid game path: " + path);
                out.putNextEntry(new ZipEntry(path));
                try (InputStream in = new BufferedInputStream(new FileInputStream(child))) {
                    byte[] buffer = new byte[32768]; int n;
                    while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
                }
                out.closeEntry();
                count[0]++;
            }
        }
    }

    static int restore(File gameRoot, File archive) throws Exception {
        if (gameRoot == null || !gameRoot.isDirectory()) throw new FileNotFoundException("Game folder not found.");
        if (archive == null || !archive.isFile()) throw new FileNotFoundException("Backup archive not found.");
        boolean version2;
        try (ZipFile zip = new ZipFile(archive)) { version2 = zip.getEntry(MARKER) != null; }

        File stage = new File(new File(gameRoot, "Mods"), "RestoreStage-" + System.currentTimeMillis());
        File payload = new File(stage, "payload");
        File rollback = new File(stage, "rollback");
        if (!payload.mkdirs()) throw new IOException("Cannot create restore staging folder.");
        String rootPath = gameRoot.getCanonicalPath() + File.separator;
        Set<String> seen = new HashSet<>();
        long total = 0;
        int entries = 0;

        try {
            // Phase 1: validate and extract the complete archive away from live game files.
            try (ZipInputStream in = new ZipInputStream(new BufferedInputStream(new FileInputStream(archive)))) {
                ZipEntry entry;
                byte[] buffer = new byte[32768];
                while ((entry = in.getNextEntry()) != null) {
                    if (++entries > 100000) throw new IOException("Backup contains too many entries.");
                    String name = entry.getName().replace('\\', '/');
                    if (name.equals(MARKER)) { in.closeEntry(); continue; }
                    if (name.isEmpty() || name.startsWith("/") || name.matches("^[A-Za-z]:.*")
                            || name.equals("..") || name.startsWith("../") || name.contains("/../"))
                        throw new IOException("Unsafe path in backup: " + name);
                    String relative = version2 ? name : "GLOBAL/" + name;
                    if (!isAllowedBackupPath(relative))
                        throw new IOException("Path is outside the supported NFSU2 backup scope: " + relative);
                    File staged = new File(payload, relative);
                    if (!staged.getCanonicalPath().startsWith(payload.getCanonicalPath() + File.separator))
                        throw new IOException("Backup path escapes staging folder.");
                    if (!seen.add(relative)) throw new IOException("Duplicate backup path: " + relative);
                    if (entry.isDirectory()) {
                        if (!staged.isDirectory() && !staged.mkdirs()) throw new IOException("Cannot create " + staged);
                    } else {
                        File parent = staged.getParentFile();
                        if (parent != null && !parent.mkdirs() && !parent.isDirectory())
                            throw new IOException("Cannot create " + parent);
                        try (OutputStream out = new BufferedOutputStream(new FileOutputStream(staged))) {
                            int n;
                            while ((n = in.read(buffer)) != -1) {
                                total += n;
                                if (total > MAX_BYTES) throw new IOException("Restore exceeds 4 GB safety limit.");
                                out.write(buffer, 0, n);
                            }
                        }
                    }
                    in.closeEntry();
                }
            }

            List<File> stagedFiles = new ArrayList<>();
            collectFiles(payload, payload, stagedFiles);
            if (stagedFiles.isEmpty()) throw new IOException("Backup contains no files.");
            if (!rollback.mkdirs()) throw new IOException("Cannot create rollback folder.");

            // Phase 2: snapshot all destinations, then apply. Any failure restores every touched file.
            List<File> committed = new ArrayList<>();
            try {
                for (File staged : stagedFiles) {
                    String relative = staged.getCanonicalPath().substring(payload.getCanonicalPath().length() + 1).replace(File.separatorChar, '/');
                    File destination = new File(gameRoot, relative);
                    if (!destination.getCanonicalPath().startsWith(rootPath))
                        throw new IOException("Backup path escapes game folder.");
                    File saved = new File(rollback, relative);
                    if (destination.exists()) {
                        File parent = saved.getParentFile();
                        if (parent != null && !parent.mkdirs() && !parent.isDirectory())
                            throw new IOException("Cannot create rollback path.");
                        copyFile(destination, saved);
                    }
                    File parent = destination.getParentFile();
                    if (parent != null && !parent.mkdirs() && !parent.isDirectory())
                        throw new IOException("Cannot create " + parent);
                    committed.add(destination);
                    copyFile(staged, destination);
                }
            } catch (Exception failure) {
                Collections.reverse(committed);
                for (File destination : committed) {
                    String relative = destination.getCanonicalPath().substring(gameRoot.getCanonicalPath().length() + 1).replace(File.separatorChar, '/');
                    File saved = new File(rollback, relative);
                    if (saved.isFile()) copyFile(saved, destination);
                    else destination.delete();
                }
                throw new IOException("Restore failed; previous files were rolled back: " + failure.getMessage(), failure);
            }
            return stagedFiles.size();
        } finally {
            deleteTree(stage);
        }
    }

    private static boolean isAllowedBackupPath(String relative) {
        String normalized = relative.replace('\\\\', '/');
        for (String root : ROOTS) {
            if (normalized.equalsIgnoreCase(root) || normalized.regionMatches(true, 0, root + "/", 0, root.length() + 1))
                return true;
        }
        return false;
    }

    private static void collectFiles(File root, File current, List<File> out) throws IOException {
        File[] children = current.listFiles();
        if (children == null) throw new IOException("Cannot read staging folder: " + current);
        for (File child : children) {
            if (child.isDirectory()) collectFiles(root, child, out);
            else if (child.isFile()) out.add(child);
        }
    }

    private static void copyFile(File source, File destination) throws IOException {
        try (InputStream in = new BufferedInputStream(new FileInputStream(source));
             OutputStream out = new BufferedOutputStream(new FileOutputStream(destination))) {
            byte[] buffer = new byte[32768]; int n;
            while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
        }
    }

    private static void deleteTree(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteTree(child);
        file.delete();
    }

}
