package git.artdeell.nemesis.prefs.screens;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.LayoutRes;
import androidx.annotation.StringRes;
import androidx.appcompat.widget.SwitchCompat;
import androidx.fragment.app.Fragment;

import git.artdeell.nemesis.R;
import git.artdeell.nemesis.prefs.LauncherPreferences;

/**
 * Base class of the settings tabs. Every tab builds its rows with the helpers below, so that all
 * tabs share the same look and the same persistence behaviour.
 */
public abstract class SettingsTabFragment extends Fragment {

    /** Formats the value shown next to a slider. */
    public interface ValueFormatter {
        String format(int value);
    }

    /** Called when a drop-down row selects a new value. */
    public interface OnValueSelected {
        void onValue(String value);
    }

    /** A row of a settings card. */
    public static class Row {
        public final View divider;
        public final View view;
        public final SwitchCompat toggle;
        public final SeekBar seekBar;
        public final Spinner spinner;
        public final TextView value;
        private CompoundButton.OnCheckedChangeListener listener;

        Row(View divider, View view, SwitchCompat toggle, SeekBar seekBar, Spinner spinner, TextView value) {
            this.divider = divider;
            this.view = view;
            this.toggle = toggle;
            this.seekBar = seekBar;
            this.spinner = spinner;
            this.value = value;
        }

        void setToggleListener(CompoundButton.OnCheckedChangeListener listener) {
            this.listener = listener;
            toggle.setOnCheckedChangeListener(listener);
        }

        public void setVisible(boolean visible) {
            int visibility = visible ? View.VISIBLE : View.GONE;
            view.setVisibility(visibility);
            if (divider != null) divider.setVisibility(visibility);
        }

        public void setEnabled(boolean enabled) {
            view.setEnabled(enabled);
            view.setAlpha(enabled ? 1f : 0.45f);
            if (spinner != null) spinner.setEnabled(enabled);
            if (seekBar != null) seekBar.setEnabled(enabled);
        }

        /** Changes the state of the switch without firing its listener. */
        public void setCheckedSilently(boolean checked) {
            if (toggle == null) return;
            toggle.setOnCheckedChangeListener(null);
            toggle.setChecked(checked);
            toggle.setOnCheckedChangeListener(listener);
        }
    }

    protected SharedPreferences prefs() {
        return LauncherPreferences.DEFAULT_PREF;
    }

    /** Refreshes the static fields of {@link LauncherPreferences} after a write. */
    protected void reloadPreferences() {
        Context context = getContext();
        if (context != null) LauncherPreferences.loadPreferences(context);
    }

