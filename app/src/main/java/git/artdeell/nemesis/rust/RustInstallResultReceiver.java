package git.artdeell.nemesis.rust;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.util.Log;
import android.widget.Toast;

/** Receives the final result of Android's user-confirmed Rust or launcher installation session. */
public class RustInstallResultReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        boolean isRust = RustClientManager.installAction().equals(action);
        boolean isLauncher = NemesisUpdateChecker.installAction().equals(action);
        if (!isRust && !isLauncher) return;

        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirmation = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirmation != null) {
                confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(confirmation);
            }
            return;
        }
        String label = isRust ? "Rust" : "Nemesis Launcher";
        if (status == PackageInstaller.STATUS_SUCCESS) {
            Toast.makeText(context, label + " installed or updated successfully", Toast.LENGTH_LONG).show();
            if (isRust) {
                context.sendBroadcast(new Intent(RustClientManager.ACTION_RUST_STATE_CHANGED)
                        .setPackage(context.getPackageName()));
            }
        } else {
            String message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            Log.w("RustInstaller", label + " install failed (" + status + "): " + message);
            Toast.makeText(context, label + " installation failed: "
                    + (message == null ? "Android installer error" : message), Toast.LENGTH_LONG).show();
        }
    }
}
