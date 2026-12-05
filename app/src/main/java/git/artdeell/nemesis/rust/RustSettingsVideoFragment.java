package git.artdeell.nemesis.rust;

import android.widget.LinearLayout;

/** Starling/Rust Video & Display settings tab. */
public class RustSettingsVideoFragment extends RustSettingsBaseFragment {

    private static final String[] RENDERER_LABELS = {
            "Vulkan / Compatibility",
            "Vulkan / GPU Batching",
            "OpenGL ES / Experimental"
    };
    private static final String[] RENDERER_VALUES = {
            "vulkan-compatibility",
            "vulkan",
            "open-gl"
    };

    private static final String[] HZ_LABELS = {
            "System default", "30 Hz", "60 Hz", "90 Hz", "120 Hz", "144 Hz", "165 Hz"
    };
    private static final String[] HZ_VALUES = {"0", "30", "60", "90", "120", "144", "165"};

    private static final String[] PRESET_LABELS = {"Fast", "Fancy", "Fabulous"};
    private static final String[] PRESET_VALUES = {"fast", "fancy", "fabulous"};

    private static final String[] CLOUD_LABELS = {"Off", "Fast", "Fancy"};
    private static final String[] CLOUD_VALUES = {"false", "fast", "true"};

    @Override
    protected void buildContent() {
        LinearLayout displayCard = addCard("Renderer & Display");
        addDropdown(displayCard, "Renderer Backend", RENDERER_LABELS, RENDERER_VALUES,
                mStore.getRenderer(), mStore::setRenderer);
        addSlider(displayCard, "Resolution Scale", 25, 200, mStore.getResolutionScale(),
                v -> v + "%", mStore::setResolutionScale);
        addDropdown(displayCard, "Display Refresh Rate", HZ_LABELS, HZ_VALUES,
                String.valueOf(mStore.getDisplayHz()),
                val -> mStore.setDisplayHz(Integer.parseInt(val)));
        addToggle(displayCard, "Immersive Fullscreen", mStore.isImmersive(), mStore::setImmersive);
        addToggle(displayCard, "Avoid Camera Cutout", mStore.isAvoidCutout(), mStore::setAvoidCutout);

        LinearLayout gfxCard = addCard("Game Graphics");
        addDropdown(gfxCard, "Graphics Preset", PRESET_LABELS, PRESET_VALUES,
                mStore.getOption("graphicsMode", "fancy"),
                val -> mStore.setOption("graphicsMode", val));
        addSlider(gfxCard, "Render Distance", 2, 32,
                mStore.getOptionInt("renderDistance", 8, 2, 32),
                v -> v + " chunks",
                v -> mStore.setOption("renderDistance", String.valueOf(v)));
        addSlider(gfxCard, "Simulation Distance", 5, 32,
                mStore.getOptionInt("simulationDistance", 6, 5, 32),
                v -> v + " chunks",
                v -> mStore.setOption("simulationDistance", String.valueOf(v)));
        addSlider(gfxCard, "Field of View (FOV)", 30, 110,
                mStore.getOptionInt("fov", 70, 30, 110),
                v -> v + "°",
                v -> mStore.setOption("fov", String.valueOf(v)));
        addSlider(gfxCard, "Max Framerate", 30, 260,
                mStore.getOptionInt("maxFps", 120, 30, 260),
                v -> v >= 260 ? "Unlimited" : (v + " FPS"),
                v -> mStore.setOption("maxFps", String.valueOf(v)));
        addToggle(gfxCard, "Use VSync",
                mStore.getOptionBool("enableVsync", true),
                v -> mStore.setOption("enableVsync", v ? "true" : "false"));
        addDropdown(gfxCard, "Clouds", CLOUD_LABELS, CLOUD_VALUES,
                mStore.getOption("renderClouds", "true"),
                val -> mStore.setOption("renderClouds", val));
        addSlider(gfxCard, "Menu Background Blur", 0, 10,
                mStore.getOptionInt("menuBackgroundBlurriness", 5, 0, 10),
                v -> v == 0 ? "Off" : String.valueOf(v),
                v -> mStore.setOption("menuBackgroundBlurriness", String.valueOf(v)));
        addToggle(gfxCard, "Disable In-Game Animations",
                mStore.isDisableGameAnimations(), mStore::setDisableGameAnimations);

        LinearLayout safeCard = addCard("Safe Zones");
        addSlider(safeCard, "HUD Horizontal Margin", 0, 20,
                mStore.getOptionInt("starlingSafeHorizontal", 0, 0, 20),
                v -> v + "%",
                v -> mStore.setOption("starlingSafeHorizontal", String.valueOf(v)));
        addSlider(safeCard, "HUD Vertical Margin", 0, 20,
                mStore.getOptionInt("starlingSafeVertical", 0, 0, 20),
                v -> v + "%",
                v -> mStore.setOption("starlingSafeVertical", String.valueOf(v)));
        addSlider(safeCard, "Buttons Horizontal Margin", 0, 20,
                mStore.getOptionInt("starlingButtonsHorizontal", 0, 0, 20),
                v -> v + "%",
                v -> mStore.setOption("starlingButtonsHorizontal", String.valueOf(v)));
        addSlider(safeCard, "Buttons Vertical Margin", 0, 20,
                mStore.getOptionInt("starlingButtonsVertical", 0, 0, 20),
                v -> v + "%",
                v -> mStore.setOption("starlingButtonsVertical", String.valueOf(v)));
        addSlider(safeCard, "Interface Horizontal Margin", 0, 20,
                mStore.getOptionInt("starlingInterfaceHorizontal", 0, 0, 20),
                v -> v + "%",
                v -> mStore.setOption("starlingInterfaceHorizontal", String.valueOf(v)));
        addSlider(safeCard, "Interface Vertical Margin", 0, 20,
                mStore.getOptionInt("starlingInterfaceVertical", 0, 0, 20),
                v -> v + "%",
                v -> mStore.setOption("starlingInterfaceVertical", String.valueOf(v)));
    }
}
