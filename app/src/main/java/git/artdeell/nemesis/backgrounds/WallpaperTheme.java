package git.artdeell.nemesis.backgrounds;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.media.MediaMetadataRetriever;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.SwitchCompat;

import java.io.File;

import git.artdeell.nemesis.NemesisApplication;
import git.artdeell.nemesis.R;
import git.artdeell.nemesis.Tools;

/**
 * Extracts a cohesive color palette from the currently applied live wallpaper and adapts
 * the launcher's buttons, dark glass option boxes, tabs, sidebar, and scrim to match it.
 */
public final class WallpaperTheme {
    private static final String PREFS = "backgrounds";
    private static final String KEY_ACTIVE = "theme_active";
    private static final String KEY_ACCENT = "theme_accent";
    private static final String KEY_ACCENT_LIGHT = "theme_accent_light";
    private static final String KEY_ACCENT_DARK = "theme_accent_dark";
    private static final String KEY_ON_ACCENT = "theme_on_accent";
    private static final String KEY_SURFACE = "theme_surface";
    private static final String KEY_STROKE = "theme_stroke";
    private static final String KEY_FILE_PATH = "theme_file_path";
    private static final String KEY_FILE_MTIME = "theme_file_mtime";

    public static final class Palette {
        public final boolean custom;
        public final int accent;
        public final int accentLight;
        public final int accentDark;
        public final int onAccent;
        public final int surface;
        public final int stroke;

        public Palette(boolean custom, int accent, int accentLight, int accentDark,
                       int onAccent, int surface, int stroke) {
            this.custom = custom;
            this.accent = accent;
            this.accentLight = accentLight;
            this.accentDark = accentDark;
            this.onAccent = onAccent;
            this.surface = surface;
            this.stroke = stroke;
        }

        public static Palette defaults() {
            return new Palette(
                    false,
                    0xFFF5A524,
                    0xFFFFC45E,
                    0xFFD9860F,
                    0xFF16120B,
                    0xCC0B0D11,
                    0x38FFFFFF
            );
        }
    }

    private WallpaperTheme() {}

    public static Palette current(@Nullable Context context) {
        if (context == null) return Palette.defaults();
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (!prefs.getBoolean(KEY_ACTIVE, false)) return Palette.defaults();
        Palette def = Palette.defaults();
        return new Palette(
                true,
                prefs.getInt(KEY_ACCENT, def.accent),
                prefs.getInt(KEY_ACCENT_LIGHT, def.accentLight),
                prefs.getInt(KEY_ACCENT_DARK, def.accentDark),
                prefs.getInt(KEY_ON_ACCENT, def.onAccent),
                prefs.getInt(KEY_SURFACE, def.surface),
                prefs.getInt(KEY_STROKE, def.stroke)
        );
    }

