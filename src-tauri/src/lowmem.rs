use serde_json::Value;
use std::path::Path;

const SWITCH: &str = "-Dplz.perf.lowMemory=true";
const TEXTURE_CACHE: &str = "plz-texture-cache";
const STOCK: &str = "-XX:+UseZGC";
const MARK: &str = "-Dplz.compactHeap=1";
const COMPACT: [&str; 7] = [
    "-XX:+UseShenandoahGC",
    "-XX:ShenandoahGCMode=generational",
    "-XX:+UnlockExperimentalVMOptions",
    "-XX:ShenandoahUncommitDelay=5000",
    "-XX:+UseCompactObjectHeaders",
    "-XX:+UseStringDeduplication",
    MARK,
];

fn windows_args(json: &mut Value) -> impl Iterator<Item = &mut Vec<Value>> {
    json.get_mut("windows")
        .and_then(Value::as_object_mut)
        .into_iter()
        .flat_map(|sections| sections.values_mut())
        .filter_map(|section| section.get_mut("vmArgs").and_then(Value::as_array_mut))
}

fn swap(args: &mut Vec<Value>, drop: &[&str], first: &str, put: &[&str]) {
    let Some(at) = args.iter().position(|v| v.as_str() == Some(first)) else {
        return;
    };
    args.retain(|v| !v.as_str().is_some_and(|s| drop.contains(&s)));
    let at = at.min(args.len());
    args.splice(at..at, put.iter().map(|s| Value::from(*s)));
}

/// ZGC cannot shrink its references, so the same world takes about twice the heap.
/// Only the game's own choice is replaced: a collector the player picked stays.
pub fn enable(json: &mut Value) {
    if let Some(args) = json.get_mut("vmArgs").and_then(Value::as_array_mut) {
        args.retain(|v| v.as_str() != Some(SWITCH));
        args.push(Value::from(SWITCH));
    }
    for args in windows_args(json) {
        swap(args, &[STOCK], STOCK, &COMPACT);
    }
}

pub fn disable(json: &mut Value) {
    if let Some(args) = json.get_mut("vmArgs").and_then(Value::as_array_mut) {
        args.retain(|v| v.as_str() != Some(SWITCH));
    }
    for args in windows_args(json) {
        if args.iter().any(|v| v.as_str() == Some(MARK)) {
            swap(args, &COMPACT, COMPACT[0], &[STOCK]);
        }
    }
}

/// The game only tidies these files while the mode is on, so switching it off would strand up to 4 GB.
pub fn drop_texture_cache(zomboid_home: &Path) {
    let _ = std::fs::remove_dir_all(zomboid_home.join(TEXTURE_CACHE));
}

#[cfg(test)]
mod tests {
    use super::*;

    fn stock() -> Value {
        serde_json::from_str(
            r#"{
                "vmArgs": ["-Xmx3072m"],
                "windows": {
                    "6.1": {"vmArgs": ["-XX:+UseG1GC"]},
                    "10.0.17134": {"vmArgs": ["-XX:+UseZGC", "-Dkeep=1"]}
                }
            }"#,
        )
        .unwrap()
    }

    #[test]
    fn only_the_stock_collector_is_replaced() {
        let mut json = stock();
        enable(&mut json);
        assert_eq!(json["windows"]["6.1"], stock()["windows"]["6.1"]);
        assert_eq!(json["vmArgs"], serde_json::json!(["-Xmx3072m", SWITCH]));
        let args: Vec<&str> = json["windows"]["10.0.17134"]["vmArgs"]
            .as_array()
            .unwrap()
            .iter()
            .filter_map(Value::as_str)
            .collect();
        assert_eq!(args[..COMPACT.len()], COMPACT);
        assert_eq!(args[COMPACT.len()..], ["-Dkeep=1"]);
    }

    #[test]
    fn undoing_gives_the_stock_file_back() {
        let mut json = stock();
        enable(&mut json);
        enable(&mut json);
        assert_eq!(json.to_string().matches(SWITCH).count(), 1);
        disable(&mut json);
        assert_eq!(json, stock());
    }

    #[test]
    fn a_players_own_shenandoah_is_left_alone() {
        let mut json: Value =
            serde_json::from_str(r#"{"windows": {"10.0.17134": {"vmArgs": ["-XX:+UseShenandoahGC"]}}}"#).unwrap();
        let before = json.clone();
        enable(&mut json);
        disable(&mut json);
        assert_eq!(json, before);
    }

    #[test]
    fn a_file_without_windows_settings_only_gets_the_switch() {
        let mut json: Value = serde_json::from_str(r#"{"vmArgs": ["-XX:+UseZGC"]}"#).unwrap();
        enable(&mut json);
        assert_eq!(json["vmArgs"], serde_json::json!(["-XX:+UseZGC", SWITCH]));
    }

    #[test]
    fn only_the_texture_folder_is_dropped() {
        let home = std::env::temp_dir().join(format!("plz-lowmem-{}", std::process::id()));
        let cache = home.join(TEXTURE_CACHE).join("0a");
        std::fs::create_dir_all(&cache).unwrap();
        std::fs::write(cache.join("0abc.ptx"), "x").unwrap();
        std::fs::write(home.join("options.ini"), "x").unwrap();
        drop_texture_cache(&home);
        drop_texture_cache(&home);
        assert!(!home.join(TEXTURE_CACHE).exists());
        assert!(home.join("options.ini").exists());
        std::fs::remove_dir_all(&home).unwrap();
    }
}
