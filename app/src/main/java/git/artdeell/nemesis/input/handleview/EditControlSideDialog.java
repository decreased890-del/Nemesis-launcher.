package git.artdeell.nemesis.input.handleview;

import static android.view.View.GONE;
import static android.view.View.VISIBLE;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.util.Log;
import android.view.View;
import android.view.ViewParent;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.appcompat.widget.SwitchCompat;

import com.kdt.SideDialogView;

import git.artdeell.nemesis.CustomControlsActivity;
import git.artdeell.nemesis.utils.KeycodeUtils;
import git.artdeell.nemesis.R;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.colorselector.ColorSelector;
import git.artdeell.nemesis.input.ControlData;
import git.artdeell.nemesis.input.ControlDrawerData;
import git.artdeell.nemesis.input.ControlJoystickData;
import git.artdeell.nemesis.input.ControlLayout;
import git.artdeell.nemesis.input.LayoutBitmaps;
import git.artdeell.nemesis.input.buttons.ControlDrawer;
import git.artdeell.nemesis.input.buttons.ControlInterface;
import git.artdeell.nemesis.utils.CropperUtils;
import git.artdeell.nemesis.utils.interfaces.SimpleItemSelectedListener;
import git.artdeell.nemesis.utils.interfaces.SimpleSeekBarListener;
import git.artdeell.nemesis.utils.interfaces.SimpleTextWatcher;

import java.util.List;

public class EditControlSideDialog extends SideDialogView {

    private final Spinner[] mKeycodeSpinners = new Spinner[4];
    public boolean internalChanges = false; // True when we programmatically change stuff.
    private final View.OnLayoutChangeListener mLayoutChangedListener = new View.OnLayoutChangeListener() {
        @Override
        public void onLayoutChange(View v, int left, int top, int right, int bottom, int oldLeft, int oldTop, int oldRight, int oldBottom) {
            if (internalChanges) return;

            internalChanges = true;
            int width = (int) (safeParseFloat(mWidthEditText.getText().toString()));

            if (width >= 0 && Math.abs(right - width) > 1) {
                mWidthEditText.setText(String.valueOf(right - left));
            }
            int height = (int) (safeParseFloat(mHeightEditText.getText().toString()));
            if (height >= 0 && Math.abs(bottom - height) > 1) {
                mHeightEditText.setText(String.valueOf(bottom - top));
            }

            internalChanges = false;
        }
    };
    private EditText mNameEditText, mWidthEditText, mHeightEditText;
    private SwitchCompat mToggleSwitch, mPassthroughSwitch, mSwipeableSwitch, mForwardLockSwitch, mAbsoluteTrackingSwitch;
    private Spinner mOrientationSpinner;
    private final TextView[] mKeycodeTextviews = new TextView[4];
    private SeekBar mStrokeWidthSeekbar, mCornerRadiusSeekbar, mAlphaSeekbar;
    private TextView mStrokePercentTextView, mCornerRadiusPercentTextView, mAlphaPercentTextView;
    private TextView mSelectBackgroundBitmap, mSelectBackgroundColor, mSelectStrokeColor;
    private ArrayAdapter<String> mAdapter;
    private List<String> mSpecialArray;
    private CheckBox mDisplayInGameCheckbox, mDisplayInMenuCheckbox;
    private ControlInterface mCurrentlyEditedButton;
    // Rows that are hidden as a whole
    private View mSizeRow, mMappingRow1, mMappingRow2, mOrientationRow;
    // Decorative textviews
    private TextView mOrientationTextView, mMappingTextView, mNameTextView,
            mCornerRadiusTextView, mVisibilityTextView, mSizeTextview,
            mSizeXTextView, mStrokeWidthTextView, mColorSelectWarningTextView;

    // Color selector related stuff
    private ColorSelector mColorSelector;
    private final ViewGroup mParent;

    public EditControlSideDialog(Context context, ViewGroup parent) {
        super(context, parent, R.layout.dialog_control_button_setting);
        mParent = parent;
    }

