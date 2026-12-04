package git.artdeell.nemesis;

import android.content.Intent;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

/** Shown when the storage can't be reached at all. */
public class MissingStorageActivity extends AppCompatActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.storage_test_no_sdcard);
        findViewById(R.id.missing_storage_exit).setOnClickListener(v -> finishAffinity());
        findViewById(R.id.missing_storage_retry).setOnClickListener(v -> {
            Intent intent = new Intent(this, TestStorageActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
        });
    }
}
