package git.artdeell.nemesis.prefs;

import static git.artdeell.nemesis.prefs.LauncherPreferences.PREF_BUTTON_TRANSPARENCY;
import static git.artdeell.nemesis.prefs.LauncherPreferences.PREF_DISABLE_GESTURES;
import static git.artdeell.nemesis.prefs.LauncherPreferences.PREF_ENABLE_GYRO;
import static git.artdeell.nemesis.prefs.LauncherPreferences.PREF_FORCE_VSYNC;
import static git.artdeell.nemesis.prefs.LauncherPreferences.PREF_GYRO_INVERT_X;
import static git.artdeell.nemesis.prefs.LauncherPreferences.PREF_GYRO_INVERT_Y;
import static git.artdeell.nemesis.prefs.LauncherPreferences.PREF_GYRO_SENSITIVITY;
import static git.artdeell.nemesis.prefs.LauncherPreferences.PREF_LONGPRESS_TRIGGER;
import static git.artdeell.nemesis.prefs.LauncherPreferences.PREF_MOUSESPEED;
import static git.artdeell.nemesis.prefs.LauncherPreferences.PREF_SCALE_FACTOR;
import static git.artdeell.nemesis.prefs.LauncherPreferences.PREF_SUSTAINED_PERFORMANCE;
import static git.artdeell.nemesis.prefs.LauncherPreferences.PREF_VIRTUAL_MOUSE_START;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.widget.SwitchCompat;

import com.kdt.CustomSeekbar;

import git.artdeell.nemesis.R;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.utils.interfaces.SimpleSeekBarListener;

/**
 * Side dialog for quick settings that you can change in game
 * The implementation has to take action on some preference changes
 */
public abstract class QuickSettingSideDialog extends com.kdt.SideDialogView {

    private SharedPreferences.Editor mEditor;

    private SwitchCompat mGyroSwitch, mGyroXSwitch, mGyroYSwitch, mGestureSwitch;
    private SwitchCompat mForceVsyncSwitch, mSustainedSwitch, mVirtualMouseSwitch;
    private View mGyroBlock, mGestureBlock;
    private CustomSeekbar mGyroSensitivityBar, mMouseSpeedBar, mGestureDelayBar, mResolutionBar, mTransparencyBar;
    private TextView mGyroSensitivityText, mGyroSensitivityDisplayText, mMouseSpeedText, mGestureDelayText, mGestureDelayDisplayText, mResolutionText, mTransparencyText;

    private boolean mOriginalGyroEnabled, mOriginalGyroXEnabled, mOriginalGyroYEnabled, mOriginalGestureDisabled;
    private float mOriginalGyroSensitivity, mOriginalMouseSpeed, mOriginalResolution;
    private int mOriginalGestureDelay;
    private short mOriginalTransparency;
    private boolean mOriginalForceVsync, mOriginalSustained, mOriginalVirtualMouse;

    public QuickSettingSideDialog(Context context, ViewGroup parent) {
        super(context, parent, R.layout.dialog_quick_setting);
        setTitle(R.string.ui_quick_title);
        setButtonStyles(false, true);
        setupCancelButton();
    }

    @Override
    protected void onInflate() {
        bindLayout();
        Tools.runOnUiThread(() -> {
            this.setupListeners();
            this.updateGyroCompatibility();
        });
    }

    @Override
    protected void onDestroy() {
        removeListeners();
    }

