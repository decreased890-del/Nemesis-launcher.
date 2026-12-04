package git.artdeell.mojo.skins;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Small http helper for the skin library sources. */
public class SkinHttp {
    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36";
    private static final int TIMEOUT_MS = 15000;
    private static final int MAX_REDIRECTS = 5;

    /** @return the response body as text, or null when the server did not answer with a success code */
    public static String getString(String url) throws IOException {
        byte[] body = getBytes(url);
        return body == null ? null : new String(body, "UTF-8");
    }

    /** @return the response body, or null when the server did not answer with a success code */
    public static byte[] getBytes(String url) throws IOException {
        String current = url;
        for (int redirect = 0; redirect <= MAX_REDIRECTS; redirect++) {
            HttpURLConnection connection = (HttpURLConnection) new URL(current).openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(TIMEOUT_MS);
            connection.setReadTimeout(TIMEOUT_MS);
            connection.setRequestProperty("User-Agent", USER_AGENT);
            connection.setRequestProperty("Accept", "*/*");
            int code = connection.getResponseCode();
            if (code == HttpURLConnection.HTTP_MOVED_PERM || code == HttpURLConnection.HTTP_MOVED_TEMP
                    || code == HttpURLConnection.HTTP_SEE_OTHER || code == 307 || code == 308) {
                String location = connection.getHeaderField("Location");
                connection.disconnect();
                if (location == null) return null;
                current = new URL(new URL(current), location).toString();
                continue;
            }
            if (code < 200 || code >= 300) {
                connection.disconnect();
                return null;
            }
            try (InputStream inputStream = connection.getInputStream()) {
                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                byte[] chunk = new byte[8192];
                int read;
                while ((read = inputStream.read(chunk)) != -1) buffer.write(chunk, 0, read);
                return buffer.toByteArray();
            } finally {
                connection.disconnect();
            }
        }
        return null;
    }

    /**
     * Downloads the first url that holds a texture of the wanted kind.
     * @return the png bytes, or null when none of the urls could be used
     */
    public static byte[] getTexture(String[] urls, boolean cape) {
        if (urls == null) return null;
        for (String url : urls) {
            try {
                byte[] bytes = getBytes(url);
                if (bytes == null || bytes.length < 64) continue;
                if (bytes[0] != (byte) 0x89 || bytes[1] != 'P' || bytes[2] != 'N' || bytes[3] != 'G') continue;
                Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                if (bitmap == null) continue;
                boolean valid = cape ? SkinRenderer.isValidCape(bitmap) : SkinRenderer.isValidSkin(bitmap);
                bitmap.recycle();
                if (valid) return bytes;
            } catch (IOException | RuntimeException e) {
                // try the next url
            }
        }
        return null;
    }
}
