package git.artdeell.nemesis.input.buttons;

import static git.artdeell.nemesis.input.gamepad.GamepadJoystick.DIRECTION_EAST;
import static git.artdeell.nemesis.input.gamepad.GamepadJoystick.DIRECTION_NONE;
import static git.artdeell.nemesis.input.gamepad.GamepadJoystick.DIRECTION_NORTH;
import static git.artdeell.nemesis.input.gamepad.GamepadJoystick.DIRECTION_NORTH_EAST;
import static git.artdeell.nemesis.input.gamepad.GamepadJoystick.DIRECTION_NORTH_WEST;
import static git.artdeell.nemesis.input.gamepad.GamepadJoystick.DIRECTION_SOUTH;
import static git.artdeell.nemesis.input.gamepad.GamepadJoystick.DIRECTION_SOUTH_EAST;
import static git.artdeell.nemesis.input.gamepad.GamepadJoystick.DIRECTION_SOUTH_WEST;
import static git.artdeell.nemesis.input.gamepad.GamepadJoystick.DIRECTION_WEST;
import static git.artdeell.nemesis.game.platform.Platform.PLATFORM;

import android.annotation.SuppressLint;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

import git.artdeell.nemesis.game.GameActivity;

import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.input.ControlData;
import git.artdeell.nemesis.input.ControlJoystickData;
import git.artdeell.nemesis.input.ControlLayout;
import git.artdeell.nemesis.input.gamepad.GamepadJoystick;
import git.artdeell.nemesis.input.handleview.EditControlSideDialog;

import git.artdeell.nemesis.CallbackBridge;

import io.github.controlwear.virtual.joystick.android.JoystickView;

@SuppressLint("ViewConstructor")
public class ControlJoystick extends JoystickView implements ControlInterface {
    public final static int DIRECTION_FORWARD_LOCK = 8;
    // Directions keycode
    private final int[] mDirectionForwardLock = new int[]{KeyEvent.KEYCODE_CTRL_LEFT};
    private int[] mDirectionForward = new int[]{KeyEvent.KEYCODE_W};
    private int[] mDirectionRight = new int[]{KeyEvent.KEYCODE_D};
    private int[] mDirectionBackward = new int[]{KeyEvent.KEYCODE_S};
    private int[] mDirectionLeft = new int[]{KeyEvent.KEYCODE_A};
    private ControlJoystickData mControlData;
    private int mLastDirectionInt = GamepadJoystick.DIRECTION_NONE;
    private int mCurrentDirectionInt = GamepadJoystick.DIRECTION_NONE;
    public ControlJoystick(ControlLayout parent, ControlJoystickData data) {
        super(parent.getContext());
        init(data, parent);
    }

    private static int[] directionKeys(int code) {
        // 0 == KEYCODE_UNKNOWN: no key bound for this direction
        return code != KeyEvent.KEYCODE_UNKNOWN ? new int[]{code} : new int[0];
    }

    private void sendInput(int[] keys, boolean isDown) {
        for (int key : keys) {
            if (key < KeyEvent.KEYCODE_UNKNOWN) { // Special button (negative)
                sendSpecialKey(key, isDown);
                continue;
            }
            CallbackBridge.setModifiers(key, isDown);
            int modifiers = CallbackBridge.getCurrentMods();
            PLATFORM.sendKeyEvent(key, isDown, modifiers);
        }
    }

    // Mirror of ControlButton's special-button dispatch so joystick directions bound to
    // special buttons (e.g. ZL launcher events) behave exactly like buttons in-game.
    private void sendSpecialKey(int keycode, boolean isDown) {
        switch (keycode) {
            case ControlData.SPECIALBTN_KEYBOARD:
                if (isDown) GameActivity.switchKeyboardState(false);
                break;
            case ControlData.SPECIALBTN_KEYBOARDPAN:
                if (isDown) GameActivity.switchKeyboardState(true);
                break;
            case ControlData.SPECIALBTN_TOGGLECTRL:
                if (isDown) getControlLayoutParent().toggleControlVisible();
                break;
            case ControlData.SPECIALBTN_VIRTUALMOUSE:
                if (isDown) GameActivity.toggleMouse(getContext());
                break;
            case ControlData.SPECIALBTN_MOUSEPRI:
                CallbackBridge.sendMouseButton(MotionEvent.BUTTON_PRIMARY, isDown);
                break;
            case ControlData.SPECIALBTN_MOUSEMID:
                CallbackBridge.sendMouseButton(MotionEvent.BUTTON_TERTIARY, isDown);
                break;
            case ControlData.SPECIALBTN_MOUSESEC:
                CallbackBridge.sendMouseButton(MotionEvent.BUTTON_SECONDARY, isDown);
                break;
            case ControlData.SPECIALBTN_SCROLLDOWN:
                if (!isDown) CallbackBridge.sendScroll(0, 1d);
                break;
            case ControlData.SPECIALBTN_SCROLLUP:
                if (!isDown) CallbackBridge.sendScroll(0, -1d);
                break;
            case ControlData.SPECIALBTN_MENU:
                getControlLayoutParent().notifyAppMenu();
                break;
            default:
                break;
        }
    }

