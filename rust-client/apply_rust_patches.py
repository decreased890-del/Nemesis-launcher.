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
import shutil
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
    # 1. Hook `mouse.keyboard` and `horizon.toggle.controls` in mobile_controls/mod.rs & custom.rs.
    custom_rs = root / "crates/horizon-client-render/src/android_controls/custom.rs"
    replace_exact(
        custom_rs,
        '                    | "mouse.look"\n'
        '                    | "mouse.keyboard"\n'
        '            )',
        '                    | "mouse.look"\n'
        '                    | "mouse.keyboard"\n'
        '                    | "horizon.toggle.controls"\n'
        '            )',
    )
    replace_exact(
        custom_rs,
        '        "mouse.look" => "Mouse Look".into(),\n'
        '        "mouse.keyboard" => "Keyboard".into(),',
        '        "mouse.look" => "Mouse Look".into(),\n'
        '        "mouse.keyboard" => "Keyboard".into(),\n'
        '        "horizon.toggle.controls" => "GUI".into(),',
    )
    replace_exact(
        custom_rs,
        '        p.size = (p.size * self.settings.button_scale)\n'
        '            .min(self.aspect())\n'
        '            .min(1.0);\n'
        '        let half = [p.size / self.aspect() / 2.0, p.size / 2.0];',
        '        p.size = (p.size * self.settings.button_scale)\n'
        '            .min(self.aspect())\n'
        '            .min(1.0);\n'
        '        let half = [(p.size * p.width_ratio.clamp(0.25, 4.5)) / self.aspect() / 2.0, p.size / 2.0];',
    )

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
        '        if name == "horizon.toggle.controls" {\n'
        '            if down {\n'
        '                let next = if self.mobile.controls.hud_opacity_scale > 0.5 { 0.0 } else { 1.0 };\n'
        '                self.mobile.controls.hud_opacity_scale = next;\n'
        '            }\n'
        '            return;\n'
        '        }\n'
        '        if name == "mouse.virtual.toggle" {',
    )

    # 1b. Raise custom button cap from 32 -> 64 and keep Control::Move / Joystick Active Zone
    #     completely hidden & disabled whenever Move is AlwaysHidden (2) or custom buttons drive HUD.
    layout_rs = root / "crates/horizon-client-render/src/android_controls/layout.rs"
    replace_exact(
        layout_rs,
        '        self.custom_buttons.truncate(32);',
        '        self.custom_buttons.truncate(64);',
    )

    editor_rs = root / "crates/horizon-client-render/src/android_controls/editor.rs"
    replace_exact(
        editor_rs,
        '        let is_default = self.settings.is_default_preset();\n'
        '        self.editor = Some(Editor {\n'
        '            selected: Some(Control::Move),\n'
        '            option: None,\n'
        '            apply_all: false,\n'
        '            original: self.settings.clone(),\n'
        '            drag: None,\n'
        '            error: None,\n'
        '            palette: false,\n'
        '            selected_custom: None,',
        '        let is_default = self.settings.is_default_preset();\n'
        '        let move_enabled = self.visible(Control::Move);\n'
        '        self.editor = Some(Editor {\n'
        '            selected: if move_enabled { Some(Control::Move) } else { None },\n'
        '            option: None,\n'
        '            apply_all: false,\n'
        '            original: self.settings.clone(),\n'
        '            drag: None,\n'
        '            error: None,\n'
        '            palette: false,\n'
        '            selected_custom: if !move_enabled && !self.settings.custom_buttons.is_empty() {\n'
        '                Some(0)\n'
        '            } else {\n'
        '                None\n'
        '            },',
    )

    ctrl_ui_rs = root / "crates/horizon-client/src/android_control_ui.rs"
    replace_exact(
        ctrl_ui_rs,
        '    if tc.editor.is_some() || tc.hud_opacity_scale <= 0.001 {\n'
        '        return;\n'
        '    }',
        '    let has_always_toggle = tc.settings.custom_buttons.iter().any(|c| {\n'
        '        c.key == "horizon.toggle.controls" || c.key == "mouse.virtual.toggle"\n'
        '    });\n'
        '    if tc.editor.is_some() || (tc.hud_opacity_scale <= 0.001 && !has_always_toggle) {\n'
        '        return;\n'
        '    }',
    )
    replace_exact(
        ctrl_ui_rs,
        '        let [rx, ry, rw, rh] = [nx * w, ny * h, nw * w, nh * h];\n'
        '        let alpha = (p.opacity.clamp(0.0, 1.0) * hud_scale).clamp(0.0, 1.0);',
        '        let [rx, ry, rw, rh] = [nx * w, ny * h, nw * w, nh * h];\n'
        '        let keep_visible = custom.key == "horizon.toggle.controls" || custom.key == "mouse.virtual.toggle";\n'
        '        let btn_hud_scale = if keep_visible { 1.0 } else { hud_scale };\n'
        '        let alpha = (p.opacity.clamp(0.0, 1.0) * btn_hud_scale).clamp(0.0, 1.0);',
    )
    replace_exact(
        ctrl_ui_rs,
        '        let fg_col = color::with_alpha(text_c, (alpha.max(0.75) * hud_scale).clamp(0.0, 1.0));',
        '        let fg_col = color::with_alpha(text_c, (alpha.max(0.75) * btn_hud_scale).clamp(0.0, 1.0));',
    )
    replace_exact(
        ctrl_ui_rs,
        '    // JoystickMoveArea visual zone indicator when Move is selected\n'
        '    if ed.selected == Some(Control::Move) && ed.selected_custom.is_none() {',
        '    // JoystickMoveArea visual zone indicator only when Move is actually enabled\n'
        '    if tc.visible(Control::Move) && ed.selected == Some(Control::Move) && ed.selected_custom.is_none() {',
    )
    replace_exact(
        ctrl_ui_rs,
        '    for c in Control::ALL {\n'
        '        if tc.settings.control_style == ControlStyle::GoyControl && c != Control::Move {\n'
        '            continue;\n'
        '        }',
        '    for c in Control::ALL {\n'
        '        if tc.settings.control_style == ControlStyle::GoyControl && c != Control::Move {\n'
        '            continue;\n'
        '        }\n'
        '        if c == Control::Move\n'
        '            && tc.settings.button_visibility[Control::Move as usize] == 2\n'
        '            && !tc.settings.custom_buttons.is_empty()\n'
        '        {\n'
        '            continue;\n'
        '        }',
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
        '            avoid_cutout: false,\n'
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
        '            // Top-left bar: Debug, Chat, Keyboard, Tab, and 3rd under Debug (spaced cleanly)\n'
        '            make("Debug", "key.keyboard.f3", 0.085, 0.065, 0.072, 2.2, 0.9, false, false, false),\n'
        '            make("Chat", "key.keyboard.t", 0.195, 0.065, 0.072, 2.2, 0.9, false, false, false),\n'
        '            make("Key", "mouse.keyboard", 0.305, 0.065, 0.072, 2.2, 0.9, false, false, true),\n'
        '            make("Tab", "key.keyboard.tab", 0.415, 0.065, 0.072, 2.2, 0.9, false, false, false),\n'
        '            make("3rd", "key.keyboard.f5", 0.085, 0.165, 0.072, 2.2, 0.9, false, false, false),\n'
        '            // Top-right virtual mouse toggle\n'
        '            make("Mouse", "mouse.virtual.toggle", 0.925, 0.065, 0.072, 2.2, 0.9, false, false, true),\n'
        '            // Left-side PRI / SEC above the D-pad\n'
        '            make("PRI", "key.mouse.left", 0.075, 0.48, 0.115, 1.0, 1.0, true, false, true),\n'
        '            make("SEC", "key.mouse.right", 0.225, 0.48, 0.115, 1.0, 1.0, true, false, true),\n'
        '            // Bottom-left D-pad cross (W/A/S/D) + toggle Sneak + ESC + Inv\n'
        '            make("W", "key.keyboard.w", 0.150, 0.625, 0.115, 1.0, 1.0, false, false, false),\n'
        '            make("A", "key.keyboard.a", 0.075, 0.770, 0.115, 1.0, 1.0, false, false, false),\n'
        '            make("Sneak", "key.keyboard.left.shift", 0.150, 0.770, 0.115, 1.0, 1.0, false, true, false),\n'
        '            make("D", "key.keyboard.d", 0.225, 0.770, 0.115, 1.0, 1.0, false, false, false),\n'
        '            make("ESC", "key.keyboard.escape", 0.075, 0.915, 0.115, 1.0, 1.0, false, false, true),\n'
        '            make("S", "key.keyboard.s", 0.150, 0.915, 0.115, 1.0, 1.0, false, false, false),\n'
        '            make("Inv", "key.keyboard.e", 0.225, 0.915, 0.115, 1.0, 1.0, false, false, true),\n'
        '            // Bottom-right Jump\n'
        '            make("Jump", "key.keyboard.space", 0.875, 0.780, 0.130, 1.0, 1.0, false, false, false),\n'
        '        ]\n'
        '    }\n\n'
        '    pub fn default_goy_buttons() -> Vec<super::CustomButton> {',
    )

    # 3. Never render or enable the virtual mouse cursor during 3D gameplay (!pad_in_menu()).
    replace_exact(
        mc_rs,
        '        if self.mobile.ui.virtual_mouse {\n'
        '            let [x, y] = self.interface_origin();',
        '        if self.mobile.ui.virtual_mouse && self.pad_in_menu() {\n'
        '            let [x, y] = self.interface_origin();',
    )
    replace_exact(
        mc_rs,
        '                } else {\n'
        '                    self.mobile.ui.goy_in_game_mouse ^= true;\n'
        '                    self.mobile.ui.menu_direct_pointer = !self.mobile.ui.goy_in_game_mouse;\n'
        '                }',
        '                } else {\n'
        '                    self.mobile.ui.goy_in_game_mouse = false;\n'
        '                    self.mobile.ui.menu_direct_pointer = true;\n'
        '                }',
    )
    replace_exact(
        mc_rs,
        '    pub(super) fn android_sync_pointer(&mut self) {\n'
        '        self.mobile.ui.pointer_off = !self.mobile.controls.settings.virtual_mouse_enabled;\n'
        '        let in_menu = self.pad_in_menu();',
        '    pub(super) fn android_sync_pointer(&mut self) {\n'
        '        self.mobile.ui.pointer_off = !self.mobile.controls.settings.virtual_mouse_enabled;\n'
        '        let in_menu = self.pad_in_menu();\n'
        '        if !in_menu {\n'
        '            self.mobile.ui.goy_in_game_mouse = false;\n'
        '        }',
    )
    replace_exact(
        ctrl_ui_rs,
        '        if in_menu {\n'
        '            return true;\n'
        '        }\n'
        '        // Gameplay requires an explicit press too. Losing capture or hiding the HUD\n'
        '        // must never resurrect a menu cursor.\n'
        '        self.goy_in_game_mouse',
        '        if !in_menu {\n'
        '            self.goy_in_game_mouse = false;\n'
        '            return false;\n'
        '        }\n'
        '        true',
    )

    # 4. Ensure ha_launcher initializes fresh horizon-touch.json with default_goycontrol()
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

    # 4. Hide Starling's built-in touch controls & floating control hub when NEMESIS_DIRECT_GAME=1
    #    while ALWAYS rendering custom_buttons via ui::draw_goy_hud during gameplay & in-world menus!
    android_controls_rs = root / "crates/horizon-client-render/src/android_controls.rs"
    replace_exact(
        android_controls_rs,
        '    pub fn visible_for_state(&self, c: Control, in_menu: bool) -> bool {\n'
        '        if !self.visible(c) {\n'
        '            return false;\n'
        '        }',
        '    pub fn visible_for_state(&self, c: Control, in_menu: bool) -> bool {\n'
        '        if std::env::var_os("NEMESIS_DIRECT_GAME").is_some()\n'
        '            && !self.settings.custom_buttons.is_empty()\n'
        '        {\n'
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
        '            if self.title.is_none() {\n'
        '                ui::draw_goy_hud(\n'
        '                    tc,\n'
        '                    b,\n'
        '                    &self.gui.atlas,\n'
        '                    self.pad_in_menu(),\n'
        '                    self.mobile.ui.virtual_mouse,\n'
        '                );\n'
        '            }\n'
        '            if std::env::var_os("NEMESIS_DIRECT_GAME").is_none() {\n'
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


def patch_boot_splash(root: Path) -> None:
    boot_png = Path(__file__).resolve().parent / "boot_splash.png"
    if not boot_png.is_file():
        raise RuntimeError(f"Missing boot splash asset: {boot_png}")

    render_src = root / "crates/horizon-client-render/src"
    shutil.copy2(boot_png, render_src / "boot_splash.png")

    boot_splash_rs = render_src / "boot_splash.rs"
    boot_splash_rs.write_text(
        '//! Nemesis minimalist boot splash (`boot_splash.png`).\n\n'
        'pub const SPRITE: &str = "horizon/boot_splash";\n'
        'pub const BG_HEX: u32 = 0x0A0B0F;\n'
        'const PNG: &[u8] = include_bytes!("boot_splash.png");\n\n'
        'pub fn decoded() -> (u32, u32, Vec<u8>) {\n'
        '    crate::hud::decode_bytes(PNG).expect("Nemesis boot splash is valid PNG")\n'
        '}\n\n'
        '/// Half-resolution (2x2 box-filtered) splash for the runtime HUD atlas.\n'
        'pub fn image() -> std::iter::Once<(String, u32, u32, Vec<u8>)> {\n'
        '    let (w, h, rgba) = decoded();\n'
        '    let hw = (w / 2).max(1);\n'
        '    let hh = (h / 2).max(1);\n'
        '    let mut out = vec![0u8; (hw * hh * 4) as usize];\n'
        '    for y in 0..hh {\n'
        '        for x in 0..hw {\n'
        '            let mut acc = [0u32; 4];\n'
        '            for dy in 0..2 {\n'
        '                for dx in 0..2 {\n'
        '                    let sx = (x * 2 + dx).min(w - 1);\n'
        '                    let sy = (y * 2 + dy).min(h - 1);\n'
        '                    let i = ((sy * w + sx) * 4) as usize;\n'
        '                    for c in 0..4 {\n'
        '                        acc[c] += u32::from(rgba[i + c]);\n'
        '                    }\n'
        '                }\n'
        '            }\n'
        '            let o = ((y * hw + x) * 4) as usize;\n'
        '            for c in 0..4 {\n'
        '                out[o + c] = (acc[c] / 4) as u8;\n'
        '            }\n'
        '        }\n'
        '    }\n'
        '    std::iter::once((SPRITE.to_owned(), hw, hh, out))\n'
        '}\n'
    )

    lib_rs = render_src / "lib.rs"
    replace_exact(
        lib_rs,
        'pub mod mark_sprite;',
        'pub mod boot_splash;\npub mod mark_sprite;',
    )

    hud_rs = render_src / "hud.rs"
    replace_exact(
        hud_rs,
        '    pub fn boot() -> Self {\n'
        '        let (width, height) = (1024, 1024);\n'
        '        let text_rows = 512;\n'
        '        let glyph_top = text_rows + 4;\n'
        '        let mut pixels = vec![0u8; (width * height * 4) as usize];',
        '    pub fn boot() -> Self {\n'
        '        let (width, height) = (2048, 2048);\n'
        '        let text_rows = 512;\n'
        '        let glyph_top = text_rows + 4;\n'
        '        let glyph_rows = 508;\n'
        '        let splash_top = glyph_top + glyph_rows;\n'
        '        let mut pixels = vec![0u8; (width * height * 4) as usize];',
    )
    replace_exact(
        hud_rs,
        '        sprites.insert(\n'
        '            "horizon/ui-text".into(),\n'
        '            rect(0, 0, width, text_rows, width, text_rows),\n'
        '        );\n'
        '        let white = sprites["horizon/white"];\n'
        '        Self {\n'
        '            pictures: Default::default(),\n'
        '            revision: Self::next_revision(),\n'
        '            font: crate::font::Font::load(\n'
        '                &crate::resource_source::ResourceSource::default(),\n'
        '                &sprites,\n'
        '                &pixels,\n'
        '                (width, height),\n'
        '                (glyph_top, height - glyph_top),\n'
        '                white,\n'
        '            ),',
        '        sprites.insert(\n'
        '            "horizon/ui-text".into(),\n'
        '            rect(0, 0, 1024, text_rows, 1024, text_rows),\n'
        '        );\n'
        '        let (sw, sh, srgba) = crate::boot_splash::decoded();\n'
        '        let cw = sw.min(width);\n'
        '        let ch = sh.min(height - splash_top);\n'
        '        for row in 0..ch {\n'
        '            let src = (row * sw * 4) as usize;\n'
        '            let dst = ((splash_top + row) * width * 4) as usize;\n'
        '            pixels[dst..dst + (cw * 4) as usize].copy_from_slice(&srgba[src..src + (cw * 4) as usize]);\n'
        '        }\n'
        '        sprites.insert(\n'
        '            crate::boot_splash::SPRITE.into(),\n'
        '            rect(0, splash_top, cw, splash_top + ch, sw, sh),\n'
        '        );\n'
        '        let white = sprites["horizon/white"];\n'
        '        Self {\n'
        '            pictures: Default::default(),\n'
        '            revision: Self::next_revision(),\n'
        '            font: crate::font::Font::load(\n'
        '                &crate::resource_source::ResourceSource::default(),\n'
        '                &sprites,\n'
        '                &pixels,\n'
        '                (width, height),\n'
        '                (glyph_top, glyph_rows),\n'
        '                white,\n'
        '            ),',
    )
    replace_exact(
        hud_rs,
        '        for image in crate::pad_glyph::images().chain(crate::mark_sprite::image()) {',
        '        for image in crate::pad_glyph::images()\n'
        '            .chain(crate::mark_sprite::image())\n'
        '            .chain(crate::boot_splash::image())\n'
        '        {',
    )

    splash_fn = (
        '    batch.fill(\n'
        '        atlas,\n'
        '        0.0,\n'
        '        0.0,\n'
        '        batch.width,\n'
        '        batch.height,\n'
        '        color::hex(horizon_client_render::boot_splash::BG_HEX, 255),\n'
        '    );\n'
        '    if let Some(sprite) = atlas.sprites.get(horizon_client_render::boot_splash::SPRITE) {\n'
        '        let aspect = sprite.w as f32 / sprite.h.max(1) as f32;\n'
        '        let max_w = (batch.width * 0.72).max(160.0);\n'
        '        let max_h = (batch.height * 0.72).max(90.0);\n'
        '        let (draw_w, draw_h) = if max_w / max_h > aspect {\n'
        '            (max_h * aspect, max_h)\n'
        '        } else {\n'
        '            (max_w, max_w / aspect)\n'
        '        };\n'
        '        let x = ((batch.width - draw_w) * 0.5).round();\n'
        '        let y = ((batch.height - draw_h) * 0.5).round();\n'
        '        horizon_client_render::ui::blit_sprite(\n'
        '            batch,\n'
        '            atlas,\n'
        '            horizon_client_render::boot_splash::SPRITE,\n'
        '            x,\n'
        '            y,\n'
        '            draw_w,\n'
        '            draw_h,\n'
        '            u32::MAX,\n'
        '        );\n'
        '    }'
    )

    ui_theme_rs = root / "crates/horizon-client/src/ui_theme.rs"
    replace_exact(
        ui_theme_rs,
        'pub fn draw_boot(atlas: &HudAtlas, batch: &mut HudBatch, logs: &[String]) {\n'
        '    // Pure black under everything: the frame\'s panorama (the title artwork\n'
        '    // once the bundle is in) must not leak through.\n'
        '    batch.fill(\n'
        '        atlas,\n'
        '        0.0,\n'
        '        0.0,\n'
        '        batch.width,\n'
        '        batch.height,\n'
        '        color::hex(0x000000, 255),\n'
        '    );\n'
        '    wordmark(atlas, batch);\n'
        '    draw_boot_log(atlas, batch, logs);\n'
        '}',
        'pub fn draw_boot(atlas: &HudAtlas, batch: &mut HudBatch, _logs: &[String]) {\n'
        f'{splash_fn}\n'
        '}\n\n'
        '#[allow(dead_code)]',
    )
    replace_exact(
        ui_theme_rs,
        'pub fn draw_boot_log(atlas: &HudAtlas, batch: &mut HudBatch, logs: &[String]) {\n'
        '    if logs.is_empty() {\n'
        '        return;\n'
        '    }',
        'pub fn draw_boot_log(atlas: &HudAtlas, batch: &mut HudBatch, logs: &[String]) {\n'
        '    if true {\n'
        '        let _ = (atlas, batch, logs);\n'
        '        return;\n'
        '    }',
    )

    act_rs = root / "crates/horizon-client/src/android_control_theme.rs"
    replace_exact(
        act_rs,
        'pub fn draw_boot(atlas: &HudAtlas, batch: &mut HudBatch, logs: &[String]) {\n'
        '    // Pure black under everything: the frame\'s panorama (the title artwork\n'
        '    // once the bundle is in) must not leak through.\n'
        '    batch.fill(\n'
        '        atlas,\n'
        '        0.0,\n'
        '        0.0,\n'
        '        batch.width,\n'
        '        batch.height,\n'
        '        color::hex(0x000000, 255),\n'
        '    );\n'
        '    wordmark(atlas, batch);\n'
        '    draw_boot_log(atlas, batch, logs);\n'
        '}',
        'pub fn draw_boot(atlas: &HudAtlas, batch: &mut HudBatch, _logs: &[String]) {\n'
        f'{splash_fn}\n'
        '}\n\n'
        '#[allow(dead_code)]',
    )
    replace_exact(
        act_rs,
        'pub fn draw_boot_log(atlas: &HudAtlas, batch: &mut HudBatch, logs: &[String]) {\n'
        '    if logs.is_empty() {\n'
        '        return;\n'
        '    }',
        'pub fn draw_boot_log(atlas: &HudAtlas, batch: &mut HudBatch, logs: &[String]) {\n'
        '    if true {\n'
        '        let _ = (atlas, batch, logs);\n'
        '        return;\n'
        '    }',
    )


def patch_unified_horizon_ui(root: Path) -> None:
    render_src = root / "crates/horizon-client-render/src"
    client_src = root / "crates/horizon-client/src"

    ui_rs = render_src / "ui.rs"
    replace_exact(
        ui_rs,
        '/// Screen.renderMenuBackground: in a world the translucent dark texture,\n'
        '/// otherwise the dirt-like menu texture, tiled at 32 pixels.\n'
        '#[horizon_mod_api_macros::replaceable]\n'
        'pub fn menu_background(\n'
        '    batch: &mut HudBatch,\n'
        '    atlas: &HudAtlas,\n'
        '    x: f32,\n'
        '    y: f32,\n'
        '    w: f32,\n'
        '    h: f32,\n'
        '    in_world: bool,\n'
        ') {\n'
        '    let sprite = if in_world {\n'
        '        "gui/inworld_menu_background"\n'
        '    } else {\n'
        '        "gui/menu_background"\n'
        '    };\n'
        '    if atlas.sprites.contains_key(sprite) {\n'
        '        tiled(batch, atlas, sprite, x, y, w, h, 32.0, u32::MAX);\n'
        '    } else {\n'
        '        batch.fill(atlas, x, y, w, h, rgba(0, 0, 0, 160));\n'
        '    }\n'
        '}',
        'pub fn horizon_styled() -> bool {\n'
        '    crate::menu_style::get().settings.face != crate::menu_style::NEUTRAL.settings.face\n'
        '}\n\n'
        'fn is_primary_cta(label: &str) -> bool {\n'
        '    matches!(\n'
        '        label.trim(),\n'
        '        "Done"\n'
        '            | "Back"\n'
        '            | "Apply"\n'
        '            | "Save"\n'
        '            | "Create"\n'
        '            | "Create New World"\n'
        '            | "Play"\n'
        '            | "Play Selected World"\n'
        '            | "Sign in"\n'
        '            | "Add"\n'
        '            | "Catalog"\n'
        '            | "Compile"\n'
        '            | "Install"\n'
        '    )\n'
        '}\n\n'
        'pub fn draw_horizon_button_bg(\n'
        '    batch: &mut HudBatch,\n'
        '    atlas: &HudAtlas,\n'
        '    rect: [f32; 4],\n'
        '    active: bool,\n'
        '    hover: bool,\n'
        '    primary: bool,\n'
        ') {\n'
        '    let s = crate::menu_style::get().settings;\n'
        '    let bg = if !active {\n'
        '        crate::menu_style::hud_colour(s.page, 120)\n'
        '    } else if primary {\n'
        '        crate::menu_style::hud_colour(if hover { s.face_hover } else { s.face }, 255)\n'
        '    } else if hover {\n'
        '        crate::menu_style::hud_colour(s.ink, 38)\n'
        '    } else {\n'
        '        crate::menu_style::hud_colour(s.page, 180)\n'
        '    };\n'
        '    let ring = if !active {\n'
        '        crate::menu_style::hud_colour(s.ink, 16)\n'
        '    } else if hover {\n'
        '        crate::graphics_style::accent()\n'
        '    } else if primary {\n'
        '        crate::menu_style::hud_colour(s.ink, 45)\n'
        '    } else {\n'
        '        crate::graphics_style::edge()\n'
        '    };\n'
        '    crate::graphics_style::fill(batch, atlas, rect, bg);\n'
        '    crate::graphics_style::ring(batch, atlas, rect, ring);\n'
        '}\n\n'
        '/// Screen.renderMenuBackground: in a world the translucent dark texture,\n'
        '/// otherwise the dirt-like menu texture, tiled at 32 pixels.\n'
        '#[horizon_mod_api_macros::replaceable]\n'
        'pub fn menu_background(\n'
        '    batch: &mut HudBatch,\n'
        '    atlas: &HudAtlas,\n'
        '    x: f32,\n'
        '    y: f32,\n'
        '    w: f32,\n'
        '    h: f32,\n'
        '    in_world: bool,\n'
        ') {\n'
        '    if horizon_styled() {\n'
        '        let s = crate::menu_style::get().settings;\n'
        '        let alpha = if in_world { 155 } else { 196 };\n'
        '        batch.fill(atlas, x, y, w, h, crate::menu_style::hud_colour(s.page, alpha));\n'
        '        return;\n'
        '    }\n'
        '    let sprite = if in_world {\n'
        '        "gui/inworld_menu_background"\n'
        '    } else {\n'
        '        "gui/menu_background"\n'
        '    };\n'
        '    if atlas.sprites.contains_key(sprite) {\n'
        '        tiled(batch, atlas, sprite, x, y, w, h, 32.0, u32::MAX);\n'
        '    } else {\n'
        '        batch.fill(atlas, x, y, w, h, rgba(0, 0, 0, 160));\n'
        '    }\n'
        '}',
    )
    replace_exact(
        ui_rs,
        'pub fn separators(\n'
        '    batch: &mut HudBatch,\n'
        '    atlas: &HudAtlas,\n'
        '    header_bottom: f32,\n'
        '    footer_top: f32,\n'
        '    in_world: bool,\n'
        ') {\n'
        '    let (header, footer) = if in_world {',
        'pub fn separators(\n'
        '    batch: &mut HudBatch,\n'
        '    atlas: &HudAtlas,\n'
        '    header_bottom: f32,\n'
        '    footer_top: f32,\n'
        '    in_world: bool,\n'
        ') {\n'
        '    if horizon_styled() {\n'
        '        let rule = crate::graphics_style::head_rule();\n'
        '        let w = batch.width;\n'
        '        batch.fill(atlas, 0.0, header_bottom - 1.0, w, 1.0, rule);\n'
        '        batch.fill(atlas, 0.0, footer_top, w, 1.0, rule);\n'
        '        return;\n'
        '    }\n'
        '    let (header, footer) = if in_world {',
    )
    replace_exact(
        ui_rs,
        'pub fn list_background(\n'
        '    batch: &mut HudBatch,\n'
        '    atlas: &HudAtlas,\n'
        '    top: f32,\n'
        '    bottom: f32,\n'
        '    in_world: bool,\n'
        ') {\n'
        '    let sprite = if in_world {',
        'pub fn list_background(\n'
        '    batch: &mut HudBatch,\n'
        '    atlas: &HudAtlas,\n'
        '    top: f32,\n'
        '    bottom: f32,\n'
        '    in_world: bool,\n'
        ') {\n'
        '    if horizon_styled() {\n'
        '        let s = crate::menu_style::get().settings;\n'
        '        let alpha = if in_world { 90 } else { 118 };\n'
        '        batch.fill(atlas, 0.0, top, batch.width, bottom - top, crate::menu_style::hud_colour(s.page, alpha));\n'
        '        return;\n'
        '    }\n'
        '    let sprite = if in_world {',
    )
    replace_exact(
        ui_rs,
        '    let sprite = button_take(sprite, x.round() as i32, y.round() as i32);\n'
        '    nine_slice(batch, atlas, &sprite, x, y, w, h, u32::MAX);',
        '    let sprite = button_take(sprite, x.round() as i32, y.round() as i32);\n'
        '    if horizon_styled() {\n'
        '        draw_horizon_button_bg(batch, atlas, [x, y, w, h], active, hover || focused, is_primary_cta(&plain));\n'
        '    } else {\n'
        '        nine_slice(batch, atlas, &sprite, x, y, w, h, u32::MAX);\n'
        '    }',
    )
    replace_exact(
        ui_rs,
        '    let (track, handle) = slider_sprites_ext(hover, active, focused, can_change_value, dragging);\n'
        '    nine_slice(batch, atlas, track, x, y, w, 20.0, u32::MAX);\n'
        '    nine_slice(\n'
        '        batch,\n'
        '        atlas,\n'
        '        handle,\n'
        '        x + (value.clamp(0.0, 1.0) * (w - 8.0)).floor(),\n'
        '        y,\n'
        '        8.0,\n'
        '        20.0,\n'
        '        u32::MAX,\n'
        '    );',
        '    let (track, handle) = slider_sprites_ext(hover, active, focused, can_change_value, dragging);\n'
        '    if horizon_styled() {\n'
        '        let v = value.clamp(0.0, 1.0);\n'
        '        let s = crate::menu_style::get().settings;\n'
        '        crate::graphics_style::well(batch, atlas, [x, y, w, 20.0]);\n'
        '        let fill_w = (v * (w - 2.0)).max(0.0);\n'
        '        if fill_w > 0.5 {\n'
        '            batch.fill(\n'
        '                atlas,\n'
        '                x + 1.0,\n'
        '                y + 1.0,\n'
        '                fill_w,\n'
        '                18.0,\n'
        '                crate::menu_style::hud_colour(s.accent, if active { 115 } else { 45 }),\n'
        '            );\n'
        '        }\n'
        '        let ring = if !active {\n'
        '            crate::menu_style::hud_colour(s.ink, 16)\n'
        '        } else if hover || focused || dragging {\n'
        '            crate::graphics_style::accent()\n'
        '        } else {\n'
        '            crate::graphics_style::edge()\n'
        '        };\n'
        '        crate::graphics_style::ring(batch, atlas, [x, y, w, 20.0], ring);\n'
        '        let hx = x + (v * (w - 6.0)).floor() + 1.0;\n'
        '        batch.fill(\n'
        '            atlas,\n'
        '            hx,\n'
        '            y + 2.0,\n'
        '            4.0,\n'
        '            16.0,\n'
        '            if active { crate::graphics_style::accent() } else { crate::menu_style::hud_colour(s.ink, 90) },\n'
        '        );\n'
        '    } else {\n'
        '        nine_slice(batch, atlas, track, x, y, w, 20.0, u32::MAX);\n'
        '        nine_slice(\n'
        '            batch,\n'
        '            atlas,\n'
        '            handle,\n'
        '            x + (value.clamp(0.0, 1.0) * (w - 8.0)).floor(),\n'
        '            y,\n'
        '            8.0,\n'
        '            20.0,\n'
        '            u32::MAX,\n'
        '        );\n'
        '    }',
    )
    replace_exact(
        ui_rs,
        'pub fn scrollbar_sprites(\n'
        '    batch: &mut HudBatch,\n'
        '    atlas: &HudAtlas,\n'
        '    x: f32,\n'
        '    top: f32,\n'
        '    bottom: f32,\n'
        '    content: f32,\n'
        '    scroll: f32,\n'
        ') {\n'
        '    let Some((y, bar)) = scrollbar_thumb(top, bottom, content, scroll) else {\n'
        '        return;\n'
        '    };\n'
        '    let height = bottom - top;',
        'pub fn scrollbar_sprites(\n'
        '    batch: &mut HudBatch,\n'
        '    atlas: &HudAtlas,\n'
        '    x: f32,\n'
        '    top: f32,\n'
        '    bottom: f32,\n'
        '    content: f32,\n'
        '    scroll: f32,\n'
        ') {\n'
        '    let Some((y, bar)) = scrollbar_thumb(top, bottom, content, scroll) else {\n'
        '        return;\n'
        '    };\n'
        '    let height = bottom - top;\n'
        '    if horizon_styled() {\n'
        '        crate::graphics_style::scroller(batch, atlas, [x, top, 4.0, height], [x, y, 4.0, bar]);\n'
        '        return;\n'
        '    }',
    )
    replace_exact(
        ui_rs,
        '        if self.bordered {\n'
        '            let sprite = skin.unwrap_or(if self.focused {\n'
        '                "gui/sprites/widget/text_field_highlighted"\n'
        '            } else {\n'
        '                "gui/sprites/widget/text_field"\n'
        '            });\n'
        '            nine_slice(\n'
        '                batch,\n'
        '                atlas,\n'
        '                sprite,\n'
        '                self.x,\n'
        '                self.y,\n'
        '                self.width,\n'
        '                self.height,\n'
        '                u32::MAX,\n'
        '            );\n'
        '        }',
        '        if self.bordered {\n'
        '            if horizon_styled() {\n'
        '                let rect = [self.x, self.y, self.width, self.height];\n'
        '                crate::graphics_style::well(batch, atlas, rect);\n'
        '                crate::graphics_style::ring(\n'
        '                    batch,\n'
        '                    atlas,\n'
        '                    rect,\n'
        '                    if self.focused {\n'
        '                        crate::graphics_style::accent()\n'
        '                    } else {\n'
        '                        crate::graphics_style::edge()\n'
        '                    },\n'
        '                );\n'
        '            } else {\n'
        '                let sprite = skin.unwrap_or(if self.focused {\n'
        '                    "gui/sprites/widget/text_field_highlighted"\n'
        '                } else {\n'
        '                    "gui/sprites/widget/text_field"\n'
        '                });\n'
        '                nine_slice(\n'
        '                    batch,\n'
        '                    atlas,\n'
        '                    sprite,\n'
        '                    self.x,\n'
        '                    self.y,\n'
        '                    self.width,\n'
        '                    self.height,\n'
        '                    u32::MAX,\n'
        '                );\n'
        '            }\n'
        '        }',
    )

    sd_rs = render_src / "screen_draw.rs"
    replace_exact(
        sd_rs,
        '                sprite,\n'
        '                x,\n'
        '                y,\n'
        '                w,\n'
        '                h,\n'
        '                color,\n'
        '            } => crate::ui::nine_slice(\n'
        '                batch,\n'
        '                atlas,\n'
        '                &format!("gui/sprites/{sprite}"),\n'
        '                *x as f32,\n'
        '                *y as f32,\n'
        '                *w as f32,\n'
        '                *h as f32,\n'
        '                crate::hud_layout::abgr(*color as u32),\n'
        '            ),',
        '                sprite,\n'
        '                x,\n'
        '                y,\n'
        '                w,\n'
        '                h,\n'
        '                color,\n'
        '            } => {\n'
        '                if crate::ui::horizon_styled() {\n'
        '                    let rect = [*x as f32, *y as f32, *w as f32, *h as f32];\n'
        '                    let name = sprite.rsplit(\'/\').next().unwrap_or(sprite.as_str());\n'
        '                    match name {\n'
        '                        "button" | "button_highlighted" | "button_disabled" => {\n'
        '                            crate::ui::draw_horizon_button_bg(\n'
        '                                batch,\n'
        '                                atlas,\n'
        '                                rect,\n'
        '                                name != "button_disabled",\n'
        '                                name == "button_highlighted",\n'
        '                                false,\n'
        '                            );\n'
        '                            continue;\n'
        '                        }\n'
        '                        "text_field" | "text_field_highlighted" => {\n'
        '                            crate::graphics_style::well(batch, atlas, rect);\n'
        '                            crate::graphics_style::ring(\n'
        '                                batch,\n'
        '                                atlas,\n'
        '                                rect,\n'
        '                                if name == "text_field_highlighted" {\n'
        '                                    crate::graphics_style::accent()\n'
        '                                } else {\n'
        '                                    crate::graphics_style::edge()\n'
        '                                },\n'
        '                            );\n'
        '                            continue;\n'
        '                        }\n'
        '                        "scroller_background" => {\n'
        '                            crate::graphics_style::fill(batch, atlas, rect, crate::graphics_style::head_rule());\n'
        '                            continue;\n'
        '                        }\n'
        '                        "scroller" => {\n'
        '                            crate::graphics_style::fill(batch, atlas, rect, crate::graphics_style::accent());\n'
        '                            continue;\n'
        '                        }\n'
        '                        _ => {}\n'
        '                    }\n'
        '                }\n'
        '                crate::ui::nine_slice(\n'
        '                    batch,\n'
        '                    atlas,\n'
        '                    &format!("gui/sprites/{sprite}"),\n'
        '                    *x as f32,\n'
        '                    *y as f32,\n'
        '                    *w as f32,\n'
        '                    *h as f32,\n'
        '                    crate::hud_layout::abgr(*color as u32),\n'
        '                );\n'
        '            }',
    )
    replace_exact(
        sd_rs,
        '                let color = crate::hud_layout::abgr(*color as u32);\n'
        '                if src[0] == tex[0] && src[1] == tex[1]',
        '                let color = crate::hud_layout::abgr(*color as u32);\n'
        '                if crate::ui::horizon_styled() {\n'
        '                    if texture.ends_with("menu_list_background.png") {\n'
        '                        crate::graphics_style::panel(batch, atlas, [*x as f32, *y as f32, *w as f32, *h as f32]);\n'
        '                        continue;\n'
        '                    }\n'
        '                    if texture.ends_with("header_separator.png") || texture.ends_with("footer_separator.png") {\n'
        '                        batch.fill(\n'
        '                            atlas,\n'
        '                            *x as f32,\n'
        '                            *y as f32,\n'
        '                            *w as f32,\n'
        '                            1.0,\n'
        '                            crate::graphics_style::head_rule(),\n'
        '                        );\n'
        '                        continue;\n'
        '                    }\n'
        '                }\n'
        '                if src[0] == tex[0] && src[1] == tex[1]',
    )

    opt_draw_rs = render_src / "options_ui/draw.rs"
    replace_exact(
        opt_draw_rs,
        '            let layout = self.built_layout(s, w, h);\n'
        '            let (_, top, bottom, _) = layout.parts();\n'
        '            self.size = (w, h);\n'
        '            ui::menu_background(batch, atlas, 0.0, 0.0, w, h, in_world);\n'
        '            if bottom > top {\n'
        '                ui::list_background(batch, atlas, top, bottom, in_world);\n'
        '            }\n'
        '            FrameDraw::Standard(layout)',
        '            let layout = self.built_layout(s, w, h);\n'
        '            let (_, top, bottom, _) = layout.parts();\n'
        '            self.size = (w, h);\n'
        '            ui::menu_background(batch, atlas, 0.0, 0.0, w, h, in_world);\n'
        '            if bottom > top {\n'
        '                ui::list_background(batch, atlas, top, bottom, in_world);\n'
        '                if ui::horizon_styled() {\n'
        '                    let card_w = (w - 28.0).min(460.0).max(260.0);\n'
        '                    let card_x = ((w - card_w) * 0.5).floor();\n'
        '                    crate::graphics_style::panel(\n'
        '                        batch,\n'
        '                        atlas,\n'
        '                        [card_x, (top - 2.0).max(0.0), card_w, (bottom - top) + 4.0],\n'
        '                    );\n'
        '                }\n'
        '            }\n'
        '            FrameDraw::Standard(layout)',
    )
    replace_exact(
        opt_draw_rs,
        '                    if *selected || is_focused {\n'
        '                        batch.fill(atlas, wd.x, wd.y, wd.w, wd.h, u32::MAX);\n'
        '                        batch.fill(\n'
        '                            atlas,\n'
        '                            wd.x + 1.0,\n'
        '                            wd.y + 1.0,\n'
        '                            wd.w - 2.0,\n'
        '                            wd.h - 2.0,\n'
        '                            rgba(0, 0, 0, 255),\n'
        '                        );\n'
        '                    }',
        '                    if *selected || is_focused {\n'
        '                        if ui::horizon_styled() {\n'
        '                            crate::graphics_style::fill(batch, atlas, [wd.x, wd.y, wd.w, wd.h], crate::graphics_style::open());\n'
        '                            crate::graphics_style::ring(\n'
        '                                batch,\n'
        '                                atlas,\n'
        '                                [wd.x, wd.y, wd.w, wd.h],\n'
        '                                crate::graphics_style::accent(),\n'
        '                            );\n'
        '                        } else {\n'
        '                            batch.fill(atlas, wd.x, wd.y, wd.w, wd.h, u32::MAX);\n'
        '                            batch.fill(\n'
        '                                atlas,\n'
        '                                wd.x + 1.0,\n'
        '                                wd.y + 1.0,\n'
        '                                wd.w - 2.0,\n'
        '                                wd.h - 2.0,\n'
        '                                rgba(0, 0, 0, 255),\n'
        '                            );\n'
        '                        }\n'
        '                    }',
    )
    replace_exact(
        opt_draw_rs,
        '            batch.fill(atlas, x, y, width, 3.0, 0xFF55_5555);\n'
        '            batch.fill(\n'
        '                atlas,\n'
        '                x + position * (width - segment),\n'
        '                y,\n'
        '                segment,\n'
        '                3.0,\n'
        '                u32::MAX,\n'
        '            );',
        '            if ui::horizon_styled() {\n'
        '                crate::graphics_style::well(batch, atlas, [x, y, width, 3.0]);\n'
        '                batch.fill(atlas, x + position * (width - segment), y, segment, 3.0, crate::graphics_style::accent());\n'
        '            } else {\n'
        '                batch.fill(atlas, x, y, width, 3.0, 0xFF55_5555);\n'
        '                batch.fill(\n'
        '                    atlas,\n'
        '                    x + position * (width - segment),\n'
        '                    y,\n'
        '                    segment,\n'
        '                    3.0,\n'
        '                    u32::MAX,\n'
        '                );\n'
        '            }',
    )
    replace_exact(
        opt_draw_rs,
        '        if let Some([left, top, right, bottom]) = self.wardrobe_preview_rect(w, h) {\n'
        '            batch.fill(atlas, left, top, right - left, bottom - top, 0xFF55_5555);\n'
        '            batch.fill(\n'
        '                atlas,\n'
        '                left + 1.0,\n'
        '                top + 1.0,\n'
        '                right - left - 2.0,\n'
        '                bottom - top - 2.0,\n'
        '                0xFF16_1616,\n'
        '            );\n'
        '        }',
        '        if let Some([left, top, right, bottom]) = self.wardrobe_preview_rect(w, h) {\n'
        '            if ui::horizon_styled() {\n'
        '                let rect = [left, top, right - left, bottom - top];\n'
        '                crate::graphics_style::well(batch, atlas, rect);\n'
        '                crate::graphics_style::ring(batch, atlas, rect, crate::graphics_style::edge());\n'
        '            } else {\n'
        '                batch.fill(atlas, left, top, right - left, bottom - top, 0xFF55_5555);\n'
        '                batch.fill(\n'
        '                    atlas,\n'
        '                    left + 1.0,\n'
        '                    top + 1.0,\n'
        '                    right - left - 2.0,\n'
        '                    bottom - top - 2.0,\n'
        '                    0xFF16_1616,\n'
        '                );\n'
        '            }\n'
        '        }',
    )

    title_draw_rs = client_src / "title/draw.rs"
    replace_exact(
        title_draw_rs,
        '            crate::ui::nine_slice(batch, atlas, sprite, b.x, b.y, b.w, 20.0, u32::MAX);',
        '            if crate::ui::horizon_styled() {\n'
        '                let primary = b.id == 1;\n'
        '                crate::ui::draw_horizon_button_bg(batch, atlas, [b.x, b.y, b.w, 20.0], b.enabled, hover, primary);\n'
        '            } else {\n'
        '                crate::ui::nine_slice(batch, atlas, sprite, b.x, b.y, b.w, 20.0, u32::MAX);\n'
        '            }',
    )

    title_acc_rs = client_src / "title/account.rs"
    replace_exact(
        title_acc_rs,
        '        let (w, h) = (batch.width.ceil(), batch.height.ceil());\n'
        '        crate::ui::menu_background(batch, atlas, 0.0, 0.0, w, h, false);\n'
        '        centered(atlas, batch, &tr("title"), 20.0, u32::MAX);',
        '        let (w, h) = (batch.width.ceil(), batch.height.ceil());\n'
        '        crate::ui::menu_background(batch, atlas, 0.0, 0.0, w, h, false);\n'
        '        if crate::ui::horizon_styled() {\n'
        '            let card_w = (w - 28.0).min(340.0).max(240.0);\n'
        '            let card_x = ((w - card_w) * 0.5).floor();\n'
        '            crate::graphics_style::panel(batch, atlas, [card_x, 12.0, card_w, (h - 24.0).max(160.0)]);\n'
        '            let title = tr("title");\n'
        '            let tw = atlas.font.width(&title);\n'
        '            batch.fill(atlas, ((w - tw) * 0.5).floor() - 11.0, 21.0, 6.0, 6.0, crate::graphics_style::accent());\n'
        '        }\n'
        '        centered(atlas, batch, &tr("title"), 20.0, u32::MAX);',
    )

    catalog_rs = client_src / "game/starling/mod_catalog.rs"
    replace_exact(
        catalog_rs,
        '        let mut drawn = Vec::new();\n'
        '        ui.fill(0.0, 0.0, w, h, color::bg());\n'
        '        draw_list(&mut ui, card, &shared, edge, &mut drawn);\n'
        '        // The rows go under these two.\n'
        '        ui.fill(0.0, 0.0, w, HEAD_H, color::bg());\n'
        '        ui.fill(0.0, h - FOOT_H, w, FOOT_H, color::bg());',
        '        let mut drawn = Vec::new();\n'
        '        let glass = color::hex(0x0F0D17, 224);\n'
        '        let bar = color::hex(0x0F0D17, 240);\n'
        '        ui.fill(0.0, 0.0, w, h, glass);\n'
        '        draw_list(&mut ui, card, &shared, edge, &mut drawn);\n'
        '        // The rows go under these two.\n'
        '        ui.fill(0.0, 0.0, w, HEAD_H, bar);\n'
        '        ui.fill(0.0, h - FOOT_H, w, FOOT_H, bar);\n'
        '        ui.fill(0.0, HEAD_H - 1.0, w, 1.0, color::hex(0xECEDF3, 31));\n'
        '        ui.fill(0.0, h - FOOT_H, w, 1.0, color::hex(0xECEDF3, 31));',
    )
    replace_exact(
        catalog_rs,
        '        let row = ROW_H - ROW_GAP;\n'
        '        ui.rounded(MARGIN, y, row_w, row, 12.0, color::raised());',
        '        let row = ROW_H - ROW_GAP;\n'
        '        ui.fill(MARGIN, y, row_w, row, color::hex(0xECEDF3, 12));\n'
        '        ui.fill(MARGIN, y, row_w, 1.0, color::hex(0xECEDF3, 24));\n'
        '        ui.fill(MARGIN, y + row - 1.0, row_w, 1.0, color::hex(0xECEDF3, 24));',
    )
    replace_exact(
        catalog_rs,
        'fn plate(ui: &mut Ui<\'_>, rect: [f32; 4], text: &str, lit: bool) {\n'
        '    let (fill, ink) = if lit {\n'
        '        (color::ACCENT, color::ON_ACCENT)\n'
        '    } else {\n'
        '        (color::raised(), color::text())\n'
        '    };\n'
        '    ui.rounded(rect[0], rect[1], rect[2], rect[3], 10.0, fill);\n'
        '    label(ui, rect, ink, text);\n'
        '}',
        'fn plate(ui: &mut Ui<\'_>, rect: [f32; 4], text: &str, lit: bool) {\n'
        '    let bg = if lit {\n'
        '        color::hex(0x5B3FD6, 255)\n'
        '    } else {\n'
        '        color::hex(0xECEDF3, 18)\n'
        '    };\n'
        '    let border = if lit {\n'
        '        color::hex(0x9A86FF, 255)\n'
        '    } else {\n'
        '        color::hex(0xECEDF3, 32)\n'
        '    };\n'
        '    ui.fill(rect[0], rect[1], rect[2], rect[3], bg);\n'
        '    ui.fill(rect[0], rect[1], rect[2], 1.0, border);\n'
        '    ui.fill(rect[0], rect[1] + rect[3] - 1.0, rect[2], 1.0, border);\n'
        '    ui.fill(rect[0], rect[1], 1.0, rect[3], border);\n'
        '    ui.fill(rect[0] + rect[2] - 1.0, rect[1], 1.0, rect[3], border);\n'
        '    label(ui, rect, color::text(), text);\n'
        '}',
    )


def patch_accounts_sync(root: Path) -> None:
    sa_lib = root / "crates/starling-account/src/lib.rs"
    replace_exact(
        sa_lib,
        '/// The selected account with a token good for playing, renewed (and saved) if needed: what the\n'
        '/// game asks for when it starts, and again before joining a server.',
        '/// Imports or updates a synced online profile from Nemesis Launcher (`nemesis-accounts-sync.json`).\n'
        '#[allow(clippy::too_many_arguments)]\n'
        'pub fn import_synced_account(\n'
        '    dir: &Path,\n'
        '    store: &dyn SecretStore,\n'
        '    provider: Provider,\n'
        '    uuid: &str,\n'
        '    name: &str,\n'
        '    access_token: &str,\n'
        '    refresh_token: &str,\n'
        '    expires_at: u64,\n'
        '    xuid: Option<String>,\n'
        '    select: bool,\n'
        ') -> Result<(), String> {\n'
        '    let _lock = account_lock();\n'
        '    let mut list = Accounts::load(dir);\n'
        '    let prev_selected = list.selected.clone();\n'
        '    let prev_offline_selected = list.offline_selected.clone();\n'
        '    let undashed = uuid.replace(\'-\', "").to_lowercase();\n'
        '    let tmp_key = match provider {\n'
        '        Provider::Microsoft => undashed.clone(),\n'
        '        Provider::Ely => format!("ely{undashed}"),\n'
        '    };\n'
        '    let existing = list.accounts.iter().find(|a| a.key() == tmp_key).cloned();\n'
        '    let account = Account {\n'
        '        provider,\n'
        '        uuid: undashed,\n'
        '        name: name.to_owned(),\n'
        '        skin: existing.as_ref().and_then(|a| a.skin.clone()),\n'
        '        cape: existing.as_ref().and_then(|a| a.cape.clone()),\n'
        '    };\n'
        '    let secrets = Secrets {\n'
        '        provider,\n'
        '        refresh_token: refresh_token.to_owned(),\n'
        '        minecraft_token: access_token.to_owned(),\n'
        '        minecraft_expires_at: expires_at,\n'
        '        xuid,\n'
        '    };\n'
        '    list.add(store, account, &secrets)?;\n'
        '    if !select {\n'
        '        list.selected = prev_selected;\n'
        '        list.offline_selected = prev_offline_selected;\n'
        '    }\n'
        '    list.save(dir)\n'
        '}\n\n'
        '/// Imports an offline profile from Nemesis Launcher (`nemesis-accounts-sync.json`).\n'
        'pub fn import_synced_offline(dir: &Path, name: &str, select: bool) -> Result<(), String> {\n'
        '    let name = name.trim();\n'
        '    if !valid_offline_name(name) {\n'
        '        return Ok(());\n'
        '    }\n'
        '    let _lock = account_lock();\n'
        '    let mut list = Accounts::load(dir);\n'
        '    if !list.offline.iter().any(|n| n == name) {\n'
        '        list.offline.push(name.to_owned());\n'
        '    }\n'
        '    if select {\n'
        '        list.offline_selected = Some(name.to_owned());\n'
        '        list.selected = None;\n'
        '    }\n'
        '    list.save(dir)\n'
        '}\n\n'
        '/// The selected account with a token good for playing, renewed (and saved) if needed: what the\n'
        '/// game asks for when it starts, and again before joining a server.',
    )

    acc_rs = root / "crates/horizon-client/src/accounts.rs"
    replace_exact(
        acc_rs,
        '/// Saved profiles, including offline names; metadata only, never credentials.\n'
        'pub fn profiles() -> starling_account::Accounts {\n'
        '    shared()\n'
        '        .profiles\n'
        '        .get_or_insert_with(|| starling_account::Accounts::load(&dir()))\n'
        '        .clone()\n'
        '}',
        '/// Imports `nemesis-accounts-sync.json` written by Nemesis Launcher into SealedStore.\n'
        'pub fn sync_from_launcher() {\n'
        '    use std::sync::atomic::AtomicU64;\n'
        '    static LAST_SYNC_MS: AtomicU64 = AtomicU64::new(0);\n'
        '    let candidates = [\n'
        '        crate::logging::private_home().join("nemesis-accounts-sync.json"),\n'
        '        crate::logging::private_home().join("starling").join("nemesis-accounts-sync.json"),\n'
        '        crate::logging::game_home().join("nemesis-accounts-sync.json"),\n'
        '    ];\n'
        '    let Some(raw) = candidates.iter().find_map(|p| std::fs::read_to_string(p).ok()) else {\n'
        '        return;\n'
        '    };\n'
        '    let Ok(json) = serde_json::from_str::<serde_json::Value>(&raw) else {\n'
        '        return;\n'
        '    };\n'
        '    let stamp = json.get("updated_at_ms").and_then(|v| v.as_u64()).unwrap_or(1);\n'
        '    let prev = LAST_SYNC_MS.load(Ordering::Relaxed);\n'
        '    if stamp <= prev {\n'
        '        return;\n'
        '    }\n'
        '    let sel_type = json.get("selected_type").and_then(|v| v.as_str()).unwrap_or("");\n'
        '    let sel_key = json\n'
        '        .get("selected_key")\n'
        '        .and_then(|v| v.as_str())\n'
        '        .unwrap_or("")\n'
        '        .replace(\':\', "");\n'
        '    let st = store();\n'
        '    let acc_dir = dir();\n'
        '    if let Some(arr) = json.get("accounts").and_then(|v| v.as_array()) {\n'
        '        for item in arr {\n'
        '            let Some(name) = item.get("name").and_then(|v| v.as_str()) else { continue };\n'
        '            let uuid = item.get("uuid").and_then(|v| v.as_str()).unwrap_or("").replace(\'-\', "").to_lowercase();\n'
        '            let access = item.get("access_token").and_then(|v| v.as_str()).unwrap_or("");\n'
        '            let refresh = item.get("refresh_token").and_then(|v| v.as_str()).unwrap_or("");\n'
        '            let expires_at = item.get("expires_at").and_then(|v| v.as_u64()).unwrap_or(0);\n'
        '            let xuid = item.get("xuid").and_then(|v| v.as_str()).map(str::to_owned);\n'
        '            let is_ely = item.get("provider").and_then(|v| v.as_str()) == Some("ely");\n'
        '            let provider = if is_ely { Provider::Ely } else { Provider::Microsoft };\n'
        '            let key = if is_ely { format!("ely{uuid}") } else { uuid.clone() };\n'
        '            let select = sel_type != "offline" && !sel_key.is_empty() && sel_key == key;\n'
        '            let _ = starling_account::import_synced_account(\n'
        '                &acc_dir, st.as_ref(), provider, &uuid, name, access, refresh, expires_at, xuid, select,\n'
        '            );\n'
        '        }\n'
        '    }\n'
        '    if let Some(arr) = json.get("offline").and_then(|v| v.as_array()) {\n'
        '        for item in arr {\n'
        '            let Some(name) = item.as_str() else { continue };\n'
        '            let select = sel_type == "offline" && sel_key == name;\n'
        '            let _ = starling_account::import_synced_offline(&acc_dir, name, select);\n'
        '        }\n'
        '    }\n'
        '    LAST_SYNC_MS.store(stamp, Ordering::Relaxed);\n'
        '    shared().profiles = Some(starling_account::Accounts::load(&acc_dir));\n'
        '}\n\n'
        '/// Saved profiles, including offline names; metadata only, never credentials.\n'
        'pub fn profiles() -> starling_account::Accounts {\n'
        '    sync_from_launcher();\n'
        '    shared()\n'
        '        .profiles\n'
        '        .get_or_insert_with(|| starling_account::Accounts::load(&dir()))\n'
        '        .clone()\n'
        '}',
    )
    replace_exact(
        acc_rs,
        'pub fn resume() {\n'
        '    if profiles().player().is_none() {\n'
        '        return;\n'
        '    }',
        'pub fn resume() {\n'
        '    sync_from_launcher();\n'
        '    if profiles().player().is_none() {\n'
        '        return;\n'
        '    }',
    )


def patch_starling_catalog(root: Path) -> None:
    horizon_rs = root / "launcher/src/browser/horizon.rs"
    replace_exact(
        horizon_rs,
        '    let text = if at.starts_with("https://") {\n'
        '        let response = download::agent(&at).get(&at).call().map_err(|e| match e {\n'
        '            ureq::Error::Status(code, _) => format!("The mod registry answered {code}."),\n'
        '            ureq::Error::Transport(t) => format!("The mod registry can\'t be reached: {t}"),\n'
        '        })?;\n'
        '        let mut text = String::new();\n'
        '        response\n'
        '            .into_reader()\n'
        '            .take(MAX_INDEX)\n'
        '            .read_to_string(&mut text)\n'
        '            .map_err(|e| e.to_string())?;\n'
        '        text',
        '    let text = if at.starts_with("https://") {\n'
        '        let candidates = if at == INDEX_URL {\n'
        '            vec![INDEX_URL, "https://playhorizon.dev/api/mods/index.json"]\n'
        '        } else {\n'
        '            vec![at.as_str()]\n'
        '        };\n'
        '        let mut fetched = None;\n'
        '        let mut last_err = String::new();\n'
        '        for url in candidates {\n'
        '            match download::agent(url).get(url).call() {\n'
        '                Ok(response) => {\n'
        '                    let mut body = String::new();\n'
        '                    if response.into_reader().take(MAX_INDEX).read_to_string(&mut body).is_ok() && !body.is_empty() {\n'
        '                        fetched = Some(body);\n'
        '                        break;\n'
        '                    }\n'
        '                }\n'
        '                Err(ureq::Error::Status(code, _)) => last_err = format!("The mod registry answered {code}."),\n'
        '                Err(ureq::Error::Transport(t)) => last_err = format!("The mod registry can\'t be reached: {t}"),\n'
        '            }\n'
        '        }\n'
        '        fetched.ok_or_else(|| if last_err.is_empty() { "The mod registry could not be reached.".into() } else { last_err })?',
    )

    cat_lib = root / "crates/starling-catalog/src/lib.rs"
    replace_exact(
        cat_lib,
        '        Shelf::Mods => {\n'
        '            // Left out first, then paged: a page that lost all its rows would look like the end.\n'
        '            let mut query = Query::new(text, Kind::Mod);\n'
        '            query.limit = usize::MAX;\n'
        '            Ok(Registry\n'
        '                .search(&query)?\n'
        '                .into_iter()\n'
        '                .filter(|p| p.support().installable())\n'
        '                .filter(|p| NATIVE_MODS_BUILD || !is_native_mod(p))\n'
        '                .filter(|p| !hidden_native_mod(p))\n'
        '                .skip(offset)\n'
        '                .take(limit)\n'
        '                .collect())\n'
        '        }',
        '        Shelf::Mods => {\n'
        '            // Strictly Starling\'s own Horizon/Rust mod registry (no Modrinth/CurseForge mixing).\n'
        '            let mut query = Query::new(text, Kind::Mod);\n'
        '            query.limit = usize::MAX;\n'
        '            Ok(Registry\n'
        '                .search(&query)?\n'
        '                .into_iter()\n'
        '                .filter(|p| p.support().installable())\n'
        '                .filter(|p| NATIVE_MODS_BUILD || !is_native_mod(p))\n'
        '                .filter(|p| !hidden_native_mod(p))\n'
        '                .skip(offset)\n'
        '                .take(limit)\n'
        '                .collect())\n'
        '        }',
    )


def patch_wavy_capes_and_elyby_cape(root: Path) -> None:
    # 1. Sync in-launcher equipped cape (`nemesis-cape.png`) cleanly into Starling's wardrobe
    #    for Ely.by, Offline, and Microsoft accounts without forcing an external browser.
    wardrobe_rs = root / "crates/horizon-client/src/game/starling/own_skin/wardrobe.rs"
    replace_exact(
        wardrobe_rs,
        '        let choice = CapeChoice::load(&Self::player_dir(), key.as_deref()).unwrap_or_default();\n'
        '        let image = Self::cape_image(&choice).ok().flatten();',
        '        let mut choice = CapeChoice::load(&Self::player_dir(), key.as_deref()).unwrap_or_default();\n'
        '        if matches!(choice, CapeChoice::Account)\n'
        '            && Self::player_dir().join("nemesis-cape.png").is_file()\n'
        '        {\n'
        '            choice = CapeChoice::Local("nemesis-cape".to_string());\n'
        '        }\n'
        '        let image = Self::cape_image(&choice).ok().flatten();',
    )
    replace_exact(
        wardrobe_rs,
        '    fn cape_image(choice: &CapeChoice) -> Result<Option<Vec<u8>>, String> {\n'
        '        let CapeChoice::Local(id) = choice else {\n'
        '            return Ok(None);\n'
        '        };\n'
        '        let path = Library::image(&Self::wardrobe_root(), id)?;\n'
        '        Self::decode_cape(&path).map(Some)\n'
        '    }',
        '    fn cape_image(choice: &CapeChoice) -> Result<Option<Vec<u8>>, String> {\n'
        '        let CapeChoice::Local(id) = choice else {\n'
        '            return Ok(None);\n'
        '        };\n'
        '        let launcher_cape = Self::player_dir().join("nemesis-cape.png");\n'
        '        if id == "nemesis-cape" && launcher_cape.is_file() {\n'
        '            return Self::decode_cape(&launcher_cape).map(Some);\n'
        '        }\n'
        '        let path = Library::image(&Self::wardrobe_root(), id)?;\n'
        '        Self::decode_cape(&path).map(Some)\n'
        '    }',
    )

    # 2. Built-in 16-slice Wavy Cape physics mod in mobs/render.rs + config flag synced from launcher.
    render_rs = root / "crates/horizon-client/src/mobs/render.rs"
    replace_exact(
        render_rs,
        '#[allow(clippy::too_many_arguments)]\n'
        'pub fn cape(\n'
        '    m: &Mob,\n'
        '    alpha: f32,\n'
        '    base: glam::Mat4,\n'
        '    uv: [f32; 4],\n'
        '    light: u32,\n'
        '    data: &MobData,\n'
        '    out: &mut Vec<Vertex>,\n'
        ') {',
        'pub static WAVY_CAPES_ENABLED: std::sync::atomic::AtomicBool =\n'
        '    std::sync::atomic::AtomicBool::new(true);\n\n'
        '#[allow(clippy::too_many_arguments)]\n'
        'pub fn cape(\n'
        '    m: &Mob,\n'
        '    alpha: f32,\n'
        '    base: glam::Mat4,\n'
        '    uv: [f32; 4],\n'
        '    light: u32,\n'
        '    data: &MobData,\n'
        '    out: &mut Vec<Vertex>,\n'
        ') {',
    )
    replace_exact(
        render_rs,
        '    // RenderTypes.entitySolid with OverlayTexture.NO_OVERLAY.\n'
        '    draw(model, base, &poses, uv, 0xFFFF_FFFF, light, 0, out);\n'
        '}',
        '    // RenderTypes.entitySolid with OverlayTexture.NO_OVERLAY.\n'
        '    if !WAVY_CAPES_ENABLED.load(std::sync::atomic::Ordering::Relaxed) {\n'
        '        draw(model, base, &poses, uv, 0xFFFF_FFFF, light, 0, out);\n'
        '        return;\n'
        '    }\n'
        '    draw_wavy_cape(model, base, &poses, uv, light, m.age as f32 + alpha, flap + lean * 0.35, out);\n'
        '}\n\n'
        'fn draw_wavy_cape(\n'
        '    model: &Part,\n'
        '    base: glam::Mat4,\n'
        '    poses: &Poses,\n'
        '    uv: [f32; 4],\n'
        '    light: u32,\n'
        '    time: f32,\n'
        '    wind: f32,\n'
        '    out: &mut Vec<Vertex>,\n'
        ') {\n'
        '    let root_p = poses.pose(model);\n'
        '    let root_m = posed(base, root_p);\n'
        '    let root_normals = ModelNormals::new(base).part(root_p);\n'
        '    let cape_part = model.children.iter().find(|c| c.name == "cape").unwrap_or(model);\n'
        '    let p = poses.pose(cape_part);\n'
        '    if poses.is_hidden(cape_part) || (p[6] == 0.0 && p[7] == 0.0 && p[8] == 0.0) {\n'
        '        return;\n'
        '    }\n'
        '    let m = if std::ptr::eq(cape_part, model) { root_m } else { posed(root_m, p) };\n'
        '    let normals = if std::ptr::eq(cape_part, model) { root_normals } else { root_normals.part(p) };\n'
        '    let (mut y_min, mut y_max) = (f32::INFINITY, f32::NEG_INFINITY);\n'
        '    for poly in &cape_part.polygons {\n'
        '        for v in poly.vertices {\n'
        '            y_min = y_min.min(v[1]);\n'
        '            y_max = y_max.max(v[1]);\n'
        '        }\n'
        '    }\n'
        '    let height = (y_max - y_min).max(1.0);\n'
        '    let phase = time * 0.22;\n'
        '    let amp = 0.55 + (wind.max(0.0).min(36.0)) * 0.045;\n'
        '    let wave_z = |t: f32| -> f32 {\n'
        '        let flex = t * t.sqrt();\n'
        '        flex * ((phase - t * 3.8).sin() * amp + 0.35 * (phase * 1.45 - t * 5.2).sin())\n'
        '    };\n'
        '    let wave_y = |t: f32| -> f32 {\n'
        '        -0.18 * t * t * (phase - t * 3.8).cos().abs()\n'
        '    };\n'
        '    let push_v = |v: [f32; 5], normal: [i8; 4], out: &mut Vec<Vertex>| {\n'
        '        let pos = m.transform_point3(glam::Vec3::new(v[0], v[1], v[2]) / 16.0);\n'
        '        out.push(Vertex {\n'
        '            normal,\n'
        '            pos: pos.to_array(),\n'
        '            uv: [uv[0] + (uv[2] - uv[0]) * v[3], uv[1] + (uv[3] - uv[1]) * v[4]],\n'
        '            layer: 0,\n'
        '            color: 0xFFFF_FFFF,\n'
        '            light,\n'
        '            glint_uv: [0.0, 0.0],\n'
        '        });\n'
        '    };\n'
        '    let lerp_v = |a: [f32; 5], b: [f32; 5], t: f32| -> [f32; 5] {\n'
        '        let mut out_v = [\n'
        '            a[0] + (b[0] - a[0]) * t,\n'
        '            a[1] + (b[1] - a[1]) * t,\n'
        '            a[2] + (b[2] - a[2]) * t,\n'
        '            a[3] + (b[3] - a[3]) * t,\n'
        '            a[4] + (b[4] - a[4]) * t,\n'
        '        ];\n'
        '        let yt = ((out_v[1] - y_min) / height).clamp(0.0, 1.0);\n'
        '        out_v[2] += wave_z(yt);\n'
        '        out_v[1] += wave_y(yt);\n'
        '        out_v\n'
        '    };\n'
        '    const SLICES: usize = 16;\n'
        '    for poly in &cape_part.polygons {\n'
        '        let normal = poly.vertex_normal(normals);\n'
        '        if poly.normal[1].abs() > 0.5 {\n'
        '            for mut v in poly.vertices {\n'
        '                let yt = ((v[1] - y_min) / height).clamp(0.0, 1.0);\n'
        '                v[2] += wave_z(yt);\n'
        '                v[1] += wave_y(yt);\n'
        '                push_v(v, normal, out);\n'
        '            }\n'
        '            continue;\n'
        '        }\n'
        '        let vs = poly.vertices;\n'
        '        let is_top = |i: usize| (vs[i][1] - y_min).abs() <= (vs[i][1] - y_max).abs();\n'
        '        let (a, b, c, d) = if is_top(0) && is_top(1) {\n'
        '            (vs[0], vs[1], vs[2], vs[3])\n'
        '        } else if is_top(1) && is_top(2) {\n'
        '            (vs[1], vs[2], vs[3], vs[0])\n'
        '        } else if is_top(2) && is_top(3) {\n'
        '            (vs[2], vs[3], vs[0], vs[1])\n'
        '        } else {\n'
        '            (vs[3], vs[0], vs[1], vs[2])\n'
        '        };\n'
        '        for s in 0..SLICES {\n'
        '            let t0 = s as f32 / SLICES as f32;\n'
        '            let t1 = (s + 1) as f32 / SLICES as f32;\n'
        '            push_v(lerp_v(a, d, t0), normal, out);\n'
        '            push_v(lerp_v(b, c, t0), normal, out);\n'
        '            push_v(lerp_v(b, c, t1), normal, out);\n'
        '            push_v(lerp_v(a, d, t1), normal, out);\n'
        '        }\n'
        '    }\n'
        '}',
    )

    ha_mod = root / "crates/horizon-client/src/ha_launcher/mod.rs"
    replace_exact(
        ha_mod,
        'pub fn start(private: &Path, home: &Path) -> Start {\n',
        'pub fn sync_wavy_capes_flag(private: &Path, home: &Path) {\n'
        '    for candidate in [\n'
        '        private.join("nemesis-wavy-capes.txt"),\n'
        '        home.join("nemesis-wavy-capes.txt"),\n'
        '    ] {\n'
        '        if let Ok(txt) = std::fs::read_to_string(&candidate) {\n'
        '            let enabled = !txt.trim().eq_ignore_ascii_case("false");\n'
        '            crate::mobs::render::WAVY_CAPES_ENABLED\n'
        '                .store(enabled, std::sync::atomic::Ordering::Relaxed);\n'
        '            return;\n'
        '        }\n'
        '    }\n'
        '}\n\n'
        'pub fn start(private: &Path, home: &Path) -> Start {\n'
        '    sync_wavy_capes_flag(private, home);\n',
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
    patch_boot_splash(root)
    patch_accounts_sync(root)
    patch_starling_catalog(root)
    patch_wavy_capes_and_elyby_cape(root)
    print(f"Successfully patched Starling at {root} -> Rust {args.version} (code {args.version_code})")


if __name__ == "__main__":
    main()
