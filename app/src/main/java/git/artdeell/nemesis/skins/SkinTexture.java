package git.artdeell.nemesis.skins;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

/**
 * Decodes a downloaded texture into the frames a Minecraft cape can show.
 *
 * <p>Cape sources serve two kinds of files:
 * <ul>
 *     <li>a single 64x32 (or larger multiple) cape texture, and</li>
 *     <li>an animated sprite sheet, e.g. 256x1920, which is fifteen frames of 256x128 stacked one under another.</li>
 * </ul>
 * The game plays a cape as a single texture in this layout, so a stacked sheet is never a valid
 * stored cape — see {@link git.artdeell.nemesis.skins.SkinApplier}, which stores the first frame.
 * The frames cut here are used for the animated preview and for the in-game front-face crop.</p>
 */
public class SkinTexture {
    /** Longest side of a texture the library accepts. Keeps a broken url out of memory. */
    private static final int MAX_TEXTURE_SIZE = 4096;
    /**
     * Longest side accepted for cape sheets. Animated HD capes stack 15-30 frames of 256x128+,
     * which legitimately exceeds 4096px; the frame-count cap below keeps the memory in check.
     */
    private static final int MAX_CAPE_TEXTURE_SIZE = 16384;
    /** How many frames of an animated cape are played in the preview. */
    public static final int MAX_PREVIEW_FRAMES = 64;

    /** A decoded texture: one frame for a normal cape, many for an animated sprite sheet. */
    public static class Frames {
        /** Frame size in pixels (multiples of 64x32, HD capes are bigger) */
        public final int width, height;
        /** Frames in playback order */
        public final Bitmap[] bitmaps;
        /** Playback speed of the source, in milliseconds per frame */
        public final int frameMillis;
        /** True when the source is a sprite sheet, i.e. the cape is animated */
        public final boolean animated;

        Frames(int width, int height, Bitmap[] bitmaps, int frameMillis, boolean animated) {
            this.width = width;
            this.height = height;
            this.bitmaps = bitmaps;
            this.frameMillis = frameMillis;
            this.animated = animated;
        }

        /** The flat texture of the first frame, i.e. what is stored for a static cape */
        public Bitmap first() {
            return bitmaps.length == 0 ? null : bitmaps[0];
        }
    }

    /**
     * @param cape true for capes (frames of 64x32), false for skins (a single 64x64 or 64x32 body)
     * @return the frames of the texture, or null when the file is not a cape/skin texture at all
     */
    public static Frames decode(byte[] bytes, boolean cape) {
        if (bytes == null || bytes.length == 0) return null;
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
        int maxSide = cape ? MAX_CAPE_TEXTURE_SIZE : MAX_TEXTURE_SIZE;
        if (bounds.outWidth > maxSide || bounds.outHeight > maxSide) return null;
        // Every frame is at least 64x32 pixels, so this also tells how many frames fit.
        if (bounds.outWidth % 64 != 0 || bounds.outHeight % 32 != 0) return null;
        int frameWidth = bounds.outWidth;
        int frameHeight = bounds.outHeight;
        if (cape) {
            // A cape frame is twice as wide as it is tall.
            frameHeight = frameWidth / 2;
        } else {
            // A skin is one image: 64x64 for a modern skin, 64x32 for the old layout. It is never
            // a stack, so the whole file is the single frame and nothing is cut apart.
            if (frameHeight != frameWidth && frameHeight != frameWidth / 2) {
                // 64x64 is square, 64x32 is half; anything else that is not cape-shaped is not a skin.
                if (frameHeight != 2 * frameWidth) return null;
            }
            Bitmap single;
            try {
                single = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            } catch (RuntimeException | OutOfMemoryError e) {
                return null;
            }
            if (single == null) return null;
            return new Frames(single.getWidth(), single.getHeight(),
                    new Bitmap[]{single}, 0, false);
        }
        if (frameHeight <= 0 || bounds.outHeight % frameHeight != 0) return null;
        int frames = bounds.outHeight / frameHeight;
        if (frames > MAX_PREVIEW_FRAMES) frames = MAX_PREVIEW_FRAMES;

        Bitmap sheet;
        try {
            sheet = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
        if (sheet == null) return null;

        if (frames <= 1 && sheet.getWidth() == frameWidth && sheet.getHeight() == frameHeight) {
            return new Frames(frameWidth, frameHeight, new Bitmap[]{sheet}, 0, false);
        }
        Bitmap[] bitmaps = new Bitmap[frames];
        for (int i = 0; i < frames; i++) {
            try {
                bitmaps[i] = Bitmap.createBitmap(sheet, 0, i * frameHeight, frameWidth, frameHeight);
            } catch (IllegalArgumentException e) {
                for (int j = 0; j < i; j++) bitmaps[j].recycle();
                sheet.recycle();
                return null;
            }
        }
        sheet.recycle();
        // Sprite sheets of the cape library run at 15 frames per second.
        return new Frames(frameWidth, frameHeight, bitmaps, 66, frames > 1);
    }

    /**
     * Like {@link #decode(byte[], boolean)}, but any decodable image is accepted and shown as a
     * single still frame. Used for previews, where an imperfect cape image beats an empty slot.
     * Returns null when the bytes are not an image at all.
     */
    public static Frames decodeLoose(byte[] bytes, boolean cape) {
        Frames strict = decode(bytes, cape);
        if (strict != null) return strict;
        if (bytes == null || bytes.length == 0) return null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
            int maxSide = cape ? MAX_CAPE_TEXTURE_SIZE : MAX_TEXTURE_SIZE;
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
            if (bounds.outWidth > maxSide || bounds.outHeight > maxSide) return null;
            // Keep the whole sheet cheap to hold: subsample until the longest side is sane.
            int longest = Math.max(bounds.outWidth, bounds.outHeight);
            int sample = 1;
            while (longest / (sample * 2) >= 640) sample *= 2;
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            Bitmap single = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
            if (single == null) return null;
            return new Frames(single.getWidth(), single.getHeight(),
                    new Bitmap[]{single}, 0, false);
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    /**
     * Crops each frame of a cape texture (static or stacked animated sheet) to its exact
     * in-game front UV face (u=1, v=1, w=10, h=17 at 64x32 scale) with crisp nearest-neighbor scaling.
     */
    public static Frames decodeCapeFrontFrames(byte[] bytes, int targetHeightPx) {
        Frames raw = decode(bytes, true);
        if (raw == null || raw.bitmaps.length == 0) return null;
        Bitmap[] frontFrames = new Bitmap[raw.bitmaps.length];
        int outH = Math.max(34, targetHeightPx);
        int outW = Math.max(20, Math.round(outH * (10f / 17f)));
        for (int i = 0; i < raw.bitmaps.length; i++) {
            Bitmap frame = raw.bitmaps[i];
            int scale = Math.max(1, frame.getWidth() / 64);
            int sx = 1 * scale;
            int sy = 1 * scale;
            int sw = Math.min(10 * scale, Math.max(1, frame.getWidth() - sx));
            int sh = Math.min(17 * scale, Math.max(1, frame.getHeight() - sy));
            Bitmap cropped = Bitmap.createBitmap(frame, sx, sy, sw, sh);
            frontFrames[i] = Bitmap.createScaledBitmap(cropped, outW, outH, false);
            if (cropped != frontFrames[i]) cropped.recycle();
            frame.recycle();
        }
        return new Frames(outW, outH, frontFrames, raw.frameMillis, raw.animated);
    }
}
