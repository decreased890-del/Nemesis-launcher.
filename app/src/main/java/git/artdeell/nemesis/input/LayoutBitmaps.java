package git.artdeell.nemesis.input;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import androidx.annotation.NonNull;

import org.apache.commons.io.IOUtils;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

public class LayoutBitmaps {
    private static final Random mKeyPicker = new Random(System.nanoTime());
    private final Map<String, Bitmap> mBitmaps;

    private LayoutBitmaps() {
        mBitmaps = new HashMap<>();
    }

    private String pickKey() {
        String key;
        do {
            key = Integer.toString(mKeyPicker.nextInt());
        } while (mBitmaps.containsKey(key));
        return key;
    }

    public Bitmap getBitmap(String key) {
        return mBitmaps.get(key);
    }

    public String putBitmap(Bitmap bitmap, String oldKey) {
        String newKey = pickKey();
        mBitmaps.remove(oldKey);
        if(bitmap != null) mBitmaps.put(newKey, bitmap);
        return newKey;
    }

    public static LayoutBitmaps createEmpty() {
        return new LayoutBitmaps();
    }

    private static ControlsContainer createEmpty(String controlsJson) {
        return new ControlsContainer(controlsJson, new LayoutBitmaps());
    }

    private static ControlsContainer loadFromZip(ZipInputStream zipIn) throws IOException {
        LayoutBitmaps layoutBitmaps = new LayoutBitmaps();
        String layoutContent = null;
        for(ZipEntry entry = zipIn.getNextEntry(); entry != null; entry = zipIn.getNextEntry()) {
            if(entry.isDirectory()) continue;
            String entryName = entry.getName();
            if(entryName.equals("layout.json")) {
                layoutContent = readTextSmart(zipIn, MAX_JSON_SIZE);
                continue;
            }
            layoutBitmaps.mBitmaps.put(entryName, BitmapFactory.decodeStream(zipIn));
            zipIn.closeEntry();
        }
        if(layoutContent == null) throw new ZipException("Incorrect ZIP file structure");
        return new ControlsContainer(layoutContent, layoutBitmaps);
    }

    private static final long MAX_JSON_SIZE = 25L * 1024L * 1024L;

