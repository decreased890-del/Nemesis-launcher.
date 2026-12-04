package git.artdeell.nemesis.fragments;

import android.app.Activity;
import android.app.Dialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import git.artdeell.nemesis.R;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.input.gamepad.Gamepad;
import git.artdeell.nemesis.input.gamepad.GamepadDiagramView;
import git.artdeell.nemesis.input.gamepad.GamepadMapperAdapter;

import fr.spse.gamepad_remapper.RemapperManager;
import fr.spse.gamepad_remapper.RemapperView;

/** Controller setup: shows the connected controller and lets the user map its buttons to keys. */
public class GamepadMapperFragment extends Fragment implements
        View.OnKeyListener, View.OnGenericMotionListener {
    public static final String TAG = "GamepadMapperFragment";
    private final RemapperView.Builder mRemapperViewBuilder = new RemapperView.Builder(null)
            .remapA(true)
            .remapB(true)
            .remapX(true)
            .remapY(true)
            .remapLeftJoystick(true)
            .remapRightJoystick(true)
            .remapStart(true)
            .remapSelect(true)
            .remapLeftShoulder(true)
            .remapRightShoulder(true)
            .remapLeftTrigger(true)
            .remapRightTrigger(true)
            .remapDpad(true);
    private final Handler mExitHandler = new Handler(Looper.getMainLooper());
    private final Runnable mExitRunnable = () -> {
        Activity activity = getActivity();
        if (activity == null) return;
        activity.onBackPressed();
    };
    private RemapperManager mInputManager;
    private GamepadMapperAdapter mMapperAdapter;
    private Gamepad mGamepad;
    private GamepadDiagramView mDiagram;
    private ImageView mStatusRing;
    private TextView mStatusText;
    private boolean mGrabState;

    public GamepadMapperFragment() {
        super(R.layout.fragment_controller_remapper);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        view.findViewById(R.id.remapper_back).setOnClickListener(v ->
                Tools.removeCurrentFragment(requireActivity()));

        RecyclerView buttonRecyclerView = view.findViewById(R.id.gamepad_remapper_recycler);
        mMapperAdapter = new GamepadMapperAdapter(view.getContext());
        buttonRecyclerView.setLayoutManager(new LinearLayoutManager(view.getContext()));
        buttonRecyclerView.setAdapter(mMapperAdapter);
        buttonRecyclerView.setOnKeyListener(this);
        buttonRecyclerView.setOnGenericMotionListener(this);
        // The controller must be picked up even when another view holds the focus.
        view.setOnKeyListener(this);
        view.setOnGenericMotionListener(this);
        buttonRecyclerView.requestFocus();

        mDiagram = view.findViewById(R.id.remapper_diagram);
        mStatusRing = view.findViewById(R.id.remapper_status_ring);
        mStatusText = view.findViewById(R.id.remapper_status_text);
        mMapperAdapter.setPressListener(this::onButtonPressed);

        view.findViewById(R.id.remapper_mode).setOnClickListener(v -> showModeDialog());

        mInputManager = new RemapperManager(view.getContext(), mRemapperViewBuilder);
        setGrabState(false);
    }

    private void setGrabState(boolean grab) {
        mGrabState = grab;
        mMapperAdapter.setGrabState(grab);
        // In game the left stick sends the direction keys, in menus the right one does.
        mDiagram.setDirectionStickLeft(grab);
    }

    private void showModeDialog() {
        Dialog dialog = new Dialog(requireContext(), R.style.Nemesis_Ui_Dialog);
        dialog.setContentView(R.layout.dialog_remapper_mode);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        TextView menus = dialog.findViewById(R.id.remapper_mode_menus);
        TextView ingame = dialog.findViewById(R.id.remapper_mode_ingame);
        menus.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0,
                mGrabState ? 0 : R.drawable.ic_ui_check_circle, 0);
        ingame.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0,
                mGrabState ? R.drawable.ic_ui_check_circle : 0, 0);
        menus.setOnClickListener(v -> {
            setGrabState(false);
            dialog.dismiss();
        });
        ingame.setOnClickListener(v -> {
            setGrabState(true);
            dialog.dismiss();
        });
        dialog.show();
    }

    private void onButtonPressed(int index, boolean pressed) {
        mDiagram.setButtonPressed(index, pressed);
        if (pressed) {
            mStatusRing.setImageResource(R.drawable.bg_status_ring_active);
            mStatusText.setText(mMapperAdapter.getButtonName(index));
        } else {
            mStatusRing.setImageResource(R.drawable.bg_status_ring);
            mStatusText.setText(R.string.ui_controller_hint);
        }
    }

    private void createGamepad(InputDevice inputDevice) {
        mGamepad = new Gamepad(inputDevice, mMapperAdapter, null) {
            @Override
            public void handleGamepadInput(int keycode, float value) {
                if (keycode == KeyEvent.KEYCODE_BUTTON_SELECT) {
                    handleExitButton(value > 0.5);
                }
                super.handleGamepadInput(keycode, value);
            }
        };
    }

    private void handleExitButton(boolean isPressed) {
        if (isPressed) mExitHandler.postDelayed(mExitRunnable, 400);
        else mExitHandler.removeCallbacks(mExitRunnable);
    }

    @Override
    public boolean onKey(View view, int i, KeyEvent keyEvent) {
        View mainView = getView();
        if (!Gamepad.isGamepadEvent(keyEvent) || mainView == null) return false;
        if (mGamepad == null) createGamepad(keyEvent.getDevice());
        mInputManager.handleKeyEventInput(mainView.getContext(), keyEvent, mGamepad);
        return true;
    }

    @Override
    public boolean onGenericMotion(View view, MotionEvent motionEvent) {
        View mainView = getView();
        if (!Gamepad.isGamepadEvent(motionEvent) || mainView == null) return false;
        if (mGamepad == null) createGamepad(motionEvent.getDevice());
        mInputManager.handleMotionEventInput(mainView.getContext(), motionEvent, mGamepad);
        return true;
    }
}