    @Override
    protected void onInflate() {
        setTitle(R.string.ui_controls_properties);
        setButtonStyles(true, false);
        setStartButtonListener(R.string.ui_controls_done, v -> closePanel());
        setMiddleButtonListener(R.string.global_delete, v -> deleteCurrentButton());
        setEndButtonListener(R.string.ui_controls_reset, v -> resetCurrentButton());
        bindLayout();
        buildColorSelector();
        loadAdapter();
        setupRealTimeListeners();
        updateTitle();
    }

    /** The panel header names the button that is being edited. */
    private void updateTitle() {
        if (mCurrentlyEditedButton == null || mDialogContent == null) return;
        String name = mCurrentlyEditedButton.getProperties().name;
        setTitle(mDialogContent.getContext().getString(R.string.ui_controls_edit_title, name == null ? "" : name));
    }

    /** "Done": the panel and the handles around the button go away. */
    private void closePanel() {
        if (mCurrentlyEditedButton == null) return;
        ControlLayout parent = mCurrentlyEditedButton.getControlLayoutParent();
        if (parent != null) parent.removeEditWindow();
    }

    private void deleteCurrentButton() {
        if (mCurrentlyEditedButton == null) return;
        mCurrentlyEditedButton.removeButton();
    }

    /** Puts the look of the button back to the defaults, keeping its name, keys, size and position. */
    private void resetCurrentButton() {
        if (mCurrentlyEditedButton == null) return;
        if (Tools.isValidString(mCurrentlyEditedButton.getProperties().bitmapTag)) {
            removeBitmap(mCurrentlyEditedButton);
        }
        ControlData properties = mCurrentlyEditedButton.getProperties();
        properties.opacity = 1;
        properties.strokeWidth = 0;
        properties.cornerRadius = 0;
        properties.bgColor = 0x4D000000;
        properties.strokeColor = 0xFFFFFFFF;
        properties.isToggle = false;
        properties.passThruEnabled = false;
        properties.isSwipeable = false;
        mCurrentlyEditedButton.setBackground();
        mCurrentlyEditedButton.updateProperties();
        mCurrentlyEditedButton.getControlView().setAlpha(1f);

        internalChanges = true;
        mCurrentlyEditedButton.loadEditValues(this);
        internalChanges = false;
    }

    @Override
    protected void onDestroy() {
        mColorSelector.disappear(true);
    }

    private void buildColorSelector() {
        mColorSelector = new ColorSelector(mParent.getContext(), mParent, null);
    }

    /**
     * Slide the layout into the visible screen area
     */
    public void appearColor(boolean fromRight, int color) {
        mColorSelector.show(fromRight, color == -1 ? Color.WHITE : color);
    }

    /**
     * Slide out the layout
     */
    public void disappearColor() {
        mColorSelector.disappear(false);
    }

    /**
     * Slide out the first visible layer.
     *
     * @return True if the last layer is disappearing
     */
    public boolean disappearLayer() {
        if (mColorSelector.isDisplaying()) {
            disappearColor();
            return false;
        } else {
            disappear(false);
            return true;
        }
    }

    /**
     * Switch the panels position if needed
     */
    public void adaptPanelPosition() {
        if(!mDisplaying) return;
        if(mCurrentlyEditedButton == null) return;
        ControlLayout parent = mCurrentlyEditedButton.getControlLayoutParent();
        if(parent == null) return;

        boolean isAtRight = mCurrentlyEditedButton.getControlView().getX() + mCurrentlyEditedButton.getControlView().getWidth() / 2f < mCurrentlyEditedButton.getControlLayoutParent().getWidth() / 2f;
        appear(isAtRight);
        if (mColorSelector.isDisplaying()) {
            Tools.runOnUiThread(() -> appearColor(isAtRight, mCurrentlyEditedButton.getProperties().bgColor));
        }
    }

    public static void setPercentageText(TextView textView, int progress) {
        textView.setText(textView.getContext().getString(R.string.percent_format, progress));
    }

    /* LOADING VALUES */

