package git.artdeell.nemesis.skins;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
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
import git.artdeell.nemesis.rust.RustClientManager;
import git.artdeell.nemesis.rust.RustConfigStore;
import git.artdeell.nemesis.utils.FileUtils;

/**
 * Puts a skin or a cape on the selected account.
 * Microsoft accounts upload skins to Mojang, while capes (and Ely.by / Offline skins & capes)
 * are equipped seamlessly inside the launcher for both Rust (the engine's own wardrobe in
 * {@code game-wardrobe/} + {@code nemesis-skins.json}, the {@code nemesis-cape.png} marker, and
 * the local skin fallback) and Java (CustomSkinLoader's {@code LocalSkin/} folder).
 */
public class SkinApplier {
    private static final String SKIN_UPLOAD_URL = "https://api.minecraftservices.com/minecraft/profile/skins";
    private static final String CUSTOM_SKIN_LOADER = "CustomSkinLoader";
    public static final String RUST_CAPE_FILE = "nemesis-cape.png";
    /** The skin file the Rust edition reads from `skins/` (the global fallback choice, see SkinChoice). */
    public static final String RUST_SKIN_FILE = "nemesis-skin.png";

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
                if (account.authType == AuthType.MICROSOFT && !cape) {
                    uploadToMicrosoft(account, texture, slim);
                    post(callback, true, R.string.skins_applied_toast, account.username);
                } else {
                    applyLocal(applicationContext, account, texture, slim, cape);
                    post(callback, true, cape ? R.string.capes_applied_local_toast : R.string.skins_applied_local_toast,
                            account.username);
                }
            } catch (Exception e) {
                Tools.showErrorRemote(applicationContext.getString(R.string.skins_upload_failed), e);
                post(callback, false, 0, null);
            }
        });
    }

    /**
     * The game plays a cape as a single texture in the usual 64x32 layout (its multiples keep the
     * layout too). The cape library hands out animated sprite sheets — frames stacked one under
     * the other — and a stacked file is not a valid cape: stacked ghost frames stretched over the
     * cape UVs. The first frame of the sheet is a proper cape texture, so that is what is stored.
     */
    private static byte[] capeTexture(byte[] png) {
        SkinTexture.Frames frames = SkinTexture.decode(png, true);
        if (frames == null || frames.bitmaps.length == 0) return png;
        if (frames.bitmaps.length == 1) {
            frames.bitmaps[0].recycle();
            return png;
        }
        Bitmap first = frames.bitmaps[0];
        try {
            ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
            first.compress(Bitmap.CompressFormat.PNG, 100, outputStream);
            return outputStream.toByteArray();
        } finally {
            for (Bitmap frame : frames.bitmaps) {
                if (frame != null && !frame.isRecycled()) frame.recycle();
            }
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

    private static void applyLocal(Context context, Account account, byte[] png, boolean slim, boolean cape) throws IOException {
        File directory = new File(Tools.DIR_DATA, "skins");
        FileUtils.ensureDirectory(directory);
        String key = account.getStorageKey();
        File stored = new File(directory, key + (cape ? "_cape" : "") + ".png");
        try (FileOutputStream outputStream = new FileOutputStream(stored)) {
            outputStream.write(png);
        }
        // `stored` keeps the choice for the next launch (syncActiveCapeToRust / syncActiveSkinToRust).
        if (!cape) {
            try (FileOutputStream outputStream = new FileOutputStream(new File(directory, key + ".model"))) {
                outputStream.write((slim ? "slim" : "classic").getBytes(StandardCharsets.UTF_8));
            }
            account.setSkinFaceFromTexture(BitmapFactory.decodeByteArray(png, 0, png.length));
            // The Rust edition reads a global fallback skin from `skins/` (per-account wardrobe
            // choices made in-game take precedence over this one). Best effort: a failure here
            // must not fail the skin apply itself.
            try {
                syncSkinBytesToRust(context, png, slim);
            } catch (Throwable t) {
                android.util.Log.w("SkinApplier", "Could not sync equipped skin to Rust", t);
            }
        } else {
            syncCapeBytesToRust(context, png);
        }
        syncToCustomSkinLoader(png, cape, account.username);
    }

    /** The Java game's copy of the equipped texture, as CustomSkinLoader reads it. */
    private static void syncToCustomSkinLoader(byte[] png, boolean cape, String username) {
        if (png == null) return;
        File gameDirectory = gameDirectory();
        if (gameDirectory == null) return;
        File cslRoot = new File(gameDirectory, CUSTOM_SKIN_LOADER);
        try {
            writeCustomSkinLoaderTexture(cslRoot, cape, username, png);
            ensureCustomSkinLoaderConfig(cslRoot);
        } catch (Throwable t) {
            android.util.Log.w("SkinApplier", "Could not hand the " + (cape ? "cape" : "skin")
                    + " to CustomSkinLoader", t);
        }
    }

    /**
     * Writes a texture where CustomSkinLoader's own local profile looks for it:
     * {@code LocalSkin/skins/<name>.png} and {@code LocalSkin/capes/<name>.png} under the mod's
     * folder.
     *
     * <p>The old place, {@code CustomSkinLoader/capes/<name>.png}, held a copy no configuration
     * pointed at: CustomSkinLoader reads a local path relative to its own folder, and its
     * built-in LocalSkin profile ({@code LocalSkin/capes/{USERNAME}.png}) is what the default
     * configuration resolves, so an equipped cape never reached the Java game. Every account's
     * name gets a copy — the game looks a texture up by the name it plays as, and the launcher
     * cannot know whether that is this account's name or a profile's.
     */
    private static void writeCustomSkinLoaderTexture(File cslRoot, boolean cape, String username, byte[] png)
            throws IOException {
        if (username == null || username.trim().isEmpty()) return;
        username = username.trim();
        File target = new File(new File(cslRoot, "LocalSkin"), cape ? "capes" : "skins");
        FileUtils.ensureDirectory(target);
        File name = new File(target, username + ".png");
        try (OutputStream outputStream = new FileOutputStream(name)) {
            outputStream.write(png);
        }
    }

    /** Removes the cape the launcher handed CustomSkinLoader, so the account's own shows again. */
    private static void removeCustomSkinLoaderCape(String username) {
        if (username == null || username.trim().isEmpty()) return;
        File gameDirectory = gameDirectory();
        if (gameDirectory == null) return;
        File cslRoot = new File(gameDirectory, CUSTOM_SKIN_LOADER);
        File name = new File(new File(new File(cslRoot, "LocalSkin"), "capes"), username.trim() + ".png");
        if (name.isFile()) //noinspection ResultOfMethodCallIgnored
            name.delete();
    }

    /**
     * Points CustomSkinLoader's load list at the files the launcher writes.
     *
     * <p>The file is the mod's own configuration, so only its load list is rewritten: an invalid
     * one would cost every other source the player configured. It is a JSON object of options
     * and {@code loadlist} entries ({@code {"name", "type", "skin", "cape"}}, an {@code elytra}
     * optional); the old writer emitted an object with {@code "enable"} instead, which the mod's
     * deserializer cannot read, and a {@code "type": "Legacy"} entry whose paths did not exist.
     * CustomSkinLoader treats a config it cannot read as missing and replaces it, so a broken one
     * silently dropped the player's list too.
     */
    static void ensureCustomSkinLoaderConfig(File cslRoot) {
        try {
            File cfg = new File(cslRoot, "CustomSkinLoader.json");
            org.json.JSONObject root = null;
            if (cfg.isFile()) {
                try {
                    root = new org.json.JSONObject(
                            org.apache.commons.io.FileUtils.readFileToString(cfg, StandardCharsets.UTF_8));
                } catch (Throwable broken) {
                    // Unreadable: replaced with the entry the launcher needs, below.
                    android.util.Log.w("SkinApplier", "Rewriting an unreadable CustomSkinLoader.json", broken);
                }
            }
            if (root == null) root = new org.json.JSONObject();
            org.json.JSONArray loadlist = root.optJSONArray("loadlist");
            if (loadlist == null) {
                loadlist = new org.json.JSONArray();
                root.put("loadlist", loadlist);
            }
            boolean local = false;
            for (int i = 0; i < loadlist.length(); i++) {
                org.json.JSONObject entry = loadlist.optJSONObject(i);
                if (entry == null || !"LocalSkin".equals(entry.optString("name"))) continue;
                // The entry an older build wrote points at `CustomSkinLoader/capes/`, a folder
                // this launcher no longer writes and now empties; kept, it would name a file
                // that is not there and no cape would show. Replaced with the entry below.
                String paths = entry.optString("cape") + entry.optString("skin");
                local = !paths.contains("CustomSkinLoader/");
                if (!local) loadlist.remove(i);
                break;
            }
            if (!local) {
                // The mod's own default load list, with the local profile that names the files
                // written above. Priority is a number, lower first, as the mod's own defaults.
                org.json.JSONObject first = new org.json.JSONObject();
                first.put("name", "LocalSkin");
                first.put("type", "Legacy");
                first.put("checkPNG", false);
                first.put("model", "auto");
                first.put("skin", "LocalSkin/skins/{USERNAME}.png");
                first.put("cape", "LocalSkin/capes/{USERNAME}.png");
                first.put("elytra", "LocalSkin/elytras/{USERNAME}.png");
                first.put("priority", 710);
                org.json.JSONObject optifine = new org.json.JSONObject();
                optifine.put("name", "OptiFine");
                optifine.put("type", "Legacy");
                optifine.put("checkPNG", false);
                optifine.put("model", "auto");
                optifine.put("cape", "https://optifine.net/capes/{USERNAME}.png");
                optifine.put("priority", 810);
                org.json.JSONObject mojang = new org.json.JSONObject();
                mojang.put("name", "Mojang");
                mojang.put("type", "MojangAPI");
                mojang.put("priority", 920);
                // Local files first, then the account's own skin: the launcher's choice wins over
                // whatever the profile still has on Mojang. A source the player already listed
                // is not added twice.
                loadlist.put(first);
                for (org.json.JSONObject entry : new org.json.JSONObject[]{optifine, mojang}) {
                    boolean present = false;
                    for (int i = 0; i < loadlist.length(); i++) {
                        org.json.JSONObject other = loadlist.optJSONObject(i);
                        if (other != null && entry.optString("name").equals(other.optString("name"))) {
                            present = true;
                            break;
                        }
                    }
                    if (!present) loadlist.put(entry);
                }
            }
            // The copy an older build wrote where no configuration looked for it.
            File orphan = new File(cslRoot, "capes");
            File[] orphans = orphan.listFiles();
            if (orphans != null) {
                for (File file : orphans) {
                    if (file.isFile() && file.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".png")) {
                        //noinspection ResultOfMethodCallIgnored
                        file.delete();
                    }
                }
            }
            // An older build wrote `"enable"`, which the mod does not know; cape loading is its
            // own option.
            root.remove("enable");
            if (!root.has("enableCape")) root.put("enableCape", true);
            if (!root.has("enableTransparentSkin")) root.put("enableTransparentSkin", true);
            File part = new File(cslRoot, "CustomSkinLoader.json.part");
            try (FileOutputStream fos = new FileOutputStream(part)) {
                fos.write(root.toString(4).getBytes(StandardCharsets.UTF_8));
                fos.write('\n');
            }
            //noinspection ResultOfMethodCallIgnored
            part.renameTo(cfg);
        } catch (Throwable t) {
            android.util.Log.w("SkinApplier", "Could not write CustomSkinLoader.json", t);
        }
    }

    // ---- The wardrobe the Rust engine itself reads ----

    /**
     * Where the engine keeps the image of the cape the launcher equipped.
     *
     * <p>{@code nemesis-cape.png} beside {@code options.txt} is only a marker: the engine never
     * draws it. A cape is drawn from the atlas, and the only way into the atlas is a wardrobe
     * choice — {@code nemesis-skins.json}'s {@code "cape": {"local": "<id>"}} for the playing
     * profile, whose image is {@code <player dir>/game-wardrobe/images/<id>.png}.
     */
    static final String WARDROBE_DIR = "game-wardrobe";
    static final String WARDROBE_IMAGES = "images";
    static final String PROFILE_FILE = "nemesis-skins.json";
    /**
     * The id the wardrobe stores the launcher's cape under. A wardrobe id is normally the
     * SHA-256 of an image, which {@code Library::image} insists on; this one is not, so the
     * patched engine resolves it by name before it ever asks the library.
     */
    static final String WARDROBE_CAPE_ID = "nemesis-cape";

    /**
     * Puts the equipped cape where the game draws it from: the wardrobe image, and the chosen
     * cape of every profile the engine may play as.
     *
     * <p>Why this and not only the {@code nemesis-cape.png} beside {@code options.txt}: the game
     * draws a cape from the texture atlas, and the player's own cape reaches it only through the
     * wardrobe. The engine's {@code wardrobe_cape} resolves the profile's {@code CapeChoice} and
     * uploads the image of {@code game-wardrobe/images/<id>.png}; the marker file only says a
     * cape is equipped. A user who equipped one saw nothing in game, because the wardrobe never
     * held the picture.
     */
    static void writeWardrobeCape(File dir, byte[] png) throws IOException {
        if (dir == null || png == null) return;
        FileUtils.ensureDirectory(dir);
        File images = new File(new File(dir, WARDROBE_DIR), WARDROBE_IMAGES);
        FileUtils.ensureDirectory(images);
        File image = new File(images, WARDROBE_CAPE_ID + ".png");
        File tmp = new File(images, WARDROBE_CAPE_ID + ".png.part");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            fos.write(png);
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(image);
        for (String key : wardrobeProfileKeys(dir)) {
            selectWardrobeCape(dir, key, WARDROBE_CAPE_ID);
        }
    }

    /**
     * Takes the launcher's cape out of the wardrobe, and out of the engine's drawers. The
     * profiles' choices go back to the account's own cape: an image named in
     * {@code nemesis-skins.json} that is not in {@code game-wardrobe/images} makes the engine's
     * {@code cape_image} fail, and the wardrobe preview then shows a warning instead of the
     * account's cape.
     */
    private static void clearWardrobeCape(File dir) {
        if (dir == null) return;
        File images = new File(new File(dir, WARDROBE_DIR), WARDROBE_IMAGES);
        File[] files = images.listFiles();
        if (files != null) {
            for (File file : files) {
                // the image, and a `.part` a kill mid-write may have left
                if (file.isFile() && file.getName().startsWith(WARDROBE_CAPE_ID)) {
                    //noinspection ResultOfMethodCallIgnored
                    file.delete();
                }
            }
        }
        File profiles = new File(dir, PROFILE_FILE);
        if (profiles.isFile()) {
            try {
                org.json.JSONObject all = new org.json.JSONObject(
                        org.apache.commons.io.FileUtils.readFileToString(profiles, StandardCharsets.UTF_8));
                java.util.Iterator<String> keys = all.keys();
                boolean changed = false;
                while (keys.hasNext()) {
                    org.json.JSONObject entry = all.optJSONObject(keys.next());
                    org.json.JSONObject choice = entry == null ? null : entry.optJSONObject("cape");
                    if (choice != null && WARDROBE_CAPE_ID.equals(choice.optString("local"))) {
                        entry.put("cape", new org.json.JSONObject().put("account", org.json.JSONObject.NULL));
                        changed = true;
                    }
                }
                if (changed) {
                    File tmp = new File(dir, PROFILE_FILE + ".part");
                    try (FileOutputStream fos = new FileOutputStream(tmp)) {
                        fos.write(all.toString(2).getBytes(StandardCharsets.UTF_8));
                        fos.write('\n');
                    }
                    //noinspection ResultOfMethodCallIgnored
                    tmp.renameTo(profiles);
                }
            } catch (Throwable t) {
                android.util.Log.w("SkinApplier", "Could not clear the cape in " + PROFILE_FILE, t);
            }
        }
        removeRustCapeFile(dir);
    }

    /**
     * The profiles {@code nemesis-skins.json} must name. The engine keys a profile on the
     * account's bare UUID (Microsoft; {@code ely<uuid>} for Ely.by) or {@code offline:<name>}, as
     * {@code RustAccountSync} writes them; {@code ""} is the key it reads when no profile is
     * playing. {@code CapeChoice::load} reads that one key alone (it has no fallback), so every
     * key the file already holds is kept and named: the launcher cannot know which profile the
     * engine will play as before the world opens, and a profile that made a skin choice of its
     * own already has an entry.
     */
    private static List<String> wardrobeProfileKeys(File dir) {
        List<String> keys = new ArrayList<>();
        File file = new File(dir, PROFILE_FILE);
        if (file.isFile()) {
            try {
                org.json.JSONObject all = new org.json.JSONObject(
                        org.apache.commons.io.FileUtils.readFileToString(file, StandardCharsets.UTF_8));
                java.util.Iterator<String> it = all.keys();
                while (it.hasNext()) keys.add(it.next());
            } catch (Throwable ignored) {
                // an unreadable file is replaced below
            }
        }
        try {
            Account current = Accounts.getCurrent();
            // An offline account's name is the engine's whole key; the empty key is the choice
            // every profile falls back to, which is added below in any case.
            if (current != null && current.username != null
                    && (current.authType == AuthType.LOCAL || current.isLocal())) {
                String key = "offline:" + current.username.trim();
                if (!keys.contains(key)) keys.add(key);
            } else if (current != null && current.profileId != null && !current.profileId.isEmpty()) {
                String undashed = current.profileId.replace("-", "").toLowerCase();
                String key = (current.authType == AuthType.ELY_BY ? "ely" : "") + undashed;
                if (!keys.contains(key)) keys.add(key);
            }
        } catch (Throwable ignored) {
            // the entries already in the file are still named below
        }
        if (!keys.contains("")) keys.add("");
        return keys;
    }

    /**
     * Names the cape {@code id} as the choice of the profile {@code key} in
     * {@code nemesis-skins.json}, keeping every other value of the file: the skin choice, the
     * model, and the capes of the other profiles.
     */
    private static void selectWardrobeCape(File dir, String key, String id) {
        File file = new File(dir, PROFILE_FILE);
        org.json.JSONObject all;
        if (file.isFile()) {
            try {
                all = new org.json.JSONObject(
                        org.apache.commons.io.FileUtils.readFileToString(file, StandardCharsets.UTF_8));
            } catch (Throwable e) {
                // A file the engine cannot read is a file the engine starts over from; replacing
                // it loses nothing it would have kept.
                android.util.Log.w("SkinApplier", "Rewriting an unreadable " + PROFILE_FILE, e);
                all = new org.json.JSONObject();
            }
        } else {
            all = new org.json.JSONObject();
        }
        try {
            org.json.JSONObject entry = all.optJSONObject(key);
            if (entry == null) entry = new org.json.JSONObject();
            // The engine's CapeChoice: {"local": "<id>"} for an image of the wardrobe,
            // {"account": null} and {"hidden": null} for the other two.
            entry.put("cape", new org.json.JSONObject().put("local", id));
            all.put(key, entry);
            File tmp = new File(dir, PROFILE_FILE + ".part");
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                fos.write(all.toString(2).getBytes(StandardCharsets.UTF_8));
                fos.write('\n');
            }
            //noinspection ResultOfMethodCallIgnored
            tmp.renameTo(file);
        } catch (Throwable t) {
            android.util.Log.w("SkinApplier", "Could not choose the cape in " + PROFILE_FILE, t);
        }
    }

    /** Syncs the current account's locally equipped skin (if any) into Rust's player directories. */
    public static void syncActiveSkinToRust(Context context) {
        try {
            Account account = Accounts.getCurrent();
            if (account == null) return;
            File skinsDir = new File(Tools.DIR_DATA, "skins");
            String key = account.getStorageKey();
            File stored = new File(skinsDir, key + ".png");
            File modelFile = new File(skinsDir, key + ".model");
            if (stored.isFile()) {
                byte[] bytes = org.apache.commons.io.FileUtils.readFileToByteArray(stored);
                boolean slim = false;
                if (modelFile.isFile()) {
                    try {
                        slim = new String(org.apache.commons.io.FileUtils.readFileToByteArray(modelFile),
                                StandardCharsets.UTF_8).trim().equalsIgnoreCase("slim");
                    } catch (Throwable ignored) {
                        // fall back to classic
                    }
                }
                syncSkinBytesToRust(context, bytes, slim);
                return;
            }
            removeRustSkinFile(context.getFilesDir());
            removeRustSkinFile(new File(context.getFilesDir(), "starling"));
            removeRustSkinFile(RustClientManager.sharedRustFolder(context));
            removeRustSkinFile(RustClientManager.getActiveGameDir(context));
        } catch (Throwable ignored) {}
    }

    private static void syncSkinBytesToRust(Context context, byte[] png, boolean slim) throws IOException {
        for (File dir : rustPlayerDirs(context)) {
            writeSkinFile(dir, png, slim);
        }
    }

    private static void writeSkinFile(File dir, byte[] png, boolean slim) throws IOException {
        if (dir == null) return;
        FileUtils.ensureDirectory(dir);
        File skinsDir = new File(dir, "skins");
        FileUtils.ensureDirectory(skinsDir);
        org.apache.commons.io.FileUtils.writeByteArrayToFile(new File(skinsDir, RUST_SKIN_FILE), png);
        writeSunrisePlayerSkin(dir, slim);
    }

    /** Sets the global fallback skin choice in nemesis-player.txt (`key:value` lines, no spaces). */
    private static void writeSunrisePlayerSkin(File dir, boolean slim) throws IOException {
        File target = new File(dir, "nemesis-player.txt");
        java.util.List<String> kept = new java.util.ArrayList<>();
        if (target.isFile()) {
            try (java.io.BufferedReader reader = new java.io.BufferedReader(
                    new java.io.InputStreamReader(new FileInputStream(target), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String l = line.trim();
                    if (l.startsWith("skin:") || l.startsWith("model:")) continue;
                    if (!l.isEmpty()) kept.add(l);
                }
            }
        }
        kept.add("skin:" + RUST_SKIN_FILE);
        kept.add("model:" + (slim ? "slim" : "classic"));
        File tmp = new File(dir, "nemesis-player.txt.part");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            for (String line : kept) {
                fos.write((line + "\n").getBytes(StandardCharsets.UTF_8));
            }
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(target);
    }

    private static void removeRustSkinFile(File dir) {
        if (dir == null) return;
        File target = new File(new File(dir, "skins"), RUST_SKIN_FILE);
        if (target.exists()) //noinspection ResultOfMethodCallIgnored
            target.delete();
        // Drop only the global skin line when it is exactly ours; keep everything else.
        File playerTxt = new File(dir, "nemesis-player.txt");
        try {
            if (!playerTxt.isFile()) return;
            java.util.List<String> kept = new java.util.ArrayList<>();
            boolean changed = false;
            try (java.io.BufferedReader reader = new java.io.BufferedReader(
                    new java.io.InputStreamReader(new FileInputStream(playerTxt), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String l = line.trim();
                    if (l.equals("skin:" + RUST_SKIN_FILE)) { changed = true; continue; }
                    if (!l.isEmpty()) kept.add(l);
                }
            }
            if (!changed) return;
            File tmp = new File(dir, "nemesis-player.txt.part");
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                for (String line : kept) {
                    fos.write((line + "\n").getBytes(StandardCharsets.UTF_8));
                }
            }
            //noinspection ResultOfMethodCallIgnored
            tmp.renameTo(playerTxt);
        } catch (Throwable ignored) {}
    }

    /**
     * Syncs the current account's locally equipped cape (if any) into Rust's player directories:
     * the marker file the engine's patches read, and the wardrobe image and choice that are what
     * it draws. Also runs on every account sync, so the choice survives the game rewriting its
     * settings and a profile switch.
     */
    public static void syncActiveCapeToRust(Context context) {
        try {
            Account account = Accounts.getCurrent();
            if (account == null) return;
            File stored = new File(new File(Tools.DIR_DATA, "skins"), account.getStorageKey() + "_cape.png");
            if (stored.isFile()) {
                byte[] raw = org.apache.commons.io.FileUtils.readFileToByteArray(stored);
                // Older builds stored the whole sprite sheet here; normalize to a single cape
                // frame and heal the stored file, so the engine and CustomSkinLoader always see
                // a valid 64x32-layout cape.
                byte[] bytes = capeTexture(raw);
                if (!java.util.Arrays.equals(raw, bytes)) {
                    try {
                        org.apache.commons.io.FileUtils.writeByteArrayToFile(stored, bytes);
                    } catch (Throwable ignored) {
                        // the normalized bytes are still forwarded below
                    }
                }
                syncCapeBytesToRust(context, bytes);
            } else {
                // No cape equipped: nothing of it may be left where the engine would draw it,
                // in the same folders the equip path writes.
                for (File dir : rustPlayerDirs(context)) {
                    removeRustCapeFile(dir);
                    clearWardrobeCape(dir);
                }
                removeCustomSkinLoaderCape(account.username);
            }
        } catch (Throwable ignored) {}
    }

    private static void syncCapeBytesToRust(Context context, byte[] png) throws IOException {
        byte[] normalized = normalizeCapeForRust(png);
        for (File dir : rustPlayerDirs(context)) {
            writeCapeFile(dir, normalized);
            // The file above only marks that a cape is equipped; this is what the game draws.
            try {
                writeWardrobeCape(dir, normalized);
            } catch (Throwable t) {
                android.util.Log.w("SkinApplier", "Could not put the cape in the wardrobe at " + dir, t);
            }
        }
        ensureCapeModelPart(context);
    }

    /**
     * The Rust engine reads a cape only at 64x32 (or the older 22x17): its {@code read_cape}
     * rejects every other size with "A cape is 64x32 (or the older 22x17) pixels". The cape
     * libraries hand out HD sheets — a 128x64 or larger frame is normal there — and such a file
     * was written as it came, so the engine refused it and no cape appeared in game. The file
     * for the engine is therefore always scaled to 64x32; the Java edition keeps the original
     * through CustomSkinLoader, which has no such limit.
     */
    private static byte[] normalizeCapeForRust(byte[] png) {
        if (png == null) return null;
        Bitmap bitmap = BitmapFactory.decodeByteArray(png, 0, png.length);
        if (bitmap == null) return png;
        try {
            int width = bitmap.getWidth();
            int height = bitmap.getHeight();
            if ((width == 64 && height == 32) || (width == 22 && height == 17)) return png;
            Bitmap scaled = Bitmap.createScaledBitmap(bitmap, 64, 32, true);
            if (scaled == null) return png;
            try {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                if (!scaled.compress(Bitmap.CompressFormat.PNG, 100, out)) return png;
                return out.toByteArray();
            } finally {
                if (scaled != bitmap) scaled.recycle();
            }
        } catch (RuntimeException e) {
            android.util.Log.w("SkinApplier", "Could not scale the cape for the Rust engine", e);
            return png;
        } finally {
            bitmap.recycle();
        }
    }

    /**
     * What the launcher knows about the cape the Rust edition should be wearing: where the file
     * was written, whether it is there, and at what size. The engine reads a cape only at 64x32,
     * so the size is the difference between a cape that shows and one that is silently refused.
     */
    public static String capeReport(Context context) {
        StringBuilder report = new StringBuilder();
        for (File dir : rustPlayerDirs(context)) {
            File cape = new File(dir, RUST_CAPE_FILE);
            report.append(cape.getPath());
            if (!cape.isFile()) {
                report.append("  - missing");
            } else {
                report.append("  - ").append(cape.length()).append(" bytes");
                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(cape.getAbsolutePath(), bounds);
                if (bounds.outWidth > 0) {
                    report.append(", ").append(bounds.outWidth).append("x").append(bounds.outHeight);
                }
            }
            // The file above only says a cape is equipped; the game draws the wardrobe's image.
            File wardrobe = new File(new File(new File(dir, WARDROBE_DIR), WARDROBE_IMAGES),
                    WARDROBE_CAPE_ID + ".png");
            report.append(wardrobe.isFile() ? "  wardrobe image ok" : "  no wardrobe image");
            File profiles = new File(dir, PROFILE_FILE);
            if (profiles.isFile()) {
                try {
                    org.json.JSONObject all = new org.json.JSONObject(
                            org.apache.commons.io.FileUtils.readFileToString(profiles, StandardCharsets.UTF_8));
                    boolean chosen = false;
                    java.util.Iterator<String> keys = all.keys();
                    while (keys.hasNext()) {
                        org.json.JSONObject entry = all.optJSONObject(keys.next());
                        org.json.JSONObject choice = entry == null ? null : entry.optJSONObject("cape");
                        if (choice != null && WARDROBE_CAPE_ID.equals(choice.optString("local"))) chosen = true;
                    }
                    report.append(chosen ? "  chosen in " + PROFILE_FILE : "  not chosen in " + PROFILE_FILE);
                } catch (Throwable t) {
                    report.append("  " + PROFILE_FILE + " unreadable");
                }
            } else {
                report.append("  no " + PROFILE_FILE);
            }
            report.append('\n');
        }
        File csl = new File(gameDirectory(), CUSTOM_SKIN_LOADER);
        File cslCape = new File(new File(csl, "LocalSkin"), "capes");
        report.append("Java (CustomSkinLoader): ")
                .append(new File(csl, "CustomSkinLoader.json").isFile() ? "config ok" : "no config");
        String[] names = cslCape.list();
        report.append(", ").append(names == null ? 0 : names.length).append(" cape file(s)\n");
        return report.toString();
    }

    /**
     * Every folder the Rust engine may treat as the player directory on this device.
     *
     * <p>The engine runs with {@code current_dir} = the shared Starling folder when the storage
     * probe passed, otherwise the app's own files dir — and a profile appends
     * {@code profiles/profile-<n>} to either. The launcher's own idea of the active folder only
     * follows the shared folder, so a device that fell back to private storage (or the other way
     * round between launches) would otherwise get a cape written where the game never looks.</p>
     */
    static List<File> rustPlayerDirs(Context context) {
        List<File> dirs = new ArrayList<>();
        File files = context.getFilesDir();
        dirs.add(files);
        dirs.add(new File(files, "starling"));
        File shared = RustClientManager.sharedRustFolder(context);
        if (shared != null) dirs.add(shared);
        dirs.add(RustClientManager.getActiveGameDir(context));
        int profile = new RustConfigStore(context).getProfile();
        if (profile > 0) {
            String sub = "profiles/profile-" + profile;
            dirs.add(new File(files, sub));
            if (shared != null) dirs.add(new File(shared, sub));
        }
        return dirs;
    }

    /**
     * The engine hides every cape while Options &gt; Skin Customization &gt; Cape is off, and an
     * options.txt without the key (a fresh profile, or one the game rewrote before this existed)
     * reads as off — the equipped cape was written to disk but never rendered. Equipping a cape
     * means the player wants to see it, so turn the model part on before the game next reads it.
     */
    private static void ensureCapeModelPart(Context context) {
        try {
            new RustConfigStore(context).setOption("modelPart_cape", "true");
        } catch (Throwable t) {
            android.util.Log.w("SkinApplier", "Could not enable the cape model part", t);
        }
    }

    private static void writeCapeFile(File dir, byte[] png) throws IOException {
        if (dir == null) return;
        FileUtils.ensureDirectory(dir);
        File target = new File(dir, RUST_CAPE_FILE);
        File tmp = new File(dir, RUST_CAPE_FILE + ".part");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            fos.write(png);
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(target);
    }

    private static void removeRustCapeFile(File dir) {
        if (dir == null) return;
        File target = new File(dir, RUST_CAPE_FILE);
        if (target.exists()) //noinspection ResultOfMethodCallIgnored
            target.delete();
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
