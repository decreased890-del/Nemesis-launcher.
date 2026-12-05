package git.artdeell.nemesis.prefs.screens;

import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;

import git.artdeell.nemesis.NemesisApplication;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.authenticator.accounts.Account;
import git.artdeell.nemesis.authenticator.accounts.Accounts;
import git.artdeell.nemesis.booster.GameBoosterEngine;
import git.artdeell.nemesis.rust.RustAccountSync;

public class SettingsAccountsSyncFragment extends SettingsBaseGlassFragment {
    @Override
    protected void buildContent(@NonNull LinearLayout root) {
        addHeader(root, "Accounts Sync",
                "Automatically syncs Microsoft, Ely.by, and Offline launcher accounts into Horizon Rust Edition.");
        Account current = Accounts.getCurrent();
        addInfoRow(root, "Active Launcher Profile",
                current != null ? current.username + " (" + current.authType.name() + ")" : "None");
        TextView syncStatus = addInfoRow(root, "Last Rust Sync",
                GameBoosterEngine.getSyncTimestamp(requireContext()));
        addSwitch(root, "Auto-Sync Accounts to Rust",
                "Keeps Rust accounts.json & Keystore secrets updated whenever you switch or add accounts.",
                GameBoosterEngine.isAutoSyncAccounts(requireContext()),
                v -> GameBoosterEngine.setAutoSyncAccounts(requireContext(), v));
        addButton(root, "Sync Accounts to Rust Now", true, v -> {
            NemesisApplication.sExecutorService.execute(() -> {
                int count = RustAccountSync.syncNow(requireContext());
                Tools.runOnUiThread(() -> {
                    if (!isAdded()) return;
                    syncStatus.setText(GameBoosterEngine.getSyncTimestamp(requireContext()));
                    Toast.makeText(requireContext(),
                            "Synced " + count + " account(s) to Rust Edition", Toast.LENGTH_SHORT).show();
                });
            });
        });
    }
}
