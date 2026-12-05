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

    # 4. Completely remove Starling's built-in touch controls, Goy HUD, and floating control hub
    #    when NEMESIS_DIRECT_GAME=1 so ONLY Nemesis Java custom controls are rendered and used.
    android_controls_rs = root / "crates/horizon-client-render/src/android_controls.rs"
    replace_exact(
        android_controls_rs,
        '    pub fn visible_for_state(&self, c: Control, in_menu: bool) -> bool {\n'
        '        if !self.visible(c) {\n'
        '            return false;\n'
        '        }',
        '    pub fn visible_for_state(&self, c: Control, in_menu: bool) -> bool {\n'
        '        if std::env::var_os("NEMESIS_DIRECT_GAME").is_some() {\n'
        '            return false;\n'
        '        }\n'
        '        if !self.visible(c) {\n'
        '            return false;\n'
        '        }',
    )

    mc_rs = root / "crates/horizon-client/src/game/starling/mobile_controls/mod.rs"
    replace_exact(
        mc_rs,
        '            ui::draw_goy_hud(\n'
        '                tc,\n'
        '                b,\n'
        '                &self.gui.atlas,\n'
        '                self.pad_in_menu(),\n'
        '                self.mobile.ui.virtual_mouse,\n'
        '            );\n'
        '            let insets = self.button_safe_insets(b);\n'
        '            let area = hud_room::HudArea::begin(b, insets);\n'
        '            note_hub_layout(\n'
        '                "draw",\n'
        '                b.scale,\n'
        '                insets,\n'
        '                b.width,\n'
        '                self.mobile.ui.utility_offset_y,\n'
        '            );\n'
        '            self.mobile.ui.draw(b, &self.gui.atlas, self.pad_in_menu());\n'
        '            self.mobile\n'
        '                .ui\n'
        '                .draw_floating_menu(b, &self.gui.atlas, &tc.settings);\n'
        '            area.finish(b);',
        '            if std::env::var_os("NEMESIS_DIRECT_GAME").is_none() {\n'
        '                ui::draw_goy_hud(\n'
        '                    tc,\n'
        '                    b,\n'
        '                    &self.gui.atlas,\n'
        '                    self.pad_in_menu(),\n'
        '                    self.mobile.ui.virtual_mouse,\n'
        '                );\n'
        '                let insets = self.button_safe_insets(b);\n'
        '                let area = hud_room::HudArea::begin(b, insets);\n'
        '                note_hub_layout(\n'
        '                    "draw",\n'
        '                    b.scale,\n'
        '                    insets,\n'
        '                    b.width,\n'
        '                    self.mobile.ui.utility_offset_y,\n'
        '                );\n'
        '                self.mobile.ui.draw(b, &self.gui.atlas, self.pad_in_menu());\n'
        '                self.mobile\n'
        '                    .ui\n'
        '                    .draw_floating_menu(b, &self.gui.atlas, &tc.settings);\n'
        '                area.finish(b);\n'
        '            }',
    )
    replace_exact(
        mc_rs,
        '        match self.android_aux_touch(t, events, id) {\n'
        '            Ok(true) => {\n'
        '                self.mobile_click_feedback();\n'
        '                return;\n'
        '            }\n'
        '            Err(e) => {\n'
        '                log::warn!("Touch: {e}");\n'
        '                return;\n'
        '            }\n'
        '            _ => {}\n'
        '        }',
        '        if std::env::var_os("NEMESIS_DIRECT_GAME").is_none() {\n'
        '            match self.android_aux_touch(t, events, id) {\n'
        '                Ok(true) => {\n'
        '                    self.mobile_click_feedback();\n'
        '                    return;\n'
        '                }\n'
        '                Err(e) => {\n'
        '                    log::warn!("Touch: {e}");\n'
        '                    return;\n'
        '                }\n'
        '                _ => {}\n'
        '            }\n'
        '        }',
    )


