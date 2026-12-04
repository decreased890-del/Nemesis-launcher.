#!/usr/bin/env python3
"""
Patches an upstream starling-client/starling checkout into the Rust-branded
Android client (`com.nemesis.rust`) with:
  1. "Rust" branding and com.nemesis.rust applicationId (decoupled from JNI class names).
  2. Independent signed update checks against decreased890-del/Nemesis-launcher. `rust-latest`.
  3. Java-launcher-style default touch controls (GoyControl D-pad cross + PRI/SEC/Sneak/Jump/top bar)
     and working `mouse.keyboard` dispatch in mobile_controls.
"""

import argparse
from pathlib import Path


def replace_exact(path: Path, old: str, new: str, *, allow_missing: bool = False) -> None:
    text = path.read_text(encoding="utf-8")
    if old not in text:
        if allow_missing and new in text:
            return
        raise RuntimeError(f"Expected snippet not found in {path}:\n{old[:300]}")
    path.write_text(text.replace(old, new, 1), encoding="utf-8")


def replace_all(path: Path, old: str, new: str) -> None:
    text = path.read_text(encoding="utf-8")
    if old not in text:
        raise RuntimeError(f"Expected snippet not found in {path}: {old!r}")
    path.write_text(text.replace(old, new), encoding="utf-8")


def patch_build_apk(root: Path, version_name: str, version_code: int) -> None:
    p = root / "packaging/android/build_apk.py"
    replace_exact(
        p,
        'APPLICATION_ID = "io.github.juanluci.starling"\n'
        'LABEL = "Starling"',
        'APPLICATION_ID = "com.nemesis.rust"\n'
        'LABEL = "Rust"',
    )
    replace_exact(
        p,
        'VERSION_NAME = "0.9.0"\n'
        'VERSION_CODE = 14',
        f'VERSION_NAME = "{version_name}"\n'
        f'VERSION_CODE = {version_code}',
    )
    replace_exact(
        p,
        'apk = out / f"starling{\'-\' + variant if variant else \'\'}-{VERSION_NAME}-{args.abi}.apk"',
        'apk = out / f"rust{\'-\' + variant if variant else \'\'}-{VERSION_NAME}-{args.abi}.apk"',
    )
    replace_exact(
        p,
        '    parser.add_argument("--abi", choices=TARGETS, default=ABI, help="Android ABI (default: arm64-v8a)")\n'
        '    args = parser.parse_args()',
        '    parser.add_argument("--abi", choices=TARGETS, default=ABI, help="Android ABI (default: arm64-v8a)")\n'
        '    parser.add_argument(\n'
        '        "--export-embed-dir",\n'
        '        type=Path,\n'
        '        default=None,\n'
        '        help="Export native .so libraries and Starling assets into an Android project resource tree and stop",\n'
        '    )\n'
        '    args = parser.parse_args()',
    )
    replace_exact(
        p,
        '    link_resources(\n'
        '        tool(build_tools, "aapt2"), android_jar, out, assets(out, args.abi), variant, args.abi\n'
        '    )\n'
        '    dex = compile_java(build_tools, android_jar, out)\n'
        '    libraries = build_launchers(ndk, out, args.abi)\n'
        '    # Custom GPU drivers (libadrenotools): arm64-v8a only, beside the launchers.\n'
        '    libraries.update(build_adrenotools(ndk, out, args.abi))\n'
        '    libraries[library.name] = library\n'
        '    libraries.update(rust_dylibs(ndk, built, out))\n'
        '    if rust_dylib_build():\n'
        '        if "libemutls.so" not in libraries:\n'
        '            sys.exit("build_apk: no library of the game needs libemutls.so: its thread locals would have no runtime")\n'
        '        compiler_runtime_resolves(ndk, [library, *(libraries[name] for name in libraries if name.endswith(".so"))])',
        '    asset_dir = assets(out, args.abi)\n'
        '    libraries = build_launchers(ndk, out, args.abi)\n'
        '    # Custom GPU drivers (libadrenotools): arm64-v8a only, beside the launchers.\n'
        '    libraries.update(build_adrenotools(ndk, out, args.abi))\n'
        '    libraries[library.name] = library\n'
        '    libraries.update(rust_dylibs(ndk, built, out))\n'
        '    if rust_dylib_build():\n'
        '        if "libemutls.so" not in libraries:\n'
        '            sys.exit("build_apk: no library of the game needs libemutls.so: its thread locals would have no runtime")\n'
        '        compiler_runtime_resolves(ndk, [library, *(libraries[name] for name in libraries if name.endswith(".so"))])\n'
        '    if args.export_embed_dir is not None:\n'
        '        jni_out = args.export_embed_dir / "jniLibs" / args.abi\n'
        '        jni_out.mkdir(parents=True, exist_ok=True)\n'
        '        for name, path in sorted(libraries.items()):\n'
        '            shutil.copy2(path, jni_out / name)\n'
        '        assets_out = args.export_embed_dir / "assets"\n'
        '        shutil.copytree(asset_dir, assets_out, dirs_exist_ok=True)\n'
        '        print(f"build_apk: exported {len(libraries)} libs for {args.abi} and assets to {args.export_embed_dir}")\n'
        '        return\n'
        '    link_resources(\n'
        '        tool(build_tools, "aapt2"), android_jar, out, asset_dir, variant, args.abi\n'
        '    )\n'
        '    dex = compile_java(build_tools, android_jar, out)',
    )


