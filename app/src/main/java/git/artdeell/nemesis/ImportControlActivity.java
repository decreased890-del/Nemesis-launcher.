package git.artdeell.nemesis;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.Toast;

import androidx.annotation.Nullable;

import android.graphics.Point;

import git.artdeell.nemesis.input.ExternalLayoutConverter;
import git.artdeell.nemesis.input.LayoutBitmaps;
import git.artdeell.nemesis.input.CustomControls;
import git.artdeell.nemesis.utils.FileUtils;

import org.apache.commons.io.IOUtils;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * An activity dedicated to importing control files.
 */
@SuppressWarnings("IOStreamConstructor")
public class ImportControlActivity extends Activity {

    private Uri mUriData;
    private boolean mHasIntentChanged = true;
    private volatile boolean mIsFileVerified = false;

    private EditText mEditText;
    private android.widget.TextView mFileNameView;

    
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if(Tools.checkStorageInteractive(this)) {
            Tools.initStorageConstants(getApplicationContext());
        }else {
            // Return early, no initialization needed.
            return;
        }

        setContentView(R.layout.activity_import_control);
        mEditText = findViewById(R.id.editText_import_control_file_name);
        mFileNameView = findViewById(R.id.textView_import_control_file_name);
    }

    /**
     * Override the previous loaded intent
     * @param intent the intent used to replace the old one.
     */
    @Override
    protected void onNewIntent(Intent intent) {
        if(intent != null) setIntent(intent);
        mHasIntentChanged = true;
    }

    /**
     * Update all over again if the intent changed.
     */
    @Override
    protected void onPostResume() {
        super.onPostResume();
        if(!Tools.checkStorageInteractive(this)) {
            // Don't try to read the file as when this check fails, external storage paths
            // are no longer valid (likely unmounted).
            // checkStorageInteractive() will finish this activity for us.
            return;
        }
        if(!mHasIntentChanged) return;
        mIsFileVerified = false;
        getUriData();
        if(mUriData == null) {
            finishAndRemoveTask();
            return;
        }
        String sourceName = Tools.getFileName(this, mUriData);
        mFileNameView.setText(sourceName);
        mEditText.setText(trimFileName(sourceName));
        mHasIntentChanged = false;

        // Import and verify on a worker thread. A file that fails verification is reported
        // with the reason in a toast and the activity returns to the picker, as it always did —
        // never behind a fatal dialog.
        new Thread(() -> {
            importControlFile();

            // A Rust Edition touch profile is not a control layout: import it as the active Rust
            // touch profile instead of rejecting the file.
            File tmpFile = new File(Tools.CTRLMAP_PATH + "/TMP_IMPORT_FILE.json");
            if (ExternalLayoutConverter.isRustTouchProfile(tmpFile)) {
                int targets = git.artdeell.nemesis.rust.JavaControlsConverter
                        .writeRustTouchProfile(getApplicationContext(), tmpFile);
                //noinspection ResultOfMethodCallIgnored
                tmpFile.delete();
                runOnUiThread(() -> {
                    Toast.makeText(ImportControlActivity.this,
                            targets > 0 ? R.string.import_rust_touch_done
                                    : R.string.import_control_invalid_file,
                            Toast.LENGTH_LONG).show();
                    finishAndRemoveTask();
                });
                return;
            }

            String problem = verify();
            if(problem == null)mIsFileVerified = true;
            else runOnUiThread(() -> {
                Toast.makeText(
                        ImportControlActivity.this,
                        problem,
                        Toast.LENGTH_LONG).show();
                finishAndRemoveTask();
            });
        }).start();

        //Auto show the keyboard
        Tools.MAIN_HANDLER.postDelayed(() -> {
            InputMethodManager imm = (InputMethodManager) getApplicationContext().getSystemService(INPUT_METHOD_SERVICE);
            imm.toggleSoftInput(InputMethodManager.SHOW_IMPLICIT, 0);
            mEditText.setSelection(mEditText.getText().length());
        }, 100);
    }

    /** Leave without importing. */
    public void cancelImport(View view) {
        finishAndRemoveTask();
    }

    /**
     * Start the import.
     * @param view the view which called the function
     */
    public void startImport(View view) {
        String fileName = trimFileName(mEditText.getText().toString());
        //Step 1 check for suffixes.
        if(!isFileNameValid(fileName)){
            Toast.makeText(this, getText(R.string.import_control_invalid_name), Toast.LENGTH_SHORT).show();
            return;
        }
        if(!mIsFileVerified){
            Toast.makeText(this, getText(R.string.import_control_verifying_file), Toast.LENGTH_LONG).show();
            return;
        }

        new File(Tools.CTRLMAP_PATH + "/TMP_IMPORT_FILE.json").renameTo(new File(Tools.CTRLMAP_PATH + "/" + fileName + ".json"));
        Toast.makeText(getApplicationContext(), getText(R.string.import_control_done), Toast.LENGTH_SHORT).show();
        finishAndRemoveTask();
    }

    /**
     * Copy a the file from the Intent data with a provided name into the controlmap folder.
     */
    private void importControlFile(){
        InputStream is;
        File tmp = new File(Tools.CTRLMAP_PATH + "/" + "TMP_IMPORT_FILE" + ".json");
        // Start from a clean slate: without this, a failed copy could leave a stale file here
        // from a previous import, which verify() would then wrongly accept.
        //noinspection ResultOfMethodCallIgnored
        tmp.delete();
        try {
            is = getContentResolver().openInputStream(mUriData);
            OutputStream os = new FileOutputStream(tmp);
            IOUtils.copy(is, os);

            os.close();
            is.close();
        } catch (IOException e) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            e.printStackTrace();
        }
    }

    /**
     * Tell if the clean version of the filename is valid.
     * @param fileName the string to test
     * @return whether the filename is valid
     */
    private static boolean isFileNameValid(String fileName){
        fileName = trimFileName(fileName);

        if(fileName.isEmpty()) return false;
        return !FileUtils.exists(Tools.CTRLMAP_PATH + "/" + fileName + ".json");
    }

    /**
     * Remove or undesirable chars from the string
     * @param fileName The string to trim
     * @return The trimmed string
     */
    private static String trimFileName(String fileName){
        return fileName
                .replace(".json", "")
                .replaceAll("%..", "/")
                .replace("/", "")
                .replace("\\", "")
                .trim();
    }

    /**
     * Tries to get an Uri from the various sources
     */
    private void getUriData(){
        mUriData = getIntent().getData();
        if(mUriData != null) return;
        try {
            mUriData = getIntent().getClipData().getItemAt(0).getUri();
        }catch (Exception ignored){}
    }

    /** Verify the staged file; returns {@code null} when it is a usable control layout, else the reason to toast. */
    private static String verify() {
        try {
            File tmpFile = new File(Tools.CTRLMAP_PATH, "TMP_IMPORT_FILE.json");
            LayoutBitmaps.ControlsContainer layout = LayoutBitmaps.load(tmpFile);
            String nativeJson = ExternalLayoutConverter.ensureNativeJson(layout.mControlsJson);
            if (nativeJson == null) {
                String reason = ExternalLayoutConverter.lastError();
                return reason != null ? reason : "unsupported control layout";
            }
            // External (FCL/ZL) layouts were converted to native v9 - persist them in native form
            // so the editor and the Rust control sync work on the stored file later on.
            try {
                ExternalLayoutConverter.persistNativeIfConverted(tmpFile, layout.mControlsJson, nativeJson, layout.mLayoutZip);
            } catch (IOException | RuntimeException e) {
                Log.w("ImportControlActivity", "Converted layout could not be persisted; it will be re-converted on every load", e);
            }
            CustomControls parsed = ExternalLayoutConverter.loadAuto(new Point(1920, 1080), nativeJson);
            if (parsed != null
                    && (parsed.mControlDataList != null || parsed.mJoystickDataList != null)) {
                return null;
            }
            return "the file did not verify as a control layout";
        }catch (IOException | RuntimeException e) {
            Log.w("ImportControlActivity", "Failed to validate layout", e);
            String message = e.getMessage();
            return message != null ? message : e.toString();
        }
    }

}
