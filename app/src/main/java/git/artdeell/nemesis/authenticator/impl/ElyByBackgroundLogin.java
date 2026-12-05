package git.artdeell.nemesis.authenticator.impl;

import static git.artdeell.nemesis.NemesisApplication.sExecutorService;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.kdt.mcgui.ProgressLayout;

import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.authenticator.AuthType;
import git.artdeell.nemesis.authenticator.BackgroundLogin;
import git.artdeell.nemesis.authenticator.accounts.Account;
import git.artdeell.nemesis.authenticator.accounts.Accounts;
import git.artdeell.nemesis.authenticator.listener.LoginListener;
import git.artdeell.nemesis.authenticator.model.OAuthTokenResponse;
import git.artdeell.nemesis.utils.PresentableException;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.Callable;

public class ElyByBackgroundLogin implements BackgroundLogin {
    public static final BackgroundLogin.Creator CREATOR = ElyByBackgroundLogin::new;
    public static final String DIRECT_SAVED_PREFIX = "saved:";
    private static final String DIRECT_TOKEN_PREFIX = "direct:";

    private static final String DIRECT_AUTH_URL = "https://authserver.ely.by/auth/authenticate";
    private static final String DIRECT_REFRESH_URL = "https://authserver.ely.by/auth/refresh";
    private static final String OAUTH_TOKEN_URL = "https://account.ely.by/api/oauth2/v1/token";
    private static final String OAUTH_INFO_URL = "https://account.ely.by/api/account/v1/info";

    private OAuthTokenResponse mOAuthData;
    private ElyAccountInfo mAccountInfo;
    private long mExpiresAt;

    private ElyByBackgroundLogin() {}

    public static final class DirectAuthResult {
        public final boolean success;
        public final boolean twoFactorRequired;
        @Nullable public final Account account;
        @Nullable public final String errorMessage;

        private DirectAuthResult(boolean success, boolean twoFactorRequired,
                                 @Nullable Account account, @Nullable String errorMessage) {
            this.success = success;
            this.twoFactorRequired = twoFactorRequired;
            this.account = account;
            this.errorMessage = errorMessage;
        }
    }

