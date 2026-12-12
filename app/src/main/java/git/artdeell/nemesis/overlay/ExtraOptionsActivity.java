package git.artdeell.nemesis.overlay;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

import androidx.annotation.Nullable;

/**
 * The launcher's menu for the Rust edition, as a screen of its own.
 *
 * <p>The game draws the EXTRA OPTIONS button on its title and menu screens and asks for this
 * screen through {@code StarlingActivity.openExtraOptions}. A NativeActivity owns its window's
 * surface, so a view drawn over the game would never be composited; an activity window, on the
 * other hand, is drawn by Android like any other, which is why the menu is one. It is translucent:
 * the game stays visible behind it, and closing the menu returns to it.</p>
 */
public class ExtraOptionsActivity extends Activity {
    private InGameOverlay overlay;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        overlay = new InGameOverlay(new RustOverlayHost(this));
        overlay.attach();
        overlay.setCloseListener(this::finish);
        overlay.showPanelOnly();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (overlay != null && overlay.onActivityResult(requestCode, resultCode, data)) {
            return;
        }
    }

    @Override
    protected void onDestroy() {
        if (overlay != null) {
            try {
                overlay.detach();
            } catch (Throwable ignored) {
                // The window is going away with the activity anyway.
            }
            overlay = null;
        }
        super.onDestroy();
    }
}
