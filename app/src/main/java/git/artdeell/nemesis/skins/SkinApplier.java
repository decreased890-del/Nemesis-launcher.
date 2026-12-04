package git.artdeell.nemesis.skins;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import org.apache.commons.io.IOUtils;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import git.artdeell.nemesis.NemesisApplication;
import git.artdeell.nemesis.R;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.authenticator.AuthType;
import git.artdeell.nemesis.authenticator.accounts.Account;
import git.artdeell.nemesis.authenticator.accounts.Accounts;
import git.artdeell.nemesis.authenticator.listener.LoginListener;
import git.artdeell.nemesis.instances.Instance;
import git.artdeell.nemesis.instances.Instances;
import git.artdeell.nemesis.utils.FileUtils;

/**
 * Puts a skin or a cape on the selected account.
 * Microsoft accounts upload to Mojang, offline accounts keep the texture on the device
 * (the launcher shows it and skin mods such as CustomSkinLoader pick it up from the game directory).
 * Ely.by has no public upload api, so its website is opened instead.
 */
public class SkinApplier {
    private static final String SKIN_UPLOAD_URL = "https://api.minecraftservices.com/minecraft/profile/skins";
    private static final String ELY_BY_SKINS = "https://ely.by/skins";
    private static final String CUSTOM_SKIN_LOADER = "CustomSkinLoader";

    /** Called on the main thread when the operation is over. */
    public interface Callback {
        /**
         * @param success true when the skin or cape was applied
         * @param message a string resource to show as a toast, 0 for none
         * @param accountName name of the account the message refers to, may be null
         */
        void onResult(boolean success, int message, String accountName);
    }

    public static void apply(Context context, byte[] png, boolean slim, boolean cape, Callback callback) {
        Context applicationContext = context.getApplicationContext();
        NemesisApplication.sExecutorService.execute(() -> {
            try {
                byte[] texture = cape ? capeTexture(png) : png;
                Account account = Accounts.getCurrent();
                if (account == null) {
                    post(callback, false, R.string.skins_no_account, null);
                    return;
                }
                if (account.isLocal()) {
                    applyLocal(account, texture, slim, cape);
                    post(callback, true, cape ? R.string.capes_applied_local_toast : R.string.skins_applied_local_toast,
                            account.username);
                } else if (account.authType == AuthType.MICROSOFT) {
                    if (cape) {
                        post(callback, false, R.string.capes_microsoft_unsupported, null);
                        return;
                    }
                    uploadToMicrosoft(account, texture, slim);
                    post(callback, true, R.string.skins_applied_toast, account.username);
                } else {
                    Tools.runOnUiThread(() -> openWebsite(applicationContext, ELY_BY_SKINS));
                    post(callback, false, cape ? R.string.capes_elyby_unsupported : R.string.skins_elyby_unsupported, null);
                }
            } catch (Exception e) {
                Tools.showErrorRemote(applicationContext.getString(R.string.skins_upload_failed), e);
                post(callback, false, 0, null);
            }
        });
    }

    /**
     * Minecraft plays an animated cape when its frames are stacked in a single texture, one under
     * the other (e.g. 64x64 for two frames). The library hands out sprite sheets, so they are
     * re-stacked here before the file is stored or uploaded.
     */
    private static byte[] capeTexture(byte[] png) {
        SkinTexture.Frames frames = SkinTexture.decode(png, true);
        if (frames == null) return png;
        if (frames.bitmaps.length <= 1) return png;
        Bitmap stacked = SkinTexture.stack(frames);
        if (stacked == null) return png;
        try {
            ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
            stacked.compress(Bitmap.CompressFormat.PNG, 100, outputStream);
            return outputStream.toByteArray();
        } finally {
            stacked.recycle();
        }
    }

    private static void post(Callback callback, boolean success, int message, String accountName) {
        Tools.runOnUiThread(() -> callback.onResult(success, message, accountName));
    }

