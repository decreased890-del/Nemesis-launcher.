package git.artdeell.nemesis.rust;

import android.widget.LinearLayout;

import androidx.appcompat.widget.SwitchCompat;

/** Starling/Rust Experimental & Performance Tuning settings tab. */
public class RustSettingsExperimentalFragment extends RustSettingsBaseFragment {

    private SwitchCompat mSuperPerf;
    private SwitchCompat mBatteryPerf;

    @Override
    protected void buildContent() {
        LinearLayout perfCard = addCard("Performance Profiles");
        mSuperPerf = addToggle(perfCard, "Super Performance Mode", mStore.isSuperPerfMode(), v -> {
            mStore.setSuperPerfMode(v);
            if (v && mBatteryPerf != null && mBatteryPerf.isChecked()) {
                mBatteryPerf.setChecked(false);
            }
        });
        mBatteryPerf = addToggle(perfCard, "Battery Saver Performance Mode", mStore.isBatteryPerfMode(), v -> {
            mStore.setBatteryPerfMode(v);
            if (v && mSuperPerf != null && mSuperPerf.isChecked()) {
                mSuperPerf.setChecked(false);
            }
        });
        addToggle(perfCard, "Max FPS Mode (260 FPS / VSync Off)",
                mStore.isMaxFpsMode(), mStore::setMaxFpsMode);

        LinearLayout engineCard = addCard("Experimental Engine Tuning");
        addToggle(engineCard, "Zero-Latency Touch Pipeline",
                mStore.isZeroLatencyTouch(), mStore::setZeroLatencyTouch);
        addToggle(engineCard, "Fast Chunk Mesh Upload Boost",
                mStore.isFastChunkUpload(), mStore::setFastChunkUpload);
        addToggle(engineCard, "Android ADPF Performance Hints",
                mStore.isPerformanceHints(), mStore::setPerformanceHints);
        addToggle(engineCard, "Detailed GPU Pass Profiling",
                mStore.isGpuProfile(), mStore::setGpuProfile);
        addToggle(engineCard, "Experimental Leaf Culling",
                mStore.isExperimentalLeafCulling(), mStore::setExperimentalLeafCulling);
    }
}
