package git.artdeell.nemesis.rust;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.content.res.ResourcesCompat;
import androidx.fragment.app.Fragment;

import git.artdeell.nemesis.R;
import git.artdeell.nemesis.backgrounds.WallpaperTheme;

/** Shared dark-glass card builder for Rust Settings tabs. */
public abstract class RustSettingsBaseFragment extends Fragment {

    protected RustConfigStore mStore;
    protected LinearLayout mContainer;

    protected interface IntChange { void onChange(int val); }
    protected interface BoolChange { void onChange(boolean val); }
    protected interface ValueFormat { String format(int val); }
    protected interface ChoiceChange { void onSelect(String value); }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_rust_settings_page, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        mStore = new RustConfigStore(requireContext());
        mContainer = view.findViewById(R.id.rust_settings_cards);
        buildContent();
        WallpaperTheme.applyToViewTree(view, WallpaperTheme.current(requireContext()));
    }

    protected abstract void buildContent();

    protected LinearLayout addCard(String title) {
        int dp12 = dp(12);
        int dp10 = dp(10);
        int dp6 = dp(6);

        LinearLayout card = new LinearLayout(requireContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card_white);
        card.setTag("dark_box");
        card.setPadding(dp12, dp10, dp12, dp6);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (mContainer.getChildCount() > 0) lp.topMargin = dp10;
        mContainer.addView(card, lp);

        TextView label = new TextView(requireContext());
        label.setText(title);
        label.setTextSize(10.5f);
        label.setAllCaps(true);
        label.setLetterSpacing(0.08f);
        label.setTextColor(getResources().getColor(R.color.ui_text_secondary));
        label.setTypeface(ResourcesCompat.getFont(requireContext(), R.font.inter_semibold));
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleLp.bottomMargin = dp(4);
        card.addView(label, titleLp);
        return card;
    }

    protected void addDivider(LinearLayout card) {
        if (card.getChildCount() <= 1) return;
        View div = new View(requireContext());
        div.setBackgroundColor(getResources().getColor(R.color.ui_divider));
        card.addView(div, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
    }

    protected SwitchCompat addToggle(LinearLayout card, String title, boolean checked, BoolChange onChange) {
        addDivider(card);
        View row = LayoutInflater.from(requireContext())
                .inflate(R.layout.item_settings_row_toggle, card, false);
        ((TextView) row.findViewById(R.id.row_title)).setText(title);
        SwitchCompat sw = row.findViewById(R.id.row_switch);
        sw.setChecked(checked);
        sw.setOnCheckedChangeListener((b, isChecked) -> onChange.onChange(isChecked));
        row.setOnClickListener(v -> sw.setChecked(!sw.isChecked()));
        card.addView(row);
        return sw;
    }

    protected SeekBar addSlider(LinearLayout card, String title, int min, int max, int current,
                                ValueFormat formatter, IntChange onChange) {
        addDivider(card);
        View row = LayoutInflater.from(requireContext())
                .inflate(R.layout.item_settings_row_slider, card, false);
        ((TextView) row.findViewById(R.id.row_title)).setText(title);
        SeekBar sb = row.findViewById(R.id.row_seekbar);
        TextView val = row.findViewById(R.id.row_value);
        int clamped = Math.max(min, Math.min(max, current));
        sb.setMax(Math.max(1, max - min));
        sb.setProgress(clamped - min);
        val.setText(formatter.format(clamped));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int v = min + progress;
                val.setText(formatter.format(v));
                if (fromUser) onChange.onChange(v);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        card.addView(row);
        return sb;
    }

    protected Spinner addDropdown(LinearLayout card, String title, String[] labels, String[] values,
                                  String current, ChoiceChange onSelect) {
        addDivider(card);
        View row = LayoutInflater.from(requireContext())
                .inflate(R.layout.item_settings_row_dropdown, card, false);
        ((TextView) row.findViewById(R.id.row_title)).setText(title);
        Spinner sp = row.findViewById(R.id.row_spinner);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(requireContext(),
                R.layout.item_dropdown_value, labels);
        adapter.setDropDownViewResource(R.layout.item_simple_list_1);
        sp.setAdapter(adapter);
        int idx = 0;
        if (current != null) {
            for (int i = 0; i < values.length; i++) {
                if (current.equals(values[i])) {
                    idx = i;
                    break;
                }
            }
        }
        final int[] last = {idx};
        sp.setSelection(idx, false);
        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                if (pos == last[0]) return;
                last[0] = pos;
                onSelect.onSelect(values[pos]);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        card.addView(row);
        return sp;
    }

    protected TextView addAction(LinearLayout card, String title, @Nullable String valueText,
                                 View.OnClickListener listener) {
        addDivider(card);
        View row = LayoutInflater.from(requireContext())
                .inflate(R.layout.item_settings_row_action, card, false);
        ((TextView) row.findViewById(R.id.row_title)).setText(title);
        TextView val = row.findViewById(R.id.row_value);
        View chev = row.findViewById(R.id.row_chevron);
        if (valueText == null) {
            val.setVisibility(View.GONE);
            chev.setVisibility(View.VISIBLE);
        } else {
            val.setText(valueText);
            chev.setVisibility(View.GONE);
        }
        row.setOnClickListener(listener);
        card.addView(row);
        return val;
    }

    protected View addButtonRow(LinearLayout card, String firstTitle, View.OnClickListener firstClick,
                                String secondTitle, View.OnClickListener secondClick) {
        addDivider(card);
        View row = LayoutInflater.from(requireContext())
                .inflate(R.layout.item_settings_button_row, card, false);
        Button b1 = row.findViewById(R.id.row_button_1);
        Button b2 = row.findViewById(R.id.row_button_2);
        b1.setText(firstTitle);
        b2.setText(secondTitle);
        b1.setOnClickListener(firstClick);
        b2.setOnClickListener(secondClick);
        card.addView(row);
        return row;
    }

    protected int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