    private void init(ControlJoystickData data, ControlLayout layout) {
        mControlData = data;
        // Imported (FCL/ZL) layouts carry the joystick direction keycodes in the inherited
        // keycodes array: [forward (north), backward (south), left (west), right (east)].
        // Native editor joysticks leave the array all-zero, so fall back to WASD for those.
        // If at least one direction is mapped, unmapped directions are left dead on purpose.
        int[] k = data.keycodes;
        if (k != null) {
            int[] resolved = new int[4];
            int mapped = 0;
            for (int i = 0; i < 4; i++) {
                // KEYCODE_UNKNOWN (0) means "no key bound for this direction"
                resolved[i] = i < k.length && k[i] != KeyEvent.KEYCODE_UNKNOWN ? k[i] : 0;
                if (resolved[i] != 0) mapped++;
            }
            if (mapped > 0) {
                mDirectionForward = directionKeys(resolved[0]);
                mDirectionBackward = directionKeys(resolved[1]);
                mDirectionLeft = directionKeys(resolved[2]);
                mDirectionRight = directionKeys(resolved[3]);
            }
        }
        setProperties(preProcessProperties(data, layout));
        setDeadzone(35);
        setFixedCenter(data.absolute);
        setAutoReCenterButton(true);

        injectBehaviors();

        setOnMoveListener(new OnMoveListener() {
            @Override
            public void onMove(int angle, int strength) {
                mLastDirectionInt = mCurrentDirectionInt;
                mCurrentDirectionInt = getDirectionInt(angle, strength);

                if (mLastDirectionInt != mCurrentDirectionInt) {
                    sendDirectionalKeycode(mLastDirectionInt, false);
                    sendDirectionalKeycode(mCurrentDirectionInt, true);
                }
            }

            @Override
            public void onForwardLock(boolean isLocked) {
                sendInput(mDirectionForwardLock, isLocked);
            }
        });
    }

    @Override
    public View getControlView() {
        return this;
    }

    @Override
    public ControlData getProperties() {
        return mControlData;
    }

    @Override
    public void setProperties(ControlData properties, boolean changePos) {
        mControlData = (ControlJoystickData) properties;
        mControlData.isHideable = true;
        ControlInterface.super.setProperties(properties, changePos);
        postDelayed(() -> {
            setForwardLockDistance(mControlData.forwardLock ? (int) Tools.dpToPx(60) : 0);
            setFixedCenter(mControlData.absolute);
        }, 10);
    }

    @Override
    public void removeButton() {
        getControlLayoutParent().getLayout().mJoystickDataList.remove(getProperties());
        getControlLayoutParent().removeView(this);
    }

    @Override
    public void cloneButton() {
        ControlJoystickData data = new ControlJoystickData(mControlData);
        getControlLayoutParent().addJoystickButton(data);
    }

    @Override
    public void handlePressed() {/*STUB since non swipeable*/}

    @Override
    public void handleReleased() {/*STUB since non swipeable*/}


    @Override
    public void setBackground() {
        setBorderWidth((int) Tools.dpToPx(getProperties().strokeWidth * (getControlLayoutParent().getLayoutScale()/100f)));
        setBorderColor(getProperties().strokeColor);
        setBackgroundColor(getProperties().bgColor);
    }

    @Override
    public void loadEditValues(EditControlSideDialog editControlPopup) {
        editControlPopup.loadJoystickValues(mControlData);
    }

    private int getDirectionInt(int angle, int intensity) {
        if (intensity == 0) return DIRECTION_NONE;
        return (int) (((angle + 22.5) / 45) % 8);
    }

    private void sendDirectionalKeycode(int direction, boolean isDown) {
        switch (direction) {
            case DIRECTION_NORTH:
                sendInput(mDirectionForward, isDown);
                break;
            case DIRECTION_NORTH_EAST:
                sendInput(mDirectionForward, isDown);
                sendInput(mDirectionRight, isDown);
                break;
            case DIRECTION_EAST:
                sendInput(mDirectionRight, isDown);
                break;
            case DIRECTION_SOUTH_EAST:
                sendInput(mDirectionRight, isDown);
                sendInput(mDirectionBackward, isDown);
                break;
            case DIRECTION_SOUTH:
                sendInput(mDirectionBackward, isDown);
                break;
            case DIRECTION_SOUTH_WEST:
                sendInput(mDirectionBackward, isDown);
                sendInput(mDirectionLeft, isDown);
                break;
            case DIRECTION_WEST:
                sendInput(mDirectionLeft, isDown);
                break;
            case DIRECTION_NORTH_WEST:
                sendInput(mDirectionForward, isDown);
                sendInput(mDirectionLeft, isDown);
                break;
            case DIRECTION_FORWARD_LOCK:
                sendInput(mDirectionForwardLock, isDown);
                break;
        }
    }

}