def patch_branding(root: Path) -> None:
    # XML resources
    replace_all(root / "packaging/android/res/values/diagnostics.xml", "Starling", "Rust")
    replace_all(root / "packaging/android/res/values/folders.xml", "Starling", "Rust")

    # Java user-facing strings & shared folder name (preserving class/JNI package names)
    launcher_java = root / "packaging/android/java/io/github/juanluci/starling/LauncherActivity.java"
    replace_exact(launcher_java, '.setMessage("Handing the file to Starling...")', '.setMessage("Handing the file to Rust...")')
    replace_exact(launcher_java, ': "Starting Starling again…",', ': "Starting Rust again…",')
    replace_exact(launcher_java, 'text("STARLING",', 'text("RUST",')
    replace_exact(launcher_java, 'text("RUST EDITION  •  ANDROID LAUNCHER",', 'text("NEMESIS RUST EDITION",')

    starling_java = root / "packaging/android/java/io/github/juanluci/starling/StarlingActivity.java"
    replace_exact(
        starling_java,
        '        String name = id.endsWith(".dev") ? "StarlingDev"\n'
        '                : id.endsWith(".preview") ? "StarlingPreview" : "Starling";',
        '        String name = id.endsWith(".dev") ? "RustDev"\n'
        '                : id.endsWith(".preview") ? "RustPreview" : "Rust";',
    )
    replace_exact(starling_java, '.setNeutralButton("Use Starling\'s",', '.setNeutralButton("Use Rust\'s",')
    replace_exact(starling_java, 'ClipData.newPlainText("Starling", text)', 'ClipData.newPlainText("Rust", text)')
    replace_exact(starling_java, 'runs inside Starling with full', 'runs inside Rust with full')

    work_java = root / "packaging/android/java/io/github/juanluci/starling/WorkService.java"
    replace_exact(work_java, 'String last = "Starling is working";', 'String last = "Rust is working";')
    replace_exact(work_java, 'CHANNEL, "Starling at work",', 'CHANNEL, "Rust at work",')
    replace_exact(work_java, '.setContentTitle("Starling")', '.setContentTitle("Rust")')

    native_mods_java = root / "packaging/android/java/io/github/juanluci/starling/NativeMods.java"
    replace_all(native_mods_java, "Starling started without it.", "Rust started without it.")


