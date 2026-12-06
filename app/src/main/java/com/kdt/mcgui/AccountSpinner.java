package com.kdt.mcgui;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.AppCompatSpinner;
import androidx.core.content.res.ResourcesCompat;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;

import git.artdeell.nemesis.NemesisApplication;
import git.artdeell.nemesis.fragments.LoginSuccessDialogFragment;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.authenticator.AuthType;
import git.artdeell.nemesis.authenticator.BackgroundLogin;
import git.artdeell.nemesis.authenticator.accounts.Accounts;
import git.artdeell.nemesis.authenticator.accounts.Account;
import git.artdeell.nemesis.authenticator.listener.LoginListener;
import git.artdeell.nemesis.extra.ExtraConstants;
import git.artdeell.nemesis.extra.ExtraCore;
import git.artdeell.nemesis.extra.ExtraListener;
import git.artdeell.nemesis.progresskeeper.ProgressKeeper;

import java.io.IOException;
import java.util.HashMap;
import java.util.Objects;

import fr.spse.extended_view.ExtendedTextView;
import git.artdeell.nemesis.R;

public class AccountSpinner extends AppCompatSpinner implements LoginListener, AdapterView.OnItemSelectedListener, ValueAnimator.AnimatorUpdateListener {
    private Adapter mAdapter;
    /* The account sheet that is currently on screen, if any */
    private Dialog mAccountDialog;
    /* Login progress bar stuff */
    private int mMaxSteps = 5;
    private final ValueAnimator mLoginStepAnimator = ValueAnimator.ofFloat(mMaxSteps);
    private final Paint mLoginBarPaint = new Paint();
    private float mLoginStep;

    class LoginExtraListener implements ExtraListener<String> {
        private final AuthType mAuthType;

        LoginExtraListener(AuthType mAuthType) {
            this.mAuthType = mAuthType;
        }

        @Override
        public boolean onValueSet(String key, @NonNull String value) {
            mLoginBarPaint.setColor(getResources().getColor(R.color.minebutton_color));
            BackgroundLogin backgroundLogin = mAuthType.createAuth();
            backgroundLogin.createAccount(AccountSpinner.this, value);
            return false;
        }
    }

    /* Login listeners */
    private final ExtraListener<String> mMicrosoftLoginListener = new LoginExtraListener(AuthType.MICROSOFT);
    private final ExtraListener<String> mElyByLoginListener = new LoginExtraListener(AuthType.ELY_BY);
    private final ExtraListener<String[]> mMojangLoginListener = (key, value) -> {
        try {
            Account account = Accounts.create(acc-> acc.username = value[0]);
            onLoginDone(account);
        }catch (IOException e) {
            onLoginError(e);
        }
        return false;
    };

    /* Account main menu refresh listener */
    private final ExtraListener<Boolean> mRefreshAccountsListener = (k,v)->{
        reload();
        return false;
    };

    public AccountSpinner(@NonNull Context context, int mode) {
        super(context, mode);
        init();
    }

    public AccountSpinner(@NonNull Context context) {
        super(context);
        init();
    }

