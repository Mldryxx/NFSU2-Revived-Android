package io.mininxd.nfsu2;

import android.os.ParcelFileDescriptor;

import me.zhanghai.android.libarchive.Archive;
import me.zhanghai.android.libarchive.ArchiveEntry;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

final class ModArchiveReader {
    private static final int MAX_ENTRIES = 100_000;
    private static final long MAX_EXPANDED_BYTES = 1024L * 1024L * 1024L;
    private static final long BLOCK_SIZE = 64L * 1024L;

    static final class EntryFile {
        final String path;
        final File file;

        EntryFile(String path, File file) {
            this.path = path;
            this.file = file;
        }
    }

    static final class ExtractedArchive {
        final Map<String, EntryFile> files;
        final int entryCount;

        ExtractedArchive(Map<String, EntryFile> files, int entryCount) {
            this.files = files;
            this.entryCount = entryCount;
        }
    }

    private ModArchiveReader() {}

    static ExtractedArchive extract(File archiveFile, File destination) throws Exception {
        if (!destination.isDirectory() && !destination.mkdirs())
            throw new IOException("Cannot create archive inspection folder.");
        String rootPath = destination.getCanonicalPath() + File.separator;
        Map<String, EntryFile> files = new LinkedHashMap<>();
        long archive = Archive.readNew();
        boolean opened = false;
        int entryCount = 0;
        long expandedBytes = 0;

        try (ParcelFileDescriptor input = ParcelFileDescriptor.open(
                archiveFile, ParcelFileDescriptor.MODE_READ_ONLY)) {
            Archive.setCharset(archive, StandardCharsets.UTF_8.name().getBytes(StandardCharsets.UTF_8));
            Archive.readSupportFilterAll(archive);
            Archive.readSupportFormatAll(archive);
            Archive.readOpenFd(archive, input.getFd(), BLOCK_SIZE);
            opened = true;

            long entry = Archive.readNextHeader(archive);
            while (entry != 0) {
                if (++entryCount > MAX_ENTRIES)
                    throw new IOException("Archive contains too many entries.");

                int fileType = ArchiveEntry.filetype(entry);
                if (fileType != ArchiveEntry.AE_IFREG || ArchiveEntry.hardlinkIsSet(entry)) {
                    Archive.readDataSkip(archive);
                    entry = Archive.readNextHeader(archive);
                    continue;
                }

                String rawPath = ArchiveEntry.pathnameUtf8(entry);
                if (rawPath == null) {
                    byte[] pathBytes = ArchiveEntry.pathname(entry);
                    rawPath = pathBytes == null ? null
                            : new String(pathBytes, StandardCharsets.UTF_8);
                }
                String relativePath = safeRelativePath(rawPath);

                long declaredSize = ArchiveEntry.size(entry);
                if (!ArchiveEntry.sizeIsSet(entry) || declaredSize < 0
                        || declaredSize > MAX_EXPANDED_BYTES - expandedBytes)
                    throw new IOException("Archive exceeds the 1 GB expanded-size limit.");

                String key = relativePath.toLowerCase(Locale.ROOT);
                if (files.containsKey(key))
                    throw new IOException("Archive contains duplicate paths: " + relativePath);

                File output = new File(destination, relativePath);
                if (!output.getCanonicalPath().startsWith(rootPath))
                    throw new IOException("Archive path escapes the inspection folder.");
                File parent = output.getParentFile();
                if (parent != null && !parent.isDirectory() && !parent.mkdirs())
                    throw new IOException("Cannot create archive path: " + relativePath);

                try (ParcelFileDescriptor target = ParcelFileDescriptor.open(output,
                        ParcelFileDescriptor.MODE_CREATE | ParcelFileDescriptor.MODE_TRUNCATE
                                | ParcelFileDescriptor.MODE_WRITE_ONLY)) {
                    Archive.readDataIntoFd(archive, target.getFd());
                }
                long actualSize = output.length();
                if (actualSize != declaredSize)
                    throw new IOException("Archive entry size mismatch: " + relativePath);
                if (actualSize > MAX_EXPANDED_BYTES - expandedBytes)
                    throw new IOException("Archive exceeds the 1 GB expanded-size limit.");
                expandedBytes += actualSize;
                files.put(key, new EntryFile(relativePath, output));
                entry = Archive.readNextHeader(archive);
            }
        } finally {
            try {
                if (opened) Archive.readClose(archive);
            } finally {
                Archive.readFree(archive);
            }
        }
        return new ExtractedArchive(files, entryCount);
    }

    static void deleteTree(File file) throws IOException {
        if (file == null || !file.exists()) return;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children == null) throw new IOException("Cannot read temporary folder: " + file);
            for (File child : children) deleteTree(child);
        }
        if (!file.delete() && file.exists())
            throw new IOException("Cannot remove temporary file: " + file);
    }

    private static String safeRelativePath(String value) throws IOException {
        if (value == null) throw new IOException("Archive contains an entry without a path.");
        String path = value.replace('\\', '/');
        while (path.startsWith("./")) path = path.substring(2);
        if (path.isEmpty() || path.startsWith("/") || path.matches("^[A-Za-z]:.*"))
            throw new IOException("Archive contains an unsafe path: " + value);

        StringBuilder normalized = new StringBuilder();
        for (String part : path.split("/")) {
            if (part.isEmpty() || part.equals(".")) continue;
            if (part.equals("..") || part.indexOf('\0') >= 0)
                throw new IOException("Archive contains an unsafe path: " + value);
            if (normalized.length() > 0) normalized.append(File.separatorChar);
            normalized.append(part);
        }
        if (normalized.length() == 0)
            throw new IOException("Archive contains an empty path.");
        return normalized.toString();
    }
}