def patch_headless_preparer(root: Path) -> None:
    # 0. Prevent multi-JVM OOM/LMKD stalls on 64-bit Android (VanillaBlockLandingOracle & co):
    #    cap exporter JVM heaps on ALL Android targets and run lanes sequentially (jobs=1).
    prep_java_rs = root / "crates/horizon-prepare/src/java.rs"
    replace_exact(
        prep_java_rs,
        'pub(crate) const SMALL_ANDROID: bool =\n'
        '    cfg!(all(target_os = "android", target_pointer_width = "32"));\n'
        '\n'
        '/// 32-bit Android cannot reserve multi-gigabyte heaps. This is a maximum, not\n'
        '/// committed memory; smaller exporter requests keep their original limit.\n'
        'pub(crate) fn heap_arg(heap: &str) -> String {\n'
        '    heap_for(heap, max_heap_mib())\n'
        '}\n'
        '\n'
        '/// Maximum exporter heap on Android 32-bit; other targets retain their requests.\n'
        '/// Below 1.5 GiB, leave more RAM for Android and the installer\'s renderer.\n'
        'pub fn max_heap_mib() -> Option<u64> {\n'
        '    if !SMALL_ANDROID {\n'
        '        return None;\n'
        '    }\n'
        '    static LIMIT: std::sync::OnceLock<u64> = std::sync::OnceLock::new();\n'
        '    Some(\n'
        '        *LIMIT.get_or_init(|| {\n'
        '            small_heap_limit(&fs::read_to_string("/proc/meminfo").unwrap_or_default())\n'
        '        }),\n'
        '    )\n'
        '}\n'
        '\n'
        'fn small_heap_limit(meminfo: &str) -> u64 {\n'
        '    let total_kib = meminfo.lines().find_map(|line| {\n'
        '        let mut fields = line.split_whitespace();\n'
        '        if fields.next()? != "MemTotal:" {\n'
        '            return None;\n'
        '        }\n'
        '        let kib = fields.next()?.parse::<u64>().ok()?;\n'
        '        (fields.next()? == "kB").then_some(kib)\n'
        '    });\n'
        '    if total_kib.is_some_and(|kib| kib >= 1536 * 1024) {\n'
        '        512\n'
        '    } else {\n'
        '        384\n'
        '    }\n'
        '}',
        'pub(crate) const SMALL_ANDROID: bool = cfg!(target_os = "android");\n'
        '\n'
        '/// Android phones cannot safely host four 2 GiB exporter JVMs at once.\n'
        'pub(crate) fn heap_arg(heap: &str) -> String {\n'
        '    heap_for(heap, max_heap_mib())\n'
        '}\n'
        '\n'
        '/// Maximum exporter heap on Android; other targets retain their requests.\n'
        'pub fn max_heap_mib() -> Option<u64> {\n'
        '    if !SMALL_ANDROID {\n'
        '        return None;\n'
        '    }\n'
        '    static LIMIT: std::sync::OnceLock<u64> = std::sync::OnceLock::new();\n'
        '    Some(\n'
        '        *LIMIT.get_or_init(|| {\n'
        '            small_heap_limit(&fs::read_to_string("/proc/meminfo").unwrap_or_default())\n'
        '        }),\n'
        '    )\n'
        '}\n'
        '\n'
        'fn small_heap_limit(meminfo: &str) -> u64 {\n'
        '    let total_kib = meminfo.lines().find_map(|line| {\n'
        '        let mut fields = line.split_whitespace();\n'
        '        if fields.next()? != "MemTotal:" {\n'
        '            return None;\n'
        '        }\n'
        '        let kib = fields.next()?.parse::<u64>().ok()?;\n'
        '        (fields.next()? == "kB").then_some(kib)\n'
        '    });\n'
        '    if cfg!(target_pointer_width = "32") {\n'
        '        if total_kib.is_some_and(|kib| kib >= 1536 * 1024) { 512 } else { 384 }\n'
        '    } else if total_kib.is_some_and(|kib| kib >= 6 * 1024 * 1024) {\n'
        '        1024\n'
        '    } else if total_kib.is_some_and(|kib| kib >= 3 * 1024 * 1024) {\n'
        '        768\n'
        '    } else {\n'
        '        512\n'
        '    }\n'
        '}',
    )

    # 1. Allow platform::library_dir() to work outside NativeActivity using HORIZON_NATIVE_LIB_DIR.
    platform_rs = root / "crates/horizon-client/src/platform.rs"
    replace_exact(
        platform_rs,
        'pub fn library_dir() -> Option<PathBuf> {\n'
        '    HOOKS.get().and_then(|h| (h.library_dir)())\n'
        '}',
        'pub fn library_dir() -> Option<PathBuf> {\n'
        '    HOOKS\n'
        '        .get()\n'
        '        .and_then(|h| (h.library_dir)())\n'
        '        .or_else(|| {\n'
        '            std::env::var_os("HORIZON_NATIVE_LIB_DIR")\n'
        '                .filter(|s| !s.is_empty())\n'
        '                .map(PathBuf::from)\n'
        '        })\n'
        '}',
    )

    # 2. Allow preparer::unpack_kit() to read prepare-kit.zip from disk when running in RustPrepareService,
    #    track real stage progress via prepare_with_progress(), and replace "Starling" wording.
    preparer_rs = root / "crates/horizon-client/src/preparer.rs"
    replace_exact(
        preparer_rs,
        '    let library = crate::platform::library_dir().ok_or("Starling cannot find its own files.")?;',
        '    let library = crate::platform::library_dir().ok_or("Rust cannot find its own files.")?;',
    )
    replace_exact(
        preparer_rs,
        'fn unpack_kit(dir: &Path) -> Result<(), String> {\n'
        '    let bytes = crate::platform::asset("prepare-kit.zip")\n'
        '        .ok_or("Starling\'s preparer is missing from the app: install it again.")?;',
        'pub fn progress_fraction() -> f32 {\n'
        '    f32::from_bits(PROGRESS_BITS.load(std::sync::atomic::Ordering::Relaxed))\n'
        '}\n'
        '\n'
        'static PROGRESS_BITS: std::sync::atomic::AtomicU32 = std::sync::atomic::AtomicU32::new(0);\n'
        '\n'
        'fn unpack_kit(dir: &Path) -> Result<(), String> {\n'
        '    let bytes = crate::platform::asset("prepare-kit.zip")\n'
        '        .or_else(|| std::fs::read(home().join("prepare-kit.zip")).ok())\n'
        '        .ok_or("Rust preparer bundle is missing from the app: reinstall the launcher.")?;',
    )
    replace_exact(
        preparer_rs,
        '    *shared() = Stage::Preparing("Starting Java".into());\n'
        '    let made = horizon_prepare::prepare(\n'
        '        &horizon_prepare::Options {\n'
        '            root: kit.clone(),\n'
        '            import: true,\n'
        '            minecraft_dir: Some(crate::accounts::files_root()),\n'
        '            server_jar: Some(server_jar),\n'
        '            java_home: None,\n'
        '            inputs: Default::default(),\n'
        '            output: None,\n'
        '        },\n'
        '        &|line| {\n'
        '            log::info!("Horizon: preparing: {line}");\n'
        '            *shared() = Stage::Preparing(line.to_owned());\n'
        '        },\n'
        '    )?;',
        '    PROGRESS_BITS.store(0.0f32.to_bits(), std::sync::atomic::Ordering::Relaxed);\n'
        '    *shared() = Stage::Preparing("Starting Java".into());\n'
        '    let made = horizon_prepare::prepare_with_progress(\n'
        '        &horizon_prepare::Options {\n'
        '            root: kit.clone(),\n'
        '            import: true,\n'
        '            minecraft_dir: Some(crate::accounts::files_root()),\n'
        '            server_jar: Some(server_jar),\n'
        '            java_home: None,\n'
        '            inputs: Default::default(),\n'
        '            output: None,\n'
        '        },\n'
        '        &|line| {\n'
        '            log::info!("Horizon: preparing: {line}");\n'
        '            *shared() = Stage::Preparing(line.to_owned());\n'
        '        },\n'
        '        &|frac| {\n'
        '            PROGRESS_BITS.store(frac.clamp(0.0, 1.0).to_bits(), std::sync::atomic::Ordering::Relaxed);\n'
        '        },\n'
        '    )?;',
    )

    # 3. Add headless downloader/preparer coordinator + Java mod porting in android.rs + JNI in android_lib.rs.
    android_rs = root / "crates/horizon-client/src/android.rs"
    replace_exact(
        android_rs,
        'pub fn open_recovery() {\n'
        '    with_activity(|env, activity| {\n'
        '        env.call_method(activity, "openDiagnostics", "()V", &[])\n'
        '            .map(drop)\n'
        '    });\n'
        '}',
        'pub fn open_recovery() {\n'
        '    with_activity(|env, activity| {\n'
        '        env.call_method(activity, "openDiagnostics", "()V", &[])\n'
        '            .map(drop)\n'
        '    });\n'
        '}\n'
        '\n'
        'static HEADLESS_STATE: std::sync::Mutex<Option<(String, i32, String)>> =\n'
        '    std::sync::Mutex::new(None);\n'
        'static HEADLESS_RUNNING: std::sync::atomic::AtomicBool =\n'
        '    std::sync::atomic::AtomicBool::new(false);\n'
        'static HEADLESS_CANCEL: std::sync::atomic::AtomicBool =\n'
        '    std::sync::atomic::AtomicBool::new(false);\n'
        'static HEADLESS_GEN: std::sync::atomic::AtomicU64 =\n'
        '    std::sync::atomic::AtomicU64::new(0);\n'
        '\n'
        'fn set_headless_state(stage: &str, pct: i32, message: &str) {\n'
        '    if let Ok(mut g) = HEADLESS_STATE.lock() {\n'
        '        *g = Some((stage.to_owned(), pct.clamp(0, 100), message.to_owned()));\n'
        '    }\n'
        '}\n'
        '\n'
        'pub fn start_headless_prepare(private_dir: PathBuf, native_lib_dir: PathBuf, resources_dir: PathBuf) {\n'
        '    let _ = std::fs::create_dir_all(&private_dir);\n'
        '    unsafe {\n'
        '        std::env::set_var("HORIZON_PRIVATE", &private_dir);\n'
        '        std::env::set_var("HORIZON_NATIVE_LIB_DIR", &native_lib_dir);\n'
        '        std::env::set_var("HORIZON_PREPARE_JOBS", "1");\n'
        '        std::env::set_var("HORIZON_TELEMETRY_URL", "off");\n'
        '        std::env::set_var("HORIZON_NO_DISCORD", "1");\n'
        '    }\n'
        '    logging::set_console(logcat);\n'
        '    HEADLESS_CANCEL.store(false, std::sync::atomic::Ordering::SeqCst);\n'
        '    if resources_dir.join("horizon-resources.json").is_file() {\n'
        '        set_headless_state("done", 100, "Rust game files ready");\n'
        '        return;\n'
        '    }\n'
        '    if HEADLESS_RUNNING.swap(true, std::sync::atomic::Ordering::SeqCst) {\n'
        '        return;\n'
        '    }\n'
        '    let run_gen = HEADLESS_GEN.fetch_add(1, std::sync::atomic::Ordering::SeqCst) + 1;\n'
        '    set_headless_state("checking", 2, "Checking Rust game files...");\n'
        '    std::thread::Builder::new()\n'
        '        .name("nemesis-rust-prepare".into())\n'
        '        .spawn(move || {\n'
        '            use crate::accounts::{self, Files};\n'
        '            use crate::preparer::{self, Stage};\n'
        '            let is_stale = || {\n'
        '                HEADLESS_CANCEL.load(std::sync::atomic::Ordering::SeqCst)\n'
        '                    || HEADLESS_GEN.load(std::sync::atomic::Ordering::SeqCst) != run_gen\n'
        '            };\n'
        '            if !matches!(accounts::files(), Files::Ready) {\n'
        '                accounts::download_files();\n'
        '                loop {\n'
        '                    if is_stale() {\n'
        '                        accounts::cancel_download();\n'
        '                        set_headless_state("cancelled", 0, "Download cancelled");\n'
        '                        HEADLESS_RUNNING.store(false, std::sync::atomic::Ordering::SeqCst);\n'
        '                        return;\n'
        '                    }\n'
        '                    match accounts::files() {\n'
        '                        Files::Ready => break,\n'
        '                        Files::Checking => set_headless_state("checking", 5, "Checking Rust game files..."),\n'
        '                        Files::Downloading(p) => {\n'
        '                            let pct = if p.bytes_total > 0 {\n'
        '                                ((p.bytes as f64 / p.bytes_total as f64) * 60.0).round() as i32\n'
        '                            } else if p.files_total > 0 {\n'
        '                                ((p.files as f64 / p.files_total as f64) * 60.0).round() as i32\n'
        '                            } else {\n'
        '                                8\n'
        '                            };\n'
        '                            let mb_done = p.bytes / 1_000_000;\n'
        '                            let mb_total = (p.bytes_total / 1_000_000).max(1);\n'
        '                            set_headless_state(\n'
        '                                "downloading",\n'
        '                                pct.clamp(5, 60),\n'
        '                                &format!("Downloading Rust files ({mb_done} / {mb_total} MB)"),\n'
        '                            );\n'
        '                        }\n'
        '                        Files::Failed(err) => {\n'
        '                            set_headless_state("failed", 0, &err);\n'
        '                            HEADLESS_RUNNING.store(false, std::sync::atomic::Ordering::SeqCst);\n'
        '                            return;\n'
        '                        }\n'
        '                        Files::Missing => {\n'
        '                            set_headless_state("cancelled", 0, "Download cancelled");\n'
        '                            HEADLESS_RUNNING.store(false, std::sync::atomic::Ordering::SeqCst);\n'
        '                            return;\n'
        '                        }\n'
        '                    }\n'
        '                    std::thread::sleep(std::time::Duration::from_millis(250));\n'
        '                }\n'
        '            }\n'
        '            if !resources_dir.join("horizon-resources.json").is_file() {\n'
        '                preparer::start(resources_dir.clone());\n'
        '                loop {\n'
        '                    if is_stale() {\n'
        '                        set_headless_state("cancelled", 0, "Preparation cancelled");\n'
        '                        HEADLESS_RUNNING.store(false, std::sync::atomic::Ordering::SeqCst);\n'
        '                        return;\n'
        '                    }\n'
        '                    match preparer::stage() {\n'
        '                        Stage::Done => {\n'
        '                            preparer::clear();\n'
        '                            break;\n'
        '                        }\n'
        '                        Stage::Java(done, total, _) => {\n'
        '                            let pct = if total > 0 {\n'
        '                                60 + ((done as f64 / total as f64) * 15.0).round() as i32\n'
        '                            } else {\n'
        '                                62\n'
        '                            };\n'
        '                            set_headless_state(\n'
        '                                "java",\n'
        '                                pct.clamp(60, 75),\n'
        '                                &format!("Downloading Rust runtime ({}/{} MB)", done / 1_000_000, (total / 1_000_000).max(1)),\n'
        '                            );\n'
        '                        }\n'
        '                        Stage::Unpacking => set_headless_state("unpacking", 77, "Unpacking Rust runtime..."),\n'
        '                        Stage::Preparing(line) => {\n'
        '                            let frac = preparer::progress_fraction().clamp(0.0, 1.0);\n'
        '                            let pct = 78 + (frac * 19.0).round() as i32;\n'
        '                            let short: String = line.chars().take(64).collect();\n'
        '                            set_headless_state("preparing", pct.clamp(78, 97), &format!("Preparing Rust resources: {short}"));\n'
        '                        }\n'
        '                        Stage::Failed(err) => {\n'
        '                            set_headless_state("failed", 0, &err);\n'
        '                            HEADLESS_RUNNING.store(false, std::sync::atomic::Ordering::SeqCst);\n'
        '                            return;\n'
        '                        }\n'
        '                        Stage::Idle => {\n'
        '                            if resources_dir.join("horizon-resources.json").is_file() {\n'
        '                                break;\n'
        '                            }\n'
        '                            set_headless_state("preparing", 78, "Preparing Rust resources...");\n'
        '                        }\n'
        '                    }\n'
        '                    std::thread::sleep(std::time::Duration::from_millis(250));\n'
        '                }\n'
        '            }\n'
        '            set_headless_state("done", 100, "Rust ready! Starting game...");\n'
        '            HEADLESS_RUNNING.store(false, std::sync::atomic::Ordering::SeqCst);\n'
        '        })\n'
        '        .ok();\n'
        '}\n'
        '\n'
        'pub fn poll_headless_prepare() -> String {\n'
        '    if let Ok(g) = HEADLESS_STATE.lock()\n'
        '        && let Some((stage, pct, msg)) = g.as_ref()\n'
        '    {\n'
        '        return format!("{stage}|{pct}|{}", msg.replace(\'|\', " ").replace("\\n", " "));\n'
        '    }\n'
        '    "idle|0|Idle".to_owned()\n'
        '}\n'
        '\n'
        'pub fn cancel_headless_prepare() {\n'
        '    HEADLESS_CANCEL.store(true, std::sync::atomic::Ordering::SeqCst);\n'
        '    HEADLESS_GEN.fetch_add(1, std::sync::atomic::Ordering::SeqCst);\n'
        '    HEADLESS_RUNNING.store(false, std::sync::atomic::Ordering::SeqCst);\n'
        '    crate::accounts::cancel_download();\n'
        '}\n'
        '\n'
        'pub fn port_java_mod(jar_path: PathBuf, game_dir: PathBuf) -> Result<(String, String), String> {\n'
        '    use horizon_port_pack::check::{self, Verdict};\n'
        '    fn copy_tree(src: &Path, dst: &Path) -> Result<(), String> {\n'
        '        std::fs::create_dir_all(dst).map_err(|e| format!("{}: {e}", dst.display()))?;\n'
        '        for entry in std::fs::read_dir(src).map_err(|e| format!("{}: {e}", src.display()))? {\n'
        '            let entry = entry.map_err(|e| e.to_string())?;\n'
        '            let from = entry.path();\n'
        '            let to = dst.join(entry.file_name());\n'
        '            if entry.file_type().map_err(|e| e.to_string())?.is_dir() {\n'
        '                copy_tree(&from, &to)?;\n'
        '            } else {\n'
        '                std::fs::copy(&from, &to).map_err(|e| format!("{}: {e}", to.display()))?;\n'
        '            }\n'
        '        }\n'
        '        Ok(())\n'
        '    }\n'
        '    let staging = game_dir.join("horizon-mods").join(".port-staging");\n'
        '    let _ = std::fs::remove_dir_all(&staging);\n'
        '    let check = check::check(&jar_path, &staging)?;\n'
        '    if check.verdict == Verdict::No {\n'
        '        let _ = std::fs::remove_dir_all(&staging);\n'
        '        return Err(format!("Not compatible with Rust: {}", check.summary));\n'
        '    }\n'
        '    let mod_id = check.mod_id.clone();\n'
        '    let target = game_dir.join("horizon-mods").join(&mod_id);\n'
        '    let _ = std::fs::remove_dir_all(&target);\n'
        '    copy_tree(&staging.join("carry"), &target)?;\n'
        '    let _ = std::fs::remove_dir_all(&staging);\n'
        '    crate::ha_launcher::browser::java::set_enabled(&game_dir, &mod_id, true)?;\n'
        '    Ok((mod_id, check.summary))\n'
        '}',
    )

    android_lib_rs = root / "crates/horizon-client/src/android_lib.rs"
    replace_exact(
        android_lib_rs,
        '        Err(error) => {\n'
        '            let _ = env.throw_new("java/io/IOException", error);\n'
        '            std::ptr::null_mut()\n'
        '        }\n'
        '    }\n'
        '}',
        '        Err(error) => {\n'
        '            let _ = env.throw_new("java/io/IOException", error);\n'
        '            std::ptr::null_mut()\n'
        '        }\n'
        '    }\n'
        '}\n'
        '\n'
        '#[unsafe(no_mangle)]\n'
        'extern "system" fn Java_io_github_juanluci_starling_RustPrepareService_nativeStartPrepare(\n'
        '    mut env: jni::JNIEnv,\n'
        '    _class: jni::objects::JClass,\n'
        '    private_dir: jni::objects::JString,\n'
        '    native_lib_dir: jni::objects::JString,\n'
        '    resources_dir: jni::objects::JString,\n'
        ') {\n'
        '    let Ok(p) = env.get_string(&private_dir) else { return; };\n'
        '    let Ok(l) = env.get_string(&native_lib_dir) else { return; };\n'
        '    let Ok(r) = env.get_string(&resources_dir) else { return; };\n'
        '    horizon_client::android::start_headless_prepare(\n'
        '        String::from(p).into(),\n'
        '        String::from(l).into(),\n'
        '        String::from(r).into(),\n'
        '    );\n'
        '}\n'
        '\n'
        '#[unsafe(no_mangle)]\n'
        'extern "system" fn Java_io_github_juanluci_starling_RustPrepareService_nativePollPrepare(\n'
        '    env: jni::JNIEnv,\n'
        '    _class: jni::objects::JClass,\n'
        ') -> jni::sys::jstring {\n'
        '    let status = horizon_client::android::poll_headless_prepare();\n'
        '    env.new_string(status).map_or(std::ptr::null_mut(), |s| s.into_raw())\n'
        '}\n'
        '\n'
        '#[unsafe(no_mangle)]\n'
        'extern "system" fn Java_io_github_juanluci_starling_RustPrepareService_nativeCancelPrepare(\n'
        '    _env: jni::JNIEnv,\n'
        '    _class: jni::objects::JClass,\n'
        ') {\n'
        '    horizon_client::android::cancel_headless_prepare();\n'
        '}\n'
        '\n'
        '#[unsafe(no_mangle)]\n'
        'extern "system" fn Java_git_artdeell_nemesis_rust_RustClientManager_nativePortJavaMod(\n'
        '    mut env: jni::JNIEnv,\n'
        '    _class: jni::objects::JClass,\n'
        '    jar_path: jni::objects::JString,\n'
        '    game_dir: jni::objects::JString,\n'
        ') -> jni::sys::jstring {\n'
        '    let Ok(jar) = env.get_string(&jar_path) else {\n'
        '        return env.new_string("ERR|Invalid jar path").map_or(std::ptr::null_mut(), |s| s.into_raw());\n'
        '    };\n'
        '    let Ok(dir) = env.get_string(&game_dir) else {\n'
        '        return env.new_string("ERR|Invalid game folder").map_or(std::ptr::null_mut(), |s| s.into_raw());\n'
        '    };\n'
        '    let msg = match horizon_client::android::port_java_mod(\n'
        '        String::from(jar).into(),\n'
        '        String::from(dir).into(),\n'
        '    ) {\n'
        '        Ok((id, summary)) => format!("OK|{id}|{}", summary.replace(\'|\', " ")),\n'
        '        Err(err) => format!("ERR|{}", err.replace(\'|\', " ")),\n'
        '    };\n'
        '    env.new_string(msg).map_or(std::ptr::null_mut(), |s| s.into_raw())\n'
        '}',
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
    patch_headless_preparer(root)
    print(f"Successfully patched Starling at {root} -> Rust {args.version} (code {args.version_code})")


if __name__ == "__main__":
    main()