    /**
     * Load values for basic control data
     */
    public void loadValues(ControlData data) {
        setDefaultVisibilitySetting();

        mNameEditText.setText(data.name);
        mWidthEditText.setText(String.valueOf(data.getWidth()));
        mHeightEditText.setText(String.valueOf(data.getHeight()));

        mAlphaSeekbar.setProgress((int) (data.opacity * 100));
        mStrokeWidthSeekbar.setProgress((int) data.strokeWidth * 10);
        mCornerRadiusSeekbar.setProgress((int) data.cornerRadius);

        setPercentageText(mAlphaPercentTextView, (int) (data.opacity * 100));
        setPercentageText(mStrokePercentTextView, (int) data.strokeWidth * 10);
        setPercentageText(mCornerRadiusPercentTextView, (int) data.cornerRadius);

        mToggleSwitch.setChecked(data.isToggle);
        mPassthroughSwitch.setChecked(data.passThruEnabled);
        mSwipeableSwitch.setChecked(data.isSwipeable);

        mDisplayInGameCheckbox.setChecked(data.isDisplayInGame());
        mDisplayInMenuCheckbox.setChecked(data.isDisplayInMenu());

        for (int i = 0; i < data.keycodes.length; i++) {
            if (data.keycodes[i] < 0) {
                mKeycodeSpinners[i].setSelection(data.keycodes[i] + mSpecialArray.size());
            } else {
                mKeycodeSpinners[i].setSelection(KeycodeUtils.getIndexByValue(data.keycodes[i]) + mSpecialArray.size());
            }
        }

        setHasBitmap(Tools.isValidString(data.bitmapTag));

        Context viewContext = mCurrentlyEditedButton.getControlView().getContext();

        // Don't allow editing the bitmap in-game (i don't want to bother with implementing that,
        // and it has potential to kill the game during icon selection)
        if(!(viewContext instanceof CustomControlsActivity))
            mSelectBackgroundBitmap.setVisibility(GONE);
    }

    /**
     * Load values for extended control data
     */
    public void loadValues(ControlDrawerData data) {
        loadValues(data.properties);

        mOrientationSpinner.setSelection(
                ControlDrawerData.orientationToInt(data.orientation));

        mMappingTextView.setVisibility(GONE);
        mMappingRow1.setVisibility(GONE);
        mMappingRow2.setVisibility(GONE);
        for (int i = 0; i < mKeycodeSpinners.length; i++) {
            mKeycodeSpinners[i].setVisibility(GONE);
            mKeycodeTextviews[i].setVisibility(GONE);
        }

        mOrientationRow.setVisibility(VISIBLE);

        setRowVisible(mSwipeableSwitch, false);
        setRowVisible(mPassthroughSwitch, false);
        setRowVisible(mToggleSwitch, false);
    }

    /**
     * Load values for the joystick
     */
    public void loadJoystickValues(ControlJoystickData data) {
        loadValues(data);

        mMappingTextView.setVisibility(GONE);
        mMappingRow1.setVisibility(GONE);
        mMappingRow2.setVisibility(GONE);
        for (int i = 0; i < mKeycodeSpinners.length; i++) {
            mKeycodeSpinners[i].setVisibility(GONE);
            mKeycodeTextviews[i].setVisibility(GONE);
        }

        mNameTextView.setVisibility(GONE);
        mNameEditText.setVisibility(GONE);

        mCornerRadiusTextView.setVisibility(GONE);
        mCornerRadiusSeekbar.setVisibility(GONE);
        mCornerRadiusPercentTextView.setVisibility(GONE);

        setRowVisible(mSwipeableSwitch, false);
        setRowVisible(mPassthroughSwitch, false);
        setRowVisible(mToggleSwitch, false);

        setRowVisible(mForwardLockSwitch, true);
        mForwardLockSwitch.setChecked(data.forwardLock);

        setRowVisible(mAbsoluteTrackingSwitch, true);
        mAbsoluteTrackingSwitch.setChecked(data.absolute);

        mSelectBackgroundBitmap.setVisibility(GONE);
    }

    /**
     * Load values for sub buttons
     */
    public void loadSubButtonValues(ControlData data, ControlDrawerData.Orientation drawerOrientation) {
        loadValues(data);

        // Size linked to the parent drawer depending on the drawer settings
        if(drawerOrientation != ControlDrawerData.Orientation.FREE){
            mSizeTextview.setVisibility(GONE);
            mSizeRow.setVisibility(GONE);
        }

        // No conditional, already depends on the parent drawer visibility
        mVisibilityTextView.setVisibility(GONE);
        mDisplayInMenuCheckbox.setVisibility(GONE);
        mDisplayInGameCheckbox.setVisibility(GONE);
    }

