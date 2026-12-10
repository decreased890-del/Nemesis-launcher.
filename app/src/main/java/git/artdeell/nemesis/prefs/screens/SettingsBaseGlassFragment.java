package git.artdeell.nemesis.prefs.screens;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.SwitchCompat;
import androidx.fragment.app.Fragment;

import git.artdeell.nemesis.R;

/** Reusable glassmorphism settings panel helper for expanded launcher sections. */
public abstract class SettingsBaseGlassFragment extends Fragment {
    protected interface BoolHandler { void onChanged(boolean value); }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        ScrollView sv = new ScrollView(requireContext());
        sv.setBackgroundResource(R.drawable.bg_glass_modal);
        LinearLayout root = new LinearLayout(requireContext());
        root.setOrientation(LinearLayout.VERTICAL);
        int p = dp(14);
        root.setPadding(p, p, p, p);
        sv.addView(root);
        buildContent(root);
        return sv;
    }

    protected abstract void buildContent(@NonNull LinearLayout root);

    protected void addHeader(@NonNull LinearLayout root, String title, String subtitle) {
        TextView t = new TextView(requireContext());
        t.setText(title);
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(16f);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        root.addView(t);

        TextView s = new TextView(requireContext());
        s.setText(subtitle);
        s.setTextColor(0xA8FFFFFF);
        s.setTextSize(11f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        root.addView(s, lp);
    }

    protected SwitchCompat addSwitch(@NonNull LinearLayout root, String title, String summary,
                                     boolean checked, BoolHandler handler) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.bg_glass_row);
        row.setPadding(dp(12), dp(9), dp(12), dp(9));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        row.setLayoutParams(lp);

        LinearLayout col = new LinearLayout(requireContext());
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView t = new TextView(requireContext());
        t.setText(title);
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(12f);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        col.addView(t);

        TextView s = new TextView(requireContext());
        s.setText(summary);
        s.setTextColor(0xA4FFFFFF);
        s.setTextSize(10f);
        col.addView(s);

        SwitchCompat sw = new SwitchCompat(requireContext());
        sw.setChecked(checked);
        sw.setOnCheckedChangeListener((b, v) -> handler.onChanged(v));
        row.setOnClickListener(v -> sw.toggle());
        row.addView(col);
        row.addView(sw);
        root.addView(row);
        return sw;
    }

    protected TextView addInfoRow(@NonNull LinearLayout root, String label, String value) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBackgroundResource(R.drawable.bg_glass_row);
        row.setPadding(dp(12), dp(9), dp(12), dp(9));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        row.setLayoutParams(lp);

        TextView k = new TextView(requireContext());
        k.setText(label);
        k.setTextColor(0xB0FFFFFF);
        k.setTextSize(11.5f);
        k.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView v = new TextView(requireContext());
        v.setText(value);
        v.setTextColor(0xFFFFFFFF);
        v.setTextSize(12f);
        v.setTypeface(null, android.graphics.Typeface.BOLD);

        row.addView(k);
        row.addView(v);
        root.addView(row);
        return v;
    }

    protected EditText addTextField(@NonNull LinearLayout root, String label, String value) {
        TextView lbl = new TextView(requireContext());
        lbl.setText(label);
        lbl.setTextColor(0xB8FFFFFF);
        lbl.setTextSize(11f);
        root.addView(lbl);

        EditText et = new EditText(requireContext());
        et.setText(value);
        et.setTextColor(0xFFFFFFFF);
        et.setTextSize(12f);
        et.setBackgroundResource(R.drawable.bg_glass_row);
        et.setPadding(dp(10), dp(8), dp(10), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(4);
        lp.bottomMargin = dp(10);
        et.setLayoutParams(lp);
        root.addView(et);
        return et;
    }

    protected Button addButton(@NonNull LinearLayout root, String label, boolean primary, View.OnClickListener listener) {
        Button b = new Button(requireContext());
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(0xFFFFFFFF);
        b.setTextSize(12f);
        b.setBackgroundResource(primary ? R.drawable.bg_purple_cta : R.drawable.bg_pill_outline);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(6);
        b.setPadding(dp(16), dp(8), dp(16), dp(8));
        b.setOnClickListener(listener);
        root.addView(b, lp);
        return b;
    }

    protected int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
