package git.artdeell.nemesis.fragments;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.SwitchCompat;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentActivity;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.kdt.mcgui.ProgressLayout;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import git.artdeell.nemesis.NemesisApplication;
import git.artdeell.nemesis.R;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.instances.Instance;
import git.artdeell.nemesis.instances.Instances;
import git.artdeell.nemesis.modding.modpacks.api.CommonApi;
import git.artdeell.nemesis.modding.modpacks.api.ContentInstaller;
import git.artdeell.nemesis.modding.modpacks.api.ModpackApi;
import git.artdeell.nemesis.modding.modpacks.imagecache.ModIconCache;
import git.artdeell.nemesis.modding.modpacks.models.Constants;
import git.artdeell.nemesis.modding.modpacks.models.ModDetail;
import git.artdeell.nemesis.modding.modpacks.models.ModItem;
import git.artdeell.nemesis.modding.modpacks.models.SearchFilters;
import git.artdeell.nemesis.rust.RustClientManager;
import git.artdeell.nemesis.utils.lifecycle.ContextExecutor;

/**
 * Smart Mod/Content Installer Popup:
 * auto-detects target instance or Rust Edition, resolves required/optional/incompatible
 * dependencies, highlights installed or conflicting mods, and opens any tapped dependency.
 */
public class SmartInstallDialogFragment extends DialogFragment {
    public static final String TAG = "SmartInstallDialog";

    private static ModItem sPendingItem;

    public static void show(@NonNull FragmentActivity activity, @NonNull ModItem item) {
        sPendingItem = item;
        new SmartInstallDialogFragment().show(activity.getSupportFragmentManager(), TAG);
    }

    private static final class DepEntry {
        final String projectId;
        final String type; // "required" | "optional" | "incompatible"
        String title;
        String slug;
        String author;
        String iconUrl;
        String summary;
        boolean installed;
        boolean selected;
        ModItem asModItem;

        DepEntry(String projectId, String type) {
            this.projectId = projectId;
            this.type = type;
            this.selected = "required".equals(type);
        }
    }

    private ModItem mItem;
    private ModDetail mDetail;
    private int mPickedVersionIndex = 0;

    private final List<Instance> mAllInstances = new ArrayList<>();
    private Instance mTargetInstance; // null means Rust Edition
    private boolean mTargetRustMode;

    private final List<DepEntry> mRequired = new ArrayList<>();
    private final List<DepEntry> mOptional = new ArrayList<>();
    private final List<DepEntry> mIncompatible = new ArrayList<>();

    private TextView mTargetLabel, mInstallBtn;
    private ProgressBar mLoading;
    private ScrollView mScroll;
    private LinearLayout mContainer;
    private final ModIconCache mIconCache = new ModIconCache();

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setStyle(STYLE_NO_TITLE, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen);
        mItem = sPendingItem;
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        Dialog d = super.onCreateDialog(savedInstanceState);
        Window w = d.getWindow();
        if (w != null) w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        return d;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.dialog_smart_install, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if (mItem == null) {
            dismissAllowingStateLoss();
            return;
        }

        ImageView icon = view.findViewById(R.id.smart_icon);
        TextView title = view.findViewById(R.id.smart_title);
        TextView sub = view.findViewById(R.id.smart_subtitle);
        mTargetLabel = view.findViewById(R.id.smart_target_label);
        mLoading = view.findViewById(R.id.smart_loading);
        mScroll = view.findViewById(R.id.smart_deps_scroll);
        mContainer = view.findViewById(R.id.smart_deps_container);
        mInstallBtn = view.findViewById(R.id.smart_install_btn);

        title.setText(mItem.title);
        String loaderStr = mItem.loader != null ? mItem.loader : "Any Loader";
        String authorStr = mItem.author != null && !mItem.author.isEmpty() ? mItem.author : "Content";
        sub.setText(loaderStr + " · " + authorStr);
        if (mItem.imageUrl != null && !mItem.imageUrl.isEmpty()) {
            mIconCache.getImage(new git.artdeell.nemesis.modding.modpacks.imagecache.ImageReceiver() {
                @Override public void setImage(android.graphics.Bitmap bitmap) {
                    if (isAdded() && bitmap != null) icon.setImageBitmap(bitmap);
                }
            }, "smart-" + mItem.id, mItem.imageUrl);
        }

