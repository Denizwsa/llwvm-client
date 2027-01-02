package org.nvgu;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Lazily parsed GNU Unifont bitmap data bundled with Minecraft.
 * Used as a glyph fallback for scripts missing from the UI fonts.
 */
final class UnifontGlyphs {
    private static volatile boolean loadAttempted;
    private static volatile UnifontGlyphs instance;

    private final int[] codePoints;
    private final short[] rows;
    private final boolean[] wide;

    private UnifontGlyphs(int[] codePoints, short[] rows, boolean[] wide) {
        this.codePoints = codePoints;
        this.rows = rows;
        this.wide = wide;
    }

    static UnifontGlyphs get() {
        UnifontGlyphs data = instance;
        if (data != null || loadAttempted)
            return data;
        synchronized (UnifontGlyphs.class) {
            if (instance != null || loadAttempted)
                return instance;
            try {
                instance = load();
                loadAttempted = true;
            } catch (Throwable ignored) {
                instance = null;
                loadAttempted = false;
            }
            return instance;
        }
    }

    int indexOf(int codePoint) {
        int low = 0;
        int high = codePoints.length - 1;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            int value = codePoints[mid];
            if (value < codePoint)
                low = mid + 1;
            else if (value > codePoint)
                high = mid - 1;
            else
                return mid;
        }
        return -1;
    }

    boolean isWide(int index) {
        return wide[index];
    }

    int rowBits(int index, int y) {
        return rows[index * 16 + y] & 0xFFFF;
    }

    private static UnifontGlyphs load() throws Exception {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null)
            return null;
        Identifier id = Identifier.fromNamespaceAndPath("minecraft", "font/unifont.zip");
        Optional<net.minecraft.server.packs.resources.Resource> resource = minecraft.getResourceManager().getResource(id);
        if (resource.isEmpty())
            return null;

        byte[] hexBytes;
        try (InputStream zipStream = resource.get().open();
             ZipInputStream zip = new ZipInputStream(zipStream)) {
            ZipEntry entry;
            hexBytes = null;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName();
                if (!entry.isDirectory() && name.endsWith(".hex") && name.toLowerCase().contains("unifont")) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream(8 * 1024 * 1024);
                    byte[] chunk = new byte[16 * 1024];
                    int read;
                    while ((read = zip.read(chunk)) > 0)
                        out.write(chunk, 0, read);
                    hexBytes = out.toByteArray();
                    break;
                }
            }
        }
        if (hexBytes == null)
            return null;
        return parse(hexBytes);
    }

    private static UnifontGlyphs parse(byte[] bytes) {
        int capacity = 16_384;
        int[] codePoints = new int[capacity];
        short[] rows = new short[capacity * 16];
        boolean[] wide = new boolean[capacity];
        int count = 0;

        int pos = 0;
        int length = bytes.length;
        while (pos < length) {
            int lineStart = pos;
            while (pos < length && bytes[pos] != '\n' && bytes[pos] != '\r')
                pos++;
            int lineEnd = pos;
            while (pos < length && (bytes[pos] == '\n' || bytes[pos] == '\r'))
                pos++;
            if (lineEnd <= lineStart)
                continue;

            int colon = -1;
            for (int i = lineStart; i < lineEnd; i++) {
                if (bytes[i] == ':') {
                    colon = i;
                    break;
                }
            }
            if (colon <= lineStart || colon + 1 >= lineEnd)
                continue;

            int cp = 0;
            for (int i = lineStart; i < colon; i++) {
                int digit = hexDigit(bytes[i]);
                if (digit < 0) {
                    cp = -1;
                    break;
                }
                cp = (cp << 4) | digit;
            }
            if (cp <= 0)
                continue;

            int hexLength = lineEnd - colon - 1;
            if (hexLength != 64 && hexLength != 32)
                continue;
            boolean isWide = hexLength == 64;
            int glyphWidth = isWide ? 16 : 8;

            if (count == capacity) {
                capacity *= 2;
                codePoints = java.util.Arrays.copyOf(codePoints, capacity);
                rows = java.util.Arrays.copyOf(rows, capacity * 16);
                wide = java.util.Arrays.copyOf(wide, capacity);
            }

            int dataStart = colon + 1;
            int rowIndex = count * 16;
            boolean valid = true;
            for (int y = 0; y < 16; y++) {
                int bits = 0;
                int nibbles = glyphWidth / 4;
                for (int n = 0; n < nibbles; n++) {
                    int digit = hexDigit(bytes[dataStart + y * nibbles + n]);
                    if (digit < 0) {
                        valid = false;
                        break;
                    }
                    bits = (bits << 4) | digit;
                }
                if (!valid)
                    break;
                rows[rowIndex + y] = (short) bits;
            }
            if (!valid)
                continue;

            codePoints[count] = cp;
            wide[count] = isWide;
            count++;
        }

        return new UnifontGlyphs(
                java.util.Arrays.copyOf(codePoints, count),
                java.util.Arrays.copyOf(rows, count * 16),
                java.util.Arrays.copyOf(wide, count));
    }

    private static int hexDigit(byte value) {
        if (value >= '0' && value <= '9')
            return value - '0';
        if (value >= 'A' && value <= 'F')
            return value - 'A' + 10;
        if (value >= 'a' && value <= 'f')
            return value - 'a' + 10;
        return -1;
    }
}