    private void loadAdapter() {
        //Initialize adapter for keycodes
        mAdapter = new ArrayAdapter<>(mDialogContent.getContext(), R.layout.item_centered_textview);
        mSpecialArray = ControlData.buildSpecialButtonArray();

        mAdapter.addAll(mSpecialArray);
        mAdapter.addAll(KeycodeUtils.generateKeyName());
        mAdapter.setDropDownViewResource(android.R.layout.simple_list_item_single_choice);

        for (Spinner spinner : mKeycodeSpinners) {
            spinner.setAdapter(mAdapter);
        }

        // Orientation spinner
        ArrayAdapter<ControlDrawerData.Orientation> adapter = new ArrayAdapter<>(mDialogContent.getContext(), R.layout.item_dropdown_value);
        adapter.addAll(ControlDrawerData.getOrientations());
        adapter.setDropDownViewResource(R.layout.item_simple_list_1);

        mOrientationSpinner.setAdapter(adapter);
    }

    private void setDefaultVisibilitySetting() {
        setVisibleRecursively(mDialogContent);
        for(Spinner s : mKeycodeSpinners) {
            s.setVisibility(View.INVISIBLE);
        }
        // Shown for drawers and joysticks only
        mOrientationRow.setVisibility(GONE);
        setRowVisible(mForwardLockSwitch, false);
        setRowVisible(mAbsoluteTrackingSwitch, false);
        mColorSelectWarningTextView.setVisibility(GONE);
    }

