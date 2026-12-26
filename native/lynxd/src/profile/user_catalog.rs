use std::collections::BTreeMap;
use std::fs;
use std::path::Path;

use crate::state::ConfigStore;

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct CatalogProfile {
    pub id: String,
    pub name: String,
    pub base_profile: String,
    pub cpu_profile: Option<String>,
    pub gpu_profile: Option<String>,
}

/// Complete user catalog profile retaining all domain presets, allowlisted settings,
/// metadata, and any extra fields written by the companion app without stripping them.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct CatalogProfileFull {
    pub id: String,
    pub name: String,
    pub description: String,
    pub base_profile: String,
    pub built_in: bool,
    pub domain_profiles: BTreeMap<String, String>,
    pub included_domains: Vec<String>,
    pub settings: BTreeMap<String, String>,
    pub included_sensitive_settings: Vec<String>,
    pub extra_fields: BTreeMap<String, String>,
}

impl CatalogProfileFull {
    pub fn to_summary(&self) -> CatalogProfile {
        let cpu_profile = self
            .domain_profiles
            .get("cpu")
            .or_else(|| self.extra_fields.get("cpu"))
            .filter(|v| supported_cpu(v))
            .cloned();
        let gpu_profile = self
            .domain_profiles
            .get("gpu")
            .or_else(|| self.extra_fields.get("gpu"))
            .filter(|v| supported_gpu(v))
            .cloned();
        CatalogProfile {
            id: self.id.clone(),
            name: self.name.clone(),
            base_profile: self.base_profile.clone(),
            cpu_profile,
            gpu_profile,
        }
    }
}

fn profile_file() -> std::path::PathBuf {
    let config = ConfigStore::resolve_config_path();
    config.parent().unwrap_or(Path::new("/data/adb/modules/Lynx")).join("kernel_profiles.json")
}

fn unescape_json(s: &str) -> String {
    let mut out = String::with_capacity(s.len());
    let mut chars = s.chars();
    while let Some(c) = chars.next() {
        if c == '\\' {
            match chars.next() {
                Some('"') => out.push('"'),
                Some('\\') => out.push('\\'),
                Some('n') => out.push('\n'),
                Some('r') => out.push('\r'),
                Some('t') => out.push('\t'),
                Some(other) => {
                    out.push('\\');
                    out.push(other);
                }
                None => out.push('\\'),
            }
        } else {
            out.push(c);
        }
    }
    out
}

fn parse_quoted_at(s: &str) -> Option<(String, &str)> {
    let inner = s.strip_prefix('"')?;
    let mut escaped = false;
    for (idx, ch) in inner.char_indices() {
        if escaped {
            escaped = false;
            continue;
        }
        if ch == '\\' {
            escaped = true;
        } else if ch == '"' {
            return Some((unescape_json(&inner[..idx]), &inner[idx + 1..]));
        }
    }
    None
}

fn find_matching_delim(s: &str, open: char, close: char) -> Option<usize> {
    let mut depth = 0i32;
    let mut in_str = false;
    let mut escaped = false;
    for (idx, ch) in s.char_indices() {
        if escaped {
            escaped = false;
            continue;
        }
        if ch == '\\' && in_str {
            escaped = true;
            continue;
        }
        if ch == '"' {
            in_str = !in_str;
        } else if !in_str {
            if ch == open {
                depth += 1;
            } else if ch == close {
                depth -= 1;
                if depth == 0 {
                    return Some(idx);
                }
            }
        }
    }
    None
}

fn parse_object_members(object_json: &str) -> Vec<(String, String)> {
    let trimmed = object_json.trim();
    let Some(inner) = trimmed.strip_prefix('{').and_then(|s| s.strip_suffix('}')) else {
        return Vec::new();
    };
    let mut members = Vec::new();
    let mut rest = inner.trim();
    while !rest.is_empty() {
        let Some((key, after_key)) = parse_quoted_at(rest) else {
            break;
        };
        let Some(val_start) = after_key.trim_start().strip_prefix(':').map(str::trim_start) else {
            break;
        };
        let (raw_val, after_val) = if val_start.starts_with('"') {
            let Some((_, tail)) = parse_quoted_at(val_start) else {
                break;
            };
            let consumed = val_start.len() - tail.len();
            (val_start[..consumed].to_string(), tail)
        } else if val_start.starts_with('{') {
            let Some(end_idx) = find_matching_delim(val_start, '{', '}') else {
                break;
            };
            (val_start[..=end_idx].to_string(), &val_start[end_idx + 1..])
        } else if val_start.starts_with('[') {
            let Some(end_idx) = find_matching_delim(val_start, '[', ']') else {
                break;
            };
            (val_start[..=end_idx].to_string(), &val_start[end_idx + 1..])
        } else {
            let end_idx = val_start.find(',').unwrap_or(val_start.len());
            (val_start[..end_idx].trim().to_string(), &val_start[end_idx..])
        };
        members.push((key, raw_val));
        rest = after_val.trim_start();
        if let Some(next) = rest.strip_prefix(',') {
            rest = next.trim_start();
        } else {
            break;
        }
    }
    members
}

