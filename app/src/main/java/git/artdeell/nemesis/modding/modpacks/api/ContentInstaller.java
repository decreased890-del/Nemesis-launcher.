package git.artdeell.nemesis.modding.modpacks.api;

import android.widget.Toast;

import com.kdt.mcgui.ProgressLayout;

import org.apache.commons.io.IOUtils;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.util.Enumeration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import git.artdeell.nemesis.NemesisApplication;
import git.artdeell.nemesis.R;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.downloader.DownloadCancelledException;
import git.artdeell.nemesis.instances.Instance;
import git.artdeell.nemesis.instances.Instances;
import git.artdeell.nemesis.modding.modpacks.models.Constants;
import git.artdeell.nemesis.modding.modpacks.models.ModDetail;
import git.artdeell.nemesis.modding.modpacks.models.SearchFilters;
import git.artdeell.nemesis.progresskeeper.DownloaderProgressWrapper;
import git.artdeell.nemesis.rust.RustClientManager;
import git.artdeell.nemesis.utils.DownloadUtils;
import git.artdeell.nemesis.utils.FileUtils;
import git.artdeell.nemesis.utils.lifecycle.ContextExecutor;

/**
 * Installs a single file (mod, resource pack, shader or world) into the selected instance.
 * Modpacks are handled by {@link ModpackInstaller} instead, since they create their own instance.
 */
public class ContentInstaller {
    /** Passed as the version index to install the best version for the selected instance */
    public static final int VERSION_AUTO = -1;

    private static final String DIR_MODS = "mods";
    private static final String DIR_RESOURCEPACKS = "resourcepacks";
    private static final String DIR_SHADERPACKS = "shaderpacks";
    private static final String DIR_SAVES = "saves";
    private static final Pattern VERSION_TOKEN = Pattern.compile("\\d+(?:\\.\\d+)*");

    /** Thrown when there is no instance the content could be installed into */
    public static class NoInstanceException extends IOException {
        public NoInstanceException() {
            super("No instance is selected");
        }
    }

    /** Thrown when the downloaded archive does not contain a Minecraft world */
    public static class InvalidWorldException extends IOException {
        public InvalidWorldException() {
            super("The archive does not contain a Minecraft world");
        }
    }

    /**
     * Downloads and installs a file in the background, reporting the progress on the progress layout.
     * Must be called from the main thread.
     */
    public static void handleInstallation(android.content.Context context, ModDetail detail, int versionIndex) {
        // Same guard as modpack installations: the progress does not start immediately,
        // so this prevents two concurrent installations.
        ProgressLayout.setProgress(ProgressLayout.INSTALL_MODPACK, 0, R.string.global_waiting);
        ProgressLayout.setTitle(ProgressLayout.INSTALL_MODPACK, detail.title);
        NemesisApplication.sExecutorService.execute(() -> {
            try {
                if (detail.apiSource == Constants.SOURCE_SUNRISE || RustClientManager.isRustMode(context)) {
                    String importedName = installIntoRust(context, detail, versionIndex);
                    ContextExecutor.executeActivity(activity -> Toast.makeText(activity,
                            activity.getString(R.string.rust_handing_to_client, importedName),
                            Toast.LENGTH_SHORT).show());
                    return;
                }
                String destination = install(detail, versionIndex);
                final boolean needsLoader = detail.contentType == SearchFilters.CONTENT_MOD
                        && !hasModLoader(Instances.loadSelectedInstance());
                ContextExecutor.executeActivity(activity -> {
                    Toast.makeText(activity, activity.getString(R.string.content_install_toast_success, destination),
                            Toast.LENGTH_SHORT).show();
                    if (needsLoader) {
                        Toast.makeText(activity, R.string.content_install_mod_needs_loader, Toast.LENGTH_LONG).show();
                    }
                });
            } catch (DownloadCancelledException e) {
                // cancelled by the user: nothing to report
            } catch (NoInstanceException e) {
                ContextExecutor.executeActivity(activity -> Toast.makeText(activity,
                        R.string.content_install_no_instance, Toast.LENGTH_LONG).show());
            } catch (InvalidWorldException e) {
                Tools.showErrorRemote(context, R.string.content_install_world_invalid, e);
            } catch (IOException e) {
                Tools.showErrorRemote(context, R.string.content_install_download_failed, e);
            } finally {
                ProgressLayout.clearProgress(ProgressLayout.INSTALL_MODPACK);
            }
        });
    }