    private static void setVisibleRecursively(View view) {
        view.setVisibility(VISIBLE);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                setVisibleRecursively(group.getChildAt(i));
            }
        }
    }

    /** Shows or hides a view together with the row that holds it. */
    private void setRowVisible(View view, boolean visible) {
        view.setVisibility(visible ? VISIBLE : GONE);
        ViewParent parent = view.getParent();
        if (parent instanceof View && parent != mDialogContent) {
            ((View) parent).setVisibility(visible ? VISIBLE : GONE);
        }
    }

    private void setHasBitmap(boolean hasBitmap) {
        int visibility = (!hasBitmap) ? VISIBLE : GONE;
        int visibilityOpposite = hasBitmap ? VISIBLE : GONE;

        // Disable all settings not available in bitmap background mode
        mSelectStrokeColor.setVisibility(visibility);
        mStrokePercentTextView.setVisibility(visibility);
        mStrokeWidthSeekbar.setVisibility(visibility);
        mCornerRadiusSeekbar.setVisibility(visibility);
        mCornerRadiusPercentTextView.setVisibility(visibility);
        mCornerRadiusTextView.setVisibility(visibility);
        mStrokeWidthTextView.setVisibility(visibility);

        // Show the warning that will notify the user that color selection will reset the bitmap
        mColorSelectWarningTextView.setVisibility(visibilityOpposite);
    }

    private void bindLayout() {
        mNameEditText = mDialogContent.findViewById(R.id.editName_editText);
        mWidthEditText = mDialogContent.findViewById(R.id.editSize_editTextX);
        mHeightEditText = mDialogContent.findViewById(R.id.editSize_editTextY);
        mToggleSwitch = mDialogContent.findViewById(R.id.checkboxToggle);
        mPassthroughSwitch = mDialogContent.findViewById(R.id.checkboxPassThrough);
        mSwipeableSwitch = mDialogContent.findViewById(R.id.checkboxSwipeable);
        mForwardLockSwitch = mDialogContent.findViewById(R.id.checkboxForwardLock);
        mAbsoluteTrackingSwitch = mDialogContent.findViewById(R.id.checkboxAbsoluteFingerTracking);
        mKeycodeSpinners[0] = mDialogContent.findViewById(R.id.editMapping_spinner_1);
        mKeycodeSpinners[1] = mDialogContent.findViewById(R.id.editMapping_spinner_2);
        mKeycodeSpinners[2] = mDialogContent.findViewById(R.id.editMapping_spinner_3);
        mKeycodeSpinners[3] = mDialogContent.findViewById(R.id.editMapping_spinner_4);
        mKeycodeTextviews[0] = mDialogContent.findViewById(R.id.mapping_1_textview);
        mKeycodeTextviews[1] = mDialogContent.findViewById(R.id.mapping_2_textview);
        mKeycodeTextviews[2] = mDialogContent.findViewById(R.id.mapping_3_textview);
        mKeycodeTextviews[3] = mDialogContent.findViewById(R.id.mapping_4_textview);
        mOrientationSpinner = mDialogContent.findViewById(R.id.editOrientation_spinner);
        mSizeRow = mDialogContent.findViewById(R.id.editSize_row);
        mMappingRow1 = mDialogContent.findViewById(R.id.editMapping_row_1);
        mMappingRow2 = mDialogContent.findViewById(R.id.editMapping_row_2);
        mOrientationRow = mDialogContent.findViewById(R.id.editOrientation_row);
        mStrokeWidthSeekbar = mDialogContent.findViewById(R.id.editStrokeWidth_seekbar);
        mCornerRadiusSeekbar = mDialogContent.findViewById(R.id.editCornerRadius_seekbar);
        mAlphaSeekbar = mDialogContent.findViewById(R.id.editButtonOpacity_seekbar);
        mSelectBackgroundBitmap = mDialogContent.findViewById(R.id.setBackgroundBitmap_textView);
        mSelectBackgroundColor = mDialogContent.findViewById(R.id.editBackgroundColor_textView);
        mSelectStrokeColor = mDialogContent.findViewById(R.id.editStrokeColor_textView);
        mStrokePercentTextView = mDialogContent.findViewById(R.id.editStrokeWidth_textView_percent);
        mAlphaPercentTextView = mDialogContent.findViewById(R.id.editButtonOpacity_textView_percent);
        mCornerRadiusPercentTextView = mDialogContent.findViewById(R.id.editCornerRadius_textView_percent);
        mDisplayInGameCheckbox = mDialogContent.findViewById(R.id.visibility_game_checkbox);
        mDisplayInMenuCheckbox = mDialogContent.findViewById(R.id.visibility_menu_checkbox);

        //Decorative stuff
        mMappingTextView = mDialogContent.findViewById(R.id.editMapping_textView);
        mOrientationTextView = mDialogContent.findViewById(R.id.editOrientation_textView);
        mNameTextView = mDialogContent.findViewById(R.id.editName_textView);
        mCornerRadiusTextView = mDialogContent.findViewById(R.id.editCornerRadius_textView);
        mVisibilityTextView = mDialogContent.findViewById(R.id.visibility_textview);
        mSizeTextview = mDialogContent.findViewById(R.id.editSize_textView);
        mSizeXTextView = mDialogContent.findViewById(R.id.editSize_x_textView);
        mStrokeWidthTextView = mDialogContent.findViewById(R.id.editStrokeWidth_textView);
        mColorSelectWarningTextView = mDialogContent.findViewById(R.id.editBackgroundColorWarning_textView);
    }

    private void removeBitmap(ControlInterface button) {
        LayoutBitmaps storage = button.getControlLayoutParent().getBitmaps();
        ControlData properties = button.getProperties();
        storage.putBitmap(null, properties.bitmapTag);
        properties.bitmapTag = null;
        setHasBitmap(false);
    }

    /**
     * A long function linking all the displayed data on the popup and,
     * the currently edited mCurrentlyEditedButton
     * @noinspection SuspiciousNameCombination
     */
    private void setupRealTimeListeners() {
        mNameEditText.addTextChangedListener((SimpleTextWatcher) s -> {
            if (internalChanges) return;

            mCurrentlyEditedButton.getProperties().name = s.toString();
            updateTitle();

            // Cheap and unoptimized, doesn't break the abstraction layer
            mCurrentlyEditedButton.setProperties(mCurrentlyEditedButton.getProperties(), false);
        });

        mWidthEditText.addTextChangedListener((SimpleTextWatcher) s -> {
            if (internalChanges) return;

            internalChanges = true;
            float width = safeParseFloat(s.toString());
            if (width >= 0) {
                mCurrentlyEditedButton.getProperties().setWidth(width);
                if (mCurrentlyEditedButton.getProperties() instanceof ControlJoystickData) {
                    // Joysticks are square
                     mCurrentlyEditedButton.getProperties().setHeight(width);
                }
                mCurrentlyEditedButton.updateProperties();
            }
            // Unset after the layout pass, to avoid resetting the text in the edittext
            mCurrentlyEditedButton.getControlView().post(()->internalChanges = false);
        });

        mHeightEditText.addTextChangedListener((SimpleTextWatcher) s -> {
            if (internalChanges) return;

            internalChanges = true;
            float height = safeParseFloat(s.toString());
            if (height >= 0) {
                mCurrentlyEditedButton.getProperties().setHeight(height);
                if (mCurrentlyEditedButton.getProperties() instanceof ControlJoystickData) {
                    // Joysticks are square
                    mCurrentlyEditedButton.getProperties().setWidth(height);
                }
                mCurrentlyEditedButton.updateProperties();
            }
            mCurrentlyEditedButton.getControlView().post(()->internalChanges = false);
        });

        mSwipeableSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (internalChanges) return;
            mCurrentlyEditedButton.getProperties().isSwipeable = isChecked;
        });
        mToggleSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (internalChanges) return;
            mCurrentlyEditedButton.getProperties().isToggle = isChecked;
        });
        mPassthroughSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (internalChanges) return;
            mCurrentlyEditedButton.getProperties().passThruEnabled = isChecked;
        });
        mForwardLockSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (internalChanges) return;
            if(mCurrentlyEditedButton.getProperties() instanceof ControlJoystickData){
                ((ControlJoystickData) mCurrentlyEditedButton.getProperties()).forwardLock = isChecked;
            }
        });
        mAbsoluteTrackingSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (internalChanges) return;
            if(mCurrentlyEditedButton.getProperties() instanceof ControlJoystickData){
                ((ControlJoystickData) mCurrentlyEditedButton.getProperties()).absolute = isChecked;
            }
        });

        mAlphaSeekbar.setOnSeekBarChangeListener((SimpleSeekBarListener) (seekBar, progress, fromUser) -> {
            if (internalChanges) return;
            mCurrentlyEditedButton.getProperties().opacity = mAlphaSeekbar.getProgress() / 100f;
            mCurrentlyEditedButton.getControlView().setAlpha(mAlphaSeekbar.getProgress() / 100f);
            setPercentageText(mAlphaPercentTextView, progress);
        });

        mStrokeWidthSeekbar.setOnSeekBarChangeListener((SimpleSeekBarListener) (seekBar, progress, fromUser) -> {
            if (internalChanges) return;
            mCurrentlyEditedButton.getProperties().strokeWidth = mStrokeWidthSeekbar.getProgress() / 10F;
            mCurrentlyEditedButton.setBackground();
            setPercentageText(mStrokePercentTextView, progress);
        });

        mCornerRadiusSeekbar.setOnSeekBarChangeListener((SimpleSeekBarListener) (seekBar, progress, fromUser) -> {
            if (internalChanges) return;
            mCurrentlyEditedButton.getProperties().cornerRadius = mCornerRadiusSeekbar.getProgress();
            mCurrentlyEditedButton.setBackground();
            setPercentageText(mCornerRadiusPercentTextView, progress);
        });


        for (int i = 0; i < mKeycodeSpinners.length; ++i) {
            int finalI = i;
            mKeycodeTextviews[i].setOnClickListener(v -> mKeycodeSpinners[finalI].performClick());

            mKeycodeSpinners[i].setOnItemSelectedListener((SimpleItemSelectedListener) (parent, view, position, id) -> {
                // Side note, spinner listeners are fired later than all the other ones.
                // Meaning the internalChanges bool is useless here.
                if (position < mSpecialArray.size()) {
                    mCurrentlyEditedButton.getProperties().keycodes[finalI] = mKeycodeSpinners[finalI].getSelectedItemPosition() - mSpecialArray.size();
                } else {
                    mCurrentlyEditedButton.getProperties().keycodes[finalI] = KeycodeUtils.getValueByIndex(mKeycodeSpinners[finalI].getSelectedItemPosition() - mSpecialArray.size());
                }
                mKeycodeTextviews[finalI].setText((String) mKeycodeSpinners[finalI].getSelectedItem());
            });
        }


        mOrientationSpinner.setOnItemSelectedListener((SimpleItemSelectedListener) (parent, view, position, id) -> {
            // Side note, spinner listeners are fired later than all the other ones.
            // Meaning the internalChanges bool is useless here.

            if (mCurrentlyEditedButton instanceof ControlDrawer) {
                ((ControlDrawer) mCurrentlyEditedButton).drawerData.orientation = ControlDrawerData.intToOrientation(mOrientationSpinner.getSelectedItemPosition());
                ((ControlDrawer) mCurrentlyEditedButton).syncButtons();
            }
        });

        mDisplayInGameCheckbox.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (internalChanges) return;
            mCurrentlyEditedButton.getProperties().displayInGame = isChecked;
        });

        mDisplayInMenuCheckbox.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (internalChanges) return;
            mCurrentlyEditedButton.getProperties().displayInMenu = isChecked;
        });

        mSelectStrokeColor.setOnClickListener(v -> {
            mColorSelector.setAlphaEnabled(false);
            mColorSelector.setColorSelectionListener(color -> {
                removeBitmap(mCurrentlyEditedButton);
                mCurrentlyEditedButton.getProperties().strokeColor = color;
                mCurrentlyEditedButton.setBackground();
            });
            appearColor(isAtRight(), mCurrentlyEditedButton.getProperties().strokeColor);
        });

        mSelectBackgroundBitmap.setOnClickListener(v ->  {
            final View mTargetView = mCurrentlyEditedButton.getControlView();
            CropperUtils.CropperReceiver receiver = new CropperUtils.CropperReceiver() {
                @Override
                public float getAspectRatio() {
                    return (float) mTargetView.getWidth() / mTargetView.getHeight();
                }

                @Override
                public int getTargetMaxSide() {
                    return Math.max(mTargetView.getWidth(), mTargetView.getHeight());
                }

                @Override
                public void onCropped(Bitmap contentBitmap) {
                    ControlData buttonProperties = mCurrentlyEditedButton.getProperties();
                    LayoutBitmaps storage = mCurrentlyEditedButton.getControlLayoutParent().getBitmaps();
                    String oldTag = buttonProperties.bitmapTag;
                    buttonProperties.bitmapTag = storage.putBitmap(contentBitmap, oldTag);
                    setHasBitmap(true);
                    mCurrentlyEditedButton.setBackground();
                }

                @Override
                public void onFailed(Exception exception) {
                    Tools.showError(mTargetView.getContext(), exception);
                }
            };
            Context context = mTargetView.getContext();
            if(context instanceof CustomControlsActivity) {
                ((CustomControlsActivity)context).startCropping(receiver);
            }
        });

        mSelectBackgroundColor.setOnClickListener(v -> {
            mColorSelector.setAlphaEnabled(true);
            mColorSelector.setColorSelectionListener(color -> {
                removeBitmap(mCurrentlyEditedButton);
                mCurrentlyEditedButton.getProperties().bgColor = color;
                mCurrentlyEditedButton.setBackground();
            });
            appearColor(isAtRight(), mCurrentlyEditedButton.getProperties().bgColor);
        });
    }

    private float safeParseFloat(String string) {
        float out = -1; // -1
        try {
            out = Float.parseFloat(string);
        } catch (NumberFormatException e) {
            Log.e("EditControlPopup", e.toString());
        }
        return out;
    }

    public void setCurrentlyEditedButton(ControlInterface button) {
        if (mCurrentlyEditedButton != null)
            mCurrentlyEditedButton.getControlView().removeOnLayoutChangeListener(mLayoutChangedListener);
        mCurrentlyEditedButton = button;
        mCurrentlyEditedButton.getControlView().addOnLayoutChangeListener(mLayoutChangedListener);
        updateTitle();
    }

}