fn parse_string_map(object_json: &str) -> BTreeMap<String, String> {
    let mut map = BTreeMap::new();
    for (k, v_raw) in parse_object_members(object_json) {
        let val = if v_raw.starts_with('"') {
            parse_quoted_at(&v_raw).map(|(s, _)| s).unwrap_or_default()
        } else {
            v_raw
        };
        map.insert(k, val);
    }
    map
}

fn parse_string_array(array_json: &str) -> Vec<String> {
    let trimmed = array_json.trim();
    let Some(inner) = trimmed.strip_prefix('[').and_then(|s| s.strip_suffix(']')) else {
        return Vec::new();
    };
    let mut items = Vec::new();
    let mut rest = inner.trim();
    while !rest.is_empty() {
        if rest.starts_with('"') {
            let Some((val, tail)) = parse_quoted_at(rest) else {
                break;
            };
            items.push(val);
            rest = tail.trim_start();
        } else {
            let end_idx = rest.find(',').unwrap_or(rest.len());
            let tok = rest[..end_idx].trim();
            if !tok.is_empty() {
                items.push(tok.to_string());
            }
            rest = rest[end_idx..].trim_start();
        }
        if let Some(next) = rest.strip_prefix(',') {
            rest = next.trim_start();
        } else {
            break;
        }
    }
    items
}

fn scalar_string(raw: &str) -> String {
    if raw.starts_with('"') {
        parse_quoted_at(raw).map(|(s, _)| s).unwrap_or_default()
    } else {
        raw.trim().to_string()
    }
}

/// Reads all user catalog entries including `domain_profiles`, `settings`, metadata, and extra keys.
/// Data is strictly parsed as passive JSON values; nothing is evaluated as shell commands.
pub fn read_catalog_full() -> Vec<CatalogProfileFull> {
    let Ok(raw) = fs::read_to_string(profile_file()) else { return Vec::new() };
    parse_catalog_full(&raw)
}

/// Reads profile identity and base policy summary preserving compatibility with `profile::mod`.
pub fn read_catalog() -> Vec<CatalogProfile> {
    read_catalog_full().into_iter().map(|p| p.to_summary()).collect()
}

fn parse_catalog_full(raw: &str) -> Vec<CatalogProfileFull> {
    let top_members = parse_object_members(raw);
    let version_ok = top_members
        .iter()
        .find(|(k, _)| k == "schema_version")
        .and_then(|(_, v)| v.trim().parse::<u32>().ok())
        == Some(1);
    if !version_ok {
        return Vec::new();
    }
    let Some((_, profiles_raw)) = top_members.iter().find(|(k, _)| k == "profiles") else {
        return Vec::new();
    };
    let Some(arr_inner) = profiles_raw
        .trim()
        .strip_prefix('[')
        .and_then(|s| s.strip_suffix(']'))
    else {
        return Vec::new();
    };

    let mut profiles = Vec::new();
    let mut rest = arr_inner.trim();
    while let Some(obj_start) = rest.find('{') {
        let slice = &rest[obj_start..];
        let Some(obj_end) = find_matching_delim(slice, '{', '}') else {
            break;
        };
        let obj_json = &slice[..=obj_end];
        let members = parse_object_members(obj_json);

        let mut id = String::new();
        let mut name = String::new();
        let mut description = String::new();
        let mut base_profile = String::new();
        let mut built_in = false;
        let mut domain_profiles = BTreeMap::new();
        let mut included_domains = Vec::new();
        let mut settings = BTreeMap::new();
        let mut included_sensitive_settings = Vec::new();
        let mut extra_fields = BTreeMap::new();

        for (k, v_raw) in members {
            match k.as_str() {
                "id" => id = scalar_string(&v_raw),
                "name" => name = scalar_string(&v_raw),
                "description" => description = scalar_string(&v_raw),
                "base_profile" => base_profile = scalar_string(&v_raw),
                "built_in" => built_in = matches!(v_raw.trim(), "true" | "\"true\""),
                "domain_profiles" => domain_profiles = parse_string_map(&v_raw),
                "included_domains" => included_domains = parse_string_array(&v_raw),
                "settings" => settings = parse_string_map(&v_raw),
                "included_sensitive_settings" => {
                    included_sensitive_settings = parse_string_array(&v_raw)
                }
                _ => {
                    extra_fields.insert(k, scalar_string(&v_raw));
                }
            }
        }

        if valid_id(&id) && !name.is_empty() && supported_base(&base_profile) {
            profiles.push(CatalogProfileFull {
                id,
                name,
                description,
                base_profile,
                built_in,
                domain_profiles,
                included_domains,
                settings,
                included_sensitive_settings,
                extra_fields,
            });
        }

        rest = slice[obj_end + 1..].trim_start();
        if let Some(next) = rest.strip_prefix(',') {
            rest = next.trim_start();
        } else {
            break;
        }
    }
    profiles
}

