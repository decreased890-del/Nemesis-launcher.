package git.artdeell.nemesis.skins;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;

/** Draws flat previews of skin and cape textures. */
public class SkinRenderer {

    /** @return true when the bitmap has the size of a Minecraft skin (64x64, 64x32 or a multiple of them) */
    public static boolean isValidSkin(Bitmap bitmap) {
        if (bitmap == null) return false;
        int width = bitmap.getWidth(), height = bitmap.getHeight();
        return width > 0 && width % 64 == 0 && (height == width || height == width / 2);
    }

    /** @return true when the bitmap has the size of a Minecraft cape (64x32 or a multiple of it) */
    public static boolean isValidCape(Bitmap bitmap) {
        if (bitmap == null) return false;
        int width = bitmap.getWidth(), height = bitmap.getHeight();
        return width > 0 && width % 64 == 0 && height == width / 2;
    }

    /** @return true when the texture uses the slim (Alex) arm model */
    public static boolean isSlim(Bitmap texture) {
        if (!isValidSkin(texture)) return false;
        int scale = texture.getWidth() / 64;
        return (texture.getPixel(54 * scale, 20 * scale) >>> 24) == 0;
    }

    /** @return a flat front view of the skin, scaled to the requested height */
    public static Bitmap renderFront(Bitmap texture, int heightPx) {
        if (!isValidSkin(texture)) return null;
        int scale = texture.getWidth() / 64;
        boolean legacy = texture.getHeight() == texture.getWidth() / 2;
        boolean slim = isSlim(texture);
        int arm = slim ? 3 : 4;
        int units = arm * 2 + 8;
        int outScale = Math.max(1, heightPx / 32);
        Bitmap output = Bitmap.createBitmap(units * outScale, 32 * outScale, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(output);
        Paint paint = new Paint();
        paint.setFilterBitmap(false);
        paint.setAntiAlias(false);
        int left = arm * outScale;

        // legs (always 4 wide)
        part(canvas, paint, texture, scale, 4, 20, 8, 32, left, 20 * outScale, outScale);
        if (legacy) part(canvas, paint, texture, scale, 4, 20, 8, 32, left + 4 * outScale, 20 * outScale, outScale);
        else part(canvas, paint, texture, scale, 20, 52, 24, 64, left + 4 * outScale, 20 * outScale, outScale);
        // body
        part(canvas, paint, texture, scale, 20, 20, 28, 32, left, 8 * outScale, outScale);
        // arms
        part(canvas, paint, texture, scale, 44, 20, 44 + arm, 32, 0, 8 * outScale, outScale);
        if (legacy) part(canvas, paint, texture, scale, 44, 20, 44 + arm, 32, left + 8 * outScale, 8 * outScale, outScale);
        else part(canvas, paint, texture, scale, 36, 52, 36 + arm, 64, left + 8 * outScale, 8 * outScale, outScale);
        // head
        part(canvas, paint, texture, scale, 8, 8, 16, 16, left, 0, outScale);

        // second layer
        if (legacy) {
            part(canvas, paint, texture, scale, 4, 32, 8, 44, left, 20 * outScale, outScale);
            part(canvas, paint, texture, scale, 4, 32, 8, 44, left + 4 * outScale, 20 * outScale, outScale);
            part(canvas, paint, texture, scale, 20, 32, 28, 44, left, 8 * outScale, outScale);
            part(canvas, paint, texture, scale, 44, 32, 44 + arm, 44, 0, 8 * outScale, outScale);
            part(canvas, paint, texture, scale, 44, 32, 44 + arm, 44, left + 8 * outScale, 8 * outScale, outScale);
            part(canvas, paint, texture, scale, 32, 8, 40, 16, left, 0, outScale);
        } else {
            part(canvas, paint, texture, scale, 4, 36, 8, 48, left, 20 * outScale, outScale);
            part(canvas, paint, texture, scale, 4, 52, 8, 64, left + 4 * outScale, 20 * outScale, outScale);
            part(canvas, paint, texture, scale, 32, 20, 40, 32, left, 8 * outScale, outScale);
            part(canvas, paint, texture, scale, 44, 36, 44 + arm, 48, 0, 8 * outScale, outScale);
            part(canvas, paint, texture, scale, 52, 52, 52 + arm, 64, left + 8 * outScale, 8 * outScale, outScale);
            part(canvas, paint, texture, scale, 40, 8, 48, 16, left, 0, outScale);
        }
        return output;
    }

    /** @return the cape texture scaled to the requested width */
    public static Bitmap renderCape(Bitmap texture, int widthPx) {
        if (!isValidCape(texture)) return null;
        int heightPx = Math.max(1, widthPx / 2);
        Bitmap output = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(output);
        Paint paint = new Paint();
        paint.setFilterBitmap(false);
        paint.setAntiAlias(false);
        canvas.drawBitmap(texture, new Rect(0, 0, texture.getWidth(), texture.getHeight()),
                new Rect(0, 0, widthPx, heightPx), paint);
        return output;
    }

    private static void part(Canvas canvas, Paint paint, Bitmap texture, int scale,
                             int sx0, int sy0, int sx1, int sy1, int dx, int dy, int outScale) {
        Rect source = new Rect(sx0 * scale, sy0 * scale, sx1 * scale, sy1 * scale);
        Rect destination = new Rect(dx, dy, dx + (sx1 - sx0) * outScale, dy + (sy1 - sy0) * outScale);
        canvas.drawBitmap(texture, source, destination, paint);
    }
}
