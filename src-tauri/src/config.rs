use std::path::PathBuf;

pub const MANIFEST_URL_ENV: &str = "PLZ_MANIFEST_URL";

/// Baked only into tester builds: its own signing key, data folder and origin prefix, no self-update.
pub const PRERELEASE_KEY_HEX: Option<&str> = option_env!("PLZ_PRERELEASE_PUBKEY_BAKED");
pub const PRERELEASE: bool = PRERELEASE_KEY_HEX.is_some();

pub const DEFAULT_MANIFEST_URL: &str = match option_env!("PLZ_MANIFEST_URL_BAKED") {
    Some(url) => url,
    None if PRERELEASE => "https://files.project97.life/prerelease/manifest.json",
    None => "https://files.project97.life/release/manifest.json",
};

pub const STEAM_APP_ID: &str = "108600";

// A CDN in front of the origin may refuse a request that names no client.
pub const USER_AGENT: &str = concat!("Project97Launcher/", env!("CARGO_PKG_VERSION"));

pub const LIVE_RELAY_URL_ENV: &str = "PLZ_LIVE_RELAY_URL";

pub const DEFAULT_LIVE_RELAY_URL: &str = match option_env!("PLZ_LIVE_RELAY_URL_BAKED") {
    Some(url) => url,
    None => "https://plz-live-relay.rcpz.workers.dev",
};

pub const PRESS_URL_ENV: &str = "PLZ_PRESS_URL";

pub const DEFAULT_PRESS_URL: &str = match option_env!("PLZ_PRESS_URL_BAKED") {
    Some(url) => url,
    None => "https://files.project97.life/press",
};

pub fn press_pages_dir() -> PathBuf {
    zomboid_home().join("Lua").join("PLZPress").join("pages")
}

/// The game reads this exact path (PressCore.LAUNCHER_MARKER) to tell a Press-capable launcher from an old one.
pub fn press_marker_path() -> PathBuf {
    zomboid_home().join("Lua").join("PLZPress").join("launcher.json")
}

pub fn press_seq_guard_path() -> PathBuf {
    app_dir().join("security").join("press-seq.json")
}

pub const RADIO_URL_ENV: &str = "PLZ_RADIO_URL";

pub const DEFAULT_RADIO_URL: &str = match option_env!("PLZ_RADIO_URL_BAKED") {
    Some(url) => url,
    None => "https://files.project97.life/radio",
};

/// The game opens uploads from this exact folder (PLZStation.uploadPath in the Java patch).
pub fn radio_tracks_dir() -> PathBuf {
    zomboid_home().join("Lua").join("PLZRadio").join("tracks")
}

pub fn radio_marker_path() -> PathBuf {
    zomboid_home().join("Lua").join("PLZRadio").join("launcher.json")
}

pub fn radio_seq_guard_path() -> PathBuf {
    app_dir().join("security").join("radio-seq.json")
}

pub const APP_DIR_NAME: &str = if PRERELEASE { "Project97Launcher-Prerelease" } else { "Project97Launcher" };

// Both channels' folder names contain it, so either launcher clears the other's leftover entries.
pub const PATCH_MARKER: &str = "Project97Launcher";

// The launcher this one replaces: its classpath entries still have to be recognised.
pub const LEGACY_APP_DIR_NAME: &str = "ProjectLifeZoidLauncher";

pub fn app_dir() -> PathBuf {
    dirs::data_local_dir()
        .unwrap_or_else(|| PathBuf::from("."))
        .join(APP_DIR_NAME)
}

pub fn patch_dir(build: u64) -> PathBuf {
    app_dir().join("patch").join(build.to_string())
}

pub fn films_ledger_path() -> PathBuf {
    app_dir().join("films").join("installed.json")
}

pub fn films_seq_guard_path() -> PathBuf {
    app_dir().join("security").join("films-seq.json")
}

pub fn backup_dir() -> PathBuf {
    app_dir().join("backup")
}

pub fn state_path() -> PathBuf {
    app_dir().join("state.json")
}

pub fn rollback_guard_path() -> PathBuf {
    app_dir().join("security").join("highest-build.json")
}

pub fn stamp_path() -> PathBuf {
    app_dir().join("runtime").join("stamp.json")
}

pub fn workshop_override_pending_path() -> PathBuf {
    app_dir().join("workshop").join("poc-pending.properties")
}

pub fn workshop_override_active_path() -> PathBuf {
    app_dir()
        .join("runtime")
        .join("workshop-activation.properties")
}

/// The tester build runs the game with -cachedir pointing here (see launch::launch).
pub const ZOMBOID_HOME_NAME: &str = if PRERELEASE && cfg!(windows) { "Zomboid-P97Prerelease" } else { "Zomboid" };

pub fn zomboid_home() -> PathBuf {
    dirs::home_dir()
        .unwrap_or_else(|| PathBuf::from("."))
        .join(ZOMBOID_HOME_NAME)
}

pub fn main_zomboid_home() -> PathBuf {
    dirs::home_dir()
        .unwrap_or_else(|| PathBuf::from("."))
        .join("Zomboid")
}

pub fn server_list_db() -> PathBuf {
    zomboid_home().join("db").join("ServerListSteam.db")
}

/// The Tomb body opt-out, shared with the java patch.
///
/// zombie.plz.PLZBodyOverride reads this exact path inside ZomboidFileSystem.loadMods.
/// It resolves it as getCacheDir() + "/Lua", and getCacheDir() is zomboid_home() for every game
/// this launcher starts. Keep the two in step or the toggle writes a setting nothing reads.
pub fn body_override_path() -> PathBuf {
    zomboid_home().join("Lua").join("PLZBodyOverride.ini")
}

// 42.23 sends the bootstrap's file reads and writes to mod_storage/<lowercase mod id>.
fn launcher_storage_dir() -> PathBuf {
    zomboid_home()
        .join("mod_storage")
        .join("plzlauncher")
        .join("PLZLauncher")
}

pub fn legacy_handoff_paths() -> [PathBuf; 3] {
    let dir = zomboid_home().join("Lua").join("PLZLauncher");
    [dir.join("join.txt"), dir.join("result.txt"), dir.join("role.txt")]
}

pub fn join_intent_path() -> PathBuf {
    launcher_storage_dir().join("join.txt")
}

pub fn join_result_path() -> PathBuf {
    launcher_storage_dir().join("result.txt")
}

/// ProjectLifeZoidCore's PLZCinemaClient reads this exact file to grey out the films it skips.
pub fn films_choice_path() -> PathBuf {
    zomboid_home()
        .join("Lua")
        .join("PLZLauncher")
        .join("films.txt")
}

/// PLZCinemaClient polls this to learn which films finished downloading mid-session.
pub fn films_ready_path() -> PathBuf {
    zomboid_home()
        .join("Lua")
        .join("PLZLauncher")
        .join("films-ready.txt")
}

/// zombie.plz.PLZLiveLink reads the port and key from this exact file.
pub fn live_link_path() -> PathBuf {
    zomboid_home()
        .join("Lua")
        .join("PLZLauncher")
        .join("live-link.txt")
}

pub fn role_path() -> PathBuf {
    launcher_storage_dir().join("role.txt")
}

pub fn launcher_mod_dir() -> PathBuf {
    zomboid_home().join("mods").join("PLZLauncher").join("42")
}

/// The game's video/audio settings file.
///
/// Core.saveOptions() rewrites this whole file from its in-memory option set every time the
/// player hits Apply on the options screen, so anything written here only survives if the
/// game has loaded it first. Write it with the game closed, never while it runs.
pub fn options_ini_path() -> PathBuf {
    zomboid_home().join("options.ini")
}