    /**
     * Authenticates directly against Ely.by's Yggdrasil authserver (matching Starling's ely.rs).
     * If 2FA is enabled and no TOTP code was provided, returns twoFactorRequired=true.
     */
    @NonNull
    public static DirectAuthResult authenticateDirect(
            @NonNull String username,
            @NonNull String password,
            @Nullable String totpCode
    ) {
        String clientToken = UUID.randomUUID().toString();
        String secret = (totpCode != null && !totpCode.trim().isEmpty())
                ? (password + ":" + totpCode.trim())
                : password;

        JsonObject req = new JsonObject();
        req.addProperty("username", username);
        req.addProperty("password", secret);
        req.addProperty("clientToken", clientToken);
        req.addProperty("requestUser", true);

        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(DIRECT_AUTH_URL).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(15000);
            conn.setDoOutput(true);
            conn.setUseCaches(false);
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("User-Agent", "Nemesis-Launcher/1.0");
            byte[] payload = req.toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload);
            }

            int code = conn.getResponseCode();
            String body = readStream(code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream());
            if (code == 401 && body.contains("two factor")) {
                return new DirectAuthResult(false, true, null, null);
            }
            if (code < 200 || code >= 300) {
                String msg = extractErrorMessage(body, "Ely.by returned HTTP " + code);
                return new DirectAuthResult(false, false, null, msg);
            }

            JsonObject json = JsonParser.parseString(body).getAsJsonObject();
            String accessToken = json.has("accessToken") ? json.get("accessToken").getAsString() : null;
            String returnedClient = json.has("clientToken") ? json.get("clientToken").getAsString() : clientToken;
            JsonObject profile = json.has("selectedProfile") && json.get("selectedProfile").isJsonObject()
                    ? json.getAsJsonObject("selectedProfile") : null;
            if (accessToken == null || profile == null) {
                return new DirectAuthResult(false, false, null, "No selected profile returned by Ely.by");
            }
            String rawUuid = profile.get("id").getAsString();
            String formattedUuid = formatUuid(rawUuid);
            String mcName = profile.get("name").getAsString();

            Account account = Accounts.create(acc -> {
                acc.authType = AuthType.ELY_BY;
                acc.accessToken = accessToken;
                acc.refreshToken = DIRECT_TOKEN_PREFIX + returnedClient;
                acc.profileId = formattedUuid;
                acc.username = mcName;
                acc.xuid = null;
                acc.expiresAt = System.currentTimeMillis() + 86_400_000L;
                acc.updateSkinFace();
            });
            return new DirectAuthResult(true, false, account, null);
        } catch (Exception e) {
            Log.e("ElyByAuth", "Direct auth failed", e);
            return new DirectAuthResult(false, false, null, e.getMessage());
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    @Override
    public void createAccount(@NonNull LoginListener loginListener, String code) {
        if (code != null && code.startsWith(DIRECT_SAVED_PREFIX)) {
            String storageKey = code.substring(DIRECT_SAVED_PREFIX.length());
            sExecutorService.execute(() -> {
                try {
                    Accounts loaded = Accounts.load();
                    for (Account acc : loaded.accounts) {
                        if (storageKey.equals(acc.getStorageKey())) {
                            Tools.runOnUiThread(() -> loginListener.onLoginDone(acc));
                            return;
                        }
                    }
                    Tools.runOnUiThread(() -> loginListener.onLoginError(
                            new IOException("Saved Ely.by account not found")));
                } catch (Exception e) {
                    Tools.runOnUiThread(() -> loginListener.onLoginError(e));
                }
            });
            return;
        }
        acquireAccountDetails(loginListener, () -> {
            Account account = Accounts.create(this::fillAccount);
            Tools.runOnUiThread(() -> loginListener.onLoginDone(account));
            return null;
        }, code, false);
    }

    @Override
    public void refreshAccount(@NonNull LoginListener loginListener, Account account) {
        if (account != null && account.refreshToken != null && account.refreshToken.startsWith(DIRECT_TOKEN_PREFIX)) {
            ProgressLayout.setProgress(ProgressLayout.AUTHENTICATE, 0);
            sExecutorService.execute(() -> {
                loginListener.setMaxLoginProgress(2);
                try {
                    notifyProgress(loginListener, 1);
                    refreshDirectAccount(account);
                    notifyProgress(loginListener, 2);
                    account.save();
                    Tools.runOnUiThread(() -> loginListener.onLoginDone(account));
                } catch (Exception e) {
                    Log.e("ElyByAuth", "Direct refresh failed", e);
                    Tools.runOnUiThread(() -> loginListener.onLoginError(e));
                }
                ProgressLayout.clearProgress(ProgressLayout.AUTHENTICATE);
            });
            return;
        }

        acquireAccountDetails(loginListener, () -> {
            fillAccount(account);
            account.save();
            Tools.runOnUiThread(() -> loginListener.onLoginDone(account));
            return null;
        }, account.refreshToken, true);
    }

    private void refreshDirectAccount(@NonNull Account account) throws IOException {
        String clientToken = account.refreshToken.substring(DIRECT_TOKEN_PREFIX.length());
        JsonObject req = new JsonObject();
        req.addProperty("accessToken", account.accessToken);
        req.addProperty("clientToken", clientToken);
        req.addProperty("requestUser", true);

        HttpURLConnection conn = (HttpURLConnection) new URL(DIRECT_REFRESH_URL).openConnection();
        try {
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(15000);
            conn.setDoOutput(true);
            conn.setUseCaches(false);
            conn.setRequestProperty("Content-Type", "application/json");
            byte[] payload = req.toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload);
            }
            int code = conn.getResponseCode();
            String body = readStream(code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream());
            if (code < 200 || code >= 300) {
                throw new IOException(extractErrorMessage(body, "Ely.by refresh failed: HTTP " + code));
            }
            JsonObject json = JsonParser.parseString(body).getAsJsonObject();
            if (json.has("accessToken")) {
                account.accessToken = json.get("accessToken").getAsString();
            }
            if (json.has("clientToken")) {
                account.refreshToken = DIRECT_TOKEN_PREFIX + json.get("clientToken").getAsString();
            }
            if (json.has("selectedProfile") && json.get("selectedProfile").isJsonObject()) {
                JsonObject profile = json.getAsJsonObject("selectedProfile");
                account.profileId = formatUuid(profile.get("id").getAsString());
                account.username = profile.get("name").getAsString();
            }
            account.expiresAt = System.currentTimeMillis() + 86_400_000L;
            account.updateSkinFace();
        } finally {
            conn.disconnect();
        }
    }

    private void acquireAccountDetails(
            @NonNull LoginListener loginListener, Callable<Void> continuation,
            String code, boolean isRefresh
    ) {
        ProgressLayout.setProgress(ProgressLayout.AUTHENTICATE, 0);
        sExecutorService.execute(() -> {
            loginListener.setMaxLoginProgress(2);
            try {
                notifyProgress(loginListener, 1);
                acquireTokens(isRefresh, code);
                notifyProgress(loginListener, 2);
                mAccountInfo = acquireAccountData(mOAuthData.accessToken);
                continuation.call();
            } catch (Exception e) {
                Log.e("ElyByAuth", "Exception thrown during authentication", e);
                Tools.runOnUiThread(() -> loginListener.onLoginError(e));
            }
            ProgressLayout.clearProgress(ProgressLayout.AUTHENTICATE);
        });
    }

    private void fillAccount(Account acc) {
        acc.expiresAt = mExpiresAt;
        acc.authType = AuthType.ELY_BY;
        acc.accessToken = mOAuthData.accessToken;
        acc.refreshToken = mOAuthData.refreshToken;
        acc.username = mAccountInfo.username;
        acc.profileId = mAccountInfo.uuid;
        acc.xuid = null;
        acc.updateSkinFace();
    }

    private void acquireTokens(boolean isRefresh, String code) throws IOException, PresentableException {
        URL url = new URL(OAUTH_TOKEN_URL);
        String formData = CommonLoginUtils.convertToFormData(
                "client_id", "mojolauncher2",
                "client_secret", "o14Zb2Zzj0_k6o4kN0t1mIEhoQxeayn8hYi5VSX2q3NXrdQm5T2Q6wqsCfpv1vhu",
                "redirect_uri", "internalredirect://complete",
                isRefresh ? "refresh_token" : "code", code,
                "grant_type", isRefresh ? "refresh_token" : "authorization_code"
        );
        mOAuthData = CommonLoginUtils.exchangeAuthCode(url, formData);
        mExpiresAt = mOAuthData.expiresIn * 1000 + System.currentTimeMillis();
    }

    private ElyAccountInfo acquireAccountData(String accessToken) throws IOException, PresentableException {
        URL url = new URL(OAUTH_INFO_URL);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestProperty("Authorization", "Bearer " + accessToken);
        conn.setUseCaches(false);
        conn.connect();
        if (conn.getResponseCode() >= 200 && conn.getResponseCode() < 300) {
            try (InputStreamReader reader = new InputStreamReader(conn.getInputStream())) {
                return Tools.GLOBAL_GSON.fromJson(reader, ElyAccountInfo.class);
            } finally {
                conn.disconnect();
            }
        } else {
            throw CommonLoginUtils.getResponseThrowable(conn);
        }
    }

    private void notifyProgress(LoginListener listener, int step) {
        Tools.runOnUiThread(() -> listener.onLoginProgress(step));
        ProgressLayout.setProgress(ProgressLayout.AUTHENTICATE, step * 50);
    }

    private static String readStream(@Nullable InputStream stream) throws IOException {
        if (stream == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line);
            }
        }
        return sb.toString();
    }

    private static String extractErrorMessage(String body, String fallback) {
        try {
            JsonObject obj = JsonParser.parseString(body).getAsJsonObject();
            if (obj.has("errorMessage")) return obj.get("errorMessage").getAsString();
            if (obj.has("message")) return obj.get("message").getAsString();
        } catch (Exception ignored) {}
        return fallback;
    }

    private static String formatUuid(String raw) {
        if (raw == null) return "00000000-0000-0000-0000-000000000000";
        String clean = raw.replace("-", "").trim();
        if (clean.length() != 32) return raw;
        return clean.substring(0, 8) + "-"
                + clean.substring(8, 12) + "-"
                + clean.substring(12, 16) + "-"
                + clean.substring(16, 20) + "-"
                + clean.substring(20, 32);
    }

    private static class ElyAccountInfo {
        public String uuid;
        public String username;
    }
}
