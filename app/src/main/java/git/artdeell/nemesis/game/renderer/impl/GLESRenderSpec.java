package git.artdeell.nemesis.game.renderer.impl;

import android.content.Context;
import android.util.Log;

import git.artdeell.nemesis.Architecture;
import git.artdeell.nemesis.Tools;
import git.artdeell.nemesis.game.renderer.RenderSpec;
import git.artdeell.nemesis.game.renderer.def.Renderers;
import git.artdeell.nemesis.game.renderer.extra.GLESProvider;
import git.artdeell.nemesis.prefs.LauncherPreferences;
import git.artdeell.nemesis.utils.JREUtils;

import java.io.File;
import java.util.Map;

import git.artdeell.nemesis.R;
import git.artdeell.mojoexec.MojoExec;

/**
 * Base GLES RenderSpec. Represents a desktop OpenGL wrapper running on-top of {@link GLESProvider}
 */
public abstract class GLESRenderSpec implements RenderSpec {
    private boolean nsBypass = false;
    protected abstract int glesVersion();
    public void setupEnvironment(Context context, Map<String, String> envMap) {
        GLESProvider provider = GLESProvider.getGlesProvider(context, LauncherPreferences.PREF_USE_ANGLE);
        Log.i("GLESRenderSpec", "Using GLESProvider: " + provider.type());
        provider.setEnvironment(envMap);
        this.nsBypass = provider.requiresNamespace();
        if (LauncherPreferences.PREF_DUMP_SHADERS)
            envMap.put("LIBGL_VGPU_DUMP", "1");
        envMap.put("force_glsl_extensions_warn", "true");
        envMap.put("allow_higher_compat_version", "true");
        envMap.put("allow_glsl_extension_directive_midshader", "true");
        // Prevent OptiFine (and other error-reporting stuff in Minecraft) from balooning the log
        envMap.put("LIBGL_NOERROR", "1");
    }
    public boolean setupRenderer() {
        return MojoExec.prepareEgl(library(), nsBypass, true, glesVersion());
    }

    public static class LTWRenderSpec extends GLESRenderSpec {
        public boolean compatibleDevice(Context context) {
            return JREUtils.getDetectedVersion() >= 3 && new File(Tools.NATIVE_LIB_DIR, this.library()).exists();
        }
        public String name() {
            return "OpenLTW";
        }
        public int displayName() {
            return R.string.mcl_setting_renderer_ltw;
        }
        public String tag() {
            return Renderers.LTW_RENDERER;
        }
        public String library() {
            return "libltw.so";
        }
        protected int glesVersion() {
            return 3;
        }
    }

    public static class GL4ESRenderSpec extends GLESRenderSpec {
        public boolean compatibleDevice(Context context) {
            return true;
        }
        public String name() {
            return "GL4ES";
        }
        public int displayName() {
            return R.string.mcl_setting_renderer_gles2_4;
        }
        public String tag() {
            return Renderers.GL4ES_RENDERER;
        }
        public String library() {
            return "libgl4es_114.so";
        }
        protected int glesVersion() {
            return 2;
        }
    }

    // Krypton Wrapper (NG-GL4ES): gl4es fork with real shader translation; desktop GL on GLES 3.x.
    // Krypton does NOT export the EGL entry points (the src/egl module is not part of its build),
    // so it cannot act as the EGL library MojoExec preloads for GLFW: dlsym("eglGetProcAddress")
    // used to come back null and the game died with GLFW error 65544 at window creation.
    // GLFW gets the real EGL library instead (system libEGL, or ANGLE when it is selected), while
    // the LWJGL dlopen hook is pointed at Krypton so the desktop GL symbols still resolve there.
    public static class KryptonRenderSpec extends GLESRenderSpec {
        private String mEglPath;
        private boolean mRequiresNamespace;

        public boolean compatibleDevice(Context context) {
            return JREUtils.getDetectedVersion() >= 3 && new File(Tools.NATIVE_LIB_DIR, this.library()).exists();
        }
        public String name() {
            return "Krypton Wrapper";
        }
        public int displayName() {
            return R.string.mcl_setting_renderer_krypton;
        }
        public String tag() {
            return Renderers.KRYPTON_RENDERER;
        }
        public String library() {
            return "libng_gl4es.so";
        }
        protected int glesVersion() {
            return 3;
        }

        @Override
        public void setupEnvironment(Context context, java.util.Map<String, String> envMap) {
            GLESProvider provider = GLESProvider.getGlesProvider(context, LauncherPreferences.PREF_USE_ANGLE);
            mEglPath = eglLibraryPath(provider);
            mRequiresNamespace = provider.requiresNamespace();
            // The LWJGL hook reads this to give org.lwjgl.opengl the desktop GL symbols;
            // the environment is applied in-process through Os.setenv before the game starts.
            envMap.put("NEMESIS_GL_LIBRARY_PATH",
                    new File(Tools.NATIVE_LIB_DIR, library()).getAbsolutePath());
            Log.i("GLESRenderSpec", "Krypton Wrapper: EGL context will come from " + mEglPath);
            // A black screen with this renderer leaves nothing on screen to go by, so the log
            // records which libraries were actually wired together: the EGL the context comes
            // from and the GL the game's calls resolve to.
            git.artdeell.nemesis.Logger.appendToLog("Krypton Wrapper: EGL=" + mEglPath
                    + " namespace=" + mRequiresNamespace
                    + " GL=" + new File(Tools.NATIVE_LIB_DIR, library()).getAbsolutePath()
                    + " gles=" + glesVersion());
            envMap.put("force_glsl_extensions_warn", "true");
            envMap.put("allow_higher_compat_version", "true");
            envMap.put("allow_glsl_extension_directive_midshader", "true");
            envMap.put("LIBGL_NOERROR", "1");
            if (LauncherPreferences.PREF_DUMP_SHADERS)
                envMap.put("LIBGL_VGPU_DUMP", "1");
            // Keep the wrapper's own EGL loader pointed at the same EGL GLFW gets (ANGLE when
            // one is selected); NativeGLESProvider implements this as a no-op.
            provider.setEnvironment(envMap);
        }

        @Override
        public boolean setupRenderer() {
            String path = mEglPath;
            if (path == null || path.isEmpty()) {
                path = eglLibraryPath(null);
            }
            Log.i("GLESRenderSpec", "Krypton Wrapper: preparing EGL from " + path);
            return MojoExec.prepareEgl(path, mRequiresNamespace, true, glesVersion());
        }

        private static String eglLibraryPath(GLESProvider provider) {
            if (provider != null && !(provider instanceof GLESProvider.NativeGLESProvider)) {
                try {
                    File egl = provider.egl();
                    if (egl != null && egl.exists()) return egl.getAbsolutePath();
                } catch (Throwable ignored) {
                    // fall through to the system library
                }
            }
            // Always resolve to an absolute path: bare sonames depend on the loading namespace.
            return new File(Architecture.is64BitsDevice() ? "/system/lib64" : "/system/lib", "libEGL.so")
                    .getAbsolutePath();
        }
    }

}