    private void bindLayout() {
        // Bind layout elements
        mGyroSwitch = mDialogContent.findViewById(R.id.checkboxGyro);
        mGyroXSwitch = mDialogContent.findViewById(R.id.checkboxGyroX);
        mGyroYSwitch = mDialogContent.findViewById(R.id.checkboxGyroY);
        mGestureSwitch = mDialogContent.findViewById(R.id.checkboxGesture);
        mForceVsyncSwitch = mDialogContent.findViewById(R.id.checkboxForceVsync);
        mSustainedSwitch = mDialogContent.findViewById(R.id.checkboxSustainedPerformance);
        mVirtualMouseSwitch = mDialogContent.findViewById(R.id.checkboxVirtualMouse);
        mGyroBlock = mDialogContent.findViewById(R.id.quick_gyro_block);
        mGestureBlock = mDialogContent.findViewById(R.id.quick_gesture_block);

        mGyroSensitivityBar = mDialogContent.findViewById(R.id.editGyro_seekbar);
        mMouseSpeedBar = mDialogContent.findViewById(R.id.editMouseSpeed_seekbar);
        mGestureDelayBar = mDialogContent.findViewById(R.id.editGestureDelay_seekbar);
        mResolutionBar = mDialogContent.findViewById(R.id.editResolution_seekbar);
        mTransparencyBar = mDialogContent.findViewById(R.id.buttonTransparency_seekBar);

        mGyroSensitivityText = mDialogContent.findViewById(R.id.editGyro_textView_percent);
        mGyroSensitivityDisplayText = mDialogContent.findViewById(R.id.editGyro_textView);
        mMouseSpeedText = mDialogContent.findViewById(R.id.editMouseSpeed_textView_percent);
        mGestureDelayText = mDialogContent.findViewById(R.id.editGestureDelay_textView_percent);
        mGestureDelayDisplayText = mDialogContent.findViewById(R.id.editGestureDelay_textView);
        mResolutionText = mDialogContent.findViewById(R.id.editResolution_textView_percent);
        mTransparencyText = mDialogContent.findViewById(R.id.buttonTransparency_textView_percent);
    }

