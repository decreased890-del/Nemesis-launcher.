# Renaming "Mojo" to "Nemesis"

The launcher is called Nemesis but the fork still carried the name of the upstream
project it descends from (MojoLauncher) in its package, module, class and asset names.
This file records what was renamed and, more importantly, what was deliberately **not**
renamed, so the split stays easy to review.

## Renamed

| Before | After |
| --- | --- |
| `app_mojo/` (Gradle module) | `app/` |
| `git.artdeell.mojo` (Java package, 379 files) | `git.artdeell.nemesis` |
| `MojoApplication` | `NemesisApplication` |
| `activity_mojo_ui.xml` | `activity_nemesis_ui.xml` |
| `R.id.mojo_root` | `R.id.nemesis_root` |
| `ic_mojo_full.webp` | `ic_nemesis_full.webp` |
| `mojo.png` (asset) | `nemesis.png` |
| `mojo_upload_next.jks`, `mojo_release_next.jks` | `nemesis_upload_next.jks`, `nemesis_release_next.jks` |
| `libmojort.so` | `libnemesisrt.so` |
| `libmojoawt.so` | `libnemesisawt.so` |
| `libGLMojo.so` | `libGLNemesis.so` |
| `-Dmojo.path.game`, `-Dmojo.path.account` | `-Dnemesis.path.game`, `-Dnemesis.path.account` |
| `Java_git_artdeell_mojo_*` (JNI symbols) | `Java_git_artdeell_nemesis_*` |
| `"git/artdeell/mojo/..."` (`FindClass` paths) | `"git/artdeell/nemesis/..."` |
| `"MojoCrashReport"` (logcat tag) | `"NemesisCrashReport"` |

The native library renames are consistent across `CMakeLists.txt`, `System.loadLibrary`,
`-Dorg.lwjgl.opengl.libname` and the `lwjgl_dlopen_hook` that matches that file name.

## Deliberately kept

These still read "mojo" and must keep doing so:

- **`mojoexec`** — a git submodule pointing at `github.com/MojoLauncher/mojoexec`. Its
  path is the submodule's, not ours. `git.artdeell.mojoexec.MojoExec` is that library's
  own package and class.
- **`git.artdeell.mojo`, `.debug`, `.pub`** — the real package ids of previous
  MojoLauncher builds. They appear in the `<queries>` block and in the migration check
  that looks for an older install to offer data migration. Renaming them would break
  that migration (and would make the app find *itself*, showing the notice on every
  start).
- **`mojo_instance.json`** — the marker file inside every existing instance directory.
  Renaming it would orphan every instance a user already has.
- **`mojolauncher2`** — the Ely.by OAuth client id. It belongs to the upstream app.
- **`git.mojo.angle`, `git.mojo.ffmpeg`, `git.mojo.zink`, `git.mojo.mesa`,
  `git.mojo.natives`, `git.mojo.sdl.*`** — separately installed plugin packages and the
  SDL bindings library, addressed by their published ids.
- **`2.9.4-mojo`** — a Maven artifact version string, not a name.
- **`github.com/MojoLauncher/...` URLs, `MojoLauncher` attributions in READMEs and
  licences** — upstream project references and required attribution.
- **`LICENSE-mojoexec`** — the licence text of that submodule.

The `applicationId` was already `com.nemesis.launcher`, so nothing on the device moves:
installed data, permissions and the update path are unaffected by this rename.
