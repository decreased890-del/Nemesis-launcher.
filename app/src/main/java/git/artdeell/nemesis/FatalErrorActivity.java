package git.artdeell.nemesis;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

public class FatalErrorActivity extends AppCompatActivity {

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);

		Bundle extras = getIntent().getExtras();
		if(extras == null) {
			finish();
			return;
		}
		boolean storageAllow = extras.getBoolean("storageAllow", false);
		Throwable throwable = (Throwable) extras.getSerializable("throwable");
		final String stackTrace = throwable != null ? Tools.printToString(throwable) : "<null>";
		String strSavePath = extras.getString("savePath");
		String errHeader = storageAllow ?
				"Crash stack trace saved to " + strSavePath + "." :
				"Storage permission is required to save crash stack trace!";

		setContentView(R.layout.activity_fatal_error);
		((TextView) findViewById(R.id.crash_subtitle)).setText(errHeader);
		((TextView) findViewById(R.id.crash_log)).setText(stackTrace);

		findViewById(R.id.crash_copy).setOnClickListener(v -> {
			ClipboardManager mgr = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
			if(mgr != null) {
				mgr.setPrimaryClip(ClipData.newPlainText("error", stackTrace));
				Toast.makeText(this, R.string.ui_crash_copied, Toast.LENGTH_SHORT).show();
			}
		});
		findViewById(R.id.crash_share).setOnClickListener(v -> {
			Intent send = new Intent(Intent.ACTION_SEND);
			send.setType("text/plain");
			send.putExtra(Intent.EXTRA_TEXT, errHeader + "\n\n" + stackTrace);
			startActivity(Intent.createChooser(send, getString(R.string.ui_crash_share)));
		});
		findViewById(R.id.crash_restart).setOnClickListener(v -> {
			startActivity(new Intent(FatalErrorActivity.this, LauncherActivity.class));
			finish();
		});
	}

	public static void showError(Context ctx, String savePath, boolean storageAllow, Throwable th) {
		Intent fatalErrorIntent = new Intent(ctx, FatalErrorActivity.class);
		fatalErrorIntent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK);
		fatalErrorIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
		fatalErrorIntent.putExtra("throwable", th);
		fatalErrorIntent.putExtra("savePath", savePath);
		fatalErrorIntent.putExtra("storageAllow", storageAllow);
		ctx.startActivity(fatalErrorIntent);
	}
}