    public AccountSpinner(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public AccountSpinner(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    public AccountSpinner(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr, int mode) {
        super(context, attrs, defStyleAttr, mode);
        init();
    }

    public AccountSpinner(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr, int mode, Resources.Theme popupTheme) {
        super(context, attrs, defStyleAttr, mode, popupTheme);
        init();
    }



    private void init() {
        mAdapter = new Adapter(getContext());
        setAdapter(mAdapter);
        setOnItemSelectedListener(this);
        setPopupBackgroundResource(R.drawable.bg_dialog_card);
        reload();

        // The launcher styles the collapsed row as an account chip (see item_account_chip),
        // so the spinner itself must stay transparent.
        mLoginBarPaint.setColor(getResources().getColor(R.color.minebutton_color));
        mLoginBarPaint.setStrokeWidth(getResources().getDimensionPixelOffset(R.dimen._2sdp));
        mLoginStepAnimator.addUpdateListener(this);
        mLoginStep = mMaxSteps;
        // A Spinner cannot carry a click listener: AdapterView.setOnClickListener throws on purpose,
        // and AppCompatSpinner.performClick opens the spinner popup before any override can run.
        // The launcher therefore lays a tap target over the chip (see activity_nemesis_ui) and calls
        // showAccountMenu() from there.

        ExtraCore.addExtraListener(ExtraConstants.MOJANG_LOGIN_TODO, mMojangLoginListener);
        ExtraCore.addExtraListener(ExtraConstants.MICROSOFT_LOGIN_TODO, mMicrosoftLoginListener);
        ExtraCore.addExtraListener(ExtraConstants.ELYBY_LOGIN_TODO, mElyByLoginListener);
        ExtraCore.addExtraListener(ExtraConstants.REFRESH_ACCOUNT_SPINNER, mRefreshAccountsListener);
    }

    private void reload() {
        NemesisApplication.sExecutorService.execute(()->{
            try {
                Accounts accounts = Accounts.load();
                Tools.runOnUiThread(()->refresh(accounts));
            } catch (Throwable e) {
                // Never take down the home screen because the account cache could not be read;
                // keep showing the last state and log the reason for diagnosis.
                android.util.Log.w("AccountSpinner", "Failed to reload accounts; keeping previous state", e);
            }
        });
    }

    private void refresh(Accounts accounts) {
        if (accounts == null) return;
        try {
            mAdapter.setNotifyOnChange(false);
            mAdapter.clear();
            mAdapter.add(null);
            mAdapter.setNotifyOnChange(true);
            mAdapter.addAll(accounts.accounts);

            if (accounts.accounts.isEmpty()) {
                mAdapter.mSelectedPosition = 0;
                setSelection(0);
                return;
            }
            // Clamp: a stale selectionIndex in the accounts cache must not crash the chip.
            int index = Math.max(0, Math.min(accounts.selectionIndex + 1, accounts.accounts.size()));
            mAdapter.mSelectedPosition = index;
            setSelection(index);
            Object selected = getSelectedItem();
            if (selected instanceof Account) {
                refreshAccount((Account) selected);
            } else {
                android.util.Log.w("AccountSpinner",
                        "Selected account missing at position " + index + "; skipping refresh");
            }
        } catch (Throwable e) {
            android.util.Log.w("AccountSpinner", "Failed to refresh account spinner; keeping previous state", e);
        }
    }

    private void refreshAccount(Account account) {
        // Wait until all tasks (including other possible login tasks) are done before
        // attempting to refresh the account.
        ProgressKeeper.waitUntilDone(()->{
            try {
                // Reload the account data before attempting to refresh (what if it was already refreshed in the background?)
                Account refreshAccount = account.reload();
                if(refreshAccount == null) return;
                AuthType authType = refreshAccount.authType;
                if(authType.requiresLogin() && System.currentTimeMillis() > refreshAccount.expiresAt) {
                    authType.createAuth().refreshAccount(this, refreshAccount);
                }
            } catch (Throwable e) {
                android.util.Log.w("AccountSpinner", "Failed to refresh account token; will retry on next refresh", e);
            }
        });
    }

    private void createAccount() {
        setSelection(0);
        ExtraCore.setValue(ExtraConstants.SELECT_AUTH_METHOD, true);
    }

    /**
     * The chip opens its own account list instead of the spinner popup, which is anchored to the
     * chip and does not come up on every device.
     */
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_UP) {
            performClick();
        }
        return true;
    }

    @Override
    public boolean performClick() {
        showAccountMenu();
        return true;
    }

    /** Opens the account sheet: switch accounts, add an account or remove the current one. */
    public void showAccountMenu() {
        showAccountDialog();
    }

