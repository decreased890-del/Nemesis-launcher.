package git.artdeell.nemesis.authenticator;

import androidx.annotation.NonNull;

import git.artdeell.nemesis.authenticator.listener.LoginListener;
import git.artdeell.nemesis.authenticator.accounts.Account;

public interface BackgroundLogin {
    void createAccount(@NonNull LoginListener loginListener, String code);
    void refreshAccount(@NonNull LoginListener loginListener, Account account);
    interface Creator {
        BackgroundLogin create();
    }
}