def patch_updates(root: Path) -> None:
    releases_rs = root / "crates/horizon-client/src/starling_releases.rs"
    replace_exact(
        releases_rs,
        'pub const REPOSITORIES: [&str; 2] = ["starling-client/starling", "JuanLuci/starling"];\n\n'
        '/// A repository\'s latest release, as GitHub\'s API serves it.\n'
        'pub fn latest_url(repository: &str) -> String {\n'
        '    format!("https://api.github.com/repos/{repository}/releases/latest")\n'
        '}',
        'pub const REPOSITORIES: [&str; 2] = ["starling-client/starling", "JuanLuci/starling"];\n'
        'pub const UPDATE_REPOSITORY: &str = "decreased890-del/Nemesis-launcher.";\n\n'
        '/// A repository\'s latest release, as GitHub\'s API serves it.\n'
        'pub fn latest_url(repository: &str) -> String {\n'
        '    format!("https://api.github.com/repos/{repository}/releases/latest")\n'
        '}\n\n'
        '/// Dedicated Rust client release tag.\n'
        'pub fn rust_latest_url() -> String {\n'
        '    format!("https://api.github.com/repos/{UPDATE_REPOSITORY}/releases/tags/rust-latest")\n'
        '}',
    )
    replace_exact(
        releases_rs,
        'fn update_for_abi(latest: &serde_json::Value, current: &str, abi: &str) -> Option<Update> {\n'
        '    let tag = latest["tag_name"].as_str()?;\n'
        '    if !newer(tag, current) {\n'
        '        return None;\n'
        '    }\n'
        '    let version = tag.trim_start_matches(\'v\');\n'
        '    let name = format!("starling-{version}-{abi}.apk");\n'
        '    let apk = latest["assets"]\n'
        '        .as_array()?\n'
        '        .iter()\n'
        '        .find(|a| a["name"].as_str() == Some(name.as_str()))?;',
        'fn update_for_abi(latest: &serde_json::Value, current: &str, abi: &str) -> Option<Update> {\n'
        '    let suffix = format!("-{abi}.apk");\n'
        '    let assets = latest["assets"].as_array()?;\n'
        '    let (version, apk) = assets.iter().find_map(|a| {\n'
        '        let name = a["name"].as_str()?;\n'
        '        let middle = name.strip_prefix("rust-")?.strip_suffix(&suffix)?;\n'
        '        if middle.is_empty() {\n'
        '            return None;\n'
        '        }\n'
        '        Some((middle, a))\n'
        '    })?;\n'
        '    if !newer(version, current) {\n'
        '        return None;\n'
        '    }',
    )
    replace_all(releases_rs, 'starling-0.3.0-', 'rust-0.3.0-')

    offer_rs = root / "crates/horizon-client/src/game/starling/update_offer.rs"
    replace_exact(
        offer_rs,
        'fn check(current: &str) -> Result<Option<Release>, String> {\n'
        '    let mut found = Vec::new();\n'
        '    let mut errors = Vec::new();\n'
        '    for repository in releases::REPOSITORIES {\n'
        '        match latest(&releases::latest_url(repository), current) {\n'
        '            Ok(release) => found.extend(releases::update_in(&release, current)),\n'
        '            Err(e) => errors.push(format!("{repository}: {e}")),\n'
        '        }\n'
        '    }\n'
        '    if errors.len() == releases::REPOSITORIES.len() {\n'
        '        return Err(errors.join("; "));\n'
        '    }\n'
        '    Ok(releases::newest(found))\n'
        '}',
        'fn check(current: &str) -> Result<Option<Release>, String> {\n'
        '    let release = latest(&releases::rust_latest_url(), current)?;\n'
        '    Ok(releases::update_in(&release, current))\n'
        '}',
    )
    replace_exact(
        offer_rs,
        'format!("Starling {version} is out"),\n'
        '                format!(\n'
        '                    "Update now? Starling downloads it ({} MB) and Android installs it over this \\\n'
        '                     one: your worlds and settings stay.",',
        'format!("Rust {version} is out"),\n'
        '                format!(\n'
        '                    "Update now? Rust downloads it ({} MB) and Android installs it over this \\\n'
        '                     one: your worlds and settings stay.",',
    )
    replace_exact(offer_rs, 'format!("Downloading Starling {version}"),', 'format!("Downloading Rust {version}"),')
    replace_exact(
        offer_rs,
        'format!("Install Starling {version}"),\n'
        '                "Android asks to install the update (the first time, to allow installs from \\\n'
        '                 Starling). Once it is in, open Starling again."',
        'format!("Install Rust {version}"),\n'
        '                "Android asks to install the update (the first time, to allow installs from \\\n'
        '                 Rust). Once it is in, open Rust again."',
    )