    /**
     * Views inflated by AppCompat get a tinting ContextWrapper instead of the activity itself,
     * so a plain "instanceof Activity" check silently swallowed every tap on the account chip.
     */
    private static Activity findActivity(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) return (Activity) context;
            context = ((ContextWrapper) context).getBaseContext();
        }
        return context instanceof Activity ? (Activity) context : null;
    }

    private void showAccountDialog() {
        Activity activity = findActivity(getContext());
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        if (mAccountDialog != null && mAccountDialog.isShowing()) return;
        Context context = activity;

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setBackgroundResource(R.drawable.bg_dialog_panel);
        content.setPadding(dp(8), dp(8), dp(8), dp(8));

        final Dialog dialog = new Dialog(context, R.style.Nemesis_Ui_Dialog);
        for (int i = 1; i < mAdapter.getCount(); i++) {
            final int position = i;
            View row = mAdapter.getDropDownView(i, null, content);
            row.setOnClickListener(v -> {
                dialog.dismiss();
                selectAccount(position);
            });
            content.addView(row);
        }

        if (mAdapter.getCount() > 1) {
            View divider = new View(context);
            divider.setBackgroundColor(getResources().getColor(R.color.ui_divider));
            content.addView(divider, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
            content.addView(actionRow(context, R.drawable.ic_ui_plus, R.string.main_add_account, () -> {
                dialog.dismiss();
                createAccount();
            }));
            content.addView(actionRow(context, R.drawable.ic_ui_trash, R.string.account_remove, () -> {
                dialog.dismiss();
                mAdapter.showDeleteDialog(context, mAdapter.mSelectedPosition);
            }));
        } else {
            content.addView(actionRow(context, R.drawable.ic_ui_plus, R.string.main_add_account, () -> {
                dialog.dismiss();
                createAccount();
            }));
        }

        dialog.setOnDismissListener(d -> {
            if (mAccountDialog == dialog) mAccountDialog = null;
        });
        mAccountDialog = dialog;
        dialog.setContentView(content);
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.setLayout(dp(200), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private View actionRow(Context context, int icon, int label, Runnable action) {
        View row = LayoutInflater.from(context).inflate(R.layout.item_account_action, null);
        ((ImageView) row.findViewById(R.id.account_action_icon)).setImageResource(icon);
        ((TextView) row.findViewById(R.id.account_action_label)).setText(label);
        row.setOnClickListener(v -> action.run());
        return row;
    }

    private void selectAccount(int position) {
        Account account = mAdapter.getItem(position);
        if (account == null) {
            createAccount();
            return;
        }
        Accounts.setCurrent(account);
        mAdapter.mSelectedPosition = position;
        mAdapter.notifyDataSetChanged();
        setSelection(position);
        refreshAccount(account);
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        // The bar is a login progress indicator: when no login is running there is nothing to show.
        if (mLoginStep >= mMaxSteps) return;
        float bottom = getHeight() - mLoginBarPaint.getStrokeWidth()/2;
        float lineFillPercent = (mLoginStep / mMaxSteps);
        canvas.drawLine(0, bottom, lineFillPercent * getWidth(), bottom, mLoginBarPaint);
    }

    @Override
    public void onLoginDone(Account account) {
        mLoginStep = mMaxSteps;
        invalidate();

        Accounts.setCurrent(account);
        reload();
        Context context = getContext();
        if(!(context instanceof AppCompatActivity)) return;
        AppCompatActivity activity = (AppCompatActivity) context;
        // The login screens are done: show the welcome dialog over the launcher home.
        Tools.backToMainMenu(activity);
        LoginSuccessDialogFragment.newInstance(account)
                .show(activity.getSupportFragmentManager(), LoginSuccessDialogFragment.TAG);
    }


    @Override
    public void onLoginError(Throwable errorMessage) {
        mLoginBarPaint.setColor(Color.parseColor("#B3261E"));
        invalidate();

        Context context = getContext();
        Activity activity = findActivity(context);
        if(activity == null) return;
        if(activity instanceof LifecycleOwner) {
            LifecycleOwner lifecycleOwner = (LifecycleOwner) activity;
            Lifecycle.State state = lifecycleOwner.getLifecycle().getCurrentState();
            if(state != Lifecycle.State.RESUMED) return;
        }

        Tools.showErrorRemote(errorMessage);
    }

    @Override
    public void onLoginProgress(int step) {
        mLoginStepAnimator.cancel();
        mLoginStepAnimator.setFloatValues(mLoginStep, step);
        mLoginStepAnimator.start();
    }

    @Override
    public void setMaxLoginProgress(int max) {
        mMaxSteps = max;
    }

    @Override
    public void onItemSelected(AdapterView<?> adapterView, View view, int i, long l) {
        Account account = mAdapter.getItem(i);
        if(account == null) {
            if(i == 0) {
                createAccount();
            }else {
                Tools.showError(adapterView.getContext(), new NullPointerException());
            }
            return;
        }
        Accounts.setCurrent(account);
        mAdapter.mSelectedPosition = i;
        mAdapter.notifyDataSetChanged();
        refreshAccount(account);
    }

    @Override
    public void onNothingSelected(AdapterView<?> adapterView) {}

    @Override
    public void onAnimationUpdate(@NonNull ValueAnimator valueAnimator) {
        mLoginStep = (float)valueAnimator.getAnimatedValue();
        invalidate();
    }

    private class Adapter extends ArrayAdapter<Account> {
        private final HashMap<Integer, BitmapDrawable> mSkinHeadCache = new HashMap<>();
        private final LayoutInflater mInflater;
        /* Position (within this adapter) of the account that is currently selected */
        private int mSelectedPosition = 0;



        public Adapter(@NonNull Context context) {
            super(context, R.layout.item_account);
            mInflater = LayoutInflater.from(context);
        }

        @NonNull
        @Override
        public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
            if(convertView == null) {
                convertView = mInflater.inflate(R.layout.item_account_chip, parent, false);
            }
            populateChip(convertView, position);
            return convertView;
        }

        @Override
        public View getDropDownView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
            if(convertView == null) {
                convertView = mInflater.inflate(R.layout.item_account, parent, false);
            }
            populateDropDown(convertView, position);
            return convertView;
        }

        /** The collapsed row: avatar, name and a chevron. */
        private void populateChip(View view, int position) {
            ImageView avatar = view.findViewById(R.id.account_avatar);
            TextView name = view.findViewById(R.id.account_item);
            name.setTextColor(getResources().getColor(R.color.ui_text));

            if(position == 0) {
                avatar.setImageResource(R.drawable.ic_ui_plus);
                avatar.setBackground(null);
                avatar.setPadding(dp(5), dp(5), dp(5), dp(5));
                name.setText(R.string.main_add_account);
                // Only activate the listener behaviour when there's no account at all
                view.setOnClickListener(getCount() == 1 ? v -> createAccount() : null);
                return;
            }

            Account account = Objects.requireNonNull(getItem(position));
            setAvatar(avatar, account);
            name.setText(account.username);
        }

        /** The account menu row: avatar, name, account type badge and the check mark of the selected account. */
        private void populateDropDown(View view, int position) {
            ImageView avatar = view.findViewById(R.id.account_avatar);
            View dot = view.findViewById(R.id.account_dot);
            TextView name = view.findViewById(R.id.account_item);
            TextView badge = view.findViewById(R.id.account_badge);
            ImageView check = view.findViewById(R.id.account_check);

            if(position == 0) {
                // "Add account" placeholder of the spinner itself
                avatar.setImageResource(R.drawable.ic_ui_plus);
                avatar.setBackground(null);
                avatar.setPadding(dp(4), dp(4), dp(4), dp(4));
                dot.setVisibility(View.GONE);
                badge.setVisibility(View.GONE);
                check.setVisibility(View.GONE);
                name.setText(R.string.main_add_account);
                name.setTextColor(getResources().getColor(R.color.ui_text));
                view.setBackgroundResource(R.drawable.bg_row_add);
                view.setOnClickListener(v -> createAccount());
                return;
            }

            Account account = Objects.requireNonNull(getItem(position));
            boolean selected = position == mSelectedPosition;

            setAvatar(avatar, account);
            name.setText(account.username);
            name.setTextColor(getResources().getColor(R.color.ui_text));
            dot.setVisibility(View.GONE);
            badge.setVisibility(View.VISIBLE);
            if (account.authType == AuthType.MICROSOFT) {
                badge.setText(R.string.account_type_microsoft);
            } else if (account.authType == AuthType.ELY_BY) {
                badge.setText(R.string.account_type_elyby);
            } else {
                badge.setText(R.string.account_type_local);
            }
            check.setVisibility(selected ? View.VISIBLE : View.GONE);
            view.setOnClickListener(null);
            view.setBackgroundResource(selected ? R.drawable.bg_row_selected : 0);
        }

        private void setAvatar(ImageView avatar, Account account) {
            int headCacheHash = System.identityHashCode(account);
            BitmapDrawable accountHead = mSkinHeadCache.get(headCacheHash);
            if (accountHead == null){
                Bitmap accountSkinFace = account.getSkinFace();
                if(accountSkinFace == null) {
                    avatar.setImageResource(R.drawable.ic_ui_steve);
                    avatar.setBackgroundResource(R.drawable.bg_circle_grey);
                    avatar.setPadding(0, 0, 0, 0);
                    return;
                }
                accountHead = new BitmapDrawable(getResources(), toCircularBitmap(accountSkinFace));
                mSkinHeadCache.put(headCacheHash, accountHead);
            }
            avatar.setBackgroundResource(R.drawable.bg_circle_grey);
            avatar.setPadding(0, 0, 0, 0);
            avatar.setImageDrawable(accountHead);
        }

        private int dp(int value) {
            return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
        }

        /** Crop the skin face into a circle so it fits the rounded account chip. */
        private Bitmap toCircularBitmap(Bitmap source) {
            if (source == null) return null;
            int size = Math.min(source.getWidth(), source.getHeight());
            if (size <= 0) return source;
            Bitmap output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(output);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setShader(new BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
            float radius = size / 2f;
            canvas.drawCircle(radius, radius, radius, paint);
            return output;
        }

        private void showDeleteDialog(Context context, int position) {
            new AlertDialog.Builder(context)
                    .setMessage(R.string.warning_remove_account)
                    .setPositiveButton(android.R.string.cancel, null)
                    .setNeutralButton(R.string.global_delete, (dialog, which) -> {
                        Account account = getItem(position);
                        Accounts.delete(account);
                        reload();
                    })
                    .show();
        }
    }
}
