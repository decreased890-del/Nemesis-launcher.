package git.artdeell.nemesis.prefs.screens;

import static git.artdeell.nemesis.Architecture.is32BitsDevice;
import static git.artdeell.nemesis.Tools.getTotalDeviceMemory;

import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

import git.artdeell.nemesis.R;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.contracts.OpenDocumentWithExtension;
import git.artdeell.nemesis.multirt.MultiRTConfigDialog;
import git.artdeell.nemesis.multirt.MultiRTUtils;
import git.artdeell.nemesis.multirt.Runtime;
import git.artdeell.nemesis.prefs.LauncherPreferences;

/** Java tab of the settings screen. */
public class LauncherPreferenceJavaFragment extends SettingsTabFragment {

    private MultiRTConfigDialog mDialogScreen;
    private Spinner mRuntimeSpinner;
    private LinearLayout mRuntimeCards;
    private View mNoRuntimes;
    private int mRuntimeIndex;

    private final ActivityResultLauncher<Object> mVmInstallLauncher =
            registerForActivityResult(new OpenDocumentWithExtension("xz"), (Uri data) -> {
                if (data != null) Tools.installRuntimeFromUri(requireContext(), data);
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_settings_java, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        // Java runtime
        mRuntimeSpinner = view.findViewById(R.id.settings_java_runtime);
        mRuntimeCards = view.findViewById(R.id.settings_java_runtimes);
        mNoRuntimes = view.findViewById(R.id.settings_java_no_runtimes);
        view.findViewById(R.id.settings_java_manage).setOnClickListener(v -> openMultiRTDialog());
        refreshRuntimes();

        // Java arguments
        EditText args = view.findViewById(R.id.settings_java_args);
        args.setText(prefs().getString("javaArgs", ""));
        args.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable editable) {
                prefs().edit().putString("javaArgs", editable.toString()).apply();
                reloadPreferences();
            }
        });

        // Memory allocation
        int deviceRam = getTotalDeviceMemory(requireContext());
        int maxRam;
        if (is32BitsDevice() || deviceRam < 2048) maxRam = Math.min(1024, deviceRam);
        else maxRam = deviceRam - (deviceRam < 3064 ? 800 : 1024); // To have a minimum for the device to breathe
        final int memoryMin = getResources().getInteger(R.integer.memory_seekbar_min);
        final int memoryMax = Math.max(memoryMin + 1, maxRam);
        final int memory = Math.max(memoryMin, Math.min(memoryMax, LauncherPreferences.PREF_RAM_ALLOCATION));

        TextView memoryValue = view.findViewById(R.id.settings_java_memory_value);
        TextView memoryTotal = view.findViewById(R.id.settings_java_memory_total);
        SeekBar memoryBar = view.findViewById(R.id.settings_java_memory);
        memoryBar.setMax(memoryMax - memoryMin);
        memoryBar.setProgress(memory - memoryMin);
        memoryValue.setText(getString(R.string.ui_settings_memory_value, memory));
        memoryTotal.setText(getString(R.string.ui_settings_memory_total, memory, deviceRam));
        memoryBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                int value = progress + memoryMin;
                memoryValue.setText(getString(R.string.ui_settings_memory_value, value));
                memoryTotal.setText(getString(R.string.ui_settings_memory_total, value, deviceRam));
                if (fromUser) {
                    prefs().edit().putInt("allocation", value).apply();
                    reloadPreferences();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {}

            @Override
            public void onStopTrackingTouch(SeekBar bar) {}
        });

        // Java sandbox
        androidx.appcompat.widget.SwitchCompat sandbox = view.findViewById(R.id.settings_java_sandbox);
        sandbox.setChecked(prefs().getBoolean("java_sandbox", true));
        sandbox.setOnCheckedChangeListener((button, checked) -> {
            prefs().edit().putBoolean("java_sandbox", checked).apply();
            reloadPreferences();
        });
        ((View) sandbox.getParent()).setOnClickListener(v -> sandbox.setChecked(!sandbox.isChecked()));
    }

    /** Rebuilds the runtime drop-down and the installed runtime cards. */
    private void refreshRuntimes() {
        List<Runtime> runtimes;
        try {
            runtimes = MultiRTUtils.getRuntimes();
        } catch (RuntimeException e) {
            runtimes = new ArrayList<>();
        }

        List<String> labels = new ArrayList<>(runtimes.size() + 1);
        List<String> values = new ArrayList<>(runtimes.size() + 1);
        labels.add(getString(R.string.ui_settings_auto));
        values.add("");
        for (Runtime runtime : runtimes) {
            labels.add(runtime.name);
            values.add(runtime.name);
        }
        String selected = LauncherPreferences.PREF_DEFAULT_RUNTIME == null
                ? "" : LauncherPreferences.PREF_DEFAULT_RUNTIME;
        int selectedIndex = Math.max(0, values.indexOf(selected));
        mRuntimeIndex = selectedIndex;

        mRuntimeSpinner.setOnItemSelectedListener(null);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(requireContext(),
                R.layout.item_dropdown_value, labels);
        adapter.setDropDownViewResource(R.layout.item_simple_list_1);
        mRuntimeSpinner.setAdapter(adapter);
        mRuntimeSpinner.setSelection(selectedIndex, false);
        mRuntimeSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (position == mRuntimeIndex) return;
                mRuntimeIndex = position;
                prefs().edit().putString("defaultRuntime", values.get(position)).apply();
                reloadPreferences();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        mRuntimeCards.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (int i = 0; i < runtimes.size(); i++) {
            Runtime runtime = runtimes.get(i);
            View card = inflater.inflate(R.layout.item_settings_runtime, mRuntimeCards, false);
            // The runtime picked in the drop-down above is the one that is marked here.
            final int index = i + 1;
            ImageView check = card.findViewById(R.id.runtime_check);
            check.setImageResource(index == selectedIndex
                    ? R.drawable.ic_ui_check_circle : R.drawable.ic_ui_download);
            card.setOnClickListener(v -> {
                if (mRuntimeIndex == index) return;
                mRuntimeIndex = index;
                prefs().edit().putString("defaultRuntime", runtime.name).apply();
                refreshRuntimes();
            });
            ((TextView) card.findViewById(R.id.runtime_name)).setText(runtime.name);
            TextView version = card.findViewById(R.id.runtime_version);
            if (runtime.versionString == null || runtime.versionString.isEmpty()) {
                version.setVisibility(View.GONE);
            } else {
                version.setText("v" + runtime.versionString);
            }
            mRuntimeCards.addView(card);
        }
        mNoRuntimes.setVisibility(runtimes.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void openMultiRTDialog() {
        if (mDialogScreen == null) {
            mDialogScreen = new MultiRTConfigDialog();
            mDialogScreen.prepare(requireContext(), mVmInstallLauncher);
            mDialogScreen.onDismiss(this::refreshRuntimes);
        }
        mDialogScreen.show();
    }
}