    private static void openWebsite(Context context, String url) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (Exception e) {
            Tools.showErrorRemote(e);
        }
    }

    private static void applyLocal(Account account, byte[] png, boolean slim, boolean cape) throws IOException {
        File directory = new File(Tools.DIR_DATA, "skins");
        FileUtils.ensureDirectory(directory);
        String key = account.getStorageKey();
        File stored = new File(directory, key + (cape ? "_cape" : "") + ".png");
        try (FileOutputStream outputStream = new FileOutputStream(stored)) {
            outputStream.write(png);
        }
        if (!cape) {
            try (FileOutputStream outputStream = new FileOutputStream(new File(directory, key + ".model"))) {
                outputStream.write((slim ? "slim" : "classic").getBytes(StandardCharsets.UTF_8));
            }
            account.setSkinFaceFromTexture(BitmapFactory.decodeByteArray(png, 0, png.length));
        }
        // CustomSkinLoader and similar mods read <game dir>/CustomSkinLoader/{skins,capes}/<name>.png
        File gameDirectory = gameDirectory();
        if (gameDirectory != null) {
            File target = new File(gameDirectory, CUSTOM_SKIN_LOADER + "/" + (cape ? "capes" : "skins"));
            FileUtils.ensureDirectory(target);
            try (InputStream inputStream = new FileInputStream(stored);
                 OutputStream outputStream = new FileOutputStream(new File(target, account.username + ".png"))) {
                IOUtils.copy(inputStream, outputStream);
            }
        }
    }

    private static File gameDirectory() {
        Instance instance = Instances.loadSelectedInstance();
        return instance != null ? instance.getGameDirectory() : new File(Tools.DIR_GAME_NEW);
    }

    private static void uploadToMicrosoft(Account account, byte[] png, boolean slim) throws IOException {
        int response = postSkin(account.accessToken, png, slim);
        if (response == HttpURLConnection.HTTP_UNAUTHORIZED) {
            if (!refresh(account)) throw new IOException("The account session expired, sign in again");
            response = postSkin(account.accessToken, png, slim);
        }
        if (response < 200 || response >= 300) {
            throw new IOException("Mojang rejected the skin (HTTP " + response + ")");
        }
        // Show the new skin right away, the skin services can take a while to catch up
        account.setSkinFaceFromTexture(BitmapFactory.decodeByteArray(png, 0, png.length));
    }

    private static int postSkin(String accessToken, byte[] png, boolean slim) throws IOException {
        String boundary = "----NemesisSkin" + System.currentTimeMillis();
        ByteArrayOutputStream body = new ByteArrayOutputStream(png.length + 512);
        writeAscii(body, "--" + boundary + "\r\nContent-Disposition: form-data; name=\"variant\"\r\n\r\n");
        writeAscii(body, (slim ? "slim" : "classic") + "\r\n");
        writeAscii(body, "--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"skin.png\"\r\n"
                + "Content-Type: image/png\r\n\r\n");
        body.write(png);
        writeAscii(body, "\r\n--" + boundary + "--\r\n");

        HttpURLConnection connection = (HttpURLConnection) new URL(SKIN_UPLOAD_URL).openConnection();
        connection.setRequestMethod("POST");
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(30000);
        connection.setDoOutput(true);
        connection.setRequestProperty("Authorization", "Bearer " + accessToken);
        connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
        connection.setRequestProperty("Content-Length", Integer.toString(body.size()));
        try (OutputStream outputStream = connection.getOutputStream()) {
            outputStream.write(body.toByteArray());
        }
        int response = connection.getResponseCode();
        if (response < 200 || response >= 300) {
            String error = connection.getErrorStream() == null ? "" : Tools.read(connection.getErrorStream());
            if (!error.isEmpty()) throw new IOException("Mojang rejected the skin (HTTP " + response + "): " + error);
        }
        connection.disconnect();
        return response;
    }

    private static void writeAscii(OutputStream outputStream, String text) throws IOException {
        outputStream.write(text.getBytes(StandardCharsets.UTF_8));
    }

    /** Renews the Minecraft token of the account. Blocks until the login flow is over. */
    private static boolean refresh(Account account) {
        if (account.refreshToken == null || "0".equals(account.refreshToken)) return false;
        CountDownLatch latch = new CountDownLatch(1);
        boolean[] refreshed = {false};
        try {
            account.authType.createAuth().refreshAccount(new LoginListener() {
                @Override
                public void onLoginDone(Account account) {
                    refreshed[0] = true;
                    latch.countDown();
                }

                @Override
                public void onLoginError(Throwable errorMessage) {
                    latch.countDown();
                }

                @Override
                public void onLoginProgress(int step) {
                }

                @Override
                public void setMaxLoginProgress(int max) {
                }
            }, account);
            latch.await(90, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            return false;
        }
        return refreshed[0];
    }
}
