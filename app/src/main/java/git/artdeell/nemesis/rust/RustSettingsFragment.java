package git.artdeell.nemesis.rust;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import git.artdeell.nemesis.R;

/** Settings section shown in place of Java settings when Rust mode is active. */
public class RustSettingsFragment extends Fragment {
    private Button mOpenButton;
    private Button mUpdateLauncherButton;
    private Button mUpdateRustButton;
    private TextView mStatusView;
    private boolean mReceiverRegistered;

    private final BroadcastReceiver mRustStateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (isAdded()) refreshState();
        }
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_rust_settings, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        mOpenButton = view.findViewById(R.id.rust_settings_open);
        mUpdateLauncherButton = view.findViewById(R.id.rust_update_launcher);
        mUpdateRustButton = view.findViewById(R.id.rust_update_client);
        mStatusView = view.findViewById(R.id.rust_update_status);

        mOpenButton.setOnClickListener(v -> RustClientManager.launch(requireContext()));
        mUpdateLauncherButton.setOnClickListener(v -> {
            setStatus(getString(R.string.rust_status_checking));
            NemesisUpdateChecker.installLatest(requireActivity(), message -> {
                if (isAdded()) setStatus(message);
            });
        });
        mUpdateRustButton.setOnClickListener(v -> {
            setStatus(getString(R.string.rust_status_checking));
            RustClientManager.installLatest(requireActivity(), message -> {
                if (!isAdded()) return;
                setStatus(message);
                updateOpenButtonState();
            });
        });

        refreshState();
    }

    @Override
    public void onStart() {
        super.onStart();
        IntentFilter filter = new IntentFilter(RustClientManager.ACTION_RUST_STATE_CHANGED);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requireContext().registerReceiver(mRustStateReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            requireContext().registerReceiver(mRustStateReceiver, filter);
        }
        mReceiverRegistered = true;
    }

    @Override
    public void onStop() {
        super.onStop();
        if (mReceiverRegistered) {
            requireContext().unregisterReceiver(mRustStateReceiver);
            mReceiverRegistered = false;
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        updateOpenButtonState();
    }

    private void updateOpenButtonState() {
        if (mOpenButton == null || !isAdded()) return;
        boolean installed = RustClientManager.isInstalled(requireContext());
        mOpenButton.setEnabled(installed);
        mOpenButton.setAlpha(installed ? 1f : 0.5f);
        mUpdateRustButton.setText(installed ? R.string.rust_update_client : R.string.rust_install_button);
    }

    private void refreshState() {
        updateOpenButtonState();
        setStatus(getString(R.string.rust_status_checking));
        final String[] rustSummary = {null};
        final String[] launcherSummary = {null};

        Runnable render = () -> {
            if (!isAdded() || rustSummary[0] == null || launcherSummary[0] == null) return;
            setStatus(rustSummary[0] + "\n" + launcherSummary[0]);
        };

        RustClientManager.checkForUpdate(requireContext(), info -> {
            if (!isAdded()) return;
            String installedText = info.installed && info.installedVersion != null
                    ? "v" + info.installedVersion
                    : getString(R.string.rust_not_installed_short);
            String latestText = info.latestVersion != null && !info.latestVersion.isEmpty()
                    ? "v" + info.latestVersion
                    : (info.error == null ? "unavailable" : info.error);
            rustSummary[0] = "Rust: " + installedText + "  •  Latest: " + latestText;
            updateOpenButtonState();
            render.run();
        });

        NemesisUpdateChecker.check(requireContext(), (available, message) -> {
            if (!isAdded()) return;
            launcherSummary[0] = message;
            render.run();
        });
    }

    private void setStatus(String text) {
        if (mStatusView == null) return;
        if (text == null || text.isEmpty()) {
            mStatusView.setVisibility(View.GONE);
        } else {
            mStatusView.setText(text);
            mStatusView.setVisibility(View.VISIBLE);
        }
    }
}
