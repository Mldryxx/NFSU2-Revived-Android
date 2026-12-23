package io.mininxd.nfsu2;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;

final class AsiPluginImport {
    private static final long MAX_PLUGIN_BYTES = 128L * 1024L * 1024L;

    private AsiPluginImport() {}

    static File install(InputStream source, File scriptsDir, String displayName) throws IOException {
        if (source == null) throw new IOException("Cannot read selected file.");
        if (displayName == null || !displayName.toLowerCase(java.util.Locale.ROOT).endsWith(".asi"))
            throw new IOException("Select a .ASI plugin file.");
        if (!scriptsDir.isDirectory() && !scriptsDir.mkdirs())
            throw new IOException("Cannot create the game's scripts folder.");

        File root = scriptsDir.getCanonicalFile();
        File staged = File.createTempFile(".asi-import-", ".tmp", root);
        boolean installed = false;
        try {
            try (BufferedOutputStream out = new BufferedOutputStream(new FileOutputStream(staged))) {
                byte[] buffer = new byte[32768];
                long total = 0;
                int count;
                while ((count = source.read(buffer)) != -1) {
                    total += count;
                    if (total > MAX_PLUGIN_BYTES)
                        throw new IOException("ASI plugin exceeds the 128 MB size limit.");
                    out.write(buffer, 0, count);
                }
            }
            validatePe32Dll(staged);

            String safeName = displayName.replaceAll("[^A-Za-z0-9._ -]", "_").trim();
            if (safeName.isEmpty() || safeName.startsWith("."))
                safeName = "plugin.asi";
            int extension = safeName.toLowerCase(java.util.Locale.ROOT).lastIndexOf(".asi");
            String stem = safeName.substring(0, extension);
            String suffix = safeName.substring(extension);
            if (stem.length() > 180) stem = stem.substring(0, 180);
            for (int index = 1; ; index++) {
                String name = index == 1 ? safeName : stem + " (" + index + ")" + suffix;
                File target = new File(root, name);
                try {
                    Files.move(staged.toPath(), target.toPath());
                    installed = true;
                    return target;
                } catch (FileAlreadyExistsException duplicate) {
                    if (index == Integer.MAX_VALUE) throw new IOException("Cannot choose a unique plugin name.");
                }
            }
        } finally {
            if (!installed) staged.delete();
        }
    }

    private static void validatePe32Dll(File file) throws IOException {
        try (RandomAccessFile input = new RandomAccessFile(file, "r")) {
            long length = input.length();
            if (length < 64 || length > MAX_PLUGIN_BYTES)
                throw new IOException("The selected file is not a valid 32-bit Windows ASI plugin.");

            byte[] dos = new byte[64];
            input.readFully(dos);
            if (dos[0] != 'M' || dos[1] != 'Z')
                throw new IOException("The selected file is not a Windows PE plugin.");

            long peOffset = readUnsignedIntLE(dos, 0x3C);
            if (peOffset < 64 || peOffset > length - 24)
                throw new IOException("The selected file has an invalid PE header.");

            input.seek(peOffset);
            if (input.readUnsignedByte() != 'P' || input.readUnsignedByte() != 'E'
                    || input.readUnsignedByte() != 0 || input.readUnsignedByte() != 0)
                throw new IOException("The selected file has an invalid PE signature.");

            int machine = readUnsignedShortLE(input);
            int sectionCount = readUnsignedShortLE(input);
            input.skipBytes(12);
            int optionalHeaderSize = readUnsignedShortLE(input);
            int characteristics = readUnsignedShortLE(input);
            if (machine != 0x014C || sectionCount == 0 || sectionCount > 96 || optionalHeaderSize < 96
                    || peOffset + 24L + optionalHeaderSize > length
                    || peOffset + 24L + optionalHeaderSize + 40L * sectionCount > length
                    || (characteristics & 0x2000) == 0)
                throw new IOException("Only 32-bit Windows DLL plugins are supported.");

            int optionalMagic = readUnsignedShortLE(input);
            if (optionalMagic != 0x010B)
                throw new IOException("Only 32-bit Windows DLL plugins are supported.");
        }
    }

    private static long readUnsignedIntLE(byte[] data, int offset) {
        return (data[offset] & 0xFFL)
                | ((data[offset + 1] & 0xFFL) << 8)
                | ((data[offset + 2] & 0xFFL) << 16)
                | ((data[offset + 3] & 0xFFL) << 24);
    }

    private static int readUnsignedShortLE(RandomAccessFile input) throws IOException {
        return input.readUnsignedByte() | (input.readUnsignedByte() << 8);
    }
}