    private void setupListeners() {
        mEditor = LauncherPreferences.DEFAULT_PREF.edit();

        mOriginalGyroEnabled = PREF_ENABLE_GYRO;
        mOriginalGyroXEnabled = PREF_GYRO_INVERT_X;
        mOriginalGyroYEnabled = PREF_GYRO_INVERT_Y;
        mOriginalGestureDisabled = PREF_DISABLE_GESTURES;

        mOriginalGyroSensitivity = PREF_GYRO_SENSITIVITY;
        mOriginalMouseSpeed = PREF_MOUSESPEED;
        mOriginalGestureDelay = PREF_LONGPRESS_TRIGGER;
        mOriginalResolution = PREF_SCALE_FACTOR;
        mOriginalTransparency = PREF_BUTTON_TRANSPARENCY;
        mOriginalForceVsync = PREF_FORCE_VSYNC;
        mOriginalSustained = PREF_SUSTAINED_PERFORMANCE;
        mOriginalVirtualMouse = PREF_VIRTUAL_MOUSE_START;

        mGyroSwitch.setChecked(mOriginalGyroEnabled);
        mGyroXSwitch.setChecked(mOriginalGyroXEnabled);
        mGyroYSwitch.setChecked(mOriginalGyroYEnabled);
        mGestureSwitch.setChecked(mOriginalGestureDisabled);

        mGyroSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            PREF_ENABLE_GYRO = isChecked;
            onGyroStateChanged();
            updateGyroVisibility(isChecked);
            mEditor.putBoolean("enableGyro", isChecked);
        });

        mGyroXSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            PREF_GYRO_INVERT_X = isChecked;
            onGyroStateChanged();
            mEditor.putBoolean("gyroInvertX", isChecked);
        });

        mGyroYSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            PREF_GYRO_INVERT_Y = isChecked;
            onGyroStateChanged();
            mEditor.putBoolean("gyroInvertY", isChecked);
        });

        mGestureSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            PREF_DISABLE_GESTURES = isChecked;
            updateGestureVisibility(isChecked);
            mEditor.putBoolean("disableGestures", isChecked);
        });

        mGyroSensitivityBar.setOnSeekBarChangeListener((SimpleSeekBarListener) (seekBar, progress, fromUser) -> {
            PREF_GYRO_SENSITIVITY = progress / 100f;
            mEditor.putInt("gyroSensitivity", progress);
            setSeekTextPercent(mGyroSensitivityText, progress);
        });
        mGyroSensitivityBar.setProgress((int) (mOriginalGyroSensitivity * 100f));
        setSeekTextPercent(mGyroSensitivityText, mGyroSensitivityBar.getProgress());

        mMouseSpeedBar.setOnSeekBarChangeListener((SimpleSeekBarListener) (seekBar, progress, fromUser) -> {
            PREF_MOUSESPEED = progress / 100f;
            mEditor.putInt("mousespeed", progress);
            setSeekTextPercent(mMouseSpeedText, progress);
        });
        mMouseSpeedBar.setProgress((int) (mOriginalMouseSpeed * 100f));
        setSeekTextPercent(mMouseSpeedText, mMouseSpeedBar.getProgress());

        mGestureDelayBar.setOnSeekBarChangeListener((SimpleSeekBarListener) (seekBar, progress, fromUser) -> {
            PREF_LONGPRESS_TRIGGER = progress;
            mEditor.putInt("timeLongPressTrigger", progress);
            setSeekTextMillisecond(mGestureDelayText, progress);
        });
        mGestureDelayBar.setProgress(mOriginalGestureDelay);
        setSeekTextMillisecond(mGestureDelayText, mGestureDelayBar.getProgress());

        mResolutionBar.setOnSeekBarChangeListener((SimpleSeekBarListener) (seekBar, progress, fromUser) -> {
            PREF_SCALE_FACTOR = progress/100f;
            mEditor.putInt("resolutionRatio", progress);
            setSeekTextPercent(mResolutionText, progress);
            onResolutionChanged();
        });
        mResolutionBar.setProgress((int) (mOriginalResolution * 100));
        setSeekTextPercent(mResolutionText, mResolutionBar.getProgress());

        mTransparencyBar.setProgress(PREF_BUTTON_TRANSPARENCY);
        setSeekTextPercent(mTransparencyText, mTransparencyBar.getProgress());
        mTransparencyBar.setOnSeekBarChangeListener((SimpleSeekBarListener) (seekBar, progress, fromUser) -> {
            PREF_BUTTON_TRANSPARENCY = (short) progress;
            mEditor.putInt("buttonTransparency", progress);
            setSeekTextPercent(mTransparencyText, progress);
            onButtonTransparencyChanged();
        });


        mForceVsyncSwitch.setChecked(mOriginalForceVsync);
        mForceVsyncSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            PREF_FORCE_VSYNC = isChecked;
            mEditor.putBoolean("force_vsync", isChecked);
            // The renderer reads this once, when the game starts.
            Toast.makeText(mDialogContent.getContext(), R.string.ui_quick_restart_hint, Toast.LENGTH_SHORT).show();
        });

        mSustainedSwitch.setChecked(mOriginalSustained);
        mSustainedSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            PREF_SUSTAINED_PERFORMANCE = isChecked;
            mEditor.putBoolean("sustainedPerformance", isChecked);
            onSustainedPerformanceChanged();
        });

        mVirtualMouseSwitch.setChecked(isVirtualMouseEnabled());
        mVirtualMouseSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            PREF_VIRTUAL_MOUSE_START = isChecked;
            mEditor.putBoolean("mouse_start", isChecked);
            onVirtualMouseChanged(isChecked);
        });

        mDialogContent.findViewById(R.id.quick_keyboard_button).setOnClickListener(v -> onKeyboardClicked());
        mDialogContent.findViewById(R.id.quick_share_logs_button).setOnClickListener(v -> onShareLogsClicked());
        mDialogContent.findViewById(R.id.quick_edit_controls_button).setOnClickListener(v -> {
            commit();
            onEditControlsClicked();
        });

        updateGyroVisibility(mOriginalGyroEnabled);
        updateGestureVisibility(mOriginalGestureDisabled);
    }

    private static void setSeekTextMillisecond(TextView target, int value) {
        setSeekText(target, R.string.millisecond_format, value);
    }

    private static void setSeekTextPercent(TextView target, int value) {
        setSeekText(target, R.string.percent_format, value);
    }

    private static void setSeekText(TextView target, int format, int value) {
        target.setText(target.getContext().getString(format, value));
    }

    private void updateGyroVisibility(boolean isEnabled) {
        int visibility = isEnabled ? View.VISIBLE : View.GONE;
        mGyroXSwitch.setVisibility(visibility);
        mGyroYSwitch.setVisibility(visibility);
        mGyroBlock.setVisibility(visibility);
    }

    private void updateGyroCompatibility() {
        boolean isGyroAvailable = Tools.deviceSupportsGyro(mDialogContent.getContext());
        if (!isGyroAvailable) {
            mGyroSwitch.setVisibility(View.GONE);
            updateGestureVisibility(false);
        }
    }

    private void updateGestureVisibility(boolean isDisabled) {
        mGestureBlock.setVisibility(isDisabled ? View.GONE : View.VISIBLE);
    }

    private void removeListeners() {
        mGyroSwitch.setOnCheckedChangeListener(null);
        mGyroXSwitch.setOnCheckedChangeListener(null);
        mGyroYSwitch.setOnCheckedChangeListener(null);
        mGestureSwitch.setOnCheckedChangeListener(null);
        mForceVsyncSwitch.setOnCheckedChangeListener(null);
        mSustainedSwitch.setOnCheckedChangeListener(null);
        mVirtualMouseSwitch.setOnCheckedChangeListener(null);

        mGyroSensitivityBar.setOnSeekBarChangeListener(null);
        mMouseSpeedBar.setOnSeekBarChangeListener(null);
        mGestureDelayBar.setOnSeekBarChangeListener(null);
        mResolutionBar.setOnSeekBarChangeListener(null);
        mTransparencyBar.setOnSeekBarChangeListener(null);
    }

    private void setupCancelButton() {
        setStartButtonListener(android.R.string.cancel, v -> cancel());
        setEndButtonListener(R.string.ui_controls_done, v -> commit());
    }

    /** Saves the settings and closes the panel */
    public void commit() {
        if (mEditor != null) mEditor.apply();
        disappear(true);
    }

    /** Resets all settings to their original values */
    public void cancel() {
        // Reset all settings if we were editing
        if(isDisplaying()) {
            PREF_ENABLE_GYRO = mOriginalGyroEnabled;
            PREF_GYRO_INVERT_X = mOriginalGyroXEnabled;
            PREF_GYRO_INVERT_Y = mOriginalGyroYEnabled;
            PREF_DISABLE_GESTURES = mOriginalGestureDisabled;

            PREF_GYRO_SENSITIVITY = mOriginalGyroSensitivity;
            PREF_MOUSESPEED = mOriginalMouseSpeed;
            PREF_LONGPRESS_TRIGGER = mOriginalGestureDelay;
            PREF_SCALE_FACTOR = mOriginalResolution;
            PREF_BUTTON_TRANSPARENCY = mOriginalTransparency;
            PREF_FORCE_VSYNC = mOriginalForceVsync;
            PREF_SUSTAINED_PERFORMANCE = mOriginalSustained;
            PREF_VIRTUAL_MOUSE_START = mOriginalVirtualMouse;

            onGyroStateChanged();
            onResolutionChanged();
            onButtonTransparencyChanged();
            onSustainedPerformanceChanged();
            onVirtualMouseChanged(mOriginalVirtualMouse);
        }

        disappear(true);
    }

    /** Called when the resolution is changed. Use {@link LauncherPreferences#PREF_SCALE_FACTOR} */
    public abstract void onResolutionChanged();

    /** Called when the gyro state is changed.
     * Use {@link LauncherPreferences#PREF_ENABLE_GYRO}
     * Use {@link LauncherPreferences#PREF_GYRO_INVERT_X}
     * Use {@link LauncherPreferences#PREF_GYRO_INVERT_Y}
     */
    public abstract void onGyroStateChanged();

    /**
     * Called when the button transparency state is changed. Use {@link LauncherPreferences#PREF_BUTTON_TRANSPARENCY}
     */
    public abstract void onButtonTransparencyChanged();

    /**
     * Called when the sustained performance mode is changed.
     * Use {@link LauncherPreferences#PREF_SUSTAINED_PERFORMANCE}
     */
    public abstract void onSustainedPerformanceChanged();

    /** @return whether the virtual mouse cursor is currently shown */
    public abstract boolean isVirtualMouseEnabled();

    /** Shows or hides the virtual mouse cursor. */
    public abstract void onVirtualMouseChanged(boolean enabled);

    /** Toggles the on-screen keyboard. */
    public abstract void onKeyboardClicked();

    /** Shares the current game log. */
    public abstract void onShareLogsClicked();

    /** Opens the in-game control layout editor. */
    public abstract void onEditControlsClicked();

}
