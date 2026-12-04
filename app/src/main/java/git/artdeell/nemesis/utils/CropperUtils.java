package git.artdeell.nemesis.utils;

import android.app.Dialog;
import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapRegionDecoder;
import android.net.Uri;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Toast;

import androidx.activity.result.ActivityResultCaller;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.fragment.app.Fragment;

import git.artdeell.nemesis.NemesisApplication;
import git.artdeell.nemesis.R;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.imgcropper.BitmapCropBehaviour;
import git.artdeell.nemesis.imgcropper.CropperBehaviour;
import git.artdeell.nemesis.imgcropper.CropperView;
import git.artdeell.nemesis.imgcropper.RegionDecoderCropBehaviour;

import java.io.IOException;
import java.io.InputStream;

public class CropperUtils {
    public static ActivityResultLauncher<?> registerCropper(AppCompatActivity activity, final CropperReceiver cropperReceiver) {
        return registerCropper(new ActivityContextProvider(activity), cropperReceiver);
    }

    public static ActivityResultLauncher<?> registerCropper(Fragment fragment, final CropperReceiver cropperReceiver) {
        return registerCropper(new FragmentContextProvider(fragment), cropperReceiver);
    }

    private static ActivityResultLauncher<?> registerCropper(ContextProvider contextProvider, final CropperReceiver cropperReceiver) {
        return contextProvider.getResultCaller().registerForActivityResult(new ActivityResultContracts.OpenDocument(), (result)->{
            Context context = contextProvider.getContext();
            if(context == null) return;
            if (result == null) {
                Toast.makeText(context, R.string.cropper_select_cancelled, Toast.LENGTH_SHORT).show();
                return;
            }
            openCropperDialog(context, result, cropperReceiver);
        });
    }

    private static void openCropperDialog(Context context, Uri selectedUri,
                                          final CropperReceiver cropperReceiver) {
        ContentResolver contentResolver = context.getContentResolver();
        Dialog dialog = new Dialog(context, R.style.Nemesis_Ui_Dialog);
        dialog.setContentView(R.layout.dialog_cropper);
        Window dialogWindow = dialog.getWindow();
        if (dialogWindow != null) {
            dialogWindow.setLayout(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        dialog.show();

        CropperView cropImageView = dialog.findViewById(R.id.crop_dialog_view);
        View finishProgressBar = dialog.findViewById(R.id.crop_dialog_progressbar);
        assert cropImageView != null;
        assert finishProgressBar != null;
        bindViews(dialog, cropImageView);
        cropImageView.setAspectRatio(cropperReceiver.getAspectRatio());
        dialog.findViewById(R.id.crop_dialog_save).setOnClickListener(v->{
            dialog.dismiss();
            cropperReceiver.onCropped(cropImageView.crop(cropperReceiver.getTargetMaxSide()));
        });
        dialog.findViewById(R.id.crop_dialog_cancel).setOnClickListener(v-> dialog.dismiss());
        NemesisApplication.sExecutorService.execute(()->{
            CropperBehaviour cropperBehaviour = null;
            try {
                 cropperBehaviour = createBehaviour(cropImageView, contentResolver, selectedUri);
            }catch (Exception e) {
                cropperReceiver.onFailed(e);
            }
            CropperBehaviour finalBehaviour = cropperBehaviour;
            Tools.runOnUiThread(()->finishSetup(dialog, finishProgressBar, cropImageView, finalBehaviour));
        });
    }

    private static void finishSetup(Dialog dialog, View progressBar,
                                    CropperView cropImageView, CropperBehaviour cropperBehaviour) {
        if(cropperBehaviour == null) {
            dialog.dismiss();
            return;
        }
        progressBar.setVisibility(View.GONE);
        cropImageView.setCropperBehaviour(cropperBehaviour);
        cropperBehaviour.applyImage();
        cropImageView.post(cropImageView::requestLayout);
    }


    private static CropperBehaviour createBehaviour(CropperView cropImageView,
                                      ContentResolver contentResolver,
                                      Uri selectedUri) throws Exception {
        try (InputStream inputStream = contentResolver.openInputStream(selectedUri)) {
            if(inputStream == null) return null;
            try {
                BitmapRegionDecoder regionDecoder = BitmapRegionDecoder.newInstance(inputStream, false);
                RegionDecoderCropBehaviour cropBehaviour = new RegionDecoderCropBehaviour(cropImageView);
                cropBehaviour.setRegionDecoder(regionDecoder);
                return cropBehaviour;
            }catch (IOException e) {
                // Catch IOE here to detect the case when BitmapRegionDecoder does not support this image format.
                // If it does not, we will just have to load the bitmap in full resolution using BitmapFactory.
                Log.w("CropperUtils", "Failed to load image into BitmapRegionDecoder", e);
            }
        }
        // We can safely re-open the stream here as ACTION_OPEN_DOCUMENT grants us long-term access
        // to the file that we have picked.
        try (InputStream inputStream = contentResolver.openInputStream(selectedUri)) {
            if(inputStream == null) return null;
            Bitmap originalBitmap = BitmapFactory.decodeStream(inputStream);
            if(originalBitmap == null) throw new IOException("Image format not supported");
            BitmapCropBehaviour cropBehaviour = new BitmapCropBehaviour(cropImageView);
            cropBehaviour.setBitmap(originalBitmap);
            return cropBehaviour;
        }
    }

    private static void bindViews(Dialog dialog, CropperView imageCropperView) {
        SwitchCompat horizontalLock = dialog.findViewById(R.id.crop_dialog_hlock);
        SwitchCompat verticalLock = dialog.findViewById(R.id.crop_dialog_vlock);
        View reset = dialog.findViewById(R.id.crop_dialog_reset);
        assert horizontalLock != null;
        assert verticalLock != null;
        assert reset != null;
        horizontalLock.setOnCheckedChangeListener((buttonView, isChecked) ->
                imageCropperView.horizontalLock = isChecked
        );
        verticalLock.setOnCheckedChangeListener((buttonView, isChecked) ->
                imageCropperView.verticalLock = isChecked
        );
        reset.setOnClickListener(v->
            imageCropperView.resetTransforms()
        );
    }

    @SuppressWarnings("unchecked")
    public static void startCropper(ActivityResultLauncher<?> resultLauncher) {
        ActivityResultLauncher<String[]> realResultLauncher =
                (ActivityResultLauncher<String[]>) resultLauncher;
        realResultLauncher.launch(new String[]{"image/*"});
    }

    public interface CropperReceiver {
        float getAspectRatio();
        int getTargetMaxSide();
        void onCropped(Bitmap contentBitmap);
        void onFailed(Exception exception);
    }

    private interface ContextProvider {
        Context getContext();
        ActivityResultCaller getResultCaller();
    }

    private static class FragmentContextProvider implements ContextProvider {
        private final Fragment mFragment;
        public FragmentContextProvider(Fragment fragment) {
            this.mFragment = fragment;
        }
        @Override
        public Context getContext() {
            return mFragment.getContext();
        }

        @Override
        public ActivityResultCaller getResultCaller() {
            return mFragment;
        }
    }

    private static class ActivityContextProvider implements ContextProvider {
        private final AppCompatActivity mActivity;
        public ActivityContextProvider(AppCompatActivity activity) {
            this.mActivity = activity;
        }
        @Override
        public Context getContext() {
            if(mActivity.isDestroyed() || mActivity.isFinishing()) return null;
            return mActivity;
        }

        @Override
        public ActivityResultCaller getResultCaller() {
            return mActivity;
        }
    }
}