    private Row addRow(LinearLayout parent, View row, SwitchCompat toggle, SeekBar seekBar,
                       Spinner spinner, TextView value, boolean withDivider) {
        View divider = null;
        if (withDivider && parent.getChildCount() > 0) {
            divider = new View(requireContext());
            divider.setBackgroundColor(getResources().getColor(R.color.ui_divider));
            parent.addView(divider, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    Math.max(1, Math.round(getResources().getDisplayMetrics().density))));
        }
        parent.addView(row);
        return new Row(divider, row, toggle, seekBar, spinner, value);
    }

    private View inflate(LinearLayout parent, @LayoutRes int layout) {
        return LayoutInflater.from(requireContext()).inflate(layout, parent, false);
    }

    /** Adds a switch row bound to a boolean preference. */
    protected Row addToggle(LinearLayout parent, @StringRes int title, String key,
                            boolean defaultValue, Runnable onChanged) {
        View row = inflate(parent, R.layout.item_settings_row_toggle);
        ((TextView) row.findViewById(R.id.row_title)).setText(title);
        SwitchCompat toggle = row.findViewById(R.id.row_switch);
        toggle.setChecked(prefs().getBoolean(key, defaultValue));
        Row result = addRow(parent, row, toggle, null, null, null, true);
        result.setToggleListener((button, checked) -> {
            prefs().edit().putBoolean(key, checked).apply();
            reloadPreferences();
            if (onChanged != null) onChanged.run();
        });
        row.setOnClickListener(v -> toggle.setChecked(!toggle.isChecked()));
        return result;
    }

    /** Adds a switch card whose state is not stored in the preferences. */
    protected Row addCardToggle(LinearLayout parent, @StringRes int title, boolean checked,
                                CompoundButton.OnCheckedChangeListener listener) {
        View row = inflate(parent, R.layout.item_settings_card_toggle);
        ((TextView) row.findViewById(R.id.row_title)).setText(title);
        SwitchCompat toggle = row.findViewById(R.id.row_switch);
        toggle.setChecked(checked);
        Row result = addRow(parent, row, toggle, null, null, null, true);
        result.setToggleListener(listener);
        row.setOnClickListener(v -> toggle.setChecked(!toggle.isChecked()));
        return result;
    }

    /** Adds a switch card bound to a boolean preference. */
    protected Row addCardToggle(LinearLayout parent, @StringRes int title, String key,
                                boolean defaultValue) {
        return addCardToggle(parent, title, prefs().getBoolean(key, defaultValue), (button, checked) -> {
            prefs().edit().putBoolean(key, checked).apply();
            reloadPreferences();
        });
    }

    /** Adds a slider row bound to an integer preference. */
    protected Row addSlider(LinearLayout parent, @StringRes int title, String key, int min, int max,
                            int value, ValueFormatter formatter) {
        View row = inflate(parent, R.layout.item_settings_row_slider);
        ((TextView) row.findViewById(R.id.row_title)).setText(title);
        SeekBar seekBar = row.findViewById(R.id.row_seekbar);
        TextView valueView = row.findViewById(R.id.row_value);

        final int safeMax = Math.max(min + 1, max);
        final int current = Math.max(min, Math.min(safeMax, value));
        seekBar.setMax(safeMax - min);
        seekBar.setProgress(current - min);
        valueView.setText(formatter.format(current));
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                int newValue = progress + min;
                valueView.setText(formatter.format(newValue));
                if (fromUser) {
                    prefs().edit().putInt(key, newValue).apply();
                    reloadPreferences();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {}

            @Override
            public void onStopTrackingTouch(SeekBar bar) {}
        });
        return addRow(parent, row, null, seekBar, null, valueView, true);
    }

    /** Adds a drop-down row. */
    protected Row addDropdown(LinearLayout parent, @StringRes int title, String[] labels,
                              String[] values, String selected, OnValueSelected onSelected) {
        View row = inflate(parent, R.layout.item_settings_row_dropdown);
        ((TextView) row.findViewById(R.id.row_title)).setText(title);
        Spinner spinner = row.findViewById(R.id.row_spinner);
        // item_dropdown_value is the TextView itself, so no inner view id is needed here.
        ArrayAdapter<String> adapter = new ArrayAdapter<>(requireContext(),
                R.layout.item_dropdown_value, labels);
        adapter.setDropDownViewResource(R.layout.item_simple_list_1);
        spinner.setAdapter(adapter);

        final int[] lastIndex = {indexOf(values, selected)};
        spinner.setSelection(lastIndex[0], false);
        spinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> adapterView, View view, int position, long id) {
                if (position == lastIndex[0]) return;
                lastIndex[0] = position;
                onSelected.onValue(values[position]);
            }

            @Override
            public void onNothingSelected(android.widget.AdapterView<?> adapterView) {}
        });
        return addRow(parent, row, null, null, spinner, null, true);
    }

    /** Adds a row that runs an action. The pill on the right shows {@code value} when there is one. */
    protected Row addAction(LinearLayout parent, @StringRes int title, String value,
                            View.OnClickListener listener) {
        View row = inflate(parent, R.layout.item_settings_row_action);
        ((TextView) row.findViewById(R.id.row_title)).setText(title);
        TextView valueView = row.findViewById(R.id.row_value);
        View chevron = row.findViewById(R.id.row_chevron);
        if (value == null) {
            valueView.setVisibility(View.GONE);
            chevron.setVisibility(View.VISIBLE);
        } else {
            valueView.setText(value);
            chevron.setVisibility(View.GONE);
        }
        row.setOnClickListener(listener);
        return addRow(parent, row, null, null, null, valueView, true);
    }

    /** Adds two action buttons side by side. */
    protected View addButtonRow(LinearLayout parent, @StringRes int firstTitle,
                                View.OnClickListener firstListener, @StringRes int secondTitle,
                                View.OnClickListener secondListener) {
        View row = inflate(parent, R.layout.item_settings_button_row);
        android.widget.Button first = row.findViewById(R.id.row_button_1);
        android.widget.Button second = row.findViewById(R.id.row_button_2);
        first.setText(firstTitle);
        second.setText(secondTitle);
        first.setOnClickListener(firstListener);
        second.setOnClickListener(secondListener);
        addRow(parent, row, null, null, null, null, true);
        return row;
    }

    /** Adds a bold section heading. */
    protected void addSectionHeading(LinearLayout parent, @StringRes int title) {
        TextView heading = new TextView(requireContext());
        heading.setText(title);
        heading.setTextSize(12f);
        heading.setTextColor(getResources().getColor(R.color.ui_text));
        heading.setTypeface(androidx.core.content.res.ResourcesCompat.getFont(requireContext(), R.font.inter_semibold));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (parent.getChildCount() > 0) params.topMargin = (int) (16 * getResources().getDisplayMetrics().density);
        params.bottomMargin = (int) (4 * getResources().getDisplayMetrics().density);
        parent.addView(heading, params);
    }

    /** Index of the value closest to {@code selected}, 0 when there is nothing to pick from. */
    protected static int indexOf(String[] values, String selected) {
        if (values == null || values.length == 0) return 0;
        if (selected != null) {
            for (int i = 0; i < values.length; i++) {
                if (selected.equals(values[i])) return i;
            }
        }
        return 0;
    }

    /** Index of the numeric value closest to {@code current}. */
    protected static int nearestIndex(String[] values, int current) {
        int best = 0;
        int bestDistance = Integer.MAX_VALUE;
        for (int i = 0; i < values.length; i++) {
            int distance = Math.abs(Integer.parseInt(values[i]) - current);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = i;
            }
        }
        return best;
    }
}