    public static void clear(Context context) {
        if (context == null) return;
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_ACTIVE, false)
                .remove(KEY_ACCENT)
                .remove(KEY_ACCENT_LIGHT)
                .remove(KEY_ACCENT_DARK)
                .remove(KEY_ON_ACCENT)
                .remove(KEY_SURFACE)
                .remove(KEY_STROKE)
                .commit();
    }

    /** Extracts a palette from the wallpaper file and persists it synchronously. */
    public static Palette extractAndSave(Context context, @Nullable File file) {
        if (context == null) return Palette.defaults();
        if (file == null || !file.canRead()) {
            clear(context);
            return Palette.defaults();
        }
        Bitmap sample = decodeSample(file);
        if (sample == null) {
            return current(context);
        }
        Palette palette;
        try {
            palette = computePalette(sample);
        } finally {
            if (!sample.isRecycled()) sample.recycle();
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_ACTIVE, true)
                .putInt(KEY_ACCENT, palette.accent)
                .putInt(KEY_ACCENT_LIGHT, palette.accentLight)
                .putInt(KEY_ACCENT_DARK, palette.accentDark)
                .putInt(KEY_ON_ACCENT, palette.onAccent)
                .putInt(KEY_SURFACE, palette.surface)
                .putInt(KEY_STROKE, palette.stroke)
                .putString(KEY_FILE_PATH, file.getAbsolutePath())
                .putLong(KEY_FILE_MTIME, file.lastModified())
                .commit();
        return palette;
    }

    /** Lazily extracts and applies a palette on upgrade/startup when an existing wallpaper wasn't sampled yet. */
    public static void extractAndSaveIfNeededAsync(@Nullable Context context, @Nullable File file) {
        if (context == null || file == null || !file.canRead()) return;
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (prefs.getBoolean(KEY_ACTIVE, false)
                && file.getAbsolutePath().equals(prefs.getString(KEY_FILE_PATH, null))
                && file.lastModified() == prefs.getLong(KEY_FILE_MTIME, -1L)) {
            return;
        }
        Context app = context.getApplicationContext();
        NemesisApplication.sExecutorService.execute(() -> {
            extractAndSave(app, file);
            Tools.runOnUiThread(() -> {
                if (context instanceof android.app.Activity) {
                    android.app.Activity act = (android.app.Activity) context;
                    if (!act.isFinishing() && !act.isDestroyed()) {
                        View root = act.findViewById(android.R.id.content);
                        applyToViewTree(root, current(app));
                    }
                }
            });
        });
    }

    /** Styles the persistent launcher shell chrome (scrim, sidebar, edition pill, account chip, settings icon). */
    public static void applyToLauncherChrome(
            @NonNull Context context,
            @Nullable View root,
            @Nullable View scrim,
            @Nullable View sidebar,
            @Nullable View editionToggle,
            @Nullable View settingsBtn,
            @NonNull Palette palette) {
        if (scrim != null) {
            Drawable scrimDrawable = makeScrimDrawable(palette);
            if (scrimDrawable != null) {
                scrim.setBackground(scrimDrawable);
            } else {
                scrim.setBackgroundResource(R.drawable.bg_scrim_home);
            }
        }
        if (sidebar != null) applyToViewTree(sidebar, palette);
        if (editionToggle != null) applyToViewTree(editionToggle, palette);
        if (settingsBtn != null) applyToViewTree(settingsBtn, palette);
        if (root != null) {
            View accountSpinner = root.findViewById(R.id.account_spinner);
            if (accountSpinner != null) applyToViewTree(accountSpinner, palette);
        }
    }

    @Nullable
    private static Bitmap decodeSample(File file) {
        String lower = file.getName().toLowerCase(java.util.Locale.ROOT);
        if (lower.endsWith(".mp4") || lower.endsWith(".webm") || lower.endsWith(".m4v")) {
            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            try {
                retriever.setDataSource(file.getAbsolutePath());
                String durStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                long durMs = durStr != null ? Long.parseLong(durStr) : 0L;
                long timeUs = durMs > 1200 ? (durMs * 250L) : 0L;
                Bitmap frame = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if (frame == null) frame = retriever.getFrameAtTime(0);
                if (frame == null) return null;
                Bitmap scaled = Bitmap.createScaledBitmap(frame, 48, 27, true);
                if (scaled != frame && !frame.isRecycled()) frame.recycle();
                return scaled;
            } catch (Throwable ignored) {
                return null;
            } finally {
                try { retriever.release(); } catch (Exception ignored) {}
            }
        }
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), opts);
            int sampleSize = 1;
            while (opts.outWidth / sampleSize > 192 || opts.outHeight / sampleSize > 192) {
                sampleSize *= 2;
            }
            opts.inJustDecodeBounds = false;
            opts.inSampleSize = sampleSize;
            Bitmap decoded = BitmapFactory.decodeFile(file.getAbsolutePath(), opts);
            if (decoded == null) return null;
            Bitmap scaled = Bitmap.createScaledBitmap(decoded, 48, 27, true);
            if (scaled != decoded && !decoded.isRecycled()) decoded.recycle();
            return scaled;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Palette computePalette(Bitmap sample) {
        final int w = sample.getWidth();
        final int h = sample.getHeight();
        // 18 hue buckets (20 deg each) + fallback average color
        float[] bucketScore = new float[18];
        double[] bucketR = new double[18];
        double[] bucketG = new double[18];
        double[] bucketB = new double[18];
        double[] bucketW = new double[18];

        double sumR = 0, sumG = 0, sumB = 0;
        int total = w * h;
        float[] hsv = new float[3];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int c = sample.getPixel(x, y);
                int r = Color.red(c);
                int g = Color.green(c);
                int b = Color.blue(c);
                sumR += r;
                sumG += g;
                sumB += b;
                Color.RGBToHSV(r, g, b, hsv);
                float sat = hsv[1];
                float val = hsv[2];
                if (val < 0.14f || sat < 0.18f) continue;
                int bucket = Math.min(17, Math.max(0, (int) (hsv[0] / 20f)));
                float weight = sat * sat * (0.35f + 0.65f * (1f - Math.abs(val - 0.62f)));
                bucketScore[bucket] += weight;
                bucketR[bucket] += r * weight;
                bucketG[bucket] += g * weight;
                bucketB[bucket] += b * weight;
                bucketW[bucket] += weight;
            }
        }

        int best = -1;
        float bestScore = 0f;
        for (int i = 0; i < 18; i++) {
            if (bucketScore[i] > bestScore) {
                bestScore = bucketScore[i];
                best = i;
            }
        }

        int baseColor;
        if (best >= 0 && bucketW[best] > 0.01) {
            baseColor = Color.rgb(
                    clampByte(bucketR[best] / bucketW[best]),
                    clampByte(bucketG[best] / bucketW[best]),
                    clampByte(bucketB[best] / bucketW[best])
            );
        } else {
            baseColor = Color.rgb(
                    clampByte(sumR / Math.max(1, total)),
                    clampByte(sumG / Math.max(1, total)),
                    clampByte(sumB / Math.max(1, total))
            );
        }

        // Normalize baseColor to be vivid and clearly readable against dark glass
        Color.colorToHSV(baseColor, hsv);
        hsv[1] = Math.max(0.45f, Math.min(0.88f, hsv[1] < 0.2f ? 0.45f : hsv[1] * 1.15f));
        hsv[2] = Math.max(0.70f, Math.min(0.95f, hsv[2] < 0.45f ? 0.78f : hsv[2]));
        int accent = Color.HSVToColor(hsv);
        int accentLight = mix(accent, Color.WHITE, 0.28f);
        int accentDark = mix(accent, Color.BLACK, 0.28f);
        int onAccent = relativeLuminance(accent) > 0.43 ? 0xFF121216 : 0xFFFFFFFF;

        // Deep dark glass tinted with the wallpaper hue (stays dark & high contrast!)
        int tintedBase = mix(0xFF0A0C10, accentDark, 0.22f);
        int surface = withAlpha(tintedBase, 0xCC);
        int stroke = withAlpha(accentLight, 0x52);

        return new Palette(true, accent, accentLight, accentDark, onAccent, surface, stroke);
    }

    /** Styles a dark container box (surface + subtle accent border) with given corner radius in dp. */
    public static Drawable makeBoxDrawable(Context context, Palette palette, float radiusDp) {
        float density = context.getResources().getDisplayMetrics().density;
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setColor(palette.surface);
        gd.setStroke(Math.max(1, Math.round(density)), palette.stroke);
        gd.setCornerRadius(radiusDp * density);
        return gd;
    }

    /** Styles a primary CTA gradient button (e.g., PLAY, Download, Launch) matching the wallpaper. */
    public static Drawable makePrimaryButtonDrawable(Context context, Palette palette, float radiusDp) {
        float density = context.getResources().getDisplayMetrics().density;
        GradientDrawable gd = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{palette.accentLight, palette.accent, palette.accentDark});
        gd.setCornerRadius(radiusDp * density);
        return gd;
    }

    /** Styles a pill outline button matching the wallpaper stroke. */
    public static Drawable makeOutlineButtonDrawable(Context context, Palette palette, float radiusDp) {
        float density = context.getResources().getDisplayMetrics().density;
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setColor(withAlpha(palette.surface, 0xB8));
        gd.setStroke(Math.max(1, Math.round(density)), withAlpha(palette.accentLight, 0x70));
        gd.setCornerRadius(radiusDp * density);
        return gd;
    }

    /** Applies the current wallpaper palette recursively to buttons, progress bars, switches, and tagged boxes. */
    public static void applyToViewTree(@Nullable View root, @NonNull Palette palette) {
        if (root == null) return;
        Context context = root.getContext();
        int id = root.getId();

        if (id == R.id.play_button
                || id == R.id.backgrounds_download
                || id == R.id.settings_java_manage) {
            float radius = id == R.id.play_button ? 10f : 7f;
            root.setBackground(makePrimaryButtonDrawable(context, palette, radius));
            if (root instanceof TextView) {
                ((TextView) root).setTextColor(palette.onAccent);
            }
        } else if (id == R.id.home_instance_button
                || id == R.id.settings_controls_edit) {
            root.setBackground(makeOutlineButtonDrawable(context, palette, 7f));
            if (root instanceof TextView) {
                ((TextView) root).setTextColor(0xFFFFFFFF);
            }
        } else if (id == R.id.launch_with_rust_pill) {
            root.setBackground(makeBoxDrawable(context, palette, 100f));
        } else if (id == R.id.account_chip_pill) {
            root.setBackground(makeBoxDrawable(context, palette, 16f));
        } else if (id == R.id.nav_home_button
                || id == R.id.nav_discover_button
                || id == R.id.nav_worlds_button
                || id == R.id.nav_skins_button
                || id == R.id.nav_backgrounds_button
                || id == R.id.nav_settings_button) {
            root.setBackground(makeNavPillDrawable(context, palette));
        } else if (id == R.id.sidebar
                || id == R.id.home_info_card
                || id == R.id.settings_tabs_box) {
            float radius = (id == R.id.sidebar) ? 14f : 10f;
            root.setBackground(makeBoxDrawable(context, palette, radius));
        } else if (id == R.id.shell_settings_button) {
            root.setBackground(makeBoxDrawable(context, palette, 100f));
            if (root instanceof ImageView) {
                ((ImageView) root).setImageTintList(ColorStateList.valueOf(palette.accentLight));
            }
        } else if (id == R.id.home_chip_loader) {
            if (palette.custom) {
                GradientDrawable gd = new GradientDrawable();
                gd.setColor(withAlpha(palette.accent, 0x38));
                gd.setStroke(Math.max(1, Math.round(context.getResources().getDisplayMetrics().density)),
                        withAlpha(palette.accentLight, 0x80));
                gd.setCornerRadius(100f * context.getResources().getDisplayMetrics().density);
                root.setBackground(gd);
                if (root instanceof TextView) {
                    ((TextView) root).setTextColor(palette.accentLight);
                }
            } else {
                root.setBackgroundResource(R.drawable.bg_chip_solid);
                if (root instanceof TextView) {
                    ((TextView) root).setTextColor(0xFFF5A524);
                }
            }
        } else if (id == R.id.settings_tab_video
                || id == R.id.settings_tab_controls
                || id == R.id.settings_tab_java
                || id == R.id.settings_tab_misc
                || id == R.id.settings_tab_experimental
                || id == R.id.settings_rust_tab_video
                || id == R.id.settings_rust_tab_controls
                || id == R.id.settings_rust_tab_launcher
                || id == R.id.settings_rust_tab_experimental
                || id == R.id.settings_rust_tab_diagnostics) {
            if (root instanceof TextView) {
                TextView tv = (TextView) root;
                if (tv.isSelected()) {
                    GradientDrawable gd = new GradientDrawable();
                    gd.setColor(withAlpha(palette.accent, 0x38));
                    gd.setStroke(Math.max(1, Math.round(context.getResources().getDisplayMetrics().density)),
                            withAlpha(palette.accentLight, 0x80));
                    gd.setCornerRadius(8f * context.getResources().getDisplayMetrics().density);
                    tv.setBackground(gd);
                    tv.setTextColor(0xFFFFFFFF);
                } else {
                    tv.setBackground(null);
                    tv.setTextColor(0xFFCCCCCC);
                }
            }
        } else if ("dark_box".equals(root.getTag())) {
            root.setBackground(makeBoxDrawable(context, palette, 10f));
        }

        if (root instanceof SeekBar) {
            SeekBar sb = (SeekBar) root;
            sb.setProgressTintList(ColorStateList.valueOf(palette.accent));
            sb.setThumbTintList(ColorStateList.valueOf(palette.accentLight));
        } else if (root instanceof ProgressBar) {
            ProgressBar pb = (ProgressBar) root;
            pb.setProgressTintList(ColorStateList.valueOf(palette.accent));
            pb.setIndeterminateTintList(ColorStateList.valueOf(palette.accentLight));
        } else if (root instanceof SwitchCompat) {
            SwitchCompat sw = (SwitchCompat) root;
            ColorStateList thumbStates = new ColorStateList(
                    new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                    new int[]{palette.accentLight, 0xFFEAEAEA});
            ColorStateList trackStates = new ColorStateList(
                    new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                    new int[]{withAlpha(palette.accent, 0x88), 0x44FFFFFF});
            sw.setThumbTintList(thumbStates);
            sw.setTrackTintList(trackStates);
        } else if (root instanceof Button && id == View.NO_ID) {
            // Leave generic dialog/list buttons untouched unless tagged.
        }

        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                applyToViewTree(group.getChildAt(i), palette);
            }
        }
    }

    /** Creates a dynamic nav-rail pill drawable using the active wallpaper accent. */
    private static Drawable makeNavPillDrawable(Context context, Palette palette) {
        float radius = 8f * context.getResources().getDisplayMetrics().density;
        GradientDrawable selected = new GradientDrawable();
        selected.setShape(GradientDrawable.RECTANGLE);
        selected.setColor(palette.accent);
        selected.setCornerRadius(radius);

        GradientDrawable idle = new GradientDrawable();
        idle.setShape(GradientDrawable.RECTANGLE);
        idle.setColor(Color.TRANSPARENT);
        idle.setCornerRadius(radius);

        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_selected}, selected);
        sld.addState(new int[]{}, idle);
        return sld;
    }

    /** Creates an atmospheric scrim matching the active wallpaper palette. */
    public static Drawable makeScrimDrawable(Palette palette) {
        if (!palette.custom) return null;
        int top = withAlpha(mix(0xFF000000, palette.accentDark, 0.25f), 0x55);
        int mid = withAlpha(mix(0xFF050608, palette.accentDark, 0.20f), 0x40);
        int bot = withAlpha(mix(0xFF06070A, palette.accentDark, 0.30f), 0xCC);
        return new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, mid, bot});
    }

    private static int mix(int a, int b, float ratio) {
        float inv = 1f - ratio;
        int r = Math.round(Color.red(a) * inv + Color.red(b) * ratio);
        int g = Math.round(Color.green(a) * inv + Color.green(b) * ratio);
        int bl = Math.round(Color.blue(a) * inv + Color.blue(b) * ratio);
        return Color.rgb(clampByte(r), clampByte(g), clampByte(bl));
    }

    private static int withAlpha(int color, int alpha) {
        return (alpha << 24) | (color & 0x00FFFFFF);
    }

    private static int clampByte(double v) {
        return Math.max(0, Math.min(255, (int) Math.round(v)));
    }

    private static double relativeLuminance(int color) {
        return (0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)) / 255.0;
    }
}