    private static String installIntoRust(android.content.Context context, ModDetail detail, int versionIndex)
            throws IOException {
        if (!RustClientManager.isInstalled(context)) {
            ContextExecutor.executeActivity(activity -> Toast.makeText(activity,
                    R.string.rust_install_needed, Toast.LENGTH_LONG).show());
            throw new DownloadCancelledException();
        }
        if (detail.versionUrls == null || detail.versionUrls.length == 0) {
            throw new IOException("The project has no downloadable versions");
        }
        if (versionIndex < 0) versionIndex = pickRustVersionIndex(detail);
        if (versionIndex >= detail.versionUrls.length) throw new IOException("Unknown version index");
        String url = detail.versionUrls[versionIndex];
        if (url == null || url.isEmpty()) throw new IOException("The version has no download url");
        String hash = detail.versionHashes != null && versionIndex < detail.versionHashes.length
                ? detail.versionHashes[versionIndex] : null;
        String fileName = fileNameOf(detail, versionIndex, url);
        File gameDir = RustClientManager.getActiveGameDir(context);
        byte[] buffer = new byte[8192];

        if (detail.contentType == SearchFilters.CONTENT_WORLD) {
            File archive = new File(new File(Tools.DIR_CACHE, "worlds"), fileName);
            try {
                download(url, hash, archive, buffer);
                File destination = extractWorld(archive, new File(gameDir, DIR_SAVES), fileName);
                return DIR_SAVES + "/" + destination.getName();
            } finally {
                //noinspection ResultOfMethodCallIgnored
                archive.delete();
            }
        }

        if (detail.contentType == SearchFilters.CONTENT_MOD
                && detail.apiSource != Constants.SOURCE_SUNRISE
                && fileName.toLowerCase(java.util.Locale.ROOT).endsWith(".jar")) {
            File tmpJar = new File(new File(Tools.DIR_CACHE, "rust-port"), fileName);
            try {
                download(url, hash, tmpJar, buffer);
                String modId = RustClientManager.portJavaMod(context, tmpJar);
                return "sunrise-mods/" + modId;
            } finally {
                //noinspection ResultOfMethodCallIgnored
                tmpJar.delete();
            }
        }

        String subDir;
        if (detail.contentType == SearchFilters.CONTENT_RESOURCEPACK) {
            subDir = DIR_RESOURCEPACKS;
        } else if (detail.contentType == SearchFilters.CONTENT_SHADER) {
            subDir = DIR_SHADERPACKS;
        } else if ("Native Mod".equals(detail.loader) || fileName.endsWith(".hnmod")) {
            subDir = "sunrise-native-mods";
        } else {
            subDir = "sunrise-mods";
        }

        File destination = new File(new File(gameDir, subDir), fileName);
        FileUtils.ensureParentDirectory(destination);
        if (detail.apiSource == Constants.SOURCE_SUNRISE) {
            DownloadUtils.downloadFileMonitored(url, destination, buffer,
                    new DownloaderProgressWrapper(R.string.content_download_downloading,
                            ProgressLayout.INSTALL_MODPACK));
            if (hash != null && !hash.isEmpty()) {
                try {
                    if (!hash.equalsIgnoreCase(RustClientManager.sha256(destination))) {
                        //noinspection ResultOfMethodCallIgnored
                        destination.delete();
                        throw new IOException("SHA-256 verification failed for " + fileName);
                    }
                } catch (IOException e) {
                    throw e;
                } catch (Exception e) {
                    throw new IOException("Could not verify SHA-256", e);
                }
            }
        } else {
            download(url, hash, destination, buffer);
        }
        return subDir + "/" + fileName;
    }