def patch_touch_controls(root: Path) -> None:
    # 1. Hook `mouse.keyboard` in mobile_controls/mod.rs (token already validated in custom.rs).
    mc_rs = root / "crates/horizon-client/src/game/starling/mobile_controls/mod.rs"
    replace_exact(
        mc_rs,
        '        if name == "mouse.look" {\n'
        '            return;\n'
        '        }\n'
        '        if name == "mouse.virtual.toggle" {',
        '        if name == "mouse.look" {\n'
        '            return;\n'
        '        }\n'
        '        if name == "mouse.keyboard" {\n'
        '            if down {\n'
        '                self.android_show_keyboard();\n'
        '            }\n'
        '            return;\n'
        '        }\n'
        '        if name == "mouse.virtual.toggle" {',
    )

    # 2. Replace GoyControl default layout with Java-launcher-style layout and make fresh installs use it.
    layout_rs = root / "crates/horizon-client-render/src/android_controls/layout.rs"
    replace_exact(
        layout_rs,
        '    /// Protected factory Default layout for GoyControl.\n'
        '    pub fn default_goycontrol() -> Self {\n'
        '        let mut s = Self {\n'
        '            control_style: ControlStyle::GoyControl,\n'
        '            mode: Mode::Crosshair,\n'
        '            split_controls: true,\n'
        '            preset_id: default_profile_name(),\n'
        '            active_profile: default_profile_name(),\n'
        '            preset_name: default_preset_display_name(),\n'
        '            preset_description: default_goy_preset_desc(),\n'
        '            joystick_style: JoystickStyle::default(),\n'
        '            custom_buttons: Self::default_goy_buttons(),\n'
        '            ..Self::default()\n'
        '        };\n'
        '        for c in Control::ALL {\n'
        '            s.button_visibility[c as usize] = if c == Control::Move { 1 } else { 2 };\n'
        '        }\n'
        '        s.sanitize();\n'
        '        s\n'
        '    }',
        '    /// Protected factory Default layout for GoyControl (Java-launcher-style default).\n'
        '    pub fn default_goycontrol() -> Self {\n'
        '        let mut s = Self {\n'
        '            control_style: ControlStyle::GoyControl,\n'
        '            mode: Mode::Crosshair,\n'
        '            split_controls: true,\n'
        '            virtual_mouse_enabled: true,\n'
        '            preset_id: default_profile_name(),\n'
        '            active_profile: default_profile_name(),\n'
        '            preset_name: default_preset_display_name(),\n'
        '            preset_description: default_goy_preset_desc(),\n'
        '            joystick_style: JoystickStyle::default(),\n'
        '            custom_buttons: Self::default_java_launcher_buttons(),\n'
        '            ..Self::default()\n'
        '        };\n'
        '        s.button_visibility = [2; Control::ALL.len()];\n'
        '        s.sanitize();\n'
        '        s\n'
        '    }',
    )

    replace_exact(
        layout_rs,
        '    pub fn load_from(path: &std::path::Path) -> Self {\n'
        '        let mut s: Self = std::fs::read(path)\n'
        '            .ok()\n'
        '            .and_then(|b| serde_json::from_slice(&b).ok())\n'
        '            .unwrap_or_default();\n'
        '        s.sanitize();\n'
        '        if s.control_style == ControlStyle::GoyControl && s.custom_buttons.is_empty() {\n'
        '            s.custom_buttons = Self::default_goy_buttons();\n'
        '            for c in Control::ALL {\n'
        '                s.button_visibility[c as usize] = if c == Control::Move { 1 } else { 2 };\n'
        '            }\n'
        '        }',
        '    pub fn load_from(path: &std::path::Path) -> Self {\n'
        '        let mut s: Self = std::fs::read(path)\n'
        '            .ok()\n'
        '            .and_then(|b| serde_json::from_slice(&b).ok())\n'
        '            .unwrap_or_else(Self::default_goycontrol);\n'
        '        s.sanitize();\n'
        '        if s.control_style == ControlStyle::GoyControl && s.custom_buttons.is_empty() {\n'
        '            s.custom_buttons = Self::default_java_launcher_buttons();\n'
        '            s.button_visibility = [2; Control::ALL.len()];\n'
        '        }',
    )

    replace_exact(
        layout_rs,
        '    pub fn default_goy_buttons() -> Vec<super::CustomButton> {',
        '    /// Java-launcher-style default touch controls (Nemesis default.json equivalent).\n'
        '    pub fn default_java_launcher_buttons() -> Vec<super::CustomButton> {\n'
        '        #[allow(clippy::too_many_arguments)]\n'
        '        let make = |label: &str,\n'
        '                    k1: &str,\n'
        '                    x: f32,\n'
        '                    y: f32,\n'
        '                    sz: f32,\n'
        '                    wr: f32,\n'
        '                    hr: f32,\n'
        '                    pass: bool,\n'
        '                    tog: bool,\n'
        '                    in_menu: bool| {\n'
        '            let mut p = Placement::new(x, y, sz);\n'
        '            p.width_ratio = wr;\n'
        '            p.height_ratio = hr;\n'
        '            p.passthrough = pass;\n'
        '            p.toggleable = tog;\n'
        '            p.use_goy_style = true;\n'
        '            p.shape = 0;\n'
        '            p.opacity = 0.85;\n'
        '            p.button_color = 0x60000000;\n'
        '            p.stroke_color = 0x80FFFFFF;\n'
        '            p.stroke_size = 1.0;\n'
        '            p.stroke_margin = 0.0;\n'
        '            p.roundness = 0.0;\n'
        '            p.stroke_roundness = 0.0;\n'
        '            p.shadow_size = 0.0;\n'
        '            p.on_click_color = 0x99383838;\n'
        '            p.on_click_stroke_color = 0xFFFFFFFF;\n'
        '            p.on_toggle_color = 0xAA4D3888;\n'
        '            p.on_toggle_stroke_color = 0xFFD0BCFF;\n'
        '            p.visible_in_game = true;\n'
        '            p.visible_in_menu = in_menu;\n'
        '            super::CustomButton {\n'
        '                key: k1.into(),\n'
        '                second_key: String::new(),\n'
        '                third_key: String::new(),\n'
        '                custom_label: label.into(),\n'
        '                always_visible: in_menu,\n'
        '                layouts: [p; 3],\n'
        '            }\n'
        '        };\n'
        '        vec![\n'
        '            // Top-left bar: Debug, Chat, Keyboard, Tab, and 3rd under Debug\n'
        '            make("Debug", "key.keyboard.f3", 0.065, 0.06, 0.075, 2.2, 0.9, false, false, false),\n'
        '            make("Chat", "key.keyboard.t", 0.165, 0.06, 0.075, 2.2, 0.9, false, false, false),\n'
        '            make("Key", "mouse.keyboard", 0.265, 0.06, 0.075, 2.2, 0.9, false, false, true),\n'
        '            make("Tab", "key.keyboard.tab", 0.365, 0.06, 0.075, 2.2, 0.9, false, false, false),\n'
        '            make("3rd", "key.keyboard.f5", 0.065, 0.15, 0.075, 2.2, 0.9, false, false, false),\n'
        '            // Top-right virtual mouse toggle\n'
        '            make("Mouse", "mouse.virtual.toggle", 0.935, 0.06, 0.075, 2.2, 0.9, false, false, true),\n'
        '            // Left-side PRI / SEC above the D-pad\n'
        '            make("PRI", "key.mouse.left", 0.06, 0.50, 0.125, 1.0, 1.0, true, false, true),\n'
        '            make("SEC", "key.mouse.right", 0.20, 0.50, 0.125, 1.0, 1.0, true, false, true),\n'
        '            // Bottom-left D-pad cross (W/A/S/D) + toggle Sneak + ESC (GUI slot) + Inv\n'
        '            make("W", "key.keyboard.w", 0.13, 0.64, 0.125, 1.0, 1.0, false, false, false),\n'
        '            make("A", "key.keyboard.a", 0.06, 0.78, 0.125, 1.0, 1.0, false, false, false),\n'
        '            make("Sneak", "key.keyboard.left.shift", 0.13, 0.78, 0.125, 1.0, 1.0, false, true, false),\n'
        '            make("D", "key.keyboard.d", 0.20, 0.78, 0.125, 1.0, 1.0, false, false, false),\n'
        '            make("ESC", "key.keyboard.escape", 0.06, 0.92, 0.125, 1.0, 1.0, false, false, true),\n'
        '            make("S", "key.keyboard.s", 0.13, 0.92, 0.125, 1.0, 1.0, false, false, false),\n'
        '            make("Inv", "key.keyboard.e", 0.20, 0.92, 0.125, 1.0, 1.0, false, false, true),\n'
        '            // Bottom-right Jump\n'
        '            make("Jump", "key.keyboard.space", 0.87, 0.78, 0.135, 1.0, 1.0, false, false, false),\n'
        '        ]\n'
        '    }\n\n'
        '    pub fn default_goy_buttons() -> Vec<super::CustomButton> {',
    )

    # 3. Ensure ha_launcher initializes fresh horizon-touch.json with default_goycontrol()
    launcher_rs = root / "crates/horizon-client/src/ha_launcher/launcher.rs"
    replace_exact(
        launcher_rs,
        '        let touch_file = game_home.join("horizon-touch.json");\n'
        '        if !touch_file.exists() {\n'
        '            let touch = crate::ha_launcher::client::touch::Settings::default_mcpe();',
        '        let touch_file = game_home.join("horizon-touch.json");\n'
        '        if !touch_file.exists() {\n'
        '            let touch = crate::ha_launcher::client::touch::Settings::default_goycontrol();',
    )


