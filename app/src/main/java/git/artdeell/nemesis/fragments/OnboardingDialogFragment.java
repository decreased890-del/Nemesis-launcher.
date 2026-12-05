package git.artdeell.nemesis.fragments;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.DecelerateInterpolator;
import android.widget.CheckBox;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;

import git.artdeell.nemesis.R;
import git.artdeell.nemesis.booster.GameBoosterEngine;

/**
 * First-launch Welcome & Policy agreement modal.
 * Continue stays hidden until "I have read all and agree" is checked.
 */
public class OnboardingDialogFragment extends DialogFragment {
    public static final String TAG = "OnboardingDialog";

    public interface OnAcceptedListener {
        void onOnboardingAccepted();
    }

    private OnAcceptedListener mListener;

    public void setOnAcceptedListener(OnAcceptedListener listener) {
        mListener = listener;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setCancelable(false);
        setStyle(STYLE_NO_TITLE, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen);
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        Dialog dialog = super.onCreateDialog(savedInstanceState);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }
        dialog.setCanceledOnTouchOutside(false);
        return dialog;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.dialog_onboarding_welcome, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        TextView title = view.findViewById(R.id.onboarding_title);
        String prefix = getString(R.string.onboarding_title_prefix);
        String brand = getString(R.string.onboarding_title_brand);
        SpannableStringBuilder sb = new SpannableStringBuilder(prefix + brand);
        sb.setSpan(new ForegroundColorSpan(0xFFA78BFA), prefix.length(),
                prefix.length() + brand.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        title.setText(sb);

        View card = view.findViewById(R.id.onboarding_card);
        card.setAlpha(0f);
        card.setTranslationY(40f);
        card.animate().alpha(1f).translationY(0f).setDuration(360)
                .setInterpolator(new DecelerateInterpolator()).start();

        view.findViewById(R.id.onboarding_read_privacy).setOnClickListener(v -> showPolicy(
                getString(R.string.onboarding_privacy_title),
                "Nemesis Launcher stores all accounts, OAuth/refresh tokens, instance metadata, "
                + "resource packs, shaders, and logs strictly locally on your device.\n\n"
                + "• Account Credentials: Microsoft tokens, Ely.by session tokens, and offline usernames "
                + "are stored in private app storage and synced securely to the built-in Rust Engine.\n"
                + "• Network Requests: The launcher only contacts official Mojang/Microsoft, Ely.by, "
                + "Modrinth, CurseForge, KLauncher skins/capes, and GitHub release endpoints when you browse or sign in.\n"
                + "• Diagnostics & Logs: Crash reports and latest.log remain on your device unless you explicitly choose to share them."));

        view.findViewById(R.id.onboarding_read_terms).setOnClickListener(v -> showPolicy(
                getString(R.string.onboarding_terms_title),
                "By using Nemesis Launcher, you agree to the following terms:\n\n"
                + "• Third-Party Content: Mods, resource packs, shaders, skins, and capes fetched via Discover "
                + "or Skin Library remain the property and responsibility of their respective creators and platforms.\n"
                + "• Game Ownership & Licenses: You are responsible for complying with the Minecraft EULA and "
                + "applicable server rules when connecting to multiplayer servers.\n"
                + "• Open-Source Components: Nemesis integrates open-source Java/Android launcher components "
                + "and the Starling / Horizon Rust engine."));

        view.findViewById(R.id.onboarding_read_online).setOnClickListener(v -> showPolicy(
                getString(R.string.onboarding_online_title),
                "Multiplayer & Skin Services Information:\n\n"
                + "• Online Servers: Licensed servers verify your Microsoft/Mojang session. Ely.by servers "
                + "use Ely.by authentication and skin systems.\n"
                + "• Skins & Capes: Custom skins and animated capes applied from the Skin Library can be "
                + "pushed to Microsoft or Ely.by profiles, or previewed locally in offline mode.\n"
                + "• Community Safety: Always verify server addresses and modpacks before joining public servers."));

        view.findViewById(R.id.onboarding_read_paid).setOnClickListener(v -> showPolicy(
                getString(R.string.onboarding_paid_title),
                "Paid Minecraft Account Notice:\n\n"
                + "• Official Minecraft: Java Edition servers (online-mode=true) require a legitimate Microsoft "
                + "account that owns Minecraft: Java Edition.\n"
                + "• Alternative & Offline Modes: Ely.by and Offline profiles are intended for compatible "
                + "community servers, LAN play, or single-player testing and cannot authenticate with official Mojang servers."));

        CheckBox agreeCheck = view.findViewById(R.id.onboarding_agree_check);
        View continueBtn = view.findViewById(R.id.onboarding_continue_btn);

        agreeCheck.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                continueBtn.setVisibility(View.VISIBLE);
                continueBtn.setAlpha(0f);
                continueBtn.setScaleX(0.92f);
                continueBtn.setScaleY(0.92f);
                continueBtn.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220).start();
            } else {
                continueBtn.setVisibility(View.GONE);
            }
        });

        continueBtn.setOnClickListener(v -> {
            if (!agreeCheck.isChecked()) return;
            GameBoosterEngine.setOnboardingDone(requireContext(), true);
            dismissAllowingStateLoss();
            if (mListener != null) {
                mListener.onOnboardingAccepted();
            }
        });
    }

    private void showPolicy(String heading, String body) {
        ScrollView sv = new ScrollView(requireContext());
        TextView tv = new TextView(requireContext());
        int pad = Math.round(18 * getResources().getDisplayMetrics().density);
        tv.setPadding(pad, pad / 2, pad, pad);
        tv.setText(body);
        tv.setTextColor(0xFFEAECEF);
        tv.setTextSize(13f);
        tv.setLineSpacing(0f, 1.25f);
        sv.addView(tv);
        new AlertDialog.Builder(requireContext())
                .setTitle(heading)
                .setView(sv)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }
}