    private static int pickRustVersionIndex(ModDetail detail) {
        if (detail != null && detail.mcVersionNames != null) {
            for (int i = 0; i < detail.mcVersionNames.length && i < detail.versionUrls.length; i++) {
                if ("1.21.11".equals(detail.mcVersionNames[i])) return i;
            }
        }
        return 0;
    }

    /**
     * Installs into an explicit Java {@link Instance}, or into Rust Mode when {@code targetInstance == null}.
     */
    public static String installIntoTarget(android.content.Context context,
                                           @androidx.annotation.Nullable Instance targetInstance,
                                           ModDetail detail, int versionIndex) throws IOException {
        if (targetInstance == null || detail.apiSource == Constants.SOURCE_SUNRISE) {
            return installIntoRust(context, detail, versionIndex);
        }
        if (detail.versionUrls == null || detail.versionUrls.length == 0) {
            throw new IOException("The project has no downloadable versions");
        }
        if (versionIndex < 0) versionIndex = pickVersionIndex(targetInstance, detail);
        if (versionIndex >= detail.versionUrls.length) throw new IOException("Unknown version index");
        String url = detail.versionUrls[versionIndex];
        if (url == null || url.isEmpty()) throw new IOException("The version has no download url");
        String hash = detail.versionHashes != null && versionIndex < detail.versionHashes.length
                ? detail.versionHashes[versionIndex] : null;
        File gameDirectory = targetInstance.getGameDirectory();
        String fileName = fileNameOf(detail, versionIndex, url);
        byte[] downloadBuffer = new byte[8192];

        if (detail.contentType == SearchFilters.CONTENT_WORLD) {
            File archive = new File(new File(Tools.DIR_CACHE, "worlds"), fileName);
            try {
                download(url, hash, archive, downloadBuffer);
                File destination = extractWorld(archive, new File(gameDirectory, DIR_SAVES), fileName);
                return DIR_SAVES + "/" + destination.getName();
            } finally {
                //noinspection ResultOfMethodCallIgnored
                archive.delete();
            }
        }

        String directory = directoryFor(detail.contentType);
        File destination = new File(new File(gameDirectory, directory), fileName);
        download(url, hash, destination, downloadBuffer);
        return directory + "/" + fileName;
    }

    /**
     * @return the path of the installed file or world, relative to the game directory
     * @throws IOException in case of download, verification or write errors
     */
    public static String install(ModDetail detail, int versionIndex) throws IOException {
        Instance instance = Instances.loadSelectedInstance();
        if (instance == null) throw new NoInstanceException();
        return installIntoTarget(NemesisApplication.getAppContext(), instance, detail, versionIndex);
    }

    public static int pickVersionIndex(ModDetail detail) {
        return pickVersionIndex(Instances.loadSelectedInstance(), detail);
    }

    /**
     * @return the newest version that supports the game version of the given instance,
     * or the newest version when there is no match (or no instance)
     */
    public static int pickVersionIndex(@androidx.annotation.Nullable Instance instance, ModDetail detail) {
        if (detail == null || detail.versionUrls == null || detail.versionUrls.length == 0) return 0;
        if (detail.mcVersionNames == null) return 0;
        String versionId = instance == null ? null : instance.versionId;
        if (versionId == null || versionId.isEmpty()) return 0;
        Matcher matcher = VERSION_TOKEN.matcher(versionId);
        while (matcher.find()) {
            String token = matcher.group();
            for (int i = 0; i < detail.mcVersionNames.length && i < detail.versionUrls.length; i++) {
                if (token.equals(detail.mcVersionNames[i])) return i;
            }
        }
        return 0;
    }

    /** @return true when the instance runs a mod loader (Forge, NeoForge, Fabric, Quilt, …) */
    private static boolean hasModLoader(Instance instance) {
        if (instance == null || instance.versionId == null) return false;
        String versionId = instance.versionId.toLowerCase(java.util.Locale.ROOT);
        return versionId.contains("forge") || versionId.contains("fabric") || versionId.contains("quilt")
                || versionId.contains("neoforge") || versionId.contains("modloader");
    }

