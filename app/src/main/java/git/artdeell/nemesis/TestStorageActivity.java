package git.artdeell.nemesis;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import git.artdeell.nemesis.prefs.LauncherPreferences;
import git.artdeell.nemesis.tasks.AsyncAssetManager;
import git.artdeell.nemesis.utils.StorageRoots;

/**
 * The launcher entry point: asks for storage access when it is missing,
 * lets the user pick the game folder, then hands over to the launcher.
 */
public class TestStorageActivity extends AppCompatActivity {
    private static final int REQUEST_STORAGE_REQUEST_CODE = 1;
    private static final int REQUEST_ALL_FILES_ACCESS = 2;
    private static final int REQUEST_FOLDER = 3;

    private View mCard;
    private boolean mDecided;
    private boolean mBlocking;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_storage_access);
        mCard = findViewById(R.id.storage_card);
        mCard.setVisibility(View.GONE);
        findViewById(R.id.storage_not_now).setOnClickListener(v -> onNotNow());
        findViewById(R.id.storage_grant).setOnClickListener(v -> onGrantAccess());
        evaluate();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!mDecided) evaluate();
    }

    private void evaluate() {
        mDecided = true;
        if (needsLegacyPermission()) {
            // Without the runtime permission there is nowhere to put the game.
            mBlocking = true;
            mCard.setVisibility(View.VISIBLE);
        } else if (needsAllFilesAccess()) {
            // Android 11+: the app-private directory works, shared storage is an offer.
            mBlocking = false;
            mCard.setVisibility(View.VISIBLE);
        } else {
            exit();
        }
    }

    private boolean needsLegacyPermission() {
        return Build.VERSION.SDK_INT >= 23 && Build.VERSION.SDK_INT < 29 && !isStorageAllowed(this);
    }

    private boolean needsAllFilesAccess() {
        if (Build.VERSION.SDK_INT < 30) return false;
        if (StorageRoots.getCustomRoot(this) != null) return false;
        if (StorageRoots.isPromptDismissed(this)) return false;
        return !Environment.isExternalStorageManager();
    }

    private void onNotNow() {
        if (mBlocking) {
            startActivity(new Intent(this, MissingStorageActivity.class));
            finish();
        } else {
            StorageRoots.setPromptDismissed(this, true);
            exit();
        }
    }

    private void onGrantAccess() {
        if (needsLegacyPermission()) {
            ActivityCompat.requestPermissions(this, new String[]{
                    Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    Manifest.permission.READ_EXTERNAL_STORAGE}, REQUEST_STORAGE_REQUEST_CODE);
        } else if (Build.VERSION.SDK_INT >= 30) {
            requestAllFilesAccess();
        } else {
            openFolderPicker();
        }
    }

    private void requestAllFilesAccess() {
        Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
        intent.setData(Uri.parse("package:" + getPackageName()));
        try {
            startActivityForResult(intent, REQUEST_ALL_FILES_ACCESS);
        } catch (ActivityNotFoundException e) {
            try {
                startActivityForResult(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),
                        REQUEST_ALL_FILES_ACCESS);
            } catch (ActivityNotFoundException e2) {
                Toast.makeText(this, R.string.ui_storage_denied, Toast.LENGTH_SHORT).show();
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQUEST_STORAGE_REQUEST_CODE) return;
        boolean granted = grantResults.length > 0;
        for (int result : grantResults) granted &= result == PackageManager.PERMISSION_GRANTED;
        if (granted) {
            openFolderPicker();
        } else {
            Toast.makeText(this, R.string.ui_storage_denied, Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_ALL_FILES_ACCESS) {
            if (Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager()) {
                openFolderPicker();
            } else {
                Toast.makeText(this, R.string.ui_storage_denied, Toast.LENGTH_SHORT).show();
            }
        } else if (requestCode == REQUEST_FOLDER) {
            if (resultCode == RESULT_OK) {
                exit();
            } else {
                mCard.setVisibility(View.VISIBLE);
            }
        }
    }

    private void openFolderPicker() {
        mCard.setVisibility(View.GONE);
        startActivityForResult(new Intent(this, StorageFolderActivity.class), REQUEST_FOLDER);
    }

    public static boolean isStorageAllowed(Context context) {
        //Getting the permission status
        int result1 = ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE);
        int result2 = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE);

        //If permission is granted returning true
        return result1 == PackageManager.PERMISSION_GRANTED &&
                result2 == PackageManager.PERMISSION_GRANTED;
    }

    private void exit() {
        if (!Tools.checkStorageRoot(this)) {
            startActivity(new Intent(this, MissingStorageActivity.class));
            finish();
            return;
        }
        //Initialize constants (implicitly) and preferences after we confirm that we have storage.
        LauncherPreferences.loadPreferences(this);
        AsyncAssetManager.unpackComponents(this);
        AsyncAssetManager.unpackSingleFiles(this);

        boolean introSeen = getSharedPreferences("launcher_intro", MODE_PRIVATE)
                .getBoolean("played", false);
        if (!introSeen) {
            getSharedPreferences("launcher_intro", MODE_PRIVATE).edit().putBoolean("played", true).apply();
            startActivity(new Intent(this, IntroActivity.class));
        } else {
            startActivity(new Intent(this, LauncherActivity.class));
        }
        finish();
    }
}
