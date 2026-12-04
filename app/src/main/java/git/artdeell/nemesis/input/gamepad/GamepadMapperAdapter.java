package git.artdeell.nemesis.input.gamepad;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.CompoundButton;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.SwitchCompat;
import androidx.recyclerview.widget.RecyclerView;

import java.util.Locale;

import git.artdeell.nemesis.R;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.game.platform.input.PlatformGrabListener;
import git.artdeell.nemesis.utils.KeycodeUtils;

/**
 * The "Button Mapping" list of the controller setup screen.
 * Every row shows what a controller button currently does and unfolds the editor for it.
 */
public class GamepadMapperAdapter extends RecyclerView.Adapter<GamepadMapperAdapter.ViewHolder>
        implements GamepadDataProvider {
    /** Notified when a button of the connected controller goes down or up. */
    public interface PressListener {
        void onButtonPressed(int index, boolean pressed);
    }

    private static final int BUTTON_COUNT = 20;
    private static final int SLOT_COUNT = 4;

    // Order of the buttons in the rebinder/real button arrays
    private static final int IDX_A = 0;
    private static final int IDX_B = 1;
    private static final int IDX_X = 2;
    private static final int IDX_Y = 3;
    private static final int IDX_START = 4;
    private static final int IDX_SELECT = 5;
    private static final int IDX_TRIGGER_RIGHT = 6;
    private static final int IDX_TRIGGER_LEFT = 7;
    private static final int IDX_SHOULDER_RIGHT = 8;
    private static final int IDX_SHOULDER_LEFT = 9;
    private static final int IDX_FORWARD = 10;
    private static final int IDX_RIGHT = 11;
    private static final int IDX_LEFT = 12;
    private static final int IDX_BACKWARD = 13;
    private static final int IDX_THUMBSTICK_RIGHT = 14;
    private static final int IDX_THUMBSTICK_LEFT = 15;
    private static final int IDX_DPAD_UP = 16;
    private static final int IDX_DPAD_DOWN = 17;
    private static final int IDX_DPAD_RIGHT = 18;
    private static final int IDX_DPAD_LEFT = 19;

    private static final int MODE_PLAIN = 0;
    private static final int MODE_DIRECTIONS = 1;
    private static final int MODE_MOUSE = 2;
    private static final int MODE_STICK_PRESS = 3;

    /** A row of the list: up to four (button, keycode index) slots that can be edited. */
    private static class Row {
        final int nameRes;
        final int mode;
        final int[] buttons;
        final int[] keyIndices;
        final int[] captions;
        final boolean toggle;

        Row(int nameRes, int mode, int[] buttons, int[] keyIndices, int[] captions, boolean toggle) {
            this.nameRes = nameRes;
            this.mode = mode;
            this.buttons = buttons;
            this.keyIndices = keyIndices;
            this.captions = captions;
            this.toggle = toggle;
        }
    }

    private static Row simpleRow(int nameRes, int button) {
        return new Row(nameRes, MODE_PLAIN,
                new int[]{button, button, button, button}, new int[]{0, 1, 2, 3}, null, true);
    }

    private static final Row[] ROWS = {
            simpleRow(R.string.ui_pad_button_a, IDX_A),
            simpleRow(R.string.ui_pad_button_b, IDX_B),
            simpleRow(R.string.ui_pad_button_x, IDX_X),
            simpleRow(R.string.ui_pad_button_y, IDX_Y),
            new Row(0, MODE_DIRECTIONS,
                    new int[]{IDX_FORWARD, IDX_LEFT, IDX_BACKWARD, IDX_RIGHT}, new int[]{0, 0, 0, 0},
                    new int[]{R.string.ui_pad_dir_up, R.string.ui_pad_dir_left,
                            R.string.ui_pad_dir_down, R.string.ui_pad_dir_right}, false),
            new Row(0, MODE_MOUSE, new int[]{-1, -1, -1, -1}, new int[]{0, 1, 2, 3},
                    new int[]{R.string.ui_pad_press, 0, 0, 0}, true),
            simpleRow(R.string.ui_pad_start, IDX_START),
            simpleRow(R.string.ui_pad_select, IDX_SELECT),
            simpleRow(R.string.ui_pad_l1, IDX_SHOULDER_LEFT),
            simpleRow(R.string.ui_pad_r1, IDX_SHOULDER_RIGHT),
            simpleRow(R.string.ui_pad_l2, IDX_TRIGGER_LEFT),
            simpleRow(R.string.ui_pad_r2, IDX_TRIGGER_RIGHT),
            new Row(0, MODE_STICK_PRESS, new int[]{-1, -1, -1, -1}, new int[]{0, 1, 2, 3}, null, true),
            simpleRow(R.string.ui_pad_dpad_up, IDX_DPAD_UP),
            simpleRow(R.string.ui_pad_dpad_down, IDX_DPAD_DOWN),
            simpleRow(R.string.ui_pad_dpad_left, IDX_DPAD_LEFT),
            simpleRow(R.string.ui_pad_dpad_right, IDX_DPAD_RIGHT),
    };

    private final Context mContext;
    private GamepadMap mSimulatedGamepadMap;
    private RebinderButton[] mRebinderButtons;
    private GamepadEmulatedButton[] mRealButtons;
    private final ArrayAdapter<String> mKeyAdapter;
    private final int mSpecialKeycodeCount;
    private PlatformGrabListener mGamepadGrabListener;
    private PressListener mPressListener;
    private boolean mGrabState = false;
    private boolean mOldState = false;

    public GamepadMapperAdapter(Context context) {
        mContext = context;
        GamepadMapStore.load();
        String[] specialKeycodeNames = GamepadMap.getSpecialKeycodeNames();
        mSpecialKeycodeCount = specialKeycodeNames.length;
        String[] androidKeyNames = KeycodeUtils.generateKeyName();
        String[] labels = new String[mSpecialKeycodeCount + androidKeyNames.length];
        for (int i = 0; i < mSpecialKeycodeCount; i++) {
            labels[i] = prettifyKeyName(specialKeycodeNames[i]);
        }
        for (int i = 0; i < androidKeyNames.length; i++) {
            labels[mSpecialKeycodeCount + i] = prettifyKeyName(androidKeyNames[i]);
        }
        mKeyAdapter = new ArrayAdapter<>(context, R.layout.item_dropdown_value, labels);
        mKeyAdapter.setDropDownViewResource(R.layout.item_simple_list_1);
        createRebinderMap();
        updateRealButtons();
    }

    /** "SHIFT_LEFT" becomes "Shift Left", "A" stays "A". */
    private static String prettifyKeyName(String raw) {
        StringBuilder builder = new StringBuilder();
        for (String part : raw.split("_")) {
            if (part.isEmpty()) continue;
            if (builder.length() > 0) builder.append(' ');
            if (part.length() == 1) {
                builder.append(part.toUpperCase(Locale.ROOT));
            } else {
                builder.append(Character.toUpperCase(part.charAt(0)));
                builder.append(part.substring(1).toLowerCase(Locale.ROOT));
            }
        }
        return builder.toString();
    }

    private void createRebinderMap() {
        mRebinderButtons = new RebinderButton[BUTTON_COUNT];
        mRealButtons = new GamepadEmulatedButton[BUTTON_COUNT];
        mSimulatedGamepadMap = new GamepadMap();
        int index = 0;
        mSimulatedGamepadMap.BUTTON_A = mRebinderButtons[index++] = new RebinderButton(IDX_A, R.string.controller_button_a);
        mSimulatedGamepadMap.BUTTON_B = mRebinderButtons[index++] = new RebinderButton(IDX_B, R.string.controller_button_b);
        mSimulatedGamepadMap.BUTTON_X = mRebinderButtons[index++] = new RebinderButton(IDX_X, R.string.controller_button_x);
        mSimulatedGamepadMap.BUTTON_Y = mRebinderButtons[index++] = new RebinderButton(IDX_Y, R.string.controller_button_y);
        mSimulatedGamepadMap.BUTTON_START = mRebinderButtons[index++] = new RebinderButton(IDX_START, R.string.controller_button_start);
        mSimulatedGamepadMap.BUTTON_SELECT = mRebinderButtons[index++] = new RebinderButton(IDX_SELECT, R.string.controller_button_select);
        mSimulatedGamepadMap.TRIGGER_RIGHT = mRebinderButtons[index++] = new RebinderButton(IDX_TRIGGER_RIGHT, R.string.controller_button_trigger_right);
        mSimulatedGamepadMap.TRIGGER_LEFT = mRebinderButtons[index++] = new RebinderButton(IDX_TRIGGER_LEFT, R.string.controller_button_trigger_left);
        mSimulatedGamepadMap.SHOULDER_RIGHT = mRebinderButtons[index++] = new RebinderButton(IDX_SHOULDER_RIGHT, R.string.controller_button_shoulder_right);
        mSimulatedGamepadMap.SHOULDER_LEFT = mRebinderButtons[index++] = new RebinderButton(IDX_SHOULDER_LEFT, R.string.controller_button_shoulder_left);
        mSimulatedGamepadMap.DIRECTION_FORWARD = mRebinderButtons[index++] = new RebinderButton(IDX_FORWARD, R.string.controller_direction_forward);
        mSimulatedGamepadMap.DIRECTION_RIGHT = mRebinderButtons[index++] = new RebinderButton(IDX_RIGHT, R.string.controller_direction_right);
        mSimulatedGamepadMap.DIRECTION_LEFT = mRebinderButtons[index++] = new RebinderButton(IDX_LEFT, R.string.controller_direction_left);
        mSimulatedGamepadMap.DIRECTION_BACKWARD = mRebinderButtons[index++] = new RebinderButton(IDX_BACKWARD, R.string.controller_direction_backward);
        mSimulatedGamepadMap.THUMBSTICK_RIGHT = mRebinderButtons[index++] = new RebinderButton(IDX_THUMBSTICK_RIGHT, R.string.controller_stick_press_r);
        mSimulatedGamepadMap.THUMBSTICK_LEFT = mRebinderButtons[index++] = new RebinderButton(IDX_THUMBSTICK_LEFT, R.string.controller_stick_press_l);
        mSimulatedGamepadMap.DPAD_UP = mRebinderButtons[index++] = new RebinderButton(IDX_DPAD_UP, R.string.controller_dpad_up);
        mSimulatedGamepadMap.DPAD_DOWN = mRebinderButtons[index++] = new RebinderButton(IDX_DPAD_DOWN, R.string.controller_dpad_down);
        mSimulatedGamepadMap.DPAD_RIGHT = mRebinderButtons[index++] = new RebinderButton(IDX_DPAD_RIGHT, R.string.controller_dpad_right);
        mSimulatedGamepadMap.DPAD_LEFT = mRebinderButtons[index] = new RebinderButton(IDX_DPAD_LEFT, R.string.controller_dpad_left);
    }

    private void updateRealButtons() {
        GamepadMap currentRealMap = mGrabState ? GamepadMapStore.getGameMap() : GamepadMapStore.getMenuMap();
        int index = 0;
        mRealButtons[index++] = currentRealMap.BUTTON_A;
        mRealButtons[index++] = currentRealMap.BUTTON_B;
        mRealButtons[index++] = currentRealMap.BUTTON_X;
        mRealButtons[index++] = currentRealMap.BUTTON_Y;
        mRealButtons[index++] = currentRealMap.BUTTON_START;
        mRealButtons[index++] = currentRealMap.BUTTON_SELECT;
        mRealButtons[index++] = currentRealMap.TRIGGER_RIGHT;
        mRealButtons[index++] = currentRealMap.TRIGGER_LEFT;
        mRealButtons[index++] = currentRealMap.SHOULDER_RIGHT;
        mRealButtons[index++] = currentRealMap.SHOULDER_LEFT;
        mRealButtons[index++] = currentRealMap.DIRECTION_FORWARD;
        mRealButtons[index++] = currentRealMap.DIRECTION_RIGHT;
        mRealButtons[index++] = currentRealMap.DIRECTION_LEFT;
        mRealButtons[index++] = currentRealMap.DIRECTION_BACKWARD;
        mRealButtons[index++] = currentRealMap.THUMBSTICK_RIGHT;
        mRealButtons[index++] = currentRealMap.THUMBSTICK_LEFT;
        mRealButtons[index++] = currentRealMap.DPAD_UP;
        mRealButtons[index++] = currentRealMap.DPAD_DOWN;
        mRealButtons[index++] = currentRealMap.DPAD_RIGHT;
        mRealButtons[index] = currentRealMap.DPAD_LEFT;
        // Maps saved by older versions may lack some of the keycode slots.
        for (GamepadEmulatedButton button : mRealButtons) {
            if (button.keycodes == null || button.keycodes.length < SLOT_COUNT) {
                button.keycodes = new int[]{GamepadMap.UNSPECIFIED, GamepadMap.UNSPECIFIED,
                        GamepadMap.UNSPECIFIED, GamepadMap.UNSPECIFIED};
            }
        }
    }

    /** The stick that drives the mouse and the one that drives the keys swap with the operating mode. */
    private int buttonFor(Row row, int slot) {
        switch (row.mode) {
            case MODE_MOUSE:
                return mGrabState ? IDX_THUMBSTICK_RIGHT : IDX_THUMBSTICK_LEFT;
            case MODE_STICK_PRESS:
                return mGrabState ? IDX_THUMBSTICK_LEFT : IDX_THUMBSTICK_RIGHT;
            default:
                return row.buttons[slot];
        }
    }

    private int nameFor(Row row) {
        switch (row.mode) {
            case MODE_DIRECTIONS:
                return mGrabState ? R.string.ui_pad_left_stick : R.string.ui_pad_right_stick;
            case MODE_MOUSE:
                return mGrabState ? R.string.ui_pad_right_stick : R.string.ui_pad_left_stick;
            case MODE_STICK_PRESS:
                return mGrabState ? R.string.ui_pad_l3 : R.string.ui_pad_r3;
            default:
                return row.nameRes;
        }
    }

    private int selectionOf(int keyCode) {
        if (keyCode < 0) return keyCode + mSpecialKeycodeCount;
        return KeycodeUtils.getIndexByValue(keyCode) + mSpecialKeycodeCount;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater layoutInflater = LayoutInflater.from(parent.getContext());
        View view = layoutInflater.inflate(R.layout.item_controller_mapping, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        holder.attach(position);
    }

    @Override
    public void onViewRecycled(@NonNull ViewHolder holder) {
        super.onViewRecycled(holder);
        holder.detach();
    }

    @Override
    public int getItemCount() {
        return ROWS.length;
    }

    /** @return the name of a controller button, used by the status line */
    public String getButtonName(int index) {
        return mContext.getString(mRebinderButtons[index].localeResourceId);
    }

    public void setPressListener(PressListener listener) {
        mPressListener = listener;
    }

    private class RebinderButton extends GamepadButton {
        final int index;
        final int localeResourceId;
        private ViewHolder mButtonHolder;

        RebinderButton(int index, int localeResourceId) {
            this.index = index;
            this.localeResourceId = localeResourceId;
        }

        void changeViewHolder(ViewHolder viewHolder) {
            mButtonHolder = viewHolder;
            if (mButtonHolder != null) mButtonHolder.setRowPressed(mIsDown);
        }

        @Override
        protected void onDownStateChanged(boolean isDown) {
            // Never forwards the input: this map only exists to show and edit the bindings.
            if (mButtonHolder != null) mButtonHolder.setRowPressed(isDown);
            if (mPressListener != null) mPressListener.onButtonPressed(index, isDown);
        }
    }

    public class ViewHolder extends RecyclerView.ViewHolder implements
            AdapterView.OnItemSelectedListener, View.OnClickListener, CompoundButton.OnCheckedChangeListener {
        private final Context mContext;
        private final TextView mButtonName;
        private final TextView mKeycodeLabel;
        private final View mExpandedView;
        private final View mToggleRow;
        private final SwitchCompat mToggleableSwitch;
        private final Spinner[] mKeySpinners = new Spinner[SLOT_COUNT];
        private final TextView[] mCaptions = new TextView[SLOT_COUNT];
        private final View[] mPlusLabels = new View[2];
        private final int[] mSlotButtons = new int[SLOT_COUNT];
        private int mAttachedRow = -1;
        private Row mRow;
        private boolean mBinding;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            mContext = itemView.getContext();
            mButtonName = itemView.findViewById(R.id.controller_mapper_button);
            mKeycodeLabel = itemView.findViewById(R.id.controller_mapper_keycode_label);
            mExpandedView = itemView.findViewById(R.id.controller_mapper_expanded_view);
            mToggleRow = itemView.findViewById(R.id.controller_mapper_toggle_row);
            mToggleableSwitch = itemView.findViewById(R.id.controller_mapper_toggleable_switch);
            mToggleableSwitch.setOnCheckedChangeListener(this);
            itemView.findViewById(R.id.controller_mapper_default_view).setOnClickListener(this);
            itemView.findViewById(R.id.controller_mapper_expand_button).setOnClickListener(this);

            mKeySpinners[0] = itemView.findViewById(R.id.controller_mapper_key_spinner1);
            mKeySpinners[1] = itemView.findViewById(R.id.controller_mapper_key_spinner2);
            mKeySpinners[2] = itemView.findViewById(R.id.controller_mapper_key_spinner3);
            mKeySpinners[3] = itemView.findViewById(R.id.controller_mapper_key_spinner4);
            mCaptions[0] = itemView.findViewById(R.id.controller_mapper_caption1);
            mCaptions[1] = itemView.findViewById(R.id.controller_mapper_caption2);
            mCaptions[2] = itemView.findViewById(R.id.controller_mapper_caption3);
            mCaptions[3] = itemView.findViewById(R.id.controller_mapper_caption4);
            mPlusLabels[0] = itemView.findViewById(R.id.controller_mapper_plus_label1);
            mPlusLabels[1] = itemView.findViewById(R.id.controller_mapper_plus_label2);
            for (Spinner spinner : mKeySpinners) {
                spinner.setAdapter(mKeyAdapter);
                spinner.setOnItemSelectedListener(this);
            }
        }

        private void attach(int rowIndex) {
            detach();
            mBinding = true;
            mRow = ROWS[rowIndex];
            mAttachedRow = rowIndex;
            mExpandedView.setVisibility(View.GONE);
            mButtonName.setText(nameFor(mRow));

            boolean grouped = mRow.captions != null;
            for (int slot = 0; slot < SLOT_COUNT; slot++) {
                int buttonIndex = buttonFor(mRow, slot);
                mSlotButtons[slot] = buttonIndex;
                if (buttonIndex < 0) {
                    mKeySpinners[slot].setVisibility(View.GONE);
                    mCaptions[slot].setVisibility(View.GONE);
                    continue;
                }
                mKeySpinners[slot].setVisibility(View.VISIBLE);
                int caption = grouped ? mRow.captions[slot] : 0;
                if (caption != 0) {
                    mCaptions[slot].setText(caption);
                    mCaptions[slot].setVisibility(View.VISIBLE);
                } else {
                    mCaptions[slot].setVisibility(View.GONE);
                }
                int keyCode = mRealButtons[buttonIndex].keycodes[mRow.keyIndices[slot]];
                mKeySpinners[slot].setSelection(selectionOf(keyCode));
            }
            for (View plusLabel : mPlusLabels) {
                plusLabel.setVisibility(grouped ? View.GONE : View.VISIBLE);
            }

            if (mRow.toggle) {
                GamepadEmulatedButton realButton = mRealButtons[mSlotButtons[0]];
                mToggleRow.setVisibility(View.VISIBLE);
                mToggleableSwitch.setChecked(realButton instanceof GamepadButton
                        && ((GamepadButton) realButton).isToggleable);
            } else {
                mToggleRow.setVisibility(View.GONE);
            }

            for (int slot = 0; slot < SLOT_COUNT; slot++) {
                int buttonIndex = mSlotButtons[slot];
                if (buttonIndex >= 0) mRebinderButtons[buttonIndex].changeViewHolder(this);
            }
            updateKeycodeLabel();
            mBinding = false;
        }

        private void detach() {
            if (mAttachedRow == -1) return;
            for (int slot = 0; slot < SLOT_COUNT; slot++) {
                int buttonIndex = mSlotButtons[slot];
                if (buttonIndex >= 0 && mRebinderButtons[buttonIndex].mButtonHolder == this) {
                    mRebinderButtons[buttonIndex].changeViewHolder(null);
                }
            }
            mAttachedRow = -1;
        }

        private void setRowPressed(boolean pressed) {
            boolean active = pressed;
            if (!active) {
                for (int slot = 0; slot < SLOT_COUNT; slot++) {
                    int buttonIndex = mSlotButtons[slot];
                    if (buttonIndex >= 0 && mRebinderButtons[buttonIndex].mIsDown) {
                        active = true;
                        break;
                    }
                }
            }
            itemView.setActivated(active);
        }

        private void updateKeycodeLabel() {
            if (mRow.mode == MODE_MOUSE) {
                mKeycodeLabel.setText(R.string.ui_controller_mouse);
                return;
            }
            StringBuilder builder = new StringBuilder();
            int unspecified = GamepadMap.UNSPECIFIED + mSpecialKeycodeCount;
            for (int slot = 0; slot < SLOT_COUNT; slot++) {
                if (mSlotButtons[slot] < 0) continue;
                int selection = mKeySpinners[slot].getSelectedItemPosition();
                if (selection < 0 || selection == unspecified) continue;
                String name = mKeyAdapter.getItem(selection);
                if (name == null) continue;
                if (mRow.mode == MODE_DIRECTIONS) {
                    // Up, left, down and right keys are spelled out as one word: WASD
                    builder.append(name);
                    if (name.length() > 1) builder.append(' ');
                } else {
                    if (builder.length() > 0) builder.append(" + ");
                    builder.append(name);
                }
            }
            String label = builder.toString().trim();
            mKeycodeLabel.setText(label.isEmpty()
                    ? mContext.getString(R.string.ui_controller_unassigned) : label);
        }

        private void save() {
            try {
                GamepadMapStore.save();
            } catch (Exception e) {
                Tools.showError(mContext, e);
            }
        }

        @Override
        public void onItemSelected(AdapterView<?> adapterView, View view, int selectionIndex, long selectionId) {
            if (mBinding || mAttachedRow == -1) return;
            int slot = -1;
            for (int i = 0; i < SLOT_COUNT; i++) {
                if (adapterView.equals(mKeySpinners[i])) {
                    slot = i;
                    break;
                }
            }
            if (slot == -1 || mSlotButtons[slot] < 0) return;
            int keycodeOffset = selectionIndex - mSpecialKeycodeCount;
            int keycode = keycodeOffset < 0 ? keycodeOffset : KeycodeUtils.getValueByIndex(keycodeOffset);
            mRealButtons[mSlotButtons[slot]].keycodes[mRow.keyIndices[slot]] = keycode;
            updateKeycodeLabel();
            save();
        }

        @Override
        public void onNothingSelected(AdapterView<?> adapterView) {

        }

        @Override
        public void onClick(View view) {
            mExpandedView.setVisibility(mExpandedView.getVisibility() == View.VISIBLE
                    ? View.GONE : View.VISIBLE);
        }

        @Override
        public void onCheckedChanged(CompoundButton compoundButton, boolean checked) {
            if (mBinding || mAttachedRow == -1 || !mRow.toggle) return;
            GamepadEmulatedButton realButton = mRealButtons[mSlotButtons[0]];
            if (!(realButton instanceof GamepadButton)) return;
            ((GamepadButton) realButton).isToggleable = checked;
            save();
        }
    }

    @Override
    public GamepadMap getMenuMap() {
        return mSimulatedGamepadMap;
    }

    @Override
    public GamepadMap getGameMap() {
        return mSimulatedGamepadMap;
    }

    @Override
    public boolean isGrabbing() {
        return mGrabState;
    }

    @Override
    public void attachGrabListener(PlatformGrabListener grabListener) {
        mGamepadGrabListener = grabListener;
        grabListener.onGrabState(mGrabState);
    }

    public void setGrabState(boolean newState) {
        mGrabState = newState;
        if (mGamepadGrabListener != null) mGamepadGrabListener.onGrabState(newState);
        if (mGrabState == mOldState) return;
        updateRealButtons();
        notifyItemRangeChanged(0, ROWS.length);
        mOldState = mGrabState;
    }
}