    private static void download(String url, String hash, File destination, byte[] buffer) throws IOException {
        FileUtils.ensureParentDirectory(destination);
        DownloadUtils.ensureSha1(destination, hash, () ->
                DownloadUtils.downloadFileMonitored(url, destination, buffer,
                        new DownloaderProgressWrapper(R.string.content_download_downloading,
                                ProgressLayout.INSTALL_MODPACK)));
    }

    private static String directoryFor(int contentType) {
        switch (contentType) {
            case SearchFilters.CONTENT_MOD: return DIR_MODS;
            case SearchFilters.CONTENT_RESOURCEPACK: return DIR_RESOURCEPACKS;
            case SearchFilters.CONTENT_SHADER: return DIR_SHADERPACKS;
            default: return DIR_MODS;
        }
    }

    private static String fileNameOf(ModDetail detail, int index, String url) {
        String name = detail.versionFileNames != null && index < detail.versionFileNames.length
                ? detail.versionFileNames[index] : null;
        if (name == null || name.isEmpty()) {
            name = url;
            int query = name.indexOf('?');
            if (query != -1) name = name.substring(0, query);
            name = name.substring(name.lastIndexOf('/') + 1);
            try {
                name = URLDecoder.decode(name, "UTF-8");
            } catch (UnsupportedEncodingException ignored) {
                // keep the encoded name
            }
        }
        name = FileUtils.escapeFileName(name.replace('\\', '_').replace('/', '_'));
        if (name.isEmpty() || ".".equals(name) || "..".equals(name)) name = "download-" + index;
        return name;
    }

    /**
     * Extracts a world archive. The archive either holds the world at its root or inside a single
     * directory, the directory the level.dat lives in is used as the destination.
     *
     * <p>Exposed so the Rust Library screen can import a world picked by the user.</p>
     */
    public static File extractWorld(File archive, File savesDirectory, String fileName) throws IOException {
        File destination;
        try (ZipFile zipFile = new ZipFile(archive)) {
            String prefix = null;
            Enumeration<? extends ZipEntry> entries = zipFile.entries();
            while (entries.hasMoreElements()) {
                String entryName = entries.nextElement().getName();
                if (entryName.equals("level.dat") || entryName.endsWith("/level.dat")) {
                    prefix = entryName.substring(0, entryName.length() - "level.dat".length());
                    break;
                }
            }
            if (prefix == null) throw new InvalidWorldException();
            String folderName = prefix.isEmpty() ? FileUtils.removeExtension(fileName) : prefix;
            folderName = FileUtils.escapeFileName(folderName.replace('\\', '_').replace('/', '_'));
            if (folderName.isEmpty() || ".".equals(folderName) || "..".equals(folderName)) folderName = "world";
            destination = uniqueDirectory(savesDirectory, folderName);
            FileUtils.ensureDirectory(destination);

            String root = destination.getCanonicalPath() + File.separator;
            Enumeration<? extends ZipEntry> allEntries = zipFile.entries();
            while (allEntries.hasMoreElements()) {
                ZipEntry entry = allEntries.nextElement();
                if (entry.isDirectory()) continue;
                String entryName = entry.getName();
                if (!entryName.startsWith(prefix)) continue;
                String relative = entryName.substring(prefix.length());
                if (relative.isEmpty()) continue;
                File target = new File(destination, relative);
                if (!target.getCanonicalPath().startsWith(root)) {
                    throw new IOException("The world archive contains an invalid path: " + entryName);
                }
                FileUtils.ensureParentDirectory(target);
                try (InputStream inputStream = zipFile.getInputStream(entry);
                     OutputStream outputStream = new FileOutputStream(target)) {
                    IOUtils.copy(inputStream, outputStream);
                }
            }
        }
        return destination;
    }

    private static File uniqueDirectory(File parent, String name) {
        File candidate = new File(parent, name);
        int suffix = 1;
        while (candidate.exists()) {
            candidate = new File(parent, name + " (" + (++suffix) + ")");
        }
        return candidate;
    }
}