        view.findViewById(R.id.smart_close_btn).setOnClickListener(v -> dismissAllowingStateLoss());
        view.findViewById(R.id.smart_cancel_btn).setOnClickListener(v -> dismissAllowingStateLoss());
        view.findViewById(R.id.smart_target_row).setOnClickListener(v -> showTargetPicker());
        mInstallBtn.setOnClickListener(v -> startInstall());

        resolveTargetAndDependencies();
    }

    private void resolveTargetAndDependencies() {
        Context app = requireContext().getApplicationContext();
        final boolean isRust = RustClientManager.isRustMode(app)
                || mItem.apiSource == Constants.SOURCE_HORIZON;

        NemesisApplication.sExecutorService.execute(() -> {
            mTargetRustMode = isRust;
            try {
                mAllInstances.clear();
                mAllInstances.addAll(Instances.loadAllInstances());
            } catch (Throwable ignored) {}

            if (!mTargetRustMode) {
                Instance selected = Instances.loadSelectedInstance();
                mTargetInstance = pickBestInstance(selected, mAllInstances, mItem);
            } else {
                mTargetInstance = null;
            }

            CommonApi api = new CommonApi(app.getString(R.string.curseforge_api_key));
            mDetail = api.getModDetails(mItem);
            if (mDetail != null) {
                mPickedVersionIndex = mTargetRustMode
                        ? pickRustIndex(mDetail)
                        : ContentInstaller.pickVersionIndex(mTargetInstance, mDetail);
            }

            if (mItem.apiSource == Constants.SOURCE_MODRINTH && mItem.contentType == SearchFilters.CONTENT_MOD) {
                fetchModrinthDependencies();
            }
            refreshInstalledFlags();

            Tools.runOnUiThread(() -> {
                if (!isAdded()) return;
                updateTargetLabel();
                mLoading.setVisibility(View.GONE);
                mScroll.setVisibility(View.VISIBLE);
                renderDependencySections();
            });
        });
    }

    private void updateTargetLabel() {
        if (mTargetRustMode || mTargetInstance == null) {
            mTargetLabel.setText("Rust Edition · Horizon 1.21.11");
        } else {
            String name = Tools.validOrNullString(mTargetInstance.name);
            String ver = Tools.validOrNullString(mTargetInstance.versionId);
            String ldr = detectLoader(mTargetInstance);
            mTargetLabel.setText((name != null ? name : "Instance")
                    + " · " + ldr + (ver != null ? " " + ver : ""));
        }
    }

    private void showTargetPicker() {
        if (mItem.apiSource == Constants.SOURCE_HORIZON) {
            Toast.makeText(requireContext(), "Horizon mods target Rust Edition", Toast.LENGTH_SHORT).show();
            return;
        }
        List<String> labels = new ArrayList<>();
        for (Instance inst : mAllInstances) {
            String name = Tools.validOrNullString(inst.name);
            String ver = Tools.validOrNullString(inst.versionId);
            labels.add((name != null ? name : "Instance") + " (" + detectLoader(inst)
                    + (ver != null ? " " + ver : "") + ")");
        }
        labels.add("Rust Edition · Horizon 1.21.11");

        new AlertDialog.Builder(requireContext())
                .setTitle("Select Install Target")
                .setItems(labels.toArray(new String[0]), (d, which) -> {
                    if (which == mAllInstances.size()) {
                        mTargetRustMode = true;
                        mTargetInstance = null;
                    } else {
                        mTargetRustMode = false;
                        mTargetInstance = mAllInstances.get(which);
                    }
                    updateTargetLabel();
                    NemesisApplication.sExecutorService.execute(() -> {
                        if (mDetail != null) {
                            mPickedVersionIndex = mTargetRustMode
                                    ? pickRustIndex(mDetail)
                                    : ContentInstaller.pickVersionIndex(mTargetInstance, mDetail);
                        }
                        refreshInstalledFlags();
                        Tools.runOnUiThread(() -> {
                            if (isAdded()) renderDependencySections();
                        });
                    });
                })
                .show();
    }

    private void fetchModrinthDependencies() {
        mRequired.clear();
        mOptional.clear();
        mIncompatible.clear();
        try {
            String json = httpGet("https://api.modrinth.com/v2/project/" + mItem.id + "/version");
            if (json == null) return;
            JsonArray arr = JsonParser.parseString(json).getAsJsonArray();
            if (arr.size() == 0) return;

            int idx = Math.max(0, Math.min(mPickedVersionIndex, arr.size() - 1));
            JsonObject ver = arr.get(idx).getAsJsonObject();
            JsonArray deps = ver.getAsJsonArray("dependencies");
            if (deps == null || deps.size() == 0) return;

            Set<String> ids = new LinkedHashSet<>();
            List<DepEntry> raw = new ArrayList<>();
            for (JsonElement el : deps) {
                JsonObject obj = el.getAsJsonObject();
                String pid = obj.has("project_id") && !obj.get("project_id").isJsonNull()
                        ? obj.get("project_id").getAsString() : null;
                String dtype = obj.has("dependency_type") && !obj.get("dependency_type").isJsonNull()
                        ? obj.get("dependency_type").getAsString() : "required";
                if (pid == null || pid.isEmpty() || !ids.add(pid)) continue;
                raw.add(new DepEntry(pid, dtype));
            }
            if (ids.isEmpty()) return;

            JsonArray idsArr = new JsonArray();
            for (String id : ids) idsArr.add(id);
            String projUrl = "https://api.modrinth.com/v2/projects?ids="
                    + URLEncoder.encode(idsArr.toString(), "UTF-8");
            String projJson = httpGet(projUrl);
            Map<String, JsonObject> byId = new HashMap<>();
            if (projJson != null) {
                JsonArray projects = JsonParser.parseString(projJson).getAsJsonArray();
                for (JsonElement pe : projects) {
                    JsonObject po = pe.getAsJsonObject();
                    if (po.has("id")) byId.put(po.get("id").getAsString(), po);
                }
            }

            for (DepEntry d : raw) {
                JsonObject po = byId.get(d.projectId);
                d.title = po != null && po.has("title") ? po.get("title").getAsString() : d.projectId;
                d.slug = po != null && po.has("slug") ? po.get("slug").getAsString() : d.projectId;
                d.summary = po != null && po.has("description") && !po.get("description").isJsonNull()
                        ? po.get("description").getAsString() : "";
                d.iconUrl = po != null && po.has("icon_url") && !po.get("icon_url").isJsonNull()
                        ? po.get("icon_url").getAsString() : null;
                ModItem mi = new ModItem(Constants.SOURCE_MODRINTH, false, d.projectId, d.title, d.summary, d.iconUrl);
                mi.contentType = SearchFilters.CONTENT_MOD;
                mi.loader = mItem.loader;
                d.asModItem = mi;

                if ("required".equalsIgnoreCase(d.type)) mRequired.add(d);
                else if ("optional".equalsIgnoreCase(d.type)) mOptional.add(d);
                else if ("incompatible".equalsIgnoreCase(d.type)) mIncompatible.add(d);
            }
        } catch (Throwable ignored) {}
    }

    private void refreshInstalledFlags() {
        File modsDir;
        if (mTargetRustMode || mTargetInstance == null) {
            File rustDir = RustClientManager.getActiveGameDir(requireContext());
            modsDir = new File(rustDir, "horizon-mods");
        } else {
            modsDir = new File(mTargetInstance.getGameDirectory(), "mods");
        }
        File[] files = modsDir.listFiles();
        List<String> lowerNames = new ArrayList<>();
        if (files != null) {
            for (File f : files) {
                lowerNames.add(f.getName().toLowerCase(Locale.ROOT));
            }
        }
        for (DepEntry d : mRequired) d.installed = matchesAny(d, lowerNames);
        for (DepEntry d : mOptional) d.installed = matchesAny(d, lowerNames);
        for (DepEntry d : mIncompatible) d.installed = matchesAny(d, lowerNames);
    }

    private static boolean matchesAny(DepEntry d, List<String> lowerFiles) {
        String s1 = d.slug == null ? "" : d.slug.toLowerCase(Locale.ROOT).replace("-", "");
        String s2 = d.title == null ? "" : d.title.toLowerCase(Locale.ROOT).replace(" ", "").replace("-", "");
        for (String fname : lowerFiles) {
            String clean = fname.replace("-", "").replace("_", "");
            if ((!s1.isEmpty() && clean.contains(s1)) || (!s2.isEmpty() && clean.contains(s2))) {
                return true;
            }
        }
        return false;
    }

    private void renderDependencySections() {
        mContainer.removeAllViews();
        LayoutInflater inf = LayoutInflater.from(requireContext());
        if (mRequired.isEmpty() && mOptional.isEmpty() && mIncompatible.isEmpty()) {
            TextView tv = new TextView(requireContext());
            tv.setText(R.string.smart_install_no_deps);
            tv.setTextColor(0xB8FFFFFF);
            tv.setTextSize(12f);
            tv.setPadding(8, 18, 8, 18);
            mContainer.addView(tv);
            return;
        }
        if (!mRequired.isEmpty()) {
            addGroupHeader(getString(R.string.smart_install_required_deps));
            for (DepEntry d : mRequired) addDepRow(inf, d);
        }
        if (!mOptional.isEmpty()) {
            addGroupHeader(getString(R.string.smart_install_optional_mods));
            for (DepEntry d : mOptional) addDepRow(inf, d);
        }
        if (!mIncompatible.isEmpty()) {
            addGroupHeader(getString(R.string.smart_install_incompatible));
            for (DepEntry d : mIncompatible) addDepRow(inf, d);
        }
    }

    private void addGroupHeader(String text) {
        TextView tv = new TextView(requireContext());
        tv.setText(text);
        tv.setTextColor(0xCCB8BECA);
        tv.setTextSize(10.5f);
        tv.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = 8;
        lp.bottomMargin = 5;
        tv.setLayoutParams(lp);
        mContainer.addView(tv);
    }

    private void addDepRow(LayoutInflater inf, DepEntry d) {
        View row = inf.inflate(R.layout.item_smart_dep, mContainer, false);
        ImageView icon = row.findViewById(R.id.dep_icon);
        TextView name = row.findViewById(R.id.dep_name);
        TextView sub = row.findViewById(R.id.dep_sub);
        TextView badge = row.findViewById(R.id.dep_badge);
        SwitchCompat toggle = row.findViewById(R.id.dep_toggle);

        name.setText(d.title != null ? d.title : d.projectId);
        sub.setText(d.summary != null && !d.summary.isEmpty() ? d.summary : "Tap to open mod details");
        if (d.iconUrl != null && !d.iconUrl.isEmpty()) {
            mIconCache.getImage(bitmap -> {
                if (isAdded() && bitmap != null) icon.setImageBitmap(bitmap);
            }, "dep-" + d.projectId, d.iconUrl);
        }

        if ("incompatible".equalsIgnoreCase(d.type)) {
            toggle.setVisibility(View.GONE);
            badge.setVisibility(View.VISIBLE);
            badge.setBackgroundResource(R.drawable.bg_status_red_pill);
            badge.setTextColor(0xFFFF9EA3);
            badge.setText(d.installed ? "Conflict Installed" : getString(R.string.smart_install_status_incompatible));
        } else if ("optional".equalsIgnoreCase(d.type)) {
            if (d.installed) {
                toggle.setVisibility(View.GONE);
                badge.setVisibility(View.VISIBLE);
                badge.setBackgroundResource(R.drawable.bg_status_green_pill);
                badge.setTextColor(0xFF9FF5B4);
                badge.setText(R.string.smart_install_status_installed);
            } else {
                badge.setVisibility(View.GONE);
                toggle.setVisibility(View.VISIBLE);
                toggle.setChecked(d.selected);
                toggle.setOnCheckedChangeListener((b, c) -> d.selected = c);
            }
        } else {
            toggle.setVisibility(View.GONE);
            badge.setVisibility(View.VISIBLE);
            if (d.installed) {
                badge.setBackgroundResource(R.drawable.bg_status_green_pill);
                badge.setTextColor(0xFF9FF5B4);
                badge.setText(R.string.smart_install_status_installed);
            } else {
                badge.setBackgroundResource(R.drawable.bg_status_purple_pill);
                badge.setTextColor(0xFFE2D4FF);
                badge.setText(R.string.smart_install_status_will_install);
            }
        }

        row.setOnClickListener(v -> {
            if (d.asModItem != null && getActivity() != null) {
                FragmentActivity act = requireActivity();
                dismissAllowingStateLoss();
                ModDetailFragment.open(act, d.asModItem);
            }
        });
        mContainer.addView(row);
    }

    private void startInstall() {
        if (!ProgressLayout.ensureNoOngoingTasks(requireContext())) return;
        Context app = requireContext().getApplicationContext();
        final Instance target = mTargetRustMode ? null : mTargetInstance;
        final ModItem mainItem = mItem;
        final ModDetail mainDetail = mDetail;
        final int pickedIndex = mPickedVersionIndex;
        final List<DepEntry> extras = new ArrayList<>();
        for (DepEntry d : mRequired) if (!d.installed && d.asModItem != null) extras.add(d);
        for (DepEntry d : mOptional) if (d.selected && !d.installed && d.asModItem != null) extras.add(d);

        dismissAllowingStateLoss();

        ProgressLayout.setProgress(ProgressLayout.INSTALL_MODPACK, 0, R.string.global_waiting);
        ProgressLayout.setTitle(ProgressLayout.INSTALL_MODPACK, mainItem.title);

        NemesisApplication.sExecutorService.execute(() -> {
            try {
                CommonApi api = new CommonApi(app.getString(R.string.curseforge_api_key));
                ModDetail resolvedMain = mainDetail != null ? mainDetail : api.getModDetails(mainItem);
                if (resolvedMain == null) throw new java.io.IOException("Failed to fetch mod details");

                for (DepEntry dep : extras) {
                    ModDetail dd = api.getModDetails(dep.asModItem);
                    if (dd != null && dd.versionUrls != null && dd.versionUrls.length > 0) {
                        ContentInstaller.installIntoTarget(app, target, dd, -1);
                    }
                }
                String dest = ContentInstaller.installIntoTarget(app, target, resolvedMain, pickedIndex);
                ContextExecutor.executeActivity(act -> Toast.makeText(act,
                        act.getString(R.string.content_install_toast_success, dest), Toast.LENGTH_SHORT).show());
            } catch (Throwable t) {
                Tools.showErrorRemote(app, R.string.content_install_download_failed,
                        t instanceof Exception ? (Exception) t : new Exception(t));
            } finally {
                ProgressLayout.clearProgress(ProgressLayout.INSTALL_MODPACK);
            }
        });
    }

    private static Instance pickBestInstance(@Nullable Instance selected, List<Instance> all, ModItem item) {
        if (selected != null) {
            if (item.loader == null || item.loader.equalsIgnoreCase(detectLoader(selected))) {
                return selected;
            }
        }
        if (item.loader != null) {
            for (Instance i : all) {
                if (item.loader.equalsIgnoreCase(detectLoader(i))) return i;
            }
        }
        return selected != null ? selected : (all.isEmpty() ? null : all.get(0));
    }

    private static int pickRustIndex(ModDetail detail) {
        if (detail.mcVersionNames != null) {
            for (int i = 0; i < detail.mcVersionNames.length; i++) {
                if ("1.21.11".equals(detail.mcVersionNames[i])) return i;
            }
        }
        return 0;
    }

    private static String detectLoader(@Nullable Instance instance) {
        if (instance == null || instance.getInstanceRoot() == null) return "Vanilla";
        File root = instance.getInstanceRoot();
        if (new File(root, "libraries/net/fabricmc/fabric-loader").exists()) return "Fabric";
        if (new File(root, "libraries/net/neoforged/neoforge").exists()) return "NeoForge";
        if (new File(root, "libraries/net/minecraftforge/forge").exists()) return "Forge";
        if (new File(root, "libraries/org/quiltmc/quilt-loader").exists()) return "Quilt";
        return "Vanilla";
    }

    private static String httpGet(String urlStr) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(12000);
            conn.setRequestProperty("User-Agent", "Nemesis-Launcher");
            if (conn.getResponseCode() < 200 || conn.getResponseCode() >= 300) return null;
            try (InputStream is = conn.getInputStream()) {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
                return new String(bos.toByteArray(), StandardCharsets.UTF_8);
            }
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }
}