def patch_direct_game_mode(root: Path) -> None:
    # 1. When embedded inside Nemesis Launcher (NEMESIS_DIRECT_GAME=1), ha_launcher::start()
    #    always enters Start::Game(instance) directly instead of opening Starling's launcher UI.
    ha_mod = root / "crates/horizon-client/src/ha_launcher/mod.rs"
    replace_exact(
        ha_mod,
        'pub fn start(private: &Path, home: &Path) -> Start {\n'
        '    let open = std::fs::remove_file(private.join(OPEN)).is_ok();\n'
        '    let play = private.join(PLAY).is_file();\n'
        '    if open {\n'
        '        acknowledge_play(private);\n'
        '    }\n'
        '    let config = catalog::Config::load(home);\n'
        '    display::migrate_preferences(&config, home);\n'
        '    if !open\n'
        '        && (play || config.open_directly || config.onboarding == catalog::OnboardingState::Chosen)\n'
        '    {\n'
        '        let instance = config.profile_home(home);\n'
        '        let _ = std::fs::create_dir_all(&instance);\n'
        '        return Start::Game(instance);\n'
        '    }\n'
        '    Start::Launcher\n'
        '}',
        'pub fn start(private: &Path, home: &Path) -> Start {\n'
        '    let open = std::fs::remove_file(private.join(OPEN)).is_ok();\n'
        '    let play = private.join(PLAY).is_file();\n'
        '    if open {\n'
        '        acknowledge_play(private);\n'
        '    }\n'
        '    let config = catalog::Config::load(home);\n'
        '    display::migrate_preferences(&config, home);\n'
        '    if std::env::var_os("NEMESIS_DIRECT_GAME").is_some()\n'
        '        || (!open\n'
        '            && (play || config.open_directly || config.onboarding == catalog::OnboardingState::Chosen))\n'
        '    {\n'
        '        let instance = config.profile_home(home);\n'
        '        let _ = std::fs::create_dir_all(&instance);\n'
        '        return Start::Game(instance);\n'
        '    }\n'
        '    Start::Launcher\n'
        '}',
    )

    # 2. Skip Starling's first-run "Launcher vs Game" onboarding card when launched from Nemesis.
    onboarding_rs = root / "crates/horizon-client/src/game/starling/setup/onboarding.rs"
    replace_exact(
        onboarding_rs,
        '    pub(in crate::game) fn for_launch(resources: &Path) -> Self {\n'
        '        let home = backend::data_dir();\n'
        '        let mut config = Config::load(&home);',
        '    pub(in crate::game) fn for_launch(resources: &Path) -> Self {\n'
        '        let home = backend::data_dir();\n'
        '        let mut config = Config::load(&home);\n'
        '        if std::env::var_os("NEMESIS_DIRECT_GAME").is_some() {\n'
        '            if config.onboarding != OnboardingState::Complete || !config.open_directly {\n'
        '                config.open_directly = true;\n'
        '                config.onboarding = OnboardingState::Complete;\n'
        '                let _ = config.save(&home);\n'
        '            }\n'
        '            return Self {\n'
        '                onboarding: None,\n'
        '                ..Self::default()\n'
        '            };\n'
        '        }',
    )

    # 3. When exiting/returning to launcher from the embedded Rust game, finish GameActivity
    #    cleanly back to Nemesis Launcher instead of restarting into Starling Launcher.
    android_rs = root / "crates/horizon-client/src/android.rs"
    replace_exact(
        android_rs,
        '    if crate::ha_launcher::launcher_next() {\n'
        '        let _ = call_restart(&horizon_client::lang::get_or(',
        '    if std::env::var_os("NEMESIS_DIRECT_GAME").is_none() && crate::ha_launcher::launcher_next() {\n'
        '        let _ = call_restart(&horizon_client::lang::get_or(',
    )


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("starling_dir", type=Path)
    parser.add_argument("--version", default="0.9.0.1")
    parser.add_argument("--version-code", type=int, default=101)
    args = parser.parse_args()

    root = args.starling_dir.resolve()
    patch_build_apk(root, args.version, args.version_code)
    patch_branding(root)
    patch_updates(root)
    patch_touch_controls(root)
    patch_direct_game_mode(root)
    print(f"Successfully patched Starling at {root} -> Rust {args.version} (code {args.version_code})")


if __name__ == "__main__":
    main()