    /**
     * Reads a control layout text with a smart charset: UTF-8 (strict) when it decodes, GBK for
     * the Chinese control packs that come out of ZL2/FCL editors, and BOM flavours of UTF-16/32
     * when a BOM is present. Plain UTF-8 reading alone rejects those files as "corrupted".
     */
    static String readTextSmart(InputStream in, long maxBytes) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        long total = 0;
        int n;
        while ((n = in.read(buf)) != -1) {
            total += n;
            if (total > maxBytes) throw new IOException("Raw JSON control data size too large");
            bos.write(buf, 0, n);
        }
        return decodeBytes(bos.toByteArray());
    }

    /** Decodes layout bytes, sniffing BOMs first and falling back to GBK when UTF-8 fails. */
    static String decodeBytes(byte[] bytes) {
        if (bytes == null || bytes.length == 0) return "";
        // BOM flavours
        if (bytes.length >= 4 && bytes[0] == (byte) 0xFF && bytes[1] == (byte) 0xFE
                && bytes[2] == 0x00 && bytes[3] == 0x00) {
            return new String(bytes, 4, bytes.length - 4, Charset.forName("UTF-32LE"));
        }
        if (bytes.length >= 4 && bytes[0] == 0x00 && bytes[1] == 0x00
                && bytes[2] == (byte) 0xFE && bytes[3] == (byte) 0xFF) {
            return new String(bytes, 4, bytes.length - 4, Charset.forName("UTF-32BE"));
        }
        if (bytes.length >= 2 && bytes[0] == (byte) 0xFF && bytes[1] == (byte) 0xFE) {
            return new String(bytes, 2, bytes.length - 2, StandardCharsets.UTF_16LE);
        }
        if (bytes.length >= 2 && bytes[0] == (byte) 0xFE && bytes[1] == (byte) 0xFF) {
            return new String(bytes, 2, bytes.length - 2, StandardCharsets.UTF_16BE);
        }
        boolean utf8Bom = bytes.length >= 3 && bytes[0] == (byte) 0xEF
                && bytes[1] == (byte) 0xBB && bytes[2] == (byte) 0xBF;
        int offset = utf8Bom ? 3 : 0;
        // BOM-less UTF-16 sniff: "{" followed/preceded by a NUL
        if (!utf8Bom && bytes.length >= 2) {
            if (bytes[0] == '{' && bytes[1] == 0x00) {
                return new String(bytes, StandardCharsets.UTF_16LE);
            }
            if (bytes[0] == 0x00 && bytes[1] == '{') {
                return new String(bytes, StandardCharsets.UTF_16BE);
            }
        }
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes, offset, bytes.length - offset))
                    .toString();
        } catch (java.nio.charset.CharacterCodingException e) {
            // Chinese control packs from ZL2/FCL are frequently GBK/GB2312/GB18030
            try {
                return new String(bytes, offset, bytes.length - offset, Charset.forName("GBK"));
            } catch (Exception e2) {
                return new String(bytes, offset, bytes.length - offset, StandardCharsets.UTF_8);
            }
        }
    }

    private static ControlsContainer load(FileInputStream fileInputStream, long fileSize) throws IOException{
        try(BufferedInputStream bufferedIn = new BufferedInputStream(fileInputStream)) {
            boolean isZip;
            bufferedIn.mark(4096);
            try {
                ZipInputStream zipIn = new ZipInputStream(bufferedIn);
                isZip = zipIn.getNextEntry() != null;
            } catch (ZipException | EOFException e) {
                isZip = false;
            } catch (IOException e) {
                throw e;
            } catch (Exception e) {
                isZip = false;
            }
            bufferedIn.reset();
            if(isZip) {
                try(ZipInputStream zipIn = new ZipInputStream(bufferedIn)) {
                    return loadFromZip(zipIn);
                }
            } else {
                if(fileSize > MAX_JSON_SIZE) throw new IOException("Raw JSON control data size too large");
                return createEmpty(readTextSmart(bufferedIn, MAX_JSON_SIZE));
            }
        }
    }

    private static void storeZip(FileOutputStream fileOutputStream, ControlsContainer controlsContainer) throws IOException {
        LayoutBitmaps bitmaps = controlsContainer.mLayoutZip;
        try(ZipOutputStream zipOutputStream = new ZipOutputStream(fileOutputStream)) {
            zipOutputStream.putNextEntry(new ZipEntry("layout.json"));
            IOUtils.write(controlsContainer.mControlsJson, zipOutputStream, StandardCharsets.UTF_8);
            zipOutputStream.closeEntry();
            for(Map.Entry<String, Bitmap> bitmapEntry : bitmaps.mBitmaps.entrySet()) {
                Bitmap outBitmap = bitmapEntry.getValue();
                if(outBitmap == null) continue;
                zipOutputStream.putNextEntry(new ZipEntry(bitmapEntry.getKey()));
                outBitmap.compress(Bitmap.CompressFormat.WEBP, 100, zipOutputStream);
                zipOutputStream.closeEntry();
            }
        }
    }

    public static void store(FileOutputStream fileOutputStream, ControlsContainer controlsContainer) throws IOException {
        LayoutBitmaps bitmaps = controlsContainer.mLayoutZip;
        String controlsContent = controlsContainer.mControlsJson;
        if(bitmaps.mBitmaps.isEmpty()) {
            IOUtils.write(controlsContent, fileOutputStream, StandardCharsets.UTF_8);
            return;
        }
        storeZip(fileOutputStream, controlsContainer);
    }

    public static @NonNull ControlsContainer load(File jsonLocation) throws IOException {
        try (FileInputStream fileInputStream = new FileInputStream(jsonLocation)) {
            return load(fileInputStream, jsonLocation.length());
        }
    }

    public static final class ControlsContainer {
        public final String mControlsJson;
        public final LayoutBitmaps mLayoutZip;

        public ControlsContainer(String mControlsJson, LayoutBitmaps mLayoutZip) {
            this.mControlsJson = mControlsJson;
            this.mLayoutZip = mLayoutZip;
        }
    }
}