#[cfg(test)]
fn parse_catalog(raw: &str) -> Vec<CatalogProfile> {
    parse_catalog_full(raw).into_iter().map(|p| p.to_summary()).collect()
}

pub fn resolve_base(id: &str) -> Option<&'static str> {
    let profile = read_catalog_full().into_iter().find(|profile| profile.id == id)?;
    Some(match profile.base_profile.as_str() {
        "powersave" => "powersave",
        "balance" | "balanced" => "balanced",
        "performance" => "performance",
        "extreme" => "extreme",
        _ => return None,
    })
}

pub fn resolve_profile(id: &str) -> Option<CatalogProfile> {
    resolve_profile_full(id).map(|p| p.to_summary())
}

pub fn resolve_profile_full(id: &str) -> Option<CatalogProfileFull> {
    read_catalog_full().into_iter().find(|profile| profile.id == id)
}

fn valid_id(id: &str) -> bool {
    let mut chars = id.chars();
    matches!(chars.next(), Some('a'..='z')) &&
        chars.all(|ch| ch.is_ascii_lowercase() || ch.is_ascii_digit() || ch == '_' || ch == '-') && id.len() <= 40
}

fn supported_base(base: &str) -> bool {
    matches!(base, "powersave" | "balance" | "balanced" | "performance" | "extreme")
}

fn supported_cpu(preset: &str) -> bool {
    matches!(preset, "powersave" | "battery" | "balance" | "balanced" | "performance" | "extreme")
}

fn supported_gpu(preset: &str) -> bool {
    matches!(preset, "powersave" | "battery" | "balance" | "balanced" | "performance" | "esports" | "extreme")
}

#[cfg(test)]
mod tests {
    use super::{parse_catalog, parse_catalog_full, supported_base, supported_cpu, supported_gpu, valid_id};

    #[test]
    fn accepts_only_safe_profile_ids_and_bases() {
        assert!(valid_id("daily_mix_1"));
        assert!(!valid_id("../../profile"));
        assert!(supported_base("balance"));
        assert!(!supported_base("/system/bin/sh"));
        assert!(supported_cpu("performance"));
        assert!(!supported_cpu("/system/bin/sh"));
        assert!(supported_gpu("esports"));
        assert!(!supported_gpu("/system/bin/sh"));
    }

    #[test]
    fn preserves_all_catalog_fields_without_evaluating_payload() {
        let raw = r#"{"schema_version":1,"profiles":[{"id":"travel","name":"Travel","description":"Low heat","base_profile":"powersave","built_in":false,"domain_profiles":{"cpu":"performance","gpu":"battery","thermal":"stable","display":"60"},"included_domains":["cpu","gpu","thermal","display"],"settings":{"memory.swappiness":"60","thermal.custom_temp_limit_c":"46"},"included_sensitive_settings":["thermal.custom_temp_limit_c"],"custom_note":"keep:me, {ok}"},{"id":"bad","name":"Bad","base_profile":"../../x"}]}"#;
        let full = parse_catalog_full(raw);
        assert_eq!(full.len(), 1);
        let p = &full[0];
        assert_eq!(p.id, "travel");
        assert_eq!(p.description, "Low heat");
        assert_eq!(p.base_profile, "powersave");
        assert!(!p.built_in);
        assert_eq!(p.domain_profiles.get("thermal").map(String::as_str), Some("stable"));
        assert_eq!(p.domain_profiles.get("display").map(String::as_str), Some("60"));
        assert_eq!(p.included_domains, vec!["cpu", "gpu", "thermal", "display"]);
        assert_eq!(p.settings.get("memory.swappiness").map(String::as_str), Some("60"));
        assert_eq!(p.settings.get("thermal.custom_temp_limit_c").map(String::as_str), Some("46"));
        assert_eq!(p.included_sensitive_settings, vec!["thermal.custom_temp_limit_c"]);
        assert_eq!(p.extra_fields.get("custom_note").map(String::as_str), Some("keep:me, {ok}"));

        let profiles = parse_catalog(raw);
        assert_eq!(profiles.len(), 1);
        assert_eq!(profiles[0].cpu_profile.as_deref(), Some("performance"));
        assert_eq!(profiles[0].gpu_profile.as_deref(), Some("battery"));
    }
}
