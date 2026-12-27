use std::fs;
use std::path::Path;
use std::sync::atomic::{AtomicBool, AtomicU32, AtomicU64, AtomicU8, Ordering};
use std::time::{SystemTime, UNIX_EPOCH};

use crate::state::ConfigStore;
use crate::sysfs::SysfsReader;

static LAST_SOFT_RECONNECT_EPOCH: AtomicU64 = AtomicU64::new(0);
static LAST_FCC_WRITE_EPOCH: AtomicU64 = AtomicU64::new(0);
static LAST_HYPER_REINIT_EPOCH: AtomicU64 = AtomicU64::new(0);
static LAST_THERMAL_BIND_CHECK_EPOCH: AtomicU64 = AtomicU64::new(0);
static WAS_PLUGGED_STATE: AtomicBool = AtomicBool::new(false);
static PLUGGED_AT_EPOCH: AtomicU64 = AtomicU64::new(0);
static GAME_CHARGING_CONTEXT: AtomicBool = AtomicBool::new(false);
static GAME_GUARD_LAYER: AtomicU8 = AtomicU8::new(0); // 0=none, 1=bypass, 2=limit_auto, 3=limit_manual
static GAME_GUARD_ACTIVE_MA: AtomicU32 = AtomicU32::new(0);
static GAME_GUARD_LAST_ADJUST_EPOCH: AtomicU64 = AtomicU64::new(0);
static LAST_BYPASS_TELEMETRY_EPOCH: AtomicU64 = AtomicU64::new(0);
static LAST_EXTERNAL_CHG_POLL_EPOCH: AtomicU64 = AtomicU64::new(0);
static LAST_SETTINGS_GLOBAL_MTIME_NS: AtomicU64 = AtomicU64::new(0);
static LAST_SETTINGS_GLOBAL_FALLBACK_EPOCH: AtomicU64 = AtomicU64::new(0);
static LAST_EXTERNAL_CHG_SYNC_TS: AtomicU64 = AtomicU64::new(0);
static LAST_EXTERNAL_FB_SYNC_TS: AtomicU64 = AtomicU64::new(0);
static EXTERNAL_CHG_SYNC_INIT: AtomicBool = AtomicBool::new(false);
static EXTERNAL_FB_SYNC_INIT: AtomicBool = AtomicBool::new(false);
static LAST_PUBLISHED_CHG_MODE: AtomicU8 = AtomicU8::new(255);
static MANUAL_MODE_OVERRIDE_UNTIL: AtomicU64 = AtomicU64::new(0);
static LAST_PLUG_CHECK_MS: AtomicU64 = AtomicU64::new(0);
static LAST_PLUG_RESULT: AtomicBool = AtomicBool::new(false);
static LAST_PS_TRAVERSAL_EPOCH: AtomicU64 = AtomicU64::new(0);
static LAST_COOLING_NEUTRALISE_EPOCH: AtomicU64 = AtomicU64::new(0);
static WAKE_LOCK_HELD: AtomicBool = AtomicBool::new(false);
const LAST_EXT_CHG_TS_PATH: &str = "/dev/lynx_last_ext_chg_ts";

fn can_soft_reconnect() -> bool {
    let now = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0);
    let last = LAST_SOFT_RECONNECT_EPOCH.load(Ordering::Relaxed);
    if now.saturating_sub(last) < 30 {
        return false;
    }
    LAST_SOFT_RECONNECT_EPOCH.store(now, Ordering::Relaxed);
    true
}

#[cfg(unix)]
use std::os::unix::fs::PermissionsExt;

#[cfg(unix)]
extern "C" {
    fn kill(pid: i32, sig: i32) -> i32;
}

const PS_DIR: &str = "/sys/class/power_supply";
const BATT_DIR: &str = "/sys/class/power_supply/battery";
const USB_DIR: &str = "/sys/class/power_supply/usb";
const MAIN_DIR: &str = "/sys/class/power_supply/main";
const _EXT_DIR: &str = "/sys/class/power_supply/battery_ext";
const QC_DIR: &str = "/sys/class/qcom-battery";
const MTK_DIR: &str = "/sys/devices/platform/charger";
const TRAN_BATTERY_ODM_DIR: &str = "/sys/devices/platform/odm/odm:tran_battery";
const TRAN_BATTERY_DIR: &str = "/sys/devices/platform/tran_battery";
const PCA_DV2_DIR: &str = "/sys/devices/platform/pca_dv2_algo";
const BATT_TEMP_NODE: &str = "/sys/devices/platform/battery/Battery_Temperature";
pub const SPOOFED_BATT_TEMP_PATH: &str = "/dev/lynx_spoofed_batt_temp";
pub const SPOOFED_QUIET_THERM_PATH: &str = "/dev/lynx_spoofed_quiet_therm";
const CLABCCT_NODE: &str = "/proc/driver/thermal/clabcct";
const CLABCCT_LCMOFF_NODE: &str = "/proc/driver/thermal/clabcct_lcmoff";
const LYNX_KERNEL_BYPASS_NODE: &str = "/proc/lynx/bypass_charging";
const LYNX_KERNEL_FULL_BYPASS_NODE: &str = "/proc/lynx/full_bypass";
const LYNX_KERNEL_BYPASS_ACTIVE_NODE: &str = "/proc/lynx/bypass_active";
const LYNX_KERNEL_SOC_CENTI_NODE: &str = "/proc/lynx/soc_centi";
const LYNX_KERNEL_HYPER_CHARGE_NODE: &str = "/proc/lynx/hyper_charge";
const LYNX_KERNEL_CHARGE_LIMIT_NODE: &str = "/proc/lynx/charge_limit_ma";
const GAME_CHARGE_GUARD_PATH: &str = "/dev/lynx_game_charge_guard";
const CHARGING_REAPPLY_TRIGGER_PATH: &str = "/dev/lynx_charging_reapply";

const DISCONNECT_CHARGING_RESETS: &[(&str, &str)] = &[
    (LYNX_KERNEL_BYPASS_NODE, "0"),
    (LYNX_KERNEL_CHARGE_LIMIT_NODE, "0"),
    ("/proc/mtk_battery_cmd/en_power_path", "1"),
    ("/proc/mtk_battery_cmd/current_cmd", "1 0"),
    ("/sys/class/power_supply/battery/input_suspend", "0"),
    ("/sys/class/power_supply/battery/charging_enabled", "1"),
    ("/sys/devices/platform/charger/enable_sc", "0"),
    ("/sys/devices/platform/charger/bypass_charger", "0"),
    ("/sys/devices/platform/charger/tran_charger_full", "0"),
    ("/sys/devices/platform/charger/tran_game_mode", "0"),
    ("/sys/devices/platform/charger/BN_TestMode", "0"),
    ("/sys/devices/platform/charger/BatteryNotify", "0"),
    ("/sys/devices/platform/charger/sw_jeita", "1"),
    ("/sys/devices/platform/charger/input_current", "6000000"),
    ("/sys/devices/platform/charger/sc_ibat_limit", "2000"),
    ("/sys/devices/platform/charger/chg1_current", "6000000"),
    ("/sys/devices/platform/charger/chg2_current", "6000000"),
    ("/sys/class/power_supply/battery/fastcharge_mode", "0"),
    ("/sys/class/power_supply/battery/fast_charge", "0"),
    ("/sys/class/power_supply/battery/boost_current", "0"),
    ("/sys/class/power_supply/battery/constant_charge_current_max", "4500000"),
    ("/sys/class/power_supply/battery/constant_charge_current", "4500000"),
    ("/sys/class/power_supply/battery/input_current_limit", "4500000"),
    ("/sys/class/qcom-battery/direct_charging", "0"),
];

// Values and permissions changed by charging modes are captured once per cable
// session and restored exactly when the physical input is removed.
const CHARGING_SESSION_NODES: &[&str] = &[
    "/sys/class/power_supply/battery/input_suspend",
    "/sys/class/power_supply/battery/charging_enabled",
    "/sys/class/power_supply/battery/constant_charge_current_max",
    "/sys/class/power_supply/battery/constant_charge_current",
    "/sys/class/power_supply/battery/constant_charge_voltage",
    "/sys/class/power_supply/battery/constant_charge_voltage_max",
    "/sys/class/power_supply/battery/voltage_max",
    "/sys/class/power_supply/battery/current_max",
    "/sys/class/power_supply/battery/input_current_limit",
    "/sys/class/power_supply/battery/charge_control_limit_max",
    "/sys/class/power_supply/battery/charge_control_limit",
    "/sys/class/power_supply/battery/fastcharge_mode",
    "/sys/class/power_supply/battery/fast_charge",
    "/sys/class/power_supply/battery/boost_current",
    "/sys/class/power_supply/battery/thermal_input_current_limit",
    "/sys/class/power_supply/battery/system_temp_level",
    "/sys/class/power_supply/battery/temp_state",
    "/sys/class/power_supply/battery/step_charging_enabled",
    "/sys/class/power_supply/battery/sw_jeita_enabled",
    "/sys/class/power_supply/battery/quick_charge_type",
    "/sys/class/power_supply/battery/siop_level",
    "/sys/class/power_supply/battery/store_mode",
    "/sys/class/power_supply/battery/batt_slate_mode",
    "/sys/class/power_supply/battery/cool_mode",
    "/sys/class/power_supply/battery/call_mode",
    "/sys/class/power_supply/battery/charge_stop_level",
    "/sys/class/power_supply/battery/bd_trickle_dry_run",
    "/sys/class/power_supply/battery/device/smart_charging",
    "/sys/class/power_supply/battery/charging_limit_mode",
    "/sys/class/power_supply/battery/smart_charging_activation",
    "/sys/class/power_supply/main/current_max",
    "/sys/class/power_supply/main/constant_charge_current_max",
    "/sys/class/power_supply/usb/current_max",
    "/sys/class/power_supply/usb/hw_current_max",
    "/sys/devices/platform/charger/input_current",
    "/sys/devices/platform/charger/chg1_current",
    "/sys/devices/platform/charger/chg2_current",
    "/sys/devices/platform/charger/sc_ibat_limit",
    "/sys/devices/platform/charger/enable_sc",
    "/sys/devices/platform/charger/pe20",
    "/sys/devices/platform/charger/pe40",
    "/sys/devices/platform/charger/tran_charger_full",
    "/sys/devices/platform/charger/tran_game_mode",
    "/sys/devices/platform/charger/bypass_charger",
    "/sys/devices/platform/charger/BN_TestMode",
    "/sys/devices/platform/charger/BatteryNotify",
    "/sys/devices/platform/charger/sw_jeita",
    "/sys/devices/platform/charger/pdc_max_watt",
    "/sys/devices/platform/odm/odm:tran_battery/Charging_CallState",
    "/sys/devices/platform/tran_battery/Charging_CallState",
    "/sys/class/qcom-battery/direct_charging",
    "/sys/class/qcom-battery/restricted_charging",
    "/sys/class/qcom-battery/restrict_cur",
];

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum ChargingHardwarePlatform {
    Transsion,
    Xiaomi,
    QualcommGeneric,
    Oplus,
    Samsung,
    GooglePixel,
    GenericLinux,
}

impl ChargingHardwarePlatform {
    pub fn as_str(&self) -> &'static str {
        match self {
            Self::Transsion => "Transsion",
            Self::Xiaomi => "Xiaomi",
            Self::QualcommGeneric => "Qualcomm",
            Self::Oplus => "OPPO/Realme/OnePlus",
            Self::Samsung => "Samsung",
            Self::GooglePixel => "Google Pixel",
            Self::GenericLinux => "Generic Linux",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum GameChargingDecision {
    None,
    Bypass,
    LimitAuto(u32),
    LimitManual(u32),
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct DiscoveredChargerTopology {
    pub primary_buck: Option<String>,
    pub charge_pumps: Vec<String>,
    pub vendor_controllers: Vec<String>,
    pub summary: String,
    pub scanned_nodes_count: usize,
}

pub struct ChargingRegulator;

impl ChargingRegulator {
    /// Dynamically crawls `/sys/class/power_supply/*/` and platform registers across any Android
    /// device to discover live charging limits, controls, boosts, and thermal trip nodes in < 1 ms.
    pub fn crawl_dynamic_power_supply_nodes() -> Vec<String> {
        let mut discovered = Vec::new();

        // 1. Scan all /sys/class/power_supply/*/ directories
        const PS_LEAF_ATTRS: &[&str] = &[
            "constant_charge_current_max",
            "constant_charge_current",
            "current_max",
            "input_current_limit",
            "hw_current_max",
            "charge_control_limit",
            "charge_control_limit_max",
            "fastcharge_mode",
            "fast_charge",
            "boost_current",
            "turbo_power",
            "quick_charge_type",
            "thermal_input_current_limit",
            "system_temp_level",
            "temp_state",
            "step_charging_enabled",
            "siop_level",
            "store_mode",
            "batt_slate_mode",
            "cool_mode",
            "call_mode",
            "charge_stop_level",
            "bd_trickle_dry_run",
            "input_suspend",
            "charging_enabled",
            "vooc_charging",
            "fast_charge_user_type",
            "mmi_charging_enable",
            "factory_mode",
            "authenticate",
            "input_current_settled",
            "pd_allowed",
            "pd_active",
            "pd_voltage_max",
            "pd_current_max",
            "pd_limit_current",
            "allow_hvdcp3",
            "hvdcp3_type",
            "hvdcp_opti_allowed",
            "apdo_max",
            "rerun_aicl",
            "typec_mode",
            "soc_decimal",
            "night_charging",
            "smart_chg",
            "is_turbo_charging",
            "temp_warm",
            "temp_hot",
            "temp_cool",
            "temp_cold",
            "sw_jeita_enabled",
            "restricted_charging",
            "restrict_cur",
            "jeita_charge_current_limit",
            "jeita_charge_voltage_limit",
        ];

        if let Ok(entries) = fs::read_dir(PS_DIR) {
            for entry in entries.flatten() {
                let p = entry.path();
                if p.is_dir() {
                    let dir_name = p.file_name().and_then(|n| n.to_str()).unwrap_or("");
                    if dir_name == "pc_port" {
                        continue;
                    }
                    for &attr in PS_LEAF_ATTRS {
                        let node_path = p.join(attr);
                        if node_path.exists() {
                            discovered.push(node_path.to_string_lossy().to_string());
                        }
                    }
                }
            }
        }

        // 2. Scan MTK platform charger nodes (/sys/devices/platform/charger/*)
        const MTK_NODES: &[&str] = &[
            "/sys/devices/platform/charger/pdc_max_watt",
            "/sys/devices/platform/charger/pd_input_current",
            "/sys/devices/platform/charger/pd_vbus_upper_bound",
            "/sys/devices/platform/charger/pd_vbus_low_bound",
            "/sys/devices/platform/charger/pdc_mode",
            "/sys/devices/platform/charger/Pump_Express",
            "/sys/devices/platform/charger/pe20",
            "/sys/devices/platform/charger/pe40",
            "/sys/devices/platform/charger/enable_sc",
            "/sys/devices/platform/charger/bypass_charger",
            "/sys/devices/platform/charger/tran_charger_full",
            "/sys/devices/platform/charger/tran_game_mode",
            "/sys/devices/platform/charger/BN_TestMode",
            "/sys/devices/platform/charger/BatteryNotify",
            "/sys/devices/platform/charger/sw_jeita",
            "/sys/devices/platform/charger/input_current",
            "/sys/devices/platform/charger/sc_ibat_limit",
            "/sys/devices/platform/charger/chg1_current",
            "/sys/devices/platform/charger/chg2_current",
        ];
        for &node in MTK_NODES {
            if Path::new(node).exists() {
                discovered.push(node.to_string());
            }
        }

        // 3. Scan Qualcomm battery nodes (/sys/class/qcom-battery/*)
        const QC_NODES: &[&str] = &[
            "/sys/class/qcom-battery/direct_charging",
            "/sys/class/qcom-battery/restricted_charging",
            "/sys/class/qcom-battery/restrict_cur",
        ];
        for &node in QC_NODES {
            if Path::new(node).exists() {
                discovered.push(node.to_string());
            }
        }

        // 4. Scan Thermal & Vendor-specific controllers
        const EXTRA_VENDORS: &[&str] = &[
            "/proc/driver/thermal/clabcct",
            "/proc/driver/thermal/clabcct_lcmoff",
            "/sys/class/power_supply/battery/system_temp_level",
            "/sys/class/qcom-battery/system_temp_level",
            "/sys/class/power_supply/battery/thermal_input_current_limit",
            "/sys/class/power_supply/battery/sw_jeita_enabled",
            "/sys/class/power_supply/battery/temp_state",
            "/sys/class/power_supply/usb/voltage_max",
            "/sys/class/power_supply/usb/voltage_max_design",
            "/sys/class/power_supply/usb/voltage_max_limit",
            "/sys/class/power_supply/usb/input_current_limit",
            "/sys/class/power_supply/main/voltage_max",
            "/sys/class/power_supply/main/input_current_limit",
            "/sys/devices/platform/odm/odm:tran_battery/pcb_thermal_debug",
            "/sys/devices/platform/tran_battery/pcb_thermal_debug",
            "/sys/devices/platform/odm/odm:tran_battery/Charging_CallState",
            "/sys/devices/platform/tran_battery/Charging_CallState",
            "/sys/devices/platform/pca_dv2_algo/dv2_debug",
            "/sys/devices/platform/battery/Battery_Temperature",
            "/sys/devices/platform/google,battery/charge_stop_level",
            "/sys/devices/platform/google,charger/charge_stop_level",
            "/sys/class/thermal/thermal_message",
        ];
        for &node in EXTRA_VENDORS {
            if Path::new(node).exists() {
                discovered.push(node.to_string());
            }
        }

        discovered.sort();
        discovered.dedup();
        discovered
    }

    /// Discovers physical charging ICs (Direct Charge Pumps, Primary Buck Converters,
    /// and OEM Vendor Subsystems) by scanning kernel bus drivers (/sys/bus/i2c/drivers,
    /// /sys/bus/platform/drivers) and power_supply classes with zero hardcoding.
    pub fn scan_charging_hardware_chips() -> DiscoveredChargerTopology {
        let mut primary_buck: Option<String> = None;
        let mut charge_pumps: Vec<String> = Vec::new();
        let mut vendor_controllers: Vec<String> = Vec::new();

        // 1. Direct Charge Pumps (Switched Capacitor 2:1 / 4:1)
        const PUMP_DEVICES: &[(&str, &str)] = &[
            ("rt9759", "Direct Charge Pump (RT9759 2:1)"),
            ("smb1390", "Qualcomm SMB1390 Dual-Pump"),
            ("smb1396", "Qualcomm SMB1396 Dual-Pump"),
            ("smb1398", "Qualcomm SMB1398 Dual-Pump"),
            ("smb1395", "Qualcomm SMB1395 Dual-Pump"),
            ("ln8000", "Lion Semi LN8000 Direct Pump"),
            ("ln8282", "Lion Semi LN8282 Direct Pump"),
            ("sc8551", "Southchip SC8551 Direct Pump"),
            ("sc8547", "Southchip SC8547 Direct Pump"),
            ("sc8571", "Southchip SC8571 Direct Pump"),
            ("bq25970", "TI BQ25970 8A Direct Pump"),
            ("bq25980", "TI BQ25980 12A Direct Pump"),
            ("pca9468", "NXP PCA9468 Direct Charger"),
            ("nu1619", "NuVolta NU1619 Direct Pump"),
            ("hl7132", "Halo Micro HL7132 Direct Pump"),
        ];

        for &(driver_name, label) in PUMP_DEVICES {
            let i2c_path = format!("/sys/bus/i2c/drivers/{}", driver_name);
            let ps_path = format!("{}/{}", PS_DIR, driver_name);
            let plat_path = format!("/sys/bus/platform/drivers/{}", driver_name);
            if Path::new(&i2c_path).exists() || Path::new(&ps_path).exists() || Path::new(&plat_path).exists() {
                charge_pumps.push(label.to_string());
            }
        }
        if charge_pumps.is_empty() {
            if Path::new("/sys/class/power_supply/charge_pump").exists()
                || Path::new("/sys/class/power_supply/cp-standalone").exists()
            {
                charge_pumps.push("Direct Charge Pump (Universal 2:1)".to_string());
            }
        }

        // 2. Primary Switching Buck Converters
        const BUCK_DEVICES: &[(&str, &str)] = &[
            ("rt9471", "Switching Buck Converter (RT9471)"),
            ("rt9490", "Switching Buck Converter (RT9490 5A)"),
            ("mt6370_pmu_charger", "MediaTek MT6370 PMU Buck"),
            ("mt6370_pmu", "MediaTek MT6370 PMU Buck"),
            ("mt6360_pmu_charger", "MediaTek MT6360 PMU Buck"),
            ("mt6360_pmu", "MediaTek MT6360 PMU Buck"),
            ("mt6375_pmu", "MediaTek MT6375 PMU Buck"),
            ("max77759", "Maxim MAX77759 PMIC Buck"),
            ("max77705", "Maxim MAX77705 PMIC Buck"),
            ("max77958", "Maxim MAX77958 PMIC Buck"),
            ("bq25890", "TI BQ25890 Switching Buck"),
            ("bq25790", "TI BQ25790 Switching Buck"),
            ("smb1351", "Qualcomm SMB1351 Buck"),
            ("smb1355", "Qualcomm SMB1355 Buck"),
            ("smb1381", "Qualcomm SMB1381 Buck"),
            ("pm8150b_charger", "Qualcomm PM8150B Buck"),
            ("pm8350b_charger", "Qualcomm PM8350B Buck"),
            ("pm7250b_charger", "Qualcomm PM7250B Buck"),
            ("s2mu106", "Samsung Shannon S2MU106 PMIC"),
            ("s2mu004", "Samsung Shannon S2MU004 PMIC"),
        ];

        for &(driver_name, label) in BUCK_DEVICES {
            let i2c_path = format!("/sys/bus/i2c/drivers/{}", driver_name);
            let ps_path = format!("{}/{}", PS_DIR, driver_name);
            let plat_path = format!("/sys/bus/platform/drivers/{}", driver_name);
            if Path::new(&i2c_path).exists() || Path::new(&ps_path).exists() || Path::new(&plat_path).exists() {
                primary_buck = Some(label.to_string());
                break;
            }
        }
        if primary_buck.is_none() {
            if Path::new("/sys/class/qcom-battery").exists() || Self::is_qualcomm_soc() {
                primary_buck = Some("Qualcomm PMIC (PM660/PM8150/PM6150 Buck)".to_string());
            } else if Path::new("/sys/devices/platform/charger").exists() {
                primary_buck = Some("MediaTek Switching Buck".to_string());
            } else if Path::new("/sys/class/power_supply/sec-battery").exists() {
                primary_buck = Some("Samsung PMIC Buck (Shannon/Maxim)".to_string());
            }
        }

        // 3. Vendor Subsystem Controllers
        const VENDOR_DEVICES: &[(&str, &str)] = &[
            ("tran_battery", "Transsion Dual-Engine Controller"),
            ("pca_mtk_chg", "Transsion DV2 Dual-Pump Controller"),
            ("pca_dv2_algo", "Transsion DV2 Algorithm Engine"),
            ("oplus_chg", "OPPO/Realme SuperVOOC Engine"),
            ("google,battery", "Google Pixel Battery Controller"),
            ("google,charger", "Google Pixel Charger Controller"),
            ("sec-battery", "Samsung SEC Battery Controller"),
            ("qcom-battery", "Qualcomm Battery Subsystem"),
        ];

        for &(driver_name, label) in VENDOR_DEVICES {
            let plat_path = format!("/sys/bus/platform/drivers/{}", driver_name);
            let dev_plat = format!("/sys/devices/platform/{}", driver_name);
            let odm_plat = format!("/sys/devices/platform/odm/odm:{}", driver_name);
            let ps_path = format!("{}/{}", PS_DIR, driver_name);
            if Path::new(&plat_path).exists() || Path::new(&dev_plat).exists() || Path::new(&odm_plat).exists() || Path::new(&ps_path).exists() {
                vendor_controllers.push(label.to_string());
            }
        }

        charge_pumps.sort();
        charge_pumps.dedup();
        vendor_controllers.sort();
        vendor_controllers.dedup();

        let summary = match (&charge_pumps.first(), &primary_buck) {
            (Some(pump), Some(buck)) => format!("{} + {}", pump, buck),
            (Some(pump), None) => pump.to_string(),
            (None, Some(buck)) => buck.to_string(),
            (None, None) => "Switching Buck Converter (Universal Linux)".to_string(),
        };

        DiscoveredChargerTopology {
            primary_buck,
            charge_pumps,
            vendor_controllers,
            summary,
            scanned_nodes_count: 0,
        }
    }

    pub(crate) fn resolve_active_ic(
        is_chg: bool,
        adpv_mv: i64,
        cur_ma: i64,
        is_bypass_or_full: bool,
        is_transsion: bool,
        rfc_auth: bool,
        chgtyp: &str,
        topology: &DiscoveredChargerTopology,
        is_xiaomi: bool,
        is_samsung: bool,
        is_pd_active: bool,
        has_transsion_pump_node: bool,
        has_smb1390: bool,
        has_xiaomi_pump_node: bool,
        is_qcom: bool,
    ) -> String {
        if !is_chg {
            return "Unknown / Standby".to_string();
        }

        let transsion_buck_only = is_transsion && !rfc_auth && chgtyp != "9";
        let pump_active = !is_bypass_or_full
            && !transsion_buck_only
            && (adpv_mv >= 6500
                || (cur_ma >= 2500 && (rfc_auth || chgtyp == "9" || is_pd_active)));

        match (topology.charge_pumps.first(), topology.primary_buck.as_ref()) {
            (Some(pump), Some(buck)) => {
                if pump_active {
                    pump.clone()
                } else {
                    buck.clone()
                }
            }
            (Some(pump), None) => {
                if pump_active || !is_transsion {
                    pump.clone()
                } else {
                    "Switching Buck Converter (RT9471)".to_string()
                }
            }
            (None, Some(buck))
                if !buck.is_empty()
                    && buck != "Unknown"
                    && !buck.starts_with("Switching Buck Converter (Universal") =>
            {
                buck.clone()
            }
            _ => {
                if is_transsion && (rfc_auth || chgtyp == "9" || has_transsion_pump_node) {
                    if pump_active {
                        "Direct Charge Pump (RT9759 2:1)".to_string()
                    } else {
                        "Switching Buck Converter (RT9471)".to_string()
                    }
                } else if has_smb1390 {
                    "Qualcomm SMB1390 Dual-Pump".to_string()
                } else if is_xiaomi && has_xiaomi_pump_node {
                    "Xiaomi HyperCharge Dual-Pump (LN8000/SC8551)".to_string()
                } else if is_xiaomi && is_qcom {
                    "Xiaomi Quick Charge PMIC".to_string()
                } else if is_qcom {
                    "Qualcomm PMIC (PM660/PM8150/PM6150 Buck)".to_string()
                } else if is_samsung {
                    "Samsung PMIC Buck (Shannon/Maxim)".to_string()
                } else {
                    topology.summary.clone()
                }
            }
        }
    }
    #[inline]
    fn set_perm(path: &str, mode: u32) -> bool {
        #[cfg(unix)]
        {
            if let Ok(meta) = fs::metadata(path) {
                let effective_mode = if meta.is_dir() {
                    (mode & 0o777) | 0o111
                } else {
                    mode
                };
                let mut perms = meta.permissions();
                perms.set_mode(effective_mode);
                return fs::set_permissions(path, perms).is_ok();
            }
            false
        }
        #[cfg(not(unix))]
        {
            let _ = (path, mode);
            true
        }
    }

    /// Guarantees that Android Health HAL and BatteryService can always traverse and inspect power_supply sysfs nodes.
    pub fn ensure_power_supply_traversal() {
        let now_sec = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map(|d| d.as_secs())
            .unwrap_or(0);
        let last = LAST_PS_TRAVERSAL_EPOCH.load(Ordering::Relaxed);
        if last > 0 && now_sec.saturating_sub(last) < 60 {
            return;
        }
        LAST_PS_TRAVERSAL_EPOCH.store(now_sec, Ordering::Relaxed);

        const CRITICAL_DIRS: &[&str] = &[
            "/sys/class/power_supply",
            "/sys/class/qcom-battery",
            "/sys/devices/platform/battery",
            "/sys/devices/platform/battery/power_supply",
            "/sys/devices/platform/battery/power_supply/battery",
            "/sys/devices/platform/charger",
            "/sys/devices/platform/mt_charger",
            "/sys/devices/platform/mt_charger/power_supply",
            "/sys/devices/platform/odm/odm:tran_battery",
            "/sys/devices/platform/odm/odm:tran_battery/power_supply",
        ];
        for &dir in CRITICAL_DIRS {
            if Path::new(dir).is_dir() {
                Self::set_perm(dir, 0o755);
            }
        }
        if let Ok(entries) = fs::read_dir("/sys/class/power_supply") {
            for entry in entries.flatten() {
                let p = entry.path();
                if p.is_dir() {
                    Self::set_perm(&p.to_string_lossy(), 0o755);
                }
            }
        }
    }

    #[inline]
    pub fn unlock_node(path: &str) -> bool {
        if !Path::new(path).exists() {
            return false;
        }
        Self::set_perm(path, 0o644)
    }

    #[inline]
    pub fn read_node(path: &str) -> Option<String> {
        SysfsReader::read_trimmed(path).ok().filter(|s| !s.is_empty())
    }

    #[inline]
    pub fn read_i64(path: &str) -> Option<i64> {
        Self::read_node(path)?.parse::<i64>().ok()
    }

    #[inline]
    pub fn write_node(path: &str, val: &str) -> bool {
        if !Path::new(path).exists() {
            return false;
        }
        if let Some(curr) = Self::read_node(path) {
            let curr_trimmed = curr.trim();
            let val_trimmed = val.trim();
            if curr_trimmed == val_trimmed {
                return true;
            }
            if let (Ok(curr_num), Ok(val_num)) = (
                curr_trimmed.parse::<u64>().or_else(|_| u64::from_str_radix(curr_trimmed.trim_start_matches("0x"), 16)),
                val_trimmed.parse::<u64>().or_else(|_| u64::from_str_radix(val_trimmed.trim_start_matches("0x"), 16)),
            ) {
                if curr_num == val_num {
                    return true;
                }
            }
        }
        if fs::write(path, val).is_ok() {
            return true;
        }
        Self::set_perm(path, 0o644);
        fs::write(path, val).is_ok()
    }

    #[inline]
    pub fn write_node_lock(path: &str, val: &str) -> bool {
        if !Path::new(path).exists() {
            return false;
        }
        if let Some(curr) = Self::read_node(path) {
            let curr_trimmed = curr.trim();
            let val_trimmed = val.trim();
            if curr_trimmed == val_trimmed {
                Self::set_perm(path, 0o444);
                return true;
            }
            if let (Ok(curr_num), Ok(val_num)) = (
                curr_trimmed.parse::<u64>().or_else(|_| u64::from_str_radix(curr_trimmed.trim_start_matches("0x"), 16)),
                val_trimmed.parse::<u64>().or_else(|_| u64::from_str_radix(val_trimmed.trim_start_matches("0x"), 16)),
            ) {
                if curr_num == val_num {
                    Self::set_perm(path, 0o444);
                    return true;
                }
            }
        }
        Self::set_perm(path, 0o644);
        let write_ok = fs::write(path, val).is_ok();
        if write_ok {
            Self::set_perm(path, 0o444);
            true
        } else {
            Self::set_perm(path, 0o644);
            false
        }
    }

    /// MediaTek kernel `store_input_current`, `store_chg1_current`, and `store_chg2_current`
    /// parse user writes in microamperes (uA) in decimal (e.g. 6000 mA -> 6,000,000 uA -> "6000000").
    #[inline]
    pub fn format_mtk_charger_hex_ua(ma: u32) -> String {
        ((ma as u64) * 1000).to_string()
    }

    /// Safely ensures MediaTek PMIC power path and battery charging are enabled without
    /// redundant I2C register writes when already enabled.
    /// On Transsion/MediaTek 33W Direct Charge (`pca_dv2_algo` / `RT9759`), the 2:1 charge pump
    /// turns OFF the primary 5V buck converter (`rt9471_enable_charging(0)`). Unconditionally
    /// writing `"1 0"` to `current_cmd` or `"0"` to `OTG_CTL` every second forces `rt9471` back ON
    /// and triggers `usb_switch_psy_notifier_cb`, immediately aborting `dv2_algo_task`!
    pub fn ensure_mtk_power_path_enabled() {
        Self::set_perm("/proc/mtk_battery_cmd/en_power_path", 0o644);
        let pwr_path = Self::read_node("/proc/mtk_battery_cmd/en_power_path").unwrap_or_default();
        if pwr_path.trim() != "1" && !pwr_path.trim().ends_with(" 1") {
            Self::write_node("/proc/mtk_battery_cmd/en_power_path", "1");
        }

        Self::set_perm("/proc/mtk_battery_cmd/current_cmd", 0o644);
        let cur_cmd = Self::read_node("/proc/mtk_battery_cmd/current_cmd").unwrap_or_default();
        if cur_cmd.trim() != "1 0" && cur_cmd.trim() != "0 0" && !cur_cmd.is_empty() {
            Self::write_node("/proc/mtk_battery_cmd/current_cmd", "1 0");
        }

        let otg_ctl_path = "/sys/devices/platform/odm/odm:tran_battery/OTG_CTL";
        if Path::new(otg_ctl_path).exists() {
            let otg_val = Self::read_node(otg_ctl_path).unwrap_or_default();
            if otg_val.trim() != "0" && !otg_val.is_empty() {
                Self::write_node(otg_ctl_path, "0");
            }
        }
    }

    /// Dynamically enables or disables Battery Charging Current Throttling (BCCT) cooling devices.
    pub fn set_bcct_throttle(throttle: bool) {
        let val = if throttle { "1" } else { "0" };
        if let Ok(entries) = fs::read_dir("/sys/class/thermal") {
            for entry in entries.flatten() {
                let name = entry.file_name();
                let name_str = name.to_string_lossy();
                if name_str.starts_with("cooling_device") {
                    let type_path = format!("/sys/class/thermal/{}/type", name_str);
                    if let Ok(t) = fs::read_to_string(&type_path) {
                        let t_lower = t.trim().to_lowercase();
                        // CRITICAL SAFETY GUARD: NEVER touch sysrst, shutdown, or reset cooling devices!
                        if t_lower.contains("sysrst") || t_lower.contains("shutdown") || t_lower.contains("rst") {
                            continue;
                        }
                        if t_lower.contains("bcct")
                            || t_lower.contains("abcct")
                            || t_lower == "battery"
                            || t_lower.contains("battery_charge")
                            || t_lower.contains("charging")
                        {
                            let cur_path = format!("/sys/class/thermal/{}/cur_state", name_str);
                            if throttle {
                                Self::set_perm(&cur_path, 0o644);
                                Self::write_node(&cur_path, val);
                            } else {
                                Self::write_node_lock(&cur_path, "0");
                            }
                        }
                    }
                }
            }
        }
    }

    /// Restores write permissions to BCCT cooling devices so the kernel can manage them.
    pub fn unlock_bcct() {
        if let Ok(entries) = fs::read_dir("/sys/class/thermal") {
            for entry in entries.flatten() {
                let name = entry.file_name();
                let name_str = name.to_string_lossy();
                if name_str.starts_with("cooling_device") {
                    let type_path = format!("/sys/class/thermal/{}/type", name_str);
                    if let Ok(t) = fs::read_to_string(&type_path) {
                        let t_lower = t.trim().to_lowercase();
                        if t_lower.contains("sysrst") || t_lower.contains("shutdown") || t_lower.contains("rst") {
                            continue;
                        }
                        if t_lower.contains("bcct")
                            || t_lower.contains("abcct")
                            || t_lower == "battery"
                            || t_lower.contains("battery_charge")
                            || t_lower.contains("charging")
                        {
                            let cur_path = format!("/sys/class/thermal/{}/cur_state", name_str);
                            Self::set_perm(&cur_path, 0o644);
                            let _ = fs::write(&cur_path, "0");
                            Self::set_perm(&cur_path, 0o644);
                        }
                    }
                }
            }
        }
    }

    /// Sends SIGSTOP (19) or SIGCONT (18) to matching processes by scanning `/proc` in pure Rust
    /// without spawning `pgrep` or `killall`.
    pub fn signal_processes(patterns: &[&str], stop: bool) {
        #[cfg(unix)]
        {
            let sig = if stop { 19 } else { 18 }; // SIGSTOP = 19, SIGCONT = 18
            if let Ok(entries) = fs::read_dir("/proc") {
                for entry in entries.flatten() {
                    let fname = entry.file_name();
                    let pid_str = fname.to_string_lossy();
                    if let Ok(pid) = pid_str.parse::<i32>() {
                        if pid <= 1 {
                            continue;
                        }
                        let mut matches = false;
                        let mut cmd = String::new();
                        let cmdline_path = format!("/proc/{}/cmdline", pid);
                        if let Ok(bytes) = fs::read(&cmdline_path) {
                            cmd = String::from_utf8_lossy(&bytes).to_lowercase();
                            if patterns.iter().any(|p| cmd.contains(p)) {
                                matches = true;
                            }
                        }
                        if !matches {
                            let comm_path = format!("/proc/{}/comm", pid);
                            if let Ok(bytes) = fs::read(&comm_path) {
                                let comm = String::from_utf8_lossy(&bytes).to_lowercase();
                                if patterns.iter().any(|p| comm.contains(p)) {
                                    matches = true;
                                }
                            }
                        }
                        if matches {
                            // Critical Guard: NEVER stop system server, Android hardware thermal HAL, thermal-engine, or core services
                            if stop
                                && (cmd.contains("hardware.thermal")
                                    || cmd.contains("thermal@")
                                    || cmd.contains("system_server")
                                    || cmd.contains("init")
                                    || cmd.contains("thermal-engine"))
                            {
                                continue;
                            }
                            unsafe {
                                let _ = kill(pid, sig);
                            }
                        }
                    }
                }
            }
        }
        #[cfg(not(unix))]
        {
            let _ = (patterns, stop);
        }
    }

    /// Checks whether Hyper / Extreme charging mode is configured and a power cable is physically connected.
    pub fn is_hyper_charging_active() -> bool {
        if !Self::is_hardware_plugged() || Path::new("/dev/lynx_bypass_active").exists() {
            return false;
        }
        let cfg = ConfigStore::load_charging_config();
        !cfg.bypass_enabled && (cfg.charging_mode == "hyper" || cfg.extreme_charging_enabled)
    }

    pub(crate) fn classify_is_laptop_port(
        chg_type: &str,
        usb_type: &str,
        real_type: &str,
        usb_cmax: i64,
        adpv_mv: i64,
        pd_active: bool,
        typec_pd: bool,
        udc_configured: bool,
        plugged_elapsed: u64,
    ) -> bool {
        if chg_type == "4" || chg_type == "9" || chg_type == "5" || chg_type == "7" {
            return false;
        }
        if pd_active || typec_pd {
            return false;
        }
        let usb_u = usb_type.trim().to_ascii_uppercase();
        let real_u = real_type.trim().to_ascii_uppercase();
        // Fast-charge adapters (`PD`/`DCP`/`HVDCP`) take strict precedence even when
        // `usb/type` still reads `"USB"` transiently during BC1.2/QC cold-plug transition.
        if real_u.contains("PD")
            || real_u.contains("DCP")
            || real_u.contains("HVDCP")
            || usb_u.contains("PD")
            || usb_u.contains("DCP")
            || usb_u.contains("HVDCP")
        {
            return false;
        }
        if real_u.contains("SDP")
            || real_u.contains("CDP")
            || real_u.contains("PC")
            || usb_u.contains("SDP")
            || usb_u.contains("CDP")
            || usb_u.contains("PC")
        {
            return true;
        }
        let bare_usb = real_u == "USB"
            || real_u == "USB_FLOAT"
            || (real_u.is_empty() && usb_u == "USB");
        if bare_usb && usb_cmax <= 900_000 && adpv_mv < 6500 {
            // Confirm enumerated PC USB host immediately via UDC state; otherwise wait 3s for APSD
            // to settle so cold-plugged wall chargers are never prematurely capped to 1500mA at t=0s.
            return udc_configured || plugged_elapsed >= 3;
        }
        false
    }

    pub(crate) fn needs_udc_probe(
        chg_type: &str,
        usb_type: &str,
        real_type: &str,
        usb_cmax: i64,
        adpv_mv: i64,
        pd_active: bool,
        typec_pd: bool,
    ) -> bool {
        if chg_type == "4" || chg_type == "9" || chg_type == "5" || chg_type == "7" {
            return false;
        }
        if pd_active || typec_pd {
            return false;
        }
        let usb_u = usb_type.trim().to_ascii_uppercase();
        let real_u = real_type.trim().to_ascii_uppercase();
        if real_u.contains("PD")
            || real_u.contains("DCP")
            || real_u.contains("HVDCP")
            || usb_u.contains("PD")
            || usb_u.contains("DCP")
            || usb_u.contains("HVDCP")
            || real_u.contains("SDP")
            || real_u.contains("CDP")
            || real_u.contains("PC")
            || usb_u.contains("SDP")
            || usb_u.contains("CDP")
            || usb_u.contains("PC")
        {
            return false;
        }
        let bare_usb = real_u == "USB"
            || real_u == "USB_FLOAT"
            || (real_u.is_empty() && usb_u == "USB");
        bare_usb && usb_cmax <= 900_000 && adpv_mv < 6500
    }

    fn is_udc_host_configured() -> bool {
        let mut saw_udc_state = false;
        if let Ok(entries) = fs::read_dir("/sys/class/udc") {
            for entry in entries.flatten() {
                if let Some(st) = Self::read_node(&entry.path().join("state").to_string_lossy()) {
                    saw_udc_state = true;
                    if st.trim().eq_ignore_ascii_case("configured") {
                        return true;
                    }
                }
            }
        }
        if saw_udc_state {
            return false;
        }
        Self::read_node("/sys/class/android_usb/android0/state")
            .or_else(|| Self::read_node("/sys/devices/virtual/android_usb/android0/state"))
            .map(|s| s.trim().eq_ignore_ascii_case("configured"))
            .unwrap_or(false)
    }

    /// Checks if connected power source is a laptop / computer USB port (SDP/CDP).
    pub fn is_laptop_port() -> bool {
        let chg_type = Self::read_node(&format!("{}/Charger_Type", MTK_DIR)).unwrap_or_default();
        let usb_type = Self::read_node(&format!("{}/type", USB_DIR)).unwrap_or_default();
        let real_type = Self::read_node(&format!("{}/real_type", USB_DIR)).unwrap_or_default();
        let usb_cmax = Self::read_i64(&format!("{}/current_max", USB_DIR)).unwrap_or(500_000);
        let adpv = Self::read_i64(&format!("{}/ADC_Charger_Voltage", MTK_DIR))
            .or_else(|| Self::read_i64(&format!("{}/voltage_now", USB_DIR)))
            .unwrap_or(0);
        let adpv_mv = if adpv > 100_000 { adpv / 1000 } else { adpv };
        let pd_active = Self::read_node(&format!("{}/pd_active", USB_DIR))
            .map(|v| v.trim() != "0" && !v.is_empty())
            .unwrap_or(false);
        let typec_pd = Self::read_node("/sys/class/typec/port0-partner/supports_usb_power_delivery")
            .map(|v| v.trim().eq_ignore_ascii_case("yes"))
            .unwrap_or(false);
        let udc_configured = if Self::needs_udc_probe(
            &chg_type,
            &usb_type,
            &real_type,
            usb_cmax,
            adpv_mv,
            pd_active,
            typec_pd,
        ) {
            Self::is_udc_host_configured()
        } else {
            false
        };
        let now_sec = SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_secs()).unwrap_or(0);
        let plugged_at = PLUGGED_AT_EPOCH.load(Ordering::Relaxed);
        let plugged_elapsed = if plugged_at > 0 { now_sec.saturating_sub(plugged_at) } else { 999 };
        Self::classify_is_laptop_port(
            &chg_type,
            &usb_type,
            &real_type,
            usb_cmax,
            adpv_mv,
            pd_active,
            typec_pd,
            udc_configured,
            plugged_elapsed,
        )
    }

    /// Detects whether an active USB Power Delivery (USB-PD / Type-C PD / PPS) contract is established.
    pub fn is_usb_pd_active() -> bool {
        // 1. Direct sysfs pd_active markers
        for path in &[
            format!("{}/pd_active", USB_DIR),
            format!("{}/pd_active", BATT_DIR),
            format!("{}/pd_active", MAIN_DIR),
            "/sys/class/typec/pd_active".to_string(),
        ] {
            if let Some(val) = Self::read_node(path) {
                let v = val.trim();
                if v == "1" || v == "2" {
                    return true;
                }
            }
        }

        // 2. Type-C Partner PD support
        for path in &[
            "/sys/class/typec/port0-partner/supports_usb_power_delivery",
            "/sys/class/typec/port0/partner/supports_usb_power_delivery",
            "/sys/class/typec/port1-partner/supports_usb_power_delivery",
        ] {
            if let Some(val) = Self::read_node(path) {
                if val.trim().eq_ignore_ascii_case("yes") {
                    return true;
                }
            }
        }

        // 3. USB type strings (contains "PD" or "PPS")
        for path in &[
            format!("{}/real_type", USB_DIR),
            format!("{}/type", USB_DIR),
            format!("{}/usb_type", USB_DIR),
            format!("{}/typec_mode", USB_DIR),
            format!("{}/real_type", MAIN_DIR),
        ] {
            if let Some(val) = Self::read_node(path) {
                let u = val.to_uppercase();
                if u.contains("PD") || u.contains("PPS") || u.contains("POWER DELIVERY") {
                    return true;
                }
            }
        }

        // 4. MediaTek Charger_Type enum uses 4=STANDARD_CHARGER (5V DCP) and 7=APPLE_0_5A,
        // NOT USB-PD; only explicit PD/PPS sysfs nodes indicate an active PD contract.

        // 5. QC 4 / 4+ / 5 (which run natively over USB-PD / PPS)
        for path in &[
            format!("{}/quick_charge_type", USB_DIR),
            format!("{}/qc_type", QC_DIR),
        ] {
            if let Some(val) = Self::read_node(path) {
                let v = val.trim();
                if v == "4" || v == "5" || v.contains("QC4") || v.contains("QC5") {
                    return true;
                }
            }
        }

        false
    }

    /// Checks if device is in USB OTG or Reverse Charging host mode.
    pub fn is_otg_active() -> bool {
        let ptyp = Self::read_node(&format!("{}/type", USB_DIR))
            .or_else(|| Self::read_node(&format!("{}/real_type", USB_DIR)))
            .unwrap_or_default()
            .to_uppercase();
        // Some MTK/Transsion kernels keep OTG_CTL asserted while the charger
        // input pump is active. A verified sink connection is stronger evidence
        // than that ambiguous control bit, so do not suppress charging policies.
        let sink_online = Self::read_node(&format!("{}/online", USB_DIR)).as_deref() == Some("1")
            || Self::read_node(&format!("{}/ac/online", PS_DIR)).as_deref() == Some("1")
            || Self::read_node(&format!("{}/charger/online", PS_DIR)).as_deref() == Some("1");
        let batt_status = Self::read_node(&format!("{}/status", BATT_DIR)).unwrap_or_default();
        let adpv = Self::read_i64(&format!("{}/ADC_Charger_Voltage", MTK_DIR))
            .or_else(|| Self::read_i64("/sys/devices/platform/odm/odm:tran_battery/Pump_Express_VCharger"))
            .or_else(|| Self::read_i64(&format!("{}/voltage_now", USB_DIR)))
            .or_else(|| Self::read_i64(&format!("{}/charger_voltage", BATT_DIR)))
            .or_else(|| Self::read_i64(&format!("{}/voltage_now", MAIN_DIR)))
            .unwrap_or(0);
        let adpv_clean = if adpv > 100_000 { adpv / 1000 } else { adpv };
        if sink_online || batt_status == "Charging" || adpv_clean >= 3500 {
            return false;
        }

        if ptyp.contains("OTG") {
            return true;
        }

        if let Some(otg_ctl) = Self::read_node("/sys/devices/platform/odm/odm:tran_battery/OTG_CTL")
            .or_else(|| Self::read_node("/sys/devices/platform/tran_battery/OTG_CTL"))
        {
            if otg_ctl.trim() == "1" {
                return true;
            }
        }
        false
    }

    /// Dynamically probes and caches the PMIC's hardware current ceiling (in mA) before override.
    /// Supports ultra-fast devices (100W–240W, dual-cell 2S up to 25,000 mA).
    pub fn probe_hardware_ceiling_ma() -> u32 {
        let cache_file = "/dev/lynx_orig_chg_max";
        if let Some(cached) = Self::read_i64(cache_file) {
            if (3500..=30000).contains(&cached) {
                return cached as u32;
            }
        }
        let mut max_ma = 0u32;
        for node in &[
            "/sys/class/power_supply/battery/constant_charge_current_max",
            "/sys/class/power_supply/main/constant_charge_current_max",
            "/sys/class/power_supply/usb/hw_current_max",
            "/sys/devices/platform/charger/chg1_current",
            "/sys/devices/platform/charger/input_current",
        ] {
            if let Some(val) = Self::read_i64(node) {
                let ma = if val > 100_000 {
                    (val / 1000) as u32
                } else if val > 10_000 && val <= 30_000 {
                    val as u32
                } else if val > 30_000 {
                    (val / 1000) as u32
                } else {
                    val as u32
                };
                if ma > max_ma && ma <= 30_000 {
                    max_ma = ma;
                }
            }
        }
        // Dual-cell 2S detection (> 7.0V nominal battery voltage)
        let volt_raw = Self::read_i64(&format!("{}/voltage_now", BATT_DIR)).unwrap_or(0);
        let volt_mv = if volt_raw > 100_000 { volt_raw / 1000 } else { volt_raw };
        let is_dual_cell = volt_mv >= 7000 && volt_mv <= 12000;

        let has_tran_hw = Path::new("/sys/devices/platform/odm/odm:tran_battery").exists()
            || Path::new("/sys/devices/platform/tran_battery").exists()
            || Path::new("/sys/bus/i2c/drivers/rt9759").exists()
            || Path::new("/sys/devices/platform/charger/BN_TestMode").exists();

        let resolved = if max_ma >= 3500 {
            max_ma
        } else if is_dual_cell {
            12000
        } else if has_tran_hw {
            // Transsion Direct Charge Pump (RT9759 33W pump) supports 6000-7000mA
            7000
        } else {
            let silicon_ma = (Self::probe_silicon_charge_ceiling_ua() / 1000) as u32;
            silicon_ma.max(3000)
        };
        let _ = fs::write(cache_file, resolved.to_string());
        resolved
    }

    #[inline]
    pub(crate) fn is_qcom_smb2_or_pm660() -> bool {
        Path::new("/sys/bus/platform/drivers/qcom,qpnp-smb2").exists()
            || Path::new("/sys/bus/platform/drivers/pm660_charger").exists()
    }

    #[inline]
    pub(crate) fn should_retry_probe_readback(readback_ua: u64) -> bool {
        readback_ua < 2_800_000
    }

    #[inline]
    pub(crate) fn should_reapply_qcom_fcc(
        cur_fcc: i64,
        target_ua: i64,
        cur_cap: u32,
        batt_temp_c: f32,
    ) -> bool {
        if cur_fcc <= 0 {
            return false;
        }
        if cur_fcc < (target_ua - 200_000) {
            return true;
        }
        // Preserve full real-world Hyper speed during normal warm operation (<= 55°C),
        // stepping down strictly at >= 100% SoC (anti-flap float) or genuine overheat hazard (>= 55.5°C).
        (cur_cap >= 100 || batt_temp_c >= 55.5) && cur_fcc > (target_ua + 200_000)
    }

    #[inline]
    pub(crate) fn should_qcom_hyper_invariants_pass(
        susp: &str,
        en: &str,
        direct_ok: bool,
        cur_cap: u32,
        cur_now_ma: i64,
        adpv_mv: i64,
        plugged_elapsed: u64,
        is_pc: bool,
        is_pd: bool,
        cur_fcc: i64,
        cur_usb: i64,
    ) -> bool {
        if susp != "0" || en != "1" || !direct_ok {
            return false;
        }
        // Align invariant floor with calculate_adaptive_charge_current_ma() across all SoC tiers
        // so normal adaptive CV steps (e.g. 2400mA at 85%+) never trigger a 4s re-init storm.
        let min_fcc_ua = if is_pc {
            500_000
        } else if cur_cap >= 95 {
            1_000_000
        } else if cur_cap >= 90 {
            1_600_000
        } else if cur_cap >= 85 {
            2_200_000
        } else {
            2_500_000
        };
        let in_negotiation = plugged_elapsed < 10 || is_pd || is_pc || adpv_mv >= 6500;
        let fcc_ok = cur_fcc == 0 || cur_fcc >= min_fcc_ua || is_pd || plugged_elapsed < 6;
        // On single-PMIC Qualcomm (smb2), `usb/current_max` reads back settled AICL.
        // When VBUS is already drooping below 4.6V (`adpv_mv > 0 && adpv_mv < 4600`), AICL
        // has physically hit the cable/adapter brownout ceiling — do NOT trigger a 4s re-init loop.
        // Only treat it as choked when genuinely stuck below 1.5A with healthy VBUS (>= 4.6V).
        let aicl_vbus_bound = adpv_mv > 0 && adpv_mv < 4600;
        let usb_ok = cur_now_ma >= 2400 || in_negotiation || aicl_vbus_bound || cur_usb == 0 || cur_usb >= 1_500_000;
        fcc_ok && usb_ok
    }

    #[inline]
    pub(crate) fn should_hold_qcom_coldplug_soft_ramp(
        is_qcom_single: bool,
        plugged_elapsed: u64,
        adpv_mv: i64,
        is_pd: bool,
        is_pc: bool,
        cur_cap: u32,
        real_type: &str,
    ) -> bool {
        if !is_qcom_single || is_pd || is_pc || cur_cap >= 90 || (adpv_mv >= 6000) {
            return false;
        }
        // Let initial hardware APSD (0-2s) identify DCP vs HVDCP before slamming full load.
        if plugged_elapsed < 2 {
            return true;
        }
        // Extend up to 4s ONLY for active HVDCP negotiation with healthy VBUS (>= 4.7V)
        // so `hvdcp_opti` passes `S_OPTI_DP_PULSE` cleanly without holding back 5V DCP cold charges.
        let is_hvdcp = real_type.to_ascii_uppercase().contains("HVDCP");
        plugged_elapsed < 4 && is_hvdcp && adpv_mv >= 4700
    }

    #[inline]
    pub(crate) fn should_trigger_qcom_aicl_kick(
        cur_cap: u32,
        cur_now_ma: i64,
        cur_usb_ua: i64,
        adpv_mv: i64,
        plugged_elapsed: u64,
        secs_since_last_kick: u64,
        kick_attempts: i64,
    ) -> bool {
        if plugged_elapsed < 10 || cur_cap >= 85 || secs_since_last_kick < 300 || kick_attempts >= 2 {
            return false;
        }
        if adpv_mv >= 6500 || cur_now_ma >= 2000 {
            return false;
        }
        // On qpnp-smb2, kicking rerun_aicl while VBUS has already sagged < 4.6V under load
        // drops settled ICL downward (e.g. 1.85A -> 1.60A). Only kick if genuinely choked < 1.5A
        // while VBUS still has >= 4.6V headroom to step upward cleanly.
        cur_usb_ua > 0 && cur_usb_ua < 1_500_000 && adpv_mv >= 4600
    }

    pub(crate) fn pick_charge_control_limit_value(max_val: Option<i64>, effective_ua_str: &str) -> Option<String> {
        match max_val {
            Some(m) if (0..=20).contains(&m) => Some("0".to_string()),
            Some(m) if m >= 500_000 => Some(effective_ua_str.to_string()),
            Some(_) => None,
            None => Some("0".to_string()),
        }
    }

    fn clear_charge_control_limit(node: &str, effective_ua_str: &str) {
        let sibling_max = Path::new(node)
            .parent()
            .map(|p| p.join("charge_control_limit_max"))
            .and_then(|p| Self::read_i64(&p.to_string_lossy()));
        if let Some(val) = Self::pick_charge_control_limit_value(sibling_max, effective_ua_str) {
            Self::write_node(node, &val);
        }
    }

    pub(crate) fn mountinfo_has_clean_single_lynx_thermal_mount(mountinfo: &str, target_path: &str) -> bool {
        let mut active_lynx = 0usize;
        for line in mountinfo.lines() {
            let parts: Vec<&str> = line.split_whitespace().collect();
            if parts.len() >= 5 && parts[4] == target_path {
                if parts[3].contains("lynx_thermal_engine.conf//deleted") {
                    return false;
                }
                if parts[3].contains("lynx_thermal_engine.conf") {
                    active_lynx += 1;
                } else {
                    // Conflict with another pre-existing mount (e.g. /data/local/tmp/thermal-engine.conf)
                    return false;
                }
            }
        }
        active_lynx == 1
    }

    #[allow(dead_code)]
    pub(crate) fn mountinfo_has_active_lynx_thermal_mount(mountinfo: &str, target_path: &str) -> bool {
        Self::mountinfo_has_clean_single_lynx_thermal_mount(mountinfo, target_path)
    }

    pub(crate) fn mountinfo_stale_or_lynx_thermal_targets(mountinfo: &str) -> Vec<String> {
        let mut targets = Vec::new();
        for line in mountinfo.lines() {
            let parts: Vec<&str> = line.split_whitespace().collect();
            if parts.len() >= 5
                && (parts[3].contains("lynx_thermal_engine.conf") || parts[4].ends_with("thermal-engine.conf"))
            {
                let target = parts[4].to_string();
                if !targets.contains(&target) {
                    targets.push(target);
                }
            }
        }
        targets
    }

    /// Dynamically probes the maximum constant charge current (in uA) that the silicon PMIC driver
    /// accepts without returning -EINVAL. Eliminates hardcoding across single-PMIC and dual-pump architectures.
    pub fn probe_silicon_charge_ceiling_ua() -> u64 {
        let cache_file = "/dev/lynx_probed_max_fcc_ua";
        let is_qcom = Self::is_qualcomm_soc();
        let has_cp = Self::has_qcom_direct_charge_pump();
        let is_smb2 = is_qcom && !has_cp && Self::is_qcom_smb2_or_pm660();

        if let Some(cached) = Self::read_i64(cache_file) {
            let max_valid = if is_smb2 { 3_300_000 } else { 30_000_000 };
            if (1_500_000..=max_valid).contains(&cached) {
                return cached as u64;
            }
        }

        if has_cp {
            let _ = fs::write(cache_file, "12000000");
            return 12_000_000;
        }

        if is_qcom {
            if is_smb2 {
                // Single-PMIC QPNP-SMB2 / PM660 (e.g. SDM660): calibrated 3.15A ceiling prevents
                // USB_ICL_VOTABLE collapse and avoids cold-plug APSD readback retry storms.
                let _ = fs::write(cache_file, "3150000");
                return 3_150_000;
            }

            // Newer single-PMIC Qualcomm controllers probe from 4.5A down to 2.8A with verified readback.
            let qcom_candidates: &[u64] = &[
                4_500_000, 4_000_000, 3_800_000, 3_600_000, 3_500_000, 3_400_000,
                3_300_000, 3_250_000, 3_200_000, 3_150_000, 3_100_000, 3_050_000,
                3_000_000, 2_800_000,
            ];

            let probe_node = format!("{}/constant_charge_current_max", BATT_DIR);

            for &cand in qcom_candidates {
                if Path::new(&probe_node).exists() {
                    Self::set_perm(&probe_node, 0o644);
                    if fs::write(&probe_node, cand.to_string()).is_ok() {
                        // Check if the kernel PMIC comparator rejected or tripped overcurrent
                        let die_health = Self::read_node(&format!("{}/die_health", BATT_DIR)).unwrap_or_default().to_lowercase();
                        if die_health.contains("over current") || die_health.contains("fault") {
                            continue;
                        }

                        // Verify what value the kernel driver clamped to; never cache an unverified high write
                        if let Some(readback) = Self::read_i64(&probe_node) {
                            let readback_ua = if readback > 100_000 { readback as u64 } else { (readback as u64) * 1000 };
                            if Self::should_retry_probe_readback(readback_ua) {
                                continue;
                            }
                            let optimal = cand.min(readback_ua);
                            let _ = fs::write(cache_file, optimal.to_string());
                            return optimal;
                        }

                        let _ = fs::write(cache_file, cand.to_string());
                        return cand;
                    }
                }
            }

            let fallback = 3_100_000;
            let _ = fs::write(cache_file, fallback.to_string());
            return fallback;
        }

        // 1. Hardware node inspection
        for node in &[
            "/sys/class/power_supply/usb/hw_current_max",
            "/sys/class/power_supply/battery/hw_current_max",
            "/sys/class/power_supply/main/hw_current_max",
        ] {
            if let Some(val) = Self::read_i64(node) {
                let ua = if val > 100_000 { val as u64 } else { (val as u64) * 1000 };
                if (2_000_000..=25_000_000).contains(&ua) {
                    let _ = fs::write(cache_file, ua.to_string());
                    return ua;
                }
            }
        }

        // 2. Active descending probe on writable kernel node to discover true silicon voter ceiling
        let probe_candidates: &[u64] = &[
            12_000_000, 8_000_000, 6_000_000, 5_000_000, 4_500_000,
            4_000_000, 3_500_000, 3_000_000, 2_500_000, 2_000_000,
        ];

        let probe_node = format!("{}/constant_charge_current_max", BATT_DIR);
        if Path::new(&probe_node).exists() {
            Self::set_perm(&probe_node, 0o644);
            for &cand in probe_candidates {
                if fs::write(&probe_node, cand.to_string()).is_ok() {
                    let _ = fs::write(cache_file, cand.to_string());
                    return cand;
                }
            }
        }

        // Safe fallback
        let fallback = if is_qcom { 3_000_000 } else { 6_000_000 };
        let _ = fs::write(cache_file, fallback.to_string());
        fallback
    }

    /// Dynamically probes the maximum USB input current limit (in uA) that the PMIC AICR accepts without -EINVAL.
    pub fn probe_silicon_usb_current_max_ua() -> u64 {
        let cache_file = "/dev/lynx_probed_max_usb_ua";
        let is_qcom_single = Self::is_qualcomm_soc() && !Self::has_qcom_direct_charge_pump();
        let is_smb2 = is_qcom_single && Self::is_qcom_smb2_or_pm660();

        if is_smb2 {
            // PM660 / qpnp-smb2 physical USB_ICL ceiling is 3000mA; `usb/hw_current_max`
            // is dynamic AICL readback (2.0A on USB_DCP or < 1.5A on brownout) and MUST NOT
            // cap the USB/Main ceiling. Never write 3150mA+ or SMB2 voter arbitration destabilizes.
            const SMB2_MAX_UA: u64 = 3_000_000;
            if Self::read_i64(cache_file) != Some(SMB2_MAX_UA as i64) {
                let _ = fs::write(cache_file, SMB2_MAX_UA.to_string());
            }
            return SMB2_MAX_UA;
        }

        if let Some(cached) = Self::read_i64(cache_file) {
            if (1_500_000..=30_000_000).contains(&cached) {
                return cached as u64;
            }
        }

        let candidates: &[u64] = if is_qcom_single {
            &[
                4_500_000, 4_000_000, 3_800_000, 3_600_000, 3_500_000, 3_400_000,
                3_300_000, 3_250_000, 3_200_000, 3_150_000, 3_100_000, 3_050_000,
                3_000_000, 2_800_000,
            ]
        } else {
            &[
                12_000_000, 10_000_000, 8_000_000, 6_000_000, 5_000_000,
                4_500_000, 4_000_000, 3_500_000, 3_000_000, 2_500_000, 2_000_000,
            ]
        };

        let node = format!("{}/current_max", USB_DIR);
        if Path::new(&node).exists() {
            Self::set_perm(&node, 0o644);
            for &cand in candidates {
                if fs::write(&node, cand.to_string()).is_ok() {
                    if is_qcom_single {
                        let die_health = Self::read_node(&format!("{}/die_health", BATT_DIR)).unwrap_or_default().to_lowercase();
                        if die_health.contains("over current") || die_health.contains("fault") {
                            continue;
                        }
                        if let Some(readback) = Self::read_i64(&node) {
                            let readback_ua = if readback > 100_000 { readback as u64 } else { (readback as u64) * 1000 };
                            if Self::should_retry_probe_readback(readback_ua) {
                                continue;
                            }
                            let optimal = cand.min(readback_ua);
                            let _ = fs::write(cache_file, optimal.to_string());
                            return optimal;
                        }
                    }
                    let _ = fs::write(cache_file, cand.to_string());
                    return cand;
                }
            }
        }
        let fallback = if is_qcom_single { 3_150_000 } else { 3_000_000 };
        let _ = fs::write(cache_file, fallback.to_string());
        fallback
    }

    /// Dynamically probes the authentic physical battery design saturation ceiling (Float Voltage)
    /// across all kernel drivers, BMS Fuel Gauge, and 2S dual-cell platforms without hardcoding.
    pub fn probe_hardware_voltage_ceiling_uv() -> u32 {
        let cache_file = "/dev/lynx_orig_volt_max";
        if let Some(cached) = Self::read_i64(cache_file) {
            if (4100_000..=9200_000).contains(&cached) {
                return cached as u32;
            }
        }
        let mut max_uv = 0u32;
        for node in &[
            "/sys/class/power_supply/battery/voltage_max_design",
            "/sys/class/power_supply/battery/constant_charge_voltage_max",
            "/sys/class/power_supply/battery/voltage_max",
            "/sys/class/power_supply/bms/voltage_max_design",
            "/sys/class/power_supply/bms/voltage_max",
            "/sys/class/power_supply/main/voltage_max",
        ] {
            if let Some(val) = Self::read_i64(node) {
                let uv = if val > 1_000_000 {
                    val as u32
                } else if val > 1000 {
                    (val * 1000) as u32
                } else {
                    0
                };
                if uv > max_uv && uv <= 9_500_000 {
                    max_uv = uv;
                }
            }
        }
        // Dual-cell 2S detection (> 7.0V nominal battery voltage)
        let volt_raw = Self::read_i64(&format!("{}/voltage_now", BATT_DIR)).unwrap_or(0);
        let volt_mv = if volt_raw > 100_000 { volt_raw / 1000 } else { volt_raw };
        let is_dual_cell = volt_mv >= 7000 && volt_mv <= 12000;

        let resolved = if max_uv >= 4150_000 {
            max_uv
        } else if is_dual_cell {
            8800_000 // 8.80V for 2S dual-cell
        } else {
            4400_000 // 4.40V standard modern Li-Po high voltage default
        };
        let _ = fs::write(cache_file, resolved.to_string());
        resolved
    }

    /// Returns true if the device exposes a genuine dedicated hardware bypass control node
    /// (as opposed to single-path PMIC float throttling).
    pub fn has_true_hw_bypass() -> bool {
        Self::detect_hw_bypass_node().is_some()
    }

    pub(crate) fn normalize_signed_battery_current_ma(
        raw_ma: i64,
        status: &str,
        is_qcom_qpnp_neg_chg: bool,
    ) -> i64 {
        let s = status.trim();
        if s.eq_ignore_ascii_case("Discharging") {
            return -raw_ma.abs();
        }
        if is_qcom_qpnp_neg_chg {
            return -raw_ma;
        }
        raw_ma
    }

    pub(crate) fn evaluate_gaming_adaptive_limit_ma(
        current_ma: u32,
        net_ibat_ma: i64,
        batt_temp_c: f32,
        elapsed_since_adjust_secs: u64,
    ) -> u32 {
        if current_ma == 0 {
            return if batt_temp_c >= 47.0 {
                900
            } else if batt_temp_c >= 45.5 {
                1200
            } else if batt_temp_c >= 43.0 {
                1500
            } else {
                1600
            };
        }

        let thermal_ceiling_ma = if batt_temp_c >= 47.0 {
            900
        } else if batt_temp_c >= 45.5 {
            1500
        } else if batt_temp_c >= 43.5 {
            2000
        } else {
            2400
        };

        // Fast anti-drain step-up so heavy gaming never drains battery under limited charging
        if net_ibat_ma < -50 && elapsed_since_adjust_secs >= 3 {
            return (current_ma + 200).min(thermal_ceiling_ma);
        }

        if batt_temp_c >= 47.0 && current_ma > 900 {
            return current_ma.saturating_sub(200).max(900);
        }

        if elapsed_since_adjust_secs < 6 {
            return current_ma;
        }

        if net_ibat_ma < 80 && batt_temp_c < 43.0 {
            let comfort_cap = if batt_temp_c < 41.5 { 2000 } else { 1700 };
            return (current_ma + 100).min(comfort_cap);
        }

        if batt_temp_c >= 47.0 && net_ibat_ma > 50 {
            return current_ma.saturating_sub(100).max(900);
        }

        if batt_temp_c >= 45.5 && net_ibat_ma > 100 {
            return current_ma.saturating_sub(100).max(1200);
        }

        if batt_temp_c >= 43.0 && net_ibat_ma > 250 {
            return current_ma.saturating_sub(100).max(1500);
        }

        if net_ibat_ma > 600 && current_ma > 1500 {
            return current_ma.saturating_sub(100).max(1500);
        }

        current_ma
    }

    pub(crate) fn decide_gaming_charging_layer(
        game_active: bool,
        user_manual_bypass: bool,
        auto_bypass_enabled: bool,
        has_true_hw_bypass: bool,
        auto_limit_enabled: bool,
        manual_limit_ma: i32,
        current_adaptive_ma: u32,
        net_ibat_ma: i64,
        batt_temp_c: f32,
        elapsed_since_adjust_secs: u64,
    ) -> GameChargingDecision {
        if !game_active || user_manual_bypass {
            return GameChargingDecision::None;
        }

        // Layer 1: Hardware Auto-Bypass takes exclusive priority when enabled & supported.
        if auto_bypass_enabled && has_true_hw_bypass {
            return GameChargingDecision::Bypass;
        }

        // Layer 2: Fallback / Companion Current Limiting (Auto Adaptive 1500-1700mA or User Flat).
        if auto_limit_enabled {
            if manual_limit_ma > 0 {
                return GameChargingDecision::LimitManual((manual_limit_ma as u32).clamp(500, 3000));
            }
            let target_ma = Self::evaluate_gaming_adaptive_limit_ma(
                current_adaptive_ma,
                net_ibat_ma,
                batt_temp_c,
                elapsed_since_adjust_secs,
            );
            return GameChargingDecision::LimitAuto(target_ma);
        }

        GameChargingDecision::None
    }

    pub(crate) fn calculate_gaming_input_headroom_ma(
        target_ichg_ma: u32,
        vbus_mv: i64,
        is_laptop: bool,
    ) -> u32 {
        if is_laptop {
            return target_ichg_ma.min(1500);
        }
        let raw_5v = target_ichg_ma.saturating_add(800).clamp(2400, 3000);
        if vbus_mv >= 6500 {
            (((raw_5v as u64) * 4200) / (vbus_mv as u64)).clamp(1000, 3000) as u32
        } else {
            raw_5v
        }
    }

    pub(crate) fn is_qcom_qpnp_neg_chg() -> bool {
        // Check dynamically observed polarity first (RN7 4.19 qcom,qpnp-smb2 reports POSITIVE while Charging,
        // whereas some older QPNP kernels report NEGATIVE while Charging).
        static OBSERVED_NEG: std::sync::atomic::AtomicI8 = std::sync::atomic::AtomicI8::new(-1);
        let cur_raw = Self::read_i64(&format!("{}/current_now", BATT_DIR)).unwrap_or(0);
        let status = Self::read_node(&format!("{}/status", BATT_DIR)).unwrap_or_default();
        let is_qcom = Self::is_qualcomm_soc()
            && (Path::new("/sys/class/power_supply/bms").exists()
                || Path::new("/sys/bus/platform/drivers/qcom,qpnp-smb2").exists()
                || Path::new("/sys/bus/platform/drivers/pm660_charger").exists()
                || Path::new("/sys/bus/platform/drivers/qpnp-smb5").exists()
                || Path::new("/sys/bus/platform/drivers/pm8150b_charger").exists());
        if !is_qcom {
            return false;
        }
        if status.trim().eq_ignore_ascii_case("Charging") {
            if cur_raw > 300_000 || (cur_raw > 300 && cur_raw < 10_000) {
                OBSERVED_NEG.store(0, Ordering::Relaxed);
            } else if cur_raw < -300_000 || (cur_raw < -300 && cur_raw > -10_000) {
                OBSERVED_NEG.store(1, Ordering::Relaxed);
            }
        }
        match OBSERVED_NEG.load(Ordering::Relaxed) {
            1 => true,
            _ => false,
        }
    }

    pub(crate) fn normalize_battery_current_ma_from_raw(
        cur_raw: i64,
        volt_raw: i64,
        status: &str,
        is_qcom_qpnp_neg_chg: bool,
    ) -> i64 {
        let raw_ma = if cur_raw.abs() >= 10_000 || (is_qcom_qpnp_neg_chg && volt_raw.abs() >= 100_000) {
            cur_raw / 1000
        } else {
            cur_raw
        };
        Self::normalize_signed_battery_current_ma(raw_ma, status, is_qcom_qpnp_neg_chg)
    }

    /// Converts raw `current_now` to mA safely without dividing mA readings into 0 mA
    /// on non-Qualcomm mixed-unit kernels where `voltage_now` is reported in µV.
    pub(crate) fn raw_current_to_ma(cur_raw: i64, volt_raw: i64) -> i64 {
        if cur_raw.abs() >= 10_000 || (Self::is_qualcomm_soc() && volt_raw.abs() >= 100_000) {
            cur_raw / 1000
        } else {
            cur_raw
        }
    }

    fn is_user_thermal_mode_aggressive() -> bool {
        if let Ok(raw) = fs::read_to_string("/data/adb/modules/Lynx/thermal_boot_mode.json") {
            if let Some(m) = crate::state::extract_json_string(&raw, "mode") {
                if matches!(
                    m.trim().to_ascii_lowercase().as_str(),
                    "gaming" | "dominant" | "hardware_safety_dominant" | "performance" | "extreme" | "bypass" | "unrestricted"
                ) {
                    return true;
                }
            }
        }
        let prof = ConfigStore::get("active_profile").unwrap_or_default().to_ascii_lowercase();
        matches!(prof.as_str(), "gaming" | "performance" | "extreme")
    }

    fn read_signed_battery_current_ma() -> i64 {
        let volt_raw = Self::read_i64(&format!("{}/voltage_now", BATT_DIR)).unwrap_or(0);
        let cur_raw = Self::read_i64(&format!("{}/current_now", BATT_DIR)).unwrap_or(0);
        let status = Self::read_node(&format!("{}/status", BATT_DIR)).unwrap_or_default();
        Self::normalize_battery_current_ma_from_raw(
            cur_raw,
            volt_raw,
            &status,
            Self::is_qcom_qpnp_neg_chg(),
        )
    }

    pub(crate) fn parse_game_charge_guard_marker(raw: &str) -> (&'static str, u32) {
        let mut layer: &'static str = "none";
        let mut ma: u32 = 0;
        for token in raw.split_whitespace() {
            if let Some(val) = token.strip_prefix("layer=") {
                layer = match val {
                    "bypass" => "bypass",
                    "limit_auto" => "limit_auto",
                    "limit_manual" => "limit_manual",
                    _ => "none",
                };
            } else if let Some(val) = token.strip_prefix("ma=") {
                if let Ok(parsed) = val.parse::<u32>() {
                    ma = parsed;
                }
            }
        }
        if layer == "none" {
            ("none", 0)
        } else {
            (layer, ma)
        }
    }

    fn clear_game_guard_markers(clear_kernel_cap: bool) {
        GAME_GUARD_LAYER.store(0, Ordering::Release);
        GAME_GUARD_ACTIVE_MA.store(0, Ordering::Release);
        GAME_GUARD_LAST_ADJUST_EPOCH.store(0, Ordering::Relaxed);
        let _ = fs::remove_file(GAME_CHARGE_GUARD_PATH);
        if clear_kernel_cap && Path::new(LYNX_KERNEL_CHARGE_LIMIT_NODE).exists() {
            Self::set_perm(LYNX_KERNEL_CHARGE_LIMIT_NODE, 0o644);
            Self::write_node(LYNX_KERNEL_CHARGE_LIMIT_NODE, "0");
        }
    }

    /// Updates foreground gaming context from `DaemonRunner` (Screen ON + Game/Benchmark active).
    /// Leaving a game immediately tears down the active gaming charging guard cleanly.
    pub fn set_game_charging_context(active: bool) {
        let prev = GAME_CHARGING_CONTEXT.swap(active, Ordering::AcqRel);
        if !active
            && (prev
                || GAME_GUARD_LAYER.load(Ordering::Acquire) != 0
                || Path::new(GAME_CHARGE_GUARD_PATH).exists())
        {
            Self::exit_game_charging_guard();
        }
    }

    pub(crate) fn is_lynx_kernel_manual_bypass_active() -> bool {
        Self::has_lynx_kernel_bypass()
            && Self::is_flag_enabled(Self::read_node(LYNX_KERNEL_BYPASS_NODE).as_deref())
    }

    /// Tears down active gaming charging guard and restores user's configured mode cleanly.
    pub fn exit_game_charging_guard() {
        let prev_layer = GAME_GUARD_LAYER.load(Ordering::Acquire);
        let disk_guard = fs::read_to_string(GAME_CHARGE_GUARD_PATH).ok();
        let disk_is_bypass = disk_guard
            .as_deref()
            .map(|raw| Self::parse_game_charge_guard_marker(raw).0 == "bypass")
            .unwrap_or(false);
        let had_disk_guard = disk_guard.is_some();
        Self::clear_game_guard_markers(true);
        if prev_layer == 0 && !had_disk_guard {
            return;
        }
        let was_bypass_layer = prev_layer == 1 || disk_is_bypass;
        if was_bypass_layer {
            let cfg = ConfigStore::load_charging_config();
            if !cfg.bypass_enabled && !Self::is_lynx_kernel_full_bypass_latched() {
                Self::clear_bypass_hardware_state();
            }
        }
        if Self::is_hardware_plugged() {
            Self::apply_from_config();
        }
    }

    fn apply_gaming_bypass(cur_cap: u32) -> bool {
        let _ = fs::write(
            "/dev/lynx_charging_state",
            format!("state=bypass_game cap={}\n", cur_cap),
        );
        if GAME_GUARD_LAYER.load(Ordering::Acquire) == 1 {
            Self::regulate_bypass_net_zero();
            let active_now = if Self::has_lynx_kernel_bypass() {
                Self::is_flag_enabled(Self::read_node(LYNX_KERNEL_BYPASS_NODE).as_deref())
            } else {
                Path::new("/dev/lynx_bypass_active").exists()
            };
            if active_now {
                return true;
            }
        }

        if Path::new(LYNX_KERNEL_CHARGE_LIMIT_NODE).exists() {
            Self::set_perm(LYNX_KERNEL_CHARGE_LIMIT_NODE, 0o644);
            Self::write_node(LYNX_KERNEL_CHARGE_LIMIT_NODE, "0");
        }
        Self::apply_bypass_charging_internal(false);
        let confirmed = if Self::has_lynx_kernel_bypass() {
            Self::is_flag_enabled(Self::read_node(LYNX_KERNEL_BYPASS_NODE).as_deref())
        } else {
            Path::new("/dev/lynx_bypass_active").exists()
        };
        if confirmed {
            GAME_GUARD_LAYER.store(1, Ordering::Release);
            GAME_GUARD_ACTIVE_MA.store(0, Ordering::Release);
            let _ = fs::write(GAME_CHARGE_GUARD_PATH, "layer=bypass ma=0\n");
        }
        confirmed
    }

    fn apply_gaming_current_limit(target_ichg_ma: u32, is_manual: bool, cur_cap: u32) {
        let target_layer: u8 = if is_manual { 3 } else { 2 };
        let layer_name = if is_manual { "limit_manual" } else { "limit_auto" };
        let prev_layer = GAME_GUARD_LAYER.load(Ordering::Acquire);
        let prev_ma = GAME_GUARD_ACTIVE_MA.load(Ordering::Acquire);

        let now_sec = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map(|d| d.as_secs())
            .unwrap_or(0);

        if prev_layer == target_layer && prev_ma == target_ichg_ma {
            let _ = fs::write(
                "/dev/lynx_charging_state",
                format!("state=game_{}_{} cap={}\n", layer_name, target_ichg_ma, cur_cap),
            );
            return;
        }

        let effective_ichg_ma = if Self::is_laptop_port() {
            target_ichg_ma.min(1500)
        } else {
            target_ichg_ma.clamp(500, 3000)
        };
        let ichg_ma_str = effective_ichg_ma.to_string();

        // Arm kernel cap BEFORE lifting hardware bypass so CHG_EN=1 never flashes full 2200mA
        Self::set_perm(LYNX_KERNEL_HYPER_CHARGE_NODE, 0o644);
        Self::write_node(LYNX_KERNEL_HYPER_CHARGE_NODE, "0");

        if Path::new(LYNX_KERNEL_CHARGE_LIMIT_NODE).exists() {
            Self::set_perm(LYNX_KERNEL_CHARGE_LIMIT_NODE, 0o644);
            Self::write_node(LYNX_KERNEL_CHARGE_LIMIT_NODE, &ichg_ma_str);
        }

        if prev_layer == 1
            || Path::new("/dev/lynx_bypass_active").exists()
            || Self::is_lynx_kernel_manual_bypass_active()
        {
            Self::clear_bypass_hardware_state();
        }

        let adpv = Self::read_i64(&format!("{}/ADC_Charger_Voltage", MTK_DIR))
            .or_else(|| Self::read_i64("/sys/devices/platform/odm/odm:tran_battery/Pump_Express_VCharger"))
            .or_else(|| Self::read_i64(&format!("{}/voltage_now", USB_DIR)))
            .unwrap_or(0);
        let adpv_mv = if adpv > 100_000 { adpv / 1000 } else { adpv };
        let headroom_ma = Self::calculate_gaming_input_headroom_ma(
            effective_ichg_ma,
            adpv_mv,
            Self::is_laptop_port(),
        );
        let ichg_ua_str = (effective_ichg_ma as u64 * 1000).to_string();
        let headroom_ua_str = (headroom_ma as u64 * 1000).to_string();
        let is_qcom = Self::is_qualcomm_soc();

        Self::ensure_mtk_power_path_enabled();
        Self::write_node(&format!("{}/input_suspend", BATT_DIR), "0");
        Self::write_node(&format!("{}/charging_enabled", BATT_DIR), "1");

        if is_qcom {
            // Keep restricted_charging=0 on QCOM so FV never drops to 4.20V Store Demo Mode
            Self::write_node(&format!("{}/direct_charging", QC_DIR), "0");
            Self::write_node(&format!("{}/restricted_charging", QC_DIR), "0");
            Self::write_node(&format!("{}/restricted_charging", BATT_DIR), "0");
            Self::write_node(&format!("{}/restrict_cur", QC_DIR), &ichg_ma_str);
            Self::set_perm(&format!("{}/constant_charge_current_max", BATT_DIR), 0o644);
            Self::write_node(&format!("{}/constant_charge_current_max", BATT_DIR), &ichg_ua_str);
            Self::set_perm(&format!("{}/constant_charge_current", BATT_DIR), 0o644);
            Self::write_node(&format!("{}/constant_charge_current", BATT_DIR), &ichg_ua_str);
            Self::set_perm(&format!("{}/current_max", MAIN_DIR), 0o644);
            Self::write_node(&format!("{}/current_max", MAIN_DIR), &ichg_ua_str);
            Self::set_perm(&format!("{}/current_max", USB_DIR), 0o644);
            Self::write_node(&format!("{}/current_max", USB_DIR), &headroom_ua_str);
            Self::set_perm(&format!("{}/input_current_limit", BATT_DIR), 0o644);
            Self::write_node(&format!("{}/input_current_limit", BATT_DIR), &headroom_ua_str);
            Self::write_node(&format!("{}/fastcharge_mode", BATT_DIR), "0");
            Self::write_node(&format!("{}/fast_charge", BATT_DIR), "0");
        } else {
            let pe_flag = if effective_ichg_ma > 2200 { "1" } else { "0" };
            Self::write_node(&format!("{}/pe20", MTK_DIR), pe_flag);
            Self::write_node(&format!("{}/pe40", MTK_DIR), pe_flag);
            Self::write_node(&format!("{}/enable_sc", MTK_DIR), "0");
            Self::write_node(&format!("{}/bypass_charger", MTK_DIR), "0");
            if effective_ichg_ma <= 2200 {
                Self::write_node(&format!("{}/pdc_max_watt", MTK_DIR), "12");
                Self::write_node("/sys/devices/platform/odm/odm:tran_battery/Charging_CallState", "2");
                Self::write_node("/sys/devices/platform/tran_battery/Charging_CallState", "2");
            }
            let mtk_in_hex = Self::format_mtk_charger_hex_ua(headroom_ma.clamp(500, 3500));
            let mtk_chg_hex = Self::format_mtk_charger_hex_ua(effective_ichg_ma.clamp(500, 3500));
            Self::set_perm(&format!("{}/input_current", MTK_DIR), 0o644);
            Self::write_node(&format!("{}/input_current", MTK_DIR), &mtk_in_hex);
            Self::set_perm(&format!("{}/chg1_current", MTK_DIR), 0o644);
            Self::write_node(&format!("{}/chg1_current", MTK_DIR), &mtk_chg_hex);
            Self::set_perm(&format!("{}/chg2_current", MTK_DIR), 0o644);
            Self::write_node(&format!("{}/chg2_current", MTK_DIR), &mtk_chg_hex);
            Self::set_perm(&format!("{}/sc_ibat_limit", MTK_DIR), 0o644);
            Self::write_node(&format!("{}/sc_ibat_limit", MTK_DIR), &ichg_ma_str);
            Self::set_perm(&format!("{}/constant_charge_current_max", BATT_DIR), 0o644);
            Self::write_node(&format!("{}/constant_charge_current_max", BATT_DIR), &ichg_ua_str);
            Self::set_perm(&format!("{}/constant_charge_current", BATT_DIR), 0o644);
            Self::write_node(&format!("{}/constant_charge_current", BATT_DIR), &ichg_ua_str);
            Self::set_perm(&format!("{}/current_max", USB_DIR), 0o644);
            Self::write_node(&format!("{}/current_max", USB_DIR), &headroom_ua_str);
            Self::set_perm(&format!("{}/input_current_limit", BATT_DIR), 0o644);
            Self::write_node(&format!("{}/input_current_limit", BATT_DIR), &headroom_ua_str);
        }

        Self::restore_charger_thermal_safety();
        let _ = fs::remove_file("/dev/lynx_extreme_charging");
        let _ = fs::write(
            "/dev/lynx_standard_charging",
            format!("game-{}-{}", layer_name, effective_ichg_ma),
        );
        let _ = fs::write(
            "/dev/lynx_charging_state",
            format!("state=game_{}_{} cap={}\n", layer_name, effective_ichg_ma, cur_cap),
        );
        GAME_GUARD_LAYER.store(target_layer, Ordering::Release);
        GAME_GUARD_ACTIVE_MA.store(effective_ichg_ma, Ordering::Release);
        GAME_GUARD_LAST_ADJUST_EPOCH.store(now_sec, Ordering::Relaxed);
        let _ = fs::write(
            GAME_CHARGE_GUARD_PATH,
            format!("layer={} ma={}\n", layer_name, effective_ichg_ma),
        );
    }

    pub fn detect_hw_bypass_node() -> Option<&'static str> {
        const CANDIDATES: &[&str] = &[
            "/proc/lynx/bypass_charging",
            "/sys/devices/platform/charger/bypass_charger",
            "/sys/class/power_supply/battery/device/smart_charging",
            "/sys/class/power_supply/battery/charging_limit_mode",
            "/sys/class/power_supply/battery/smart_charging_activation",
            "/sys/class/power_supply/battery/store_mode",
            "/sys/class/power_supply/battery/batt_slate_mode",
            "/sys/class/power_supply/battery/charge_stop_level",
            "/sys/devices/platform/google,battery/charge_stop_level",
            "/sys/devices/platform/google,charger/charge_stop_level",
        ];
        for &c in CANDIDATES {
            if Path::new(c).exists() {
                return Some(c);
            }
        }
        // Only treat MTK current_cmd as a valid bypass path when en_power_path also exists
        if Path::new("/proc/mtk_battery_cmd/current_cmd").exists()
            && Path::new("/proc/mtk_battery_cmd/en_power_path").exists()
        {
            return Some("/proc/mtk_battery_cmd/current_cmd");
        }
        None
    }

    pub fn unlock_extreme_nodes() {
        const NODES: &[&str] = &[
            "/sys/class/power_supply/battery/constant_charge_current_max",
            "/sys/class/power_supply/battery/constant_charge_current",
            "/sys/class/power_supply/battery/current_max",
            "/sys/class/power_supply/battery/input_current_limit",
            "/sys/class/power_supply/main/constant_charge_current_max",
            "/sys/class/power_supply/main/current_max",
            "/sys/class/power_supply/usb/current_max",
            "/sys/class/power_supply/battery/charge_control_limit_max",
            "/sys/class/power_supply/battery/charge_control_limit",
            "/sys/class/power_supply/battery/input_suspend",
            "/sys/class/power_supply/battery/fastcharge_mode",
            "/sys/class/power_supply/battery/fast_charge",
            "/sys/class/power_supply/battery/charging_enabled",
            "/sys/devices/platform/charger/BN_TestMode",
            "/sys/devices/platform/charger/BatteryNotify",
            "/sys/devices/platform/charger/sw_jeita",
            "/proc/mtk_battery_cmd/en_power_path",
            "/sys/devices/platform/charger/bypass_charger",
            "/sys/devices/platform/charger/tran_game_mode",
            "/sys/devices/platform/charger/input_current",
            "/sys/devices/platform/charger/chg1_current",
            "/sys/devices/platform/charger/chg2_current",
            "/sys/devices/platform/charger/sc_ibat_limit",
            "/sys/devices/platform/charger/pe40",
            "/sys/devices/platform/charger/pe20",
            "/sys/devices/platform/charger/pdc_max_watt",
            "/sys/devices/platform/charger/enable_sc",
            "/sys/class/qcom-battery/direct_charging",
            "/sys/class/qcom-battery/restricted_charging",
            "/sys/class/qcom-battery/restrict_cur",
            "/sys/class/power_supply/battery/input_current_settled",
            "/sys/class/power_supply/battery/boost_current",
            "/sys/class/power_supply/battery/step_charging_enabled",
            "/sys/class/power_supply/battery/quick_charge_type",
            "/sys/class/power_supply/battery/siop_level",
            "/sys/class/power_supply/battery/store_mode",
            "/sys/class/power_supply/battery/batt_slate_mode",
            "/sys/class/power_supply/battery/wc_control",
            "/sys/class/power_supply/battery/afc_result",
            "/sys/class/power_supply/battery/direct_charger_mode",
            "/sys/class/power_supply/battery/hv_charger_status",
            "/sys/class/power_supply/battery/cool_mode",
            "/sys/class/power_supply/battery/call_mode",
            "/sys/class/power_supply/battery/vooc_charging",
            "/sys/class/power_supply/battery/fast_charge_user_type",
            "/sys/class/power_supply/battery/authenticate",
            "/sys/class/power_supply/battery/charge_stop_level",
            "/sys/devices/platform/google,battery/charge_stop_level",
            "/sys/devices/platform/google,charger/charge_stop_level",
            "/sys/class/power_supply/battery/bd_trickle_dry_run",
            "/sys/class/power_supply/battery/device/smart_charging",
            "/sys/class/power_supply/battery/charging_limit_mode",
            "/sys/class/power_supply/battery/mmi_charging_enable",
            "/sys/class/power_supply/battery/factory_mode",
            "/sys/devices/platform/odm/odm:tran_battery/Charging_CallState",
            "/sys/devices/platform/tran_battery/Charging_CallState",
            "/sys/class/power_supply/battery/system_temp_level",
            "/sys/class/qcom-battery/system_temp_level",
            "/sys/class/power_supply/battery/thermal_input_current_limit",
            "/sys/class/power_supply/battery/sw_jeita_enabled",
            "/sys/class/power_supply/battery/temp_state",
            "/sys/class/power_supply/usb/voltage_max",
            "/sys/class/power_supply/usb/voltage_max_limit",
            "/sys/class/power_supply/usb/input_current_limit",
            "/sys/class/power_supply/main/voltage_max",
            "/sys/class/power_supply/main/input_current_limit",
            "/sys/devices/platform/odm/odm:tran_battery/pcb_thermal_debug",
            "/sys/devices/platform/tran_battery/pcb_thermal_debug",
            "/sys/devices/platform/pca_dv2_algo/dv2_debug",
            "/sys/devices/platform/battery/Battery_Temperature",
            "/proc/driver/thermal/clabcct",
            "/proc/driver/thermal/clabcct_lcmoff",
        ];

        for &node in NODES {
            if Path::new(node).exists() {
                Self::set_perm(node, 0o644);
            }
        }
        for node in Self::crawl_dynamic_power_supply_nodes() {
            Self::set_perm(&node, 0o644);
        }
    }

    /// Acquires a Linux kernel wake_lock to prevent userspace execution from being
    /// frozen in Suspend-to-RAM while cable is plugged in and active charging is underway.
    pub fn acquire_charging_wake_lock() {
        if WAKE_LOCK_HELD.swap(true, Ordering::Relaxed) {
            return;
        }
        if Path::new("/sys/power/wake_lock").exists() {
            let _ = fs::write("/sys/power/wake_lock", "lynx_charging\n");
        }
    }

    /// Releases the Linux kernel wake_lock so device can enter deep sleep when unplugged or full.
    pub fn release_charging_wake_lock() {
        if !WAKE_LOCK_HELD.swap(false, Ordering::Relaxed) {
            return;
        }
        if Path::new("/sys/power/wake_unlock").exists() {
            let _ = fs::write("/sys/power/wake_unlock", "lynx_charging\n");
        }
    }

    /// Proactively scans all thermal cooling devices, thermal zones, and power supply BMS nodes.
    /// Dynamically neutralizes kernel governor throttling (switching step_wise to user_space where supported),
    /// freezes battery cooling devices to cur_state 0 (locked via 0444), and elevates BMS JEITA thresholds across any Android SoC.
    pub fn neutralise_battery_cooling_devices() {
        if let Ok(entries) = fs::read_dir("/sys/class/thermal") {
            for entry in entries.flatten() {
                let name = entry.file_name();
                let name_str = name.to_string_lossy();
                if name_str.starts_with("cooling_device") {
                    let type_path = format!("/sys/class/thermal/{}/type", name_str);
                    if let Ok(t) = fs::read_to_string(&type_path) {
                        let t_lower = t.trim().to_lowercase();
                        if t_lower.contains("sysrst") || t_lower.contains("shutdown") || t_lower.contains("rst") {
                            continue;
                        }
                        if t_lower.contains("bcct") || t_lower.contains("abcct") {
                            let cur_path = format!("/sys/class/thermal/{}/cur_state", name_str);
                            Self::write_node_lock(&cur_path, "0");
                        } else if t_lower == "battery" || t_lower == "charger" {
                            let cur_path = format!("/sys/class/thermal/{}/cur_state", name_str);
                            Self::write_node_lock(&cur_path, "0");
                        }
                    }
                } else if name_str.starts_with("thermal_zone") {
                    let type_path = format!("/sys/class/thermal/{}/type", name_str);
                    if let Ok(t) = fs::read_to_string(&type_path) {
                        let t_lower = t.trim().to_lowercase();
                        // CRITICAL HARDWARE SAFETY GUARD:
                        // Strictly target ONLY battery/bms charging zones.
                        // NEVER touch PMIC, SoC, CPU, GPU, modem, or AP sensors (pm660, pmic, smb, mtktsap, tsens)
                        // to prevent PMIC hardware thermal shutdown or watchdog bites!
                        let is_battery_zone = (t_lower == "battery"
                            || t_lower == "bms"
                            || t_lower == "mtktsbattery"
                            || t_lower.starts_with("battery_")
                            || t_lower.starts_with("bms_"))
                            && !t_lower.contains("pmic")
                            && !t_lower.contains("pm660")
                            && !t_lower.contains("smb")
                            && !t_lower.contains("cpu")
                            && !t_lower.contains("ap");

                        if is_battery_zone {
                            // Neutralize kernel thermal governor (step_wise -> user_space)
                            // This stops kernel throttling without disabling thermal monitoring or touching trip points.
                            let avail_path = format!("/sys/class/thermal/{}/available_policies", name_str);
                            let policy_path = format!("/sys/class/thermal/{}/policy", name_str);
                            if let Ok(avail) = fs::read_to_string(&avail_path) {
                                if avail.contains("user_space") {
                                    Self::write_node_lock(&policy_path, "user_space");
                                } else if avail.contains("low_limits_floor") {
                                    Self::write_node_lock(&policy_path, "low_limits_floor");
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Dynamically scan all power_supply devices and elevate BMS JEITA temperature trip points
        if let Ok(entries) = fs::read_dir(PS_DIR) {
            for entry in entries.flatten() {
                let p = entry.path();
                if p.is_dir() {
                    let dir_name = p.file_name().and_then(|n| n.to_str()).unwrap_or("");
                    if dir_name == "pc_port" {
                        continue;
                    }
                    let warm_path = p.join("temp_warm");
                    if warm_path.exists() {
                        Self::write_node(&warm_path.to_string_lossy(), "650");
                    }
                    let hot_path = p.join("temp_hot");
                    if hot_path.exists() {
                        Self::write_node(&hot_path.to_string_lossy(), "750");
                    }
                    let cool_path = p.join("temp_cool");
                    if cool_path.exists() {
                        Self::write_node(&cool_path.to_string_lossy(), "50");
                    }
                    let cold_path = p.join("temp_cold");
                    if cold_path.exists() {
                        Self::write_node(&cold_path.to_string_lossy(), "0");
                    }
                    let sys_temp = p.join("system_temp_level");
                    if sys_temp.exists() {
                        Self::write_node(&sys_temp.to_string_lossy(), "0");
                    }
                    let temp_st = p.join("temp_state");
                    if temp_st.exists() {
                        Self::write_node(&temp_st.to_string_lossy(), "0");
                    }
                    let th_lim = p.join("thermal_input_current_limit");
                    if th_lim.exists() {
                        Self::write_node(&th_lim.to_string_lossy(), "-1");
                    }
                    let step_chg = p.join("step_charging_enabled");
                    if step_chg.exists() {
                        Self::write_node(&step_chg.to_string_lossy(), "0");
                    }
                    let sw_j = p.join("sw_jeita_enabled");
                    if sw_j.exists() {
                        Self::write_node(&sw_j.to_string_lossy(), "0");
                    }
                    let rst_chg = p.join("restricted_charging");
                    if rst_chg.exists() {
                        Self::write_node(&rst_chg.to_string_lossy(), "0");
                    }
                }
            }
        }
    }

    /// Continuous live hardware invariant enforcer called on every tick.
    /// Defends charging current ceilings and battery cooling state against background OEM resets
    /// (e.g. thermal-engine, kernel workqueues, and screen-off power save routines).
    /// Determines whether MediaTek/Transsion 33W Direct Charge Pump (`RT9759` / `pca_dv2_algo`)
    /// fell back to 5V switching mode after a transient screen-on thermal cutoff and should be
    /// cleanly re-armed via `/proc/lynx/hyper_charge`. Strictly MTK/Transsion only — never invoked on Qualcomm/RN7.
    pub(crate) fn should_mtk_hyper_rearm_dv2(
        has_rt9759: bool,
        is_laptop: bool,
        is_pd: bool,
        cur_cap: i64,
        batt_temp_c: f32,
        vbat_mv: i64,
        adpv_mv: i64,
        cur_now_ma: i64,
        plugged_elapsed: u64,
        since_last_rearm: u64,
    ) -> bool {
        has_rt9759
            && !is_laptop
            && !is_pd
            && cur_cap < 90
            && batt_temp_c < 47.0
            && (vbat_mv <= 0 || vbat_mv < 4360)
            && adpv_mv >= 4000
            && adpv_mv < 6500
            && cur_now_ma < 3200
            && plugged_elapsed >= 15
            && since_last_rearm >= 60
    }

    pub fn enforce_live_charging_invariants() {
        if !Self::is_hardware_plugged() {
            Self::release_charging_wake_lock();
            return;
        }

        let cfg = ConfigStore::load_charging_config();
        let cur_cap = Self::read_i64(&format!("{}/capacity", BATT_DIR)).unwrap_or(50) as u32;

        // Honor hardware-latched Full-Charge Bypass when user has not forced manual bypass.
        if !cfg.bypass_enabled && Self::is_lynx_kernel_full_bypass_latched() {
            let _ = fs::write("/dev/lynx_charging_state", format!("state=bypass_100 cap={}\n", cur_cap));
            Self::release_charging_wake_lock();
            return;
        }

        let is_bypass_active = Path::new("/dev/lynx_bypass_active").exists() || cfg.bypass_enabled;

        // Bypass Charging: Run continuous closed-loop Net-Zero regulator
        if is_bypass_active {
            Self::regulate_bypass_net_zero();
            Self::release_charging_wake_lock();
            return;
        }

        if cfg.auto_cut_enabled
            && cur_cap >= 100
            && (!Self::has_lynx_kernel_bypass() || Self::is_lynx_kernel_full_bypass_latched())
        {
            Self::release_charging_wake_lock();
            return;
        }

        // Active charging is in progress: hold wake lock so daemon loop runs smoothly even when screen is off!
        Self::acquire_charging_wake_lock();

        let is_hyper = cfg.charging_mode == "hyper" || cfg.extreme_charging_enabled;
        let is_qcom = Self::is_qualcomm_soc();
        let cur_hour = Self::get_local_hour();
        let is_night_guard = cfg.night_sleep_guard_enabled && (cur_hour >= 23 || cur_hour < 6);
        let real_dc_now = Self::read_real_battery_temp_dc();
        let thermal_guard_active = Path::new("/dev/lynx_charging_guard").exists()
            || Path::new("/dev/lynx_thermal_taper").exists()
            || (cfg.emergency_temp_guard_enabled
                && real_dc_now
                    >= Self::thermal_guard_threshold_dc(
                        cfg.temp_cutoff_c,
                        is_hyper,
                        Self::has_native_kernel_hyper_thermal(),
                    ));
        let cold_guard_active = !is_hyper && real_dc_now > 0 && real_dc_now < 150;
        let game_guard_busy = GAME_CHARGING_CONTEXT.load(Ordering::Acquire)
            || GAME_GUARD_LAYER.load(Ordering::Relaxed) != 0;

        // Only neutralize battery cooling devices in Hyper mode when no thermal/cold/night/bypass guard is active.
        if is_hyper && !cfg.bypass_enabled && !thermal_guard_active && !cold_guard_active && !is_night_guard && !game_guard_busy {
            let now_cool = SystemTime::now()
                .duration_since(UNIX_EPOCH)
                .map(|d| d.as_secs())
                .unwrap_or(0);
            let last_cool = LAST_COOLING_NEUTRALISE_EPOCH.load(Ordering::Relaxed);
            if last_cool == 0 || now_cool.saturating_sub(last_cool) >= 30 {
                LAST_COOLING_NEUTRALISE_EPOCH.store(now_cool, Ordering::Relaxed);
                Self::neutralise_battery_cooling_devices();
            }
        }
        if is_hyper && !Self::is_laptop_port() {
            static LAST_HYPER_DAEMON_SHIELD_EPOCH: AtomicU64 = AtomicU64::new(0);
            let now_shield = SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_secs()).unwrap_or(0);
            let prev_shield = LAST_HYPER_DAEMON_SHIELD_EPOCH.load(Ordering::Relaxed);
            if now_shield.saturating_sub(prev_shield) >= 30 {
                LAST_HYPER_DAEMON_SHIELD_EPOCH.store(now_shield, Ordering::Relaxed);
                Self::signal_processes(Self::THERMAL_PROCESS_NAMES, true);
                if is_qcom {
                    Self::signal_processes(&["thermal-engine", "thermal-engine-v2"], false);
                } else {
                    Self::signal_processes(&["ituxd"], true);
                }
            }
        }

        if is_qcom {
            // Keep Qualcomm battery telemetry strictly authentic and remove any residual spoofed files
            let _ = fs::remove_file(SPOOFED_BATT_TEMP_PATH);
            let _ = fs::remove_file(SPOOFED_QUIET_THERM_PATH);
        }

        let auto_cut_reached = cfg.auto_cut_enabled && cur_cap >= cfg.max_battery_percent.max(0) as u32;
        let qcom_unclamp_active = is_qcom
            && !is_hyper
            && cfg.charging_mode == "standard"
            && cur_cap < 80
            && !auto_cut_reached
            && !Self::is_laptop_port()
            && !cfg.bypass_enabled
            && !is_night_guard
            && !thermal_guard_active
            && !cold_guard_active
            && !game_guard_busy;
        if (is_hyper || qcom_unclamp_active) && is_qcom {
            let high_target_pct = cfg.high_current_target_percent.clamp(50, 100) as u32;
        if is_hyper && high_target_pct < 100 && cur_cap >= high_target_pct {
            let volt_raw_h = Self::read_i64(&format!("{}/voltage_now", BATT_DIR)).unwrap_or(0);
            let v_clean_mv_h = if volt_raw_h.abs() >= 10_000 { volt_raw_h.abs() / 1000 } else { volt_raw_h.abs() } as u32;
            let mode_ceiling_ma = Self::probe_hardware_ceiling_ma();
            let (state_tag, target_ma) = Self::determine_standard_taper_state(cur_cap, v_clean_mv_h, mode_ceiling_ma);
            let _ = fs::remove_file("/dev/lynx_extreme_charging");
            let _ = fs::write("/dev/lynx_charging_state", format!("state={} cap={} target={}\n", state_tag, cur_cap, high_target_pct));
            let marker = Self::read_node("/dev/lynx_standard_charging").unwrap_or_default();
            if marker.trim() != format!("regulated-{}", target_ma) {
                Self::apply_regulated_charging(target_ma);
            }
            return;
        }

        if is_hyper {
                Self::apply_qcom_thermal_engine_bind_mount();
            }
            // Xiaomi & Qualcomm Screen-On & Deep Sleep Hardware Unclamp & HVDCP Protection (non-locking 0666)
            Self::write_node("/sys/class/thermal/thermal_message/boost", "1");
            Self::write_node("/sys/class/thermal/thermal_message/sconfig", "0");
            Self::write_node("/sys/class/thermal/thermal_message/temp_state", "0");
            Self::write_node("/sys/class/power_supply/usb/allow_hvdcp3", "1");
            Self::write_node("/sys/class/power_supply/usb/hvdcp_opti_allowed", "1");
            Self::write_node("/sys/class/power_supply/allow_hvdcp3", "1");
            Self::write_node(&format!("{}/allow_hvdcp3", BATT_DIR), "1");
            Self::write_node(&format!("{}/allow_hvdcp3", MAIN_DIR), "1");
            Self::write_node("/sys/class/power_supply/usb/pd_allowed", "1");
            Self::write_node("/sys/class/power_supply/usb/boost_current", "1");
            let high_target_pct = cfg.high_current_target_percent.clamp(50, 100) as u32;
        if is_hyper && high_target_pct < 100 && cur_cap >= high_target_pct {
            let volt_raw_h = Self::read_i64(&format!("{}/voltage_now", BATT_DIR)).unwrap_or(0);
            let v_clean_mv_h = if volt_raw_h.abs() >= 10_000 { volt_raw_h.abs() / 1000 } else { volt_raw_h.abs() } as u32;
            let mode_ceiling_ma = Self::probe_hardware_ceiling_ma();
            let (state_tag, target_ma) = Self::determine_standard_taper_state(cur_cap, v_clean_mv_h, mode_ceiling_ma);
            let _ = fs::remove_file("/dev/lynx_extreme_charging");
            let _ = fs::write("/dev/lynx_charging_state", format!("state={} cap={} target={}\n", state_tag, cur_cap, high_target_pct));
            let marker = Self::read_node("/dev/lynx_standard_charging").unwrap_or_default();
            if marker.trim() != format!("regulated-{}", target_ma) {
                Self::apply_regulated_charging(target_ma);
            }
            return;
        }

        if is_hyper {
                Self::write_node(&format!("{}/step_charging_enabled", BATT_DIR), "0");
                Self::write_node(&format!("{}/sw_jeita_enabled", BATT_DIR), "0");
            }
            Self::write_node(&format!("{}/temp_state", BATT_DIR), "0");
            Self::write_node(&format!("{}/restricted_charging", QC_DIR), "0");
            Self::write_node(&format!("{}/restricted_charging", BATT_DIR), "0");
            Self::write_node(&format!("{}/system_temp_level", QC_DIR), "0");
            Self::write_node(&format!("{}/system_temp_level", BATT_DIR), "0");
            Self::write_node(&format!("{}/thermal_input_current_limit", BATT_DIR), "-1");
            let high_target_pct = cfg.high_current_target_percent.clamp(50, 100) as u32;
        if is_hyper && high_target_pct < 100 && cur_cap >= high_target_pct {
            let volt_raw_h = Self::read_i64(&format!("{}/voltage_now", BATT_DIR)).unwrap_or(0);
            let v_clean_mv_h = if volt_raw_h.abs() >= 10_000 { volt_raw_h.abs() / 1000 } else { volt_raw_h.abs() } as u32;
            let mode_ceiling_ma = Self::probe_hardware_ceiling_ma();
            let (state_tag, target_ma) = Self::determine_standard_taper_state(cur_cap, v_clean_mv_h, mode_ceiling_ma);
            let _ = fs::remove_file("/dev/lynx_extreme_charging");
            let _ = fs::write("/dev/lynx_charging_state", format!("state={} cap={} target={}\n", state_tag, cur_cap, high_target_pct));
            let marker = Self::read_node("/dev/lynx_standard_charging").unwrap_or_default();
            if marker.trim() != format!("regulated-{}", target_ma) {
                Self::apply_regulated_charging(target_ma);
            }
            return;
        }

        if is_hyper {
                let fv_uv_str = Self::probe_hardware_voltage_ceiling_uv().to_string();
                Self::write_node(&format!("{}/constant_charge_voltage", BATT_DIR), &fv_uv_str);
                Self::write_node(&format!("{}/constant_charge_voltage_max", BATT_DIR), &fv_uv_str);
                Self::write_node(&format!("{}/voltage_max", BATT_DIR), &fv_uv_str);
            }
        }

        if is_hyper || qcom_unclamp_active {
            let target_peak_ma = if is_qcom && !Self::has_qcom_direct_charge_pump() {
                (Self::probe_silicon_charge_ceiling_ua() / 1000) as u32
            } else if cfg.limit_current_ma >= 2000 {
                (cfg.limit_current_ma as u32).max(Self::probe_hardware_ceiling_ma())
            } else {
                Self::probe_hardware_ceiling_ma().max(12000)
            };

            let volt_raw = Self::read_i64(&format!("{}/voltage_now", BATT_DIR)).unwrap_or(0);
            let v_clean_mv = if volt_raw.abs() >= 10_000 { volt_raw.abs() / 1000 } else { volt_raw.abs() } as u32;
            let has_qcom_cp = Self::has_qcom_direct_charge_pump();

            let mut effective_ma = Self::calculate_adaptive_charge_current_ma(
                target_peak_ma,
                cur_cap,
                v_clean_mv,
                is_qcom,
                has_qcom_cp,
            );

            let adpv = Self::read_i64(&format!("{}/ADC_Charger_Voltage", MTK_DIR))
                .or_else(|| Self::read_i64("/sys/devices/platform/odm/odm:tran_battery/Pump_Express_VCharger"))
                .or_else(|| Self::read_i64(&format!("{}/voltage_now", USB_DIR)))
                .or_else(|| Self::read_i64(&format!("{}/charger_voltage", BATT_DIR)))
                .or_else(|| Self::read_i64(&format!("{}/voltage_now", MAIN_DIR)))
                .unwrap_or(0);
            let adpv_clean = if adpv > 100_000 { adpv / 1000 } else { adpv };
            let is_pd_active = Self::is_usb_pd_active();
            let is_high_voltage = adpv_clean >= 6500 || is_pd_active;

            let now_sec = SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_secs()).unwrap_or(0);
            let plugged_at = PLUGGED_AT_EPOCH.load(Ordering::Relaxed);
            let plugged_elapsed = if plugged_at > 0 { now_sec.saturating_sub(plugged_at) } else { 999 };
            let real_type = Self::read_node(&format!("{}/real_type", USB_DIR)).unwrap_or_default();
            let hold_coldplug = Self::should_hold_qcom_coldplug_soft_ramp(
                is_qcom && !has_qcom_cp,
                plugged_elapsed,
                adpv_clean,
                is_pd_active,
                Self::is_laptop_port(),
                cur_cap,
                &real_type,
            );
            if hold_coldplug {
                effective_ma = effective_ma.min(1500);
            }

            let target_ua = effective_ma as i64 * 1000;
            let target_usb_ua = if hold_coldplug {
                1_800_000
            } else if is_qcom && !has_qcom_cp {
                Self::probe_silicon_usb_current_max_ua() as i64
            } else if is_qcom {
                (effective_ma as i64 * 1000).max(6_000_000)
            } else {
                target_ua.max(5_000_000)
            };

            // Check if kernel or thermal-engine lowered the hardware registers
            let cur_fcc = Self::read_i64(&format!("{}/constant_charge_current_max", BATT_DIR)).unwrap_or(0);
            let cur_usb = Self::read_i64(&format!("{}/current_max", USB_DIR)).unwrap_or(0);
            let cur_in_lim = Self::read_i64(&format!("{}/input_current_limit", BATT_DIR)).unwrap_or(0);
            let cur_now_raw = Self::read_i64(&format!("{}/current_now", BATT_DIR)).unwrap_or(0).abs();
            let cur_now_ma = if cur_now_raw > 10000 { cur_now_raw / 1000 } else { cur_now_raw };
            let batt_temp_c = if is_qcom { Self::read_authentic_battery_temp_c() } else { 35.0 };

            let last_fcc = LAST_FCC_WRITE_EPOCH.load(Ordering::Relaxed);
            let elapsed_fcc = now_sec.saturating_sub(last_fcc);
            // Dynamic responsiveness: If kernel/thermal-engine throttled FCC below our adaptive target
            // (or emergency >= 55.5°C / 100% SoC step-down is needed), recover within 5 seconds!
            // When already synced, maintain 15-second cooldown to avoid SPMI bus contention.
            let is_fcc_diverged = !hold_coldplug && cur_fcc > 0
                && (cur_fcc < (target_ua - 200_000)
                    || (is_qcom && Self::should_reapply_qcom_fcc(cur_fcc, target_ua, cur_cap, batt_temp_c)));
            let fcc_cooldown_expired = if is_fcc_diverged {
                elapsed_fcc >= 5
            } else {
                elapsed_fcc >= 15
            };

            // In Hyper or Qualcomm unclamp: keep charging at peak without spamming SPMI bus.
            // On MediaTek/Transsion: Never write to buck registers while Direct Charge Pump is active (cur_now_ma >= 1500 or is_high_voltage)!
            let fcc_needs_reapply = if is_qcom {
                if !hold_coldplug && fcc_cooldown_expired {
                    if is_hyper || qcom_unclamp_active {
                        Self::should_reapply_qcom_fcc(cur_fcc, target_ua, cur_cap, batt_temp_c)
                    } else {
                        cur_fcc > 0 && cur_fcc < (target_ua - 400_000)
                    }
                } else {
                    false
                }
            } else {
                fcc_cooldown_expired && !is_high_voltage && cur_now_ma < 1500 && cur_fcc > 0 && cur_fcc < (target_ua - 200_000)
            };

            let aicl_vbus_bound = is_qcom && !has_qcom_cp && adpv_clean > 0 && adpv_clean < 4600;
            let usb_needs_reapply = if is_qcom {
                if !hold_coldplug && !aicl_vbus_bound && fcc_cooldown_expired {
                    if is_high_voltage || is_pd_active {
                        cur_usb > 0 && cur_usb < 1_500_000
                    } else if is_hyper || qcom_unclamp_active {
                        cur_usb > 0 && cur_usb < (target_usb_ua - 200_000)
                    } else {
                        cur_usb > 0 && cur_usb < (target_usb_ua - 400_000)
                    }
                } else {
                    false
                }
            } else {
                fcc_cooldown_expired && !is_high_voltage && cur_now_ma < 1500 && cur_usb > 0 && cur_usb < 2_000_000
            };

            let in_lim_needs_reapply = if is_qcom {
                if !hold_coldplug && !aicl_vbus_bound && fcc_cooldown_expired {
                    if is_high_voltage || is_pd_active {
                        cur_in_lim > 0 && cur_in_lim < 1_500_000
                    } else if is_hyper || qcom_unclamp_active {
                        cur_in_lim > 0 && cur_in_lim < (target_usb_ua - 200_000)
                    } else {
                        cur_in_lim > 0 && cur_in_lim < (target_usb_ua - 400_000)
                    }
                } else {
                    false
                }
            } else {
                fcc_cooldown_expired && !is_high_voltage && cur_now_ma < 1500 && cur_in_lim > 0 && cur_in_lim < 2_000_000
            };

            if fcc_needs_reapply || usb_needs_reapply || in_lim_needs_reapply {
                LAST_FCC_WRITE_EPOCH.store(now_sec, Ordering::Relaxed);
                let effective_ua_str = target_ua.to_string();
                let effective_usb_str = target_usb_ua.to_string();
                let effective_ma_str = effective_ma.to_string();

                Self::write_node(&format!("{}/constant_charge_current_max", BATT_DIR), &effective_ua_str);
                Self::write_node(&format!("{}/constant_charge_current", BATT_DIR), &effective_ua_str);
                if usb_needs_reapply {
                    Self::write_node(&format!("{}/current_max", USB_DIR), &effective_usb_str);
                }
                Self::write_node(&format!("{}/current_max", MAIN_DIR), &effective_ua_str);
                if in_lim_needs_reapply {
                    Self::write_node(&format!("{}/input_current_limit", BATT_DIR), &effective_usb_str);
                }

                if is_qcom {
                    let direct_val = if Self::has_qcom_direct_charge_pump() { "1" } else { "0" };
                    Self::write_node(&format!("{}/direct_charging", QC_DIR), direct_val);
                    Self::write_node(&format!("{}/restricted_charging", QC_DIR), "0");
                    Self::write_node(&format!("{}/restricted_charging", BATT_DIR), "0");
                    Self::write_node(&format!("{}/restrict_cur", QC_DIR), &effective_ma_str);
                    Self::write_node(&format!("{}/system_temp_level", QC_DIR), "0");
                    Self::write_node(&format!("{}/system_temp_level", BATT_DIR), "0");
                    Self::write_node(&format!("{}/temp_state", BATT_DIR), "0");
                    Self::write_node(&format!("{}/thermal_input_current_limit", BATT_DIR), "-1");
                    let high_target_pct = cfg.high_current_target_percent.clamp(50, 100) as u32;
        if is_hyper && high_target_pct < 100 && cur_cap >= high_target_pct {
            let volt_raw_h = Self::read_i64(&format!("{}/voltage_now", BATT_DIR)).unwrap_or(0);
            let v_clean_mv_h = if volt_raw_h.abs() >= 10_000 { volt_raw_h.abs() / 1000 } else { volt_raw_h.abs() } as u32;
            let mode_ceiling_ma = Self::probe_hardware_ceiling_ma();
            let (state_tag, target_ma) = Self::determine_standard_taper_state(cur_cap, v_clean_mv_h, mode_ceiling_ma);
            let _ = fs::remove_file("/dev/lynx_extreme_charging");
            let _ = fs::write("/dev/lynx_charging_state", format!("state={} cap={} target={}\n", state_tag, cur_cap, high_target_pct));
            let marker = Self::read_node("/dev/lynx_standard_charging").unwrap_or_default();
            if marker.trim() != format!("regulated-{}", target_ma) {
                Self::apply_regulated_charging(target_ma);
            }
            return;
        }

        if is_hyper {
                        Self::write_node(&format!("{}/step_charging_enabled", BATT_DIR), "0");
                        Self::write_node(&format!("{}/sw_jeita_enabled", BATT_DIR), "0");
                        Self::write_node(&format!("{}/safety_timer_enabled", BATT_DIR), "0");
                    }
                    Self::clear_charge_control_limit(&format!("{}/charge_control_limit", BATT_DIR), &effective_ua_str);
                }
            }
        } else if cfg.charging_mode == "custom" {
            let target_ma = cfg.custom_limit_current_ma.clamp(500, 25000) as u32;
            let target_ua = target_ma as i64 * 1000;
            let target_usb_ua = if is_qcom && !Self::has_qcom_direct_charge_pump() {
                (target_ma as i64 * 1000).min(4_500_000)
            } else {
                target_ua
            };

            let adpv = Self::read_i64(&format!("{}/ADC_Charger_Voltage", MTK_DIR))
                .or_else(|| Self::read_i64("/sys/devices/platform/odm/odm:tran_battery/Pump_Express_VCharger"))
                .or_else(|| Self::read_i64(&format!("{}/voltage_now", USB_DIR)))
                .or_else(|| Self::read_i64(&format!("{}/charger_voltage", BATT_DIR)))
                .or_else(|| Self::read_i64(&format!("{}/voltage_now", MAIN_DIR)))
                .unwrap_or(0);
            let adpv_clean = if adpv > 100_000 { adpv / 1000 } else { adpv };
            let is_pd_active = Self::is_usb_pd_active();
            let is_high_voltage = adpv_clean >= 6500 || is_pd_active;

            let cur_fcc = Self::read_i64(&format!("{}/constant_charge_current_max", BATT_DIR)).unwrap_or(0);
            let cur_now_raw = Self::read_i64(&format!("{}/current_now", BATT_DIR)).unwrap_or(0).abs();
            let cur_now_ma = if cur_now_raw > 10000 { cur_now_raw / 1000 } else { cur_now_raw };
            let now_sec = SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_secs()).unwrap_or(0);
            let last_fcc = LAST_FCC_WRITE_EPOCH.load(Ordering::Relaxed);
            let fcc_cooldown_expired = now_sec.saturating_sub(last_fcc) >= 15;

            if (cur_now_ma < 1200 || cur_fcc < 1_500_000) && fcc_cooldown_expired && cur_fcc > 0 && cur_fcc < (target_ua - 200_000) {
                LAST_FCC_WRITE_EPOCH.store(now_sec, Ordering::Relaxed);
                let target_ua_str = target_ua.to_string();
                let target_usb_str = target_usb_ua.to_string();
                Self::write_node(&format!("{}/constant_charge_current_max", BATT_DIR), &target_ua_str);
                Self::write_node(&format!("{}/constant_charge_current", BATT_DIR), &target_ua_str);
                if !is_high_voltage && !is_pd_active {
                    Self::write_node(&format!("{}/current_max", USB_DIR), &target_usb_str);
                    Self::write_node(&format!("{}/input_current_limit", BATT_DIR), &target_usb_str);
                }
                Self::write_node(&format!("{}/current_max", MAIN_DIR), &target_ua_str);
            }
        }
    }

    /// Returns true if the kernel exposes the direct `/proc/lynx/bypass_charging` hardware switch.
    pub fn has_lynx_kernel_bypass() -> bool {
        Path::new(LYNX_KERNEL_BYPASS_NODE).exists()
    }

    pub(crate) fn is_flag_enabled(raw: Option<&str>) -> bool {
        raw.map(|s| s.trim() == "1").unwrap_or(false)
    }

    /// Evaluates kernel Full-Charge Bypass latch state from proc node contents.
    /// True only when effective kernel bypass is active (`bypass_active == 1`),
    /// manual bypass is NOT active (`bypass_charging != 1`), and `full_bypass != 0`.
    pub(crate) fn is_full_bypass_latched_from_nodes(
        manual_node: Option<&str>,
        active_node: Option<&str>,
        full_node: Option<&str>,
    ) -> bool {
        Self::is_flag_enabled(active_node)
            && !Self::is_flag_enabled(manual_node)
            && full_node.map(|s| s.trim() != "0").unwrap_or(true)
    }

    /// Returns true when the kernel itself latched Full-Charge Bypass at EOC (`CHGDONE`).
    pub fn is_lynx_kernel_full_bypass_latched() -> bool {
        if !Self::has_lynx_kernel_bypass() {
            return false;
        }
        Self::is_full_bypass_latched_from_nodes(
            Self::read_node(LYNX_KERNEL_BYPASS_NODE).as_deref(),
            Self::read_node(LYNX_KERNEL_BYPASS_ACTIVE_NODE).as_deref(),
            Self::read_node(LYNX_KERNEL_FULL_BYPASS_NODE).as_deref(),
        )
    }

    pub(crate) fn should_respect_kernel_full_bypass(
        cfg_bypass_enabled: bool,
        kernel_full_latched: bool,
        cur_cap: u32,
    ) -> bool {
        !cfg_bypass_enabled && kernel_full_latched && cur_cap >= 98
    }

    pub(crate) fn has_native_kernel_hyper_thermal() -> bool {
        Path::new(LYNX_KERNEL_HYPER_CHARGE_NODE).exists()
    }

    pub(crate) fn parse_cap_ma_marker(raw: Option<&str>) -> Option<u32> {
        let s = raw?;
        for tok in s.split_whitespace() {
            if let Some(val) = tok.strip_prefix("cap_ma=") {
                if let Ok(ma) = val.parse::<u32>() {
                    return Some(ma);
                }
            }
        }
        None
    }

    pub(crate) fn thermal_guard_threshold_dc(
        temp_cutoff_c: i32,
        is_hyper: bool,
        has_kernel_hyper: bool,
    ) -> i64 {
        if is_hyper && has_kernel_hyper {
            560
        } else {
            (temp_cutoff_c.clamp(38, 50) as i64) * 10
        }
    }

    pub(crate) fn evaluate_universal_thermal_cap_ma_ex(
        real_dc: i64,
        temp_cutoff_c: i32,
        base_ceiling_ma: u32,
        is_hyper: bool,
        has_kernel_hyper: bool,
        was_emergency_latched: bool,
        prev_taper_cap_ma: Option<u32>,
    ) -> Option<(u32, bool)> {
        // Ignore missing/invalid sensors so a broken read never locks charging at 500 mA.
        if real_dc <= 0 || real_dc > 1200 {
            return None;
        }
        // Native kernel Hyper engine owns <= 55.9C smooth 2:1 Direct Charge taper;
        // lynxd acts only as a hard emergency safety net at >= 56.0C.
        if is_hyper && has_kernel_hyper {
            if real_dc >= 580 || (was_emergency_latched && real_dc > 540) {
                return Some((500, true));
            }
            if real_dc >= 560 || (was_emergency_latched && real_dc > 520) {
                return Some((1500, true));
            }
            return None;
        }
        let cutoff_dc = (temp_cutoff_c.clamp(38, 50) as i64) * 10;
        let emerg_dc = (cutoff_dc + 60).max(510).min(560);
        let ceiling = base_ceiling_ma.clamp(2000, 12000) as u64;
        let tier1_ma = ((ceiling * 75) / 100).clamp(2200, 4200).min(ceiling) as u32;
        let tier2_ma = ((ceiling * 55) / 100).clamp(1600, 3200).min(tier1_ma as u64) as u32;
        let tier3_ma = 1200u32.min(tier2_ma);
        let prev_is_t3 = prev_taper_cap_ma.map(|c| c <= tier3_ma).unwrap_or(false);
        let prev_is_t2 = prev_taper_cap_ma.map(|c| c <= tier2_ma).unwrap_or(false);
        let prev_is_t1 = prev_taper_cap_ma.is_some();
        if real_dc >= emerg_dc || (was_emergency_latched && real_dc > emerg_dc - 35) {
            return Some((600, true));
        }
        if real_dc >= cutoff_dc + 40 || (prev_is_t3 && real_dc > cutoff_dc + 25) {
            return Some((tier3_ma, false));
        }
        if real_dc >= cutoff_dc + 20 || (prev_is_t2 && real_dc > cutoff_dc + 5) {
            return Some((tier2_ma, false));
        }
        if real_dc >= cutoff_dc || (prev_is_t1 && real_dc > cutoff_dc - 15) {
            return Some((tier1_ma, false));
        }
        None
    }

    /// Engages a gentle regulated comfort step-down while Screen is ON (non-gaming)
    /// in Hyper mode on universal devices without native kernel Hyper thermal control.
    #[allow(dead_code)]
    pub(crate) fn evaluate_universal_thermal_cap_ma_with_cutoff(
        real_dc: i64,
        temp_cutoff_c: i32,
        was_emergency_latched: bool,
        was_taper_latched: bool,
    ) -> Option<(u32, bool)> {
        Self::evaluate_universal_thermal_cap_ma_ex(
            real_dc,
            temp_cutoff_c,
            6000,
            false,
            false,
            was_emergency_latched,
            if was_taper_latched { Some(4200) } else { None },
        )
    }

    #[cfg(test)]
    pub(crate) fn evaluate_universal_thermal_cap_ma(
        real_dc: i64,
        was_emergency_latched: bool,
        was_taper_latched: bool,
    ) -> Option<(u32, bool)> {
        Self::evaluate_universal_thermal_cap_ma_with_cutoff(
            real_dc,
            45,
            was_emergency_latched,
            was_taper_latched,
        )
    }

    pub(crate) fn evaluate_hyper_screen_on_thermal_cap_ex(
        is_hyper: bool,
        screen_on: bool,
        in_game: bool,
        has_kernel_hyper: bool,
        real_dc: i64,
        prev_cap_ma: Option<u32>,
    ) -> Option<u32> {
        if !is_hyper || !screen_on || in_game || has_kernel_hyper {
            return None;
        }
        let prev_is_t2 = prev_cap_ma.map(|c| c <= 2200).unwrap_or(false);
        if real_dc >= 470 || (prev_is_t2 && real_dc > 450) {
            Some(2200)
        } else if real_dc >= 450 || (prev_cap_ma.is_some() && real_dc > 430) {
            Some(3000)
        } else {
            None
        }
    }

    #[allow(dead_code)]
    pub(crate) fn evaluate_hyper_screen_on_thermal_cap(
        is_hyper: bool,
        screen_on: bool,
        in_game: bool,
        real_dc: i64,
        was_latched: bool,
    ) -> Option<u32> {
        Self::evaluate_hyper_screen_on_thermal_cap_ex(
            is_hyper,
            screen_on,
            in_game,
            false,
            real_dc,
            if was_latched { Some(3000) } else { None },
        )
    }

    /// Engages `/proc/lynx/bypass_charging = "1"` directly with brownout guard and kernel error checking.
    /// When `verify_write` is `false` and the node already reads `"1"`, avoids redundant proc writes.
    pub fn engage_lynx_kernel_manual_bypass(verify_write: bool) -> bool {
        if !Self::is_hardware_plugged() {
            eprintln!("[LynxCharging] Refusing bypass charging: Charger not connected (Brownout Guard).");
            let _ = fs::remove_file("/dev/lynx_bypass_active");
            return false;
        }
        if !Self::has_lynx_kernel_bypass() {
            return false;
        }

        let already_active = Self::is_flag_enabled(Self::read_node(LYNX_KERNEL_BYPASS_NODE).as_deref());
        if !verify_write && already_active {
            return true;
        }

        Self::set_perm(LYNX_KERNEL_BYPASS_NODE, 0o644);
        if let Err(err) = fs::write(LYNX_KERNEL_BYPASS_NODE, "1") {
            if err.raw_os_error() != Some(19) {
                eprintln!(
                    "[LynxCharging] Kernel rejected manual bypass ({}): {}",
                    LYNX_KERNEL_BYPASS_NODE, err
                );
            }
            let _ = fs::remove_file("/dev/lynx_bypass_active");
            return false;
        }

        if verify_write {
            let confirmed = Self::is_flag_enabled(Self::read_node(LYNX_KERNEL_BYPASS_NODE).as_deref());
            if !confirmed {
                eprintln!(
                    "[LynxCharging] Kernel bypass verification failed: {} did not latch 1",
                    LYNX_KERNEL_BYPASS_NODE
                );
                let _ = fs::remove_file("/dev/lynx_bypass_active");
                return false;
            }
        }
        true
    }

    /// Clears `/proc/lynx/bypass_charging` cleanly.
    pub fn clear_lynx_kernel_manual_bypass() {
        if Self::has_lynx_kernel_bypass() {
            Self::set_perm(LYNX_KERNEL_BYPASS_NODE, 0o644);
            Self::write_node(LYNX_KERNEL_BYPASS_NODE, "0");
        }
    }

    fn publish_bypass_telemetry() {
        let now_sec = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map(|d| d.as_secs())
            .unwrap_or(0);
        let last_sec = LAST_BYPASS_TELEMETRY_EPOCH.load(Ordering::Relaxed);
        if last_sec > 0
            && now_sec.saturating_sub(last_sec) < 4
            && Path::new("/dev/lynx_bypass_telemetry").exists()
        {
            return;
        }
        LAST_BYPASS_TELEMETRY_EPOCH.store(now_sec, Ordering::Relaxed);

        let volt_raw = Self::read_i64(&format!("{}/voltage_now", BATT_DIR)).unwrap_or(0);
        let cur_now_raw = Self::read_i64(&format!("{}/current_now", BATT_DIR)).unwrap_or(0);
        let cur_now_ma = Self::raw_current_to_ma(cur_now_raw, volt_raw);
        let temp_dc = Self::read_real_battery_temp_dc();
        let adpv = Self::read_i64(&format!("{}/ADC_Charger_Voltage", MTK_DIR))
            .or_else(|| Self::read_i64(&format!("{}/voltage_now", USB_DIR)))
            .unwrap_or(5000);
        let adpv_mv = if adpv > 100_000 { adpv / 1000 } else { adpv };

        let status_json = format!(
            "{{\"active\":true,\"plugged\":true,\"vbus_mv\":{},\"net_current_ma\":{},\"temp_c\":{:.1},\"status\":\"NET_ZERO_ACTIVE\"}}\n",
            adpv_mv, cur_now_ma, temp_dc as f64 / 10.0
        );
        let _ = fs::write("/dev/lynx_bypass_telemetry", status_json);
    }

    /// Continuous Closed-Loop Watchdog for True Hardware Bypass Charging (Net-Zero Regulation)
    /// Runs every tick (~1s) while bypass is active.
    /// Guarantees:
    /// 1. Anti-Brownout: Instantly falls back to battery if charger is disconnected.
    /// 2. Anti-Reset: Re-applies BATFET cutoff & power path if vendor thermal daemons revert sysfs.
    /// 3. Motherboard Protection: Keeps input current wide open (2500mA) so battery does not drain.
    /// 4. Live Telemetry: Writes real-time net current & VBUS stats to `/dev/lynx_bypass_telemetry`.
    pub fn regulate_bypass_net_zero() {
        if !Self::is_hardware_plugged() {
            Self::handle_disconnect();
            return;
        }

        // Fast-path for kernels with direct hardware bypass (/proc/lynx/bypass_charging):
        // Avoid legacy MTK current_cmd / Charging_CallState / chg1_current / clabcct writes.
        if Self::has_lynx_kernel_bypass() {
            if Self::engage_lynx_kernel_manual_bypass(false) {
                Self::publish_bypass_telemetry();
            }
            return;
        }

        let is_qcom = Self::is_qualcomm_soc();
        let hw_bypass_node = Self::detect_hw_bypass_node();
        let has_hw_bypass = hw_bypass_node.is_some();
        let batt_target = if has_hw_bypass { "0" } else { "100000" };
        let qc_restrict_str = if has_hw_bypass { "0" } else { "100" };

        // 1. Maintain Motherboard Power Supply (VBUS -> VSYS) & Cut Battery Charge
        if is_qcom {
            Self::write_node(&format!("{}/input_current_limit", BATT_DIR), "2500000");
            Self::write_node(&format!("{}/current_max", USB_DIR), "2500000");
            Self::write_node(&format!("{}/current_max", MAIN_DIR), "2500000");
            Self::write_node(&format!("{}/input_suspend", BATT_DIR), "0");

            for node in [
                format!("{}/constant_charge_current", BATT_DIR),
                format!("{}/constant_charge_current_max", BATT_DIR),
                format!("{}/current_max", BATT_DIR),
            ] {
                Self::write_node(&node, batt_target);
            }
            Self::write_node(&format!("{}/restricted_charging", QC_DIR), "1");
            Self::write_node(&format!("{}/restrict_cur", QC_DIR), qc_restrict_str);
            Self::write_node(&format!("{}/direct_charging", QC_DIR), "0");
        } else {
            // MediaTek & Transsion Hardware PMIC Power Path (Net-Zero Battery Isolation)
            let bypass_in_hex = Self::format_mtk_charger_hex_ua(2500);
            let buck_keepalive_hex = Self::format_mtk_charger_hex_ua(600);
            Self::write_node(&format!("{}/input_current", MTK_DIR), &bypass_in_hex);
            Self::write_node("/proc/mtk_battery_cmd/en_power_path", "1");
            Self::write_node("/proc/mtk_battery_cmd/current_cmd", "0 1");
            Self::write_node(&format!("{}/pe20", MTK_DIR), "0");
            Self::write_node(&format!("{}/pe40", MTK_DIR), "0");

            Self::write_node(&format!("{}/chg1_current", MTK_DIR), &buck_keepalive_hex);
            Self::write_node(&format!("{}/chg2_current", MTK_DIR), &buck_keepalive_hex);
            Self::write_node(&format!("{}/sc_ibat_limit", MTK_DIR), "0");
            Self::write_node(&format!("{}/enable_sc", MTK_DIR), "0");
            Self::write_node(&format!("{}/tran_charger_full", MTK_DIR), "0");
            Self::write_node(&format!("{}/BatteryNotify", MTK_DIR), "0");
            Self::write_node("/sys/devices/platform/odm/odm:tran_battery/Charging_CallState", "1");
            Self::write_node("/sys/devices/platform/tran_battery/Charging_CallState", "1");
            Self::write_node("/proc/driver/thermal/clabcct", "0 1 42000 1000 200000 0 0");
            Self::write_node("/proc/driver/thermal/clbcct", "3");
        }

        // Generic Linux sysfs fallback nodes
        for node in &[
            "/sys/class/power_supply/battery/charge_control_limit",
            "/sys/class/power_supply/battery/charge_control_limit_max",
        ] {
            if Path::new(node).exists() {
                Self::write_node(node, "0");
            }
        }

        // 2-3. Read live electrical telemetry and persist status for UI & CLI
        Self::publish_bypass_telemetry();
    }

    /// Mode 1: True Hardware Bypass Charging (Zero Battery Current, Vsys powered by Adapter)
    /// Mode 1: True Hardware Bypass / Anti-Flapping Single-Path Float (Zero Battery Degradation, Vsys powered by Adapter)
    pub fn apply_bypass_charging() {
        Self::apply_bypass_charging_internal(true);
    }

    fn apply_bypass_charging_internal(publish_user_mode: bool) {
        // Hardware Interlock / Brownout Protection Guard:
        // Genuine Bypass mode requires external VBUS power from a connected charger.
        // Isolating the battery without external power drops VSYS to 0V and triggers an instant hardware brownout/reboot.
        if !Self::is_hardware_plugged() {
            eprintln!("[LynxCharging] Refusing bypass charging: Charger not connected (Brownout Guard).");
            let _ = fs::remove_file("/dev/lynx_bypass_active");
            return;
        }

        let was_already_bypass = Path::new("/dev/lynx_bypass_active").exists();
        Self::release_charging_wake_lock();
        LAST_BYPASS_TELEMETRY_EPOCH.store(0, Ordering::Relaxed);
        let _ = fs::remove_file("/dev/lynx_extreme_charging");
        let _ = fs::remove_file("/dev/lynx_standard_charging");

        // Direct Kernel Bypass Path (/proc/lynx/bypass_charging):
        // Do NOT mutate config.json (charging_mode/bypass_enabled) here so Tier 3/4 AutoCut
        // preserves user's configured mode, and skip legacy MTK register/sysfs workarounds.
        if Self::has_lynx_kernel_bypass() {
            if !Self::engage_lynx_kernel_manual_bypass(true) {
                return;
            }
            let _ = fs::write("/dev/lynx_bypass_active", "1");
            Self::write_node("/proc/lynx/hyper_charge", "0");
            if publish_user_mode {
                Self::publish_global_charging_mode(3);
            }
            if !was_already_bypass {
                let _ = std::process::Command::new("dumpsys")
                    .args(["battery", "reset"])
                    .output();
            }
            Self::publish_bypass_telemetry();
            return;
        }

        let _ = fs::write("/dev/lynx_bypass_active", "1");
        Self::write_node("/proc/lynx/hyper_charge", "0");
        Self::unlock_extreme_nodes();

        let is_qcom = Self::is_qualcomm_soc();
        let hw_bypass_node = Self::detect_hw_bypass_node();
        let has_hw_bypass = hw_bypass_node.is_some();

        // 1. Hardware Bypass Path (Devices with physical bypass switches: Transsion, ROG, Sony, Samsung Store, Pixel, MTK current_cmd)
        if has_hw_bypass {
            if let Some(byp_node) = hw_bypass_node {
                if byp_node.contains("charge_stop_level") {
                    let cur_cap = Self::read_i64(&format!("{}/capacity", BATT_DIR)).unwrap_or(80);
                    Self::write_node(byp_node, &cur_cap.to_string());
                } else if byp_node.contains("current_cmd") {
                    Self::set_perm(byp_node, 0o644);
                    Self::write_node(byp_node, "0 1");
                } else {
                    Self::write_node(byp_node, "1");
                }
            }

            if !is_qcom {
                let bypass_in_hex = Self::format_mtk_charger_hex_ua(2500);
                let buck_keepalive_hex = Self::format_mtk_charger_hex_ua(600);
                Self::set_bcct_throttle(true);
                Self::write_node("/sys/devices/platform/charger/pe20", "0");
                Self::write_node("/sys/devices/platform/charger/pe40", "0");
                Self::write_node(&format!("{}/chg1_current", MTK_DIR), &buck_keepalive_hex);
                Self::write_node(&format!("{}/chg2_current", MTK_DIR), &buck_keepalive_hex);
                Self::write_node(&format!("{}/sc_ibat_limit", MTK_DIR), "0");
                Self::write_node(&format!("{}/enable_sc", MTK_DIR), "0");
                Self::write_node(&format!("{}/tran_charger_full", MTK_DIR), "0");
                Self::write_node(&format!("{}/input_current", MTK_DIR), &bypass_in_hex);
                Self::write_node("/proc/mtk_battery_cmd/en_power_path", "1");
                Self::write_node("/proc/mtk_battery_cmd/current_cmd", "0 1");
                Self::write_node("/sys/devices/platform/odm/odm:tran_battery/Charging_CallState", "1");
                Self::write_node("/sys/devices/platform/tran_battery/Charging_CallState", "1");
            }

            // CRITICAL: Even on hardware bypass devices, KEEP the input current rail alive at 1500mA
            // so the charger powers the motherboard Vsys! NEVER set input_current_limit to 0!
            Self::write_node(&format!("{}/input_current_limit", BATT_DIR), "1500000");
            Self::write_node(&format!("{}/current_max", USB_DIR), "1500000");
            Self::write_node(&format!("{}/input_suspend", BATT_DIR), "0");
            Self::write_node(&format!("{}/charging_enabled", BATT_DIR), "1");
            for node in [
                format!("{}/constant_charge_current", BATT_DIR),
                format!("{}/constant_charge_current_max", BATT_DIR),
                format!("{}/current_max", BATT_DIR),
            ] {
                Self::write_node(&node, "0");
            }
        } else {
            // 2. Anti-Flapping Single-Path Float Mode (Devices WITHOUT hardware bypass: Redmi, Xiaomi, Poco, generic MTK/QCOM)
            // On single-path PMICs (e.g. PM660 / MT63xx), the input FET and battery charging converter are shared.
            // Cutting charging_enabled=0 or input_current_limit=0 turns off VBUS input entirely, causing
            // the charger to disconnect and reconnect in an endless loop (mati-nyala / flapping)!
            //
            // Solution: Keep VBUS input fully active at 1.5A for the motherboard (Vsys), but throttle the battery
            // charging current to minimal float (~100mA). The battery stops heating up and stops charging, while
            // the charger remains continuously connected with zero flapping!
            if is_qcom {
                for node in [
                    format!("{}/constant_charge_current", BATT_DIR),
                    format!("{}/constant_charge_current_max", BATT_DIR),
                    format!("{}/current_max", BATT_DIR),
                ] {
                    Self::write_node(&node, "100000");
                }
                Self::write_node(&format!("{}/input_current_limit", BATT_DIR), "1500000");
                Self::write_node(&format!("{}/current_max", USB_DIR), "1500000");
                Self::write_node(&format!("{}/input_suspend", BATT_DIR), "0");
                Self::write_node(&format!("{}/charging_enabled", BATT_DIR), "1");

                // Qualcomm Snapdragon Restrict Current
                Self::write_node(&format!("{}/restrict_cur", QC_DIR), "100");
                Self::write_node(&format!("{}/restricted_charging", QC_DIR), "1");
                Self::write_node(&format!("{}/direct_charging", QC_DIR), "0");
                Self::write_node(&format!("{}/thermal_input_current_limit", BATT_DIR), "1500000");
            } else {
                // MediaTek single-path (e.g. Helio G96/G99 without bypass_charger):
                let float_in_hex = Self::format_mtk_charger_hex_ua(1500);
                let float_chg_hex = Self::format_mtk_charger_hex_ua(100);
                Self::set_bcct_throttle(true);
                Self::write_node("/sys/devices/platform/charger/pe20", "0");
                Self::write_node("/sys/devices/platform/charger/pe40", "0");
                Self::write_node_lock(&format!("{}/input_current", MTK_DIR), &float_in_hex);
                Self::write_node_lock(&format!("{}/chg1_current", MTK_DIR), &float_chg_hex);
                Self::write_node_lock(&format!("{}/chg2_current", MTK_DIR), &float_chg_hex);
                Self::write_node_lock(&format!("{}/sc_ibat_limit", MTK_DIR), "100");
                Self::write_node_lock(&format!("{}/enable_sc", MTK_DIR), "0");
                Self::write_node_lock(&format!("{}/pdc_max_watt", MTK_DIR), "10");
                Self::write_node_lock("/sys/devices/platform/odm/odm:tran_battery/Charging_CallState", "1");
                Self::write_node_lock("/sys/devices/platform/tran_battery/Charging_CallState", "1");

                for node in [
                    format!("{}/constant_charge_current", BATT_DIR),
                    format!("{}/constant_charge_current_max", BATT_DIR),
                    format!("{}/current_max", BATT_DIR),
                ] {
                    Self::write_node(&node, "100000");
                }
                Self::write_node(&format!("{}/input_current_limit", BATT_DIR), "1500000");
                Self::write_node(&format!("{}/current_max", USB_DIR), "1500000");
                Self::write_node(&format!("{}/input_suspend", BATT_DIR), "0");
                Self::write_node(&format!("{}/charging_enabled", BATT_DIR), "1");
            }
        }

        // 3. Dynamic Sysfs Charger Topology Sweeper (Safe Anti-Flapping Enforcement)
        for node in Self::crawl_dynamic_power_supply_nodes() {
            let leaf = Path::new(&node).file_name().and_then(|n| n.to_str()).unwrap_or("");
            match leaf {
                "constant_charge_current" | "constant_charge_current_max" => {
                    let target = if has_hw_bypass { "0" } else { "100000" };
                    Self::write_node(&node, target);
                }
                "current_max" => {
                    if node.contains("battery") {
                        let target = if has_hw_bypass { "0" } else { "100000" };
                        Self::write_node(&node, target);
                    } else if node.contains("usb") || node.contains("main") {
                        Self::write_node(&node, "1500000");
                    }
                }
                "input_current_limit" => {
                    Self::write_node(&node, "1500000");
                }
                "charging_enabled" => {
                    Self::write_node(&node, "1");
                }
                "input_suspend" => {
                    Self::write_node(&node, "0");
                }
                _ => {}
            }
        }

        // Ensure Android Framework keeps live uevent synchronization with physical kernel battery (once on transition).
        if !was_already_bypass {
            let _ = std::process::Command::new("dumpsys")
                .args(["battery", "reset"])
                .output();
        }

        Self::regulate_bypass_net_zero();
    }

    /// RT9759 2:1 Switched-Capacitor Pump Output Calculation:
    /// I_pump = 2 * I_bus * eta (nominal efficiency eta = 0.97).
    pub fn calculate_pump_output_ma(ibus_ma: u32, efficiency: f64) -> u32 {
        (2.0 * (ibus_ma as f64) * efficiency).round() as u32
    }

    /// Calculates net current entering battery cells across R_SENSE shunt:
    /// I_net = I_pump - I_sys (in microamperes).
    pub fn calculate_net_battery_current_ua(ibus_ma: u32, isys_ma: u32, efficiency: f64) -> i64 {
        let pump_ma = Self::calculate_pump_output_ma(ibus_ma, efficiency);
        let net_ma = pump_ma.saturating_sub(isys_ma);
        (net_ma as i64) * 1000
    }

    /// Evaluates electrochemical CC to CV boundaries and tapering thresholds:
    /// - >= 100% SoC: Bypass AutoCut ("bypass_100", 0 mA)
    /// - 96% to 99% SoC: Saturation trickle step-down ("tapering_96", 1200 mA)
    /// - 93% to 95% SoC: Controlled late-stage decay ("tapering_93", 2000 mA)
    /// - 90% to 92% SoC: High-SoC tapering phase ("tapering_90", 3000 mA)
    /// - 0% to 89% SoC: Full Max Watt unconstrained peak ("hyper", 12000 mA)
    pub fn determine_taper_state(soc: u32, _vbat_mv: u32) -> (&'static str, u32) {
        if soc >= 100 {
            ("bypass_100", 0)
        } else if soc >= 96 {
            ("tapering_96", 1200)
        } else if soc >= 93 {
            ("tapering_93", 2000)
        } else if soc >= 90 {
            ("tapering_90", 3000)
        } else {
            ("hyper", 12000)
        }
    }

    /// Safe CC-to-CV taper schedule for non-hyper modes (`standard`, `cool`, `custom`).
    /// Never returns `("hyper", 12000)` at 80-89% SoC or high cell voltage.
    pub fn determine_standard_taper_state(soc: u32, vbat_mv: u32, max_mode_ma: u32) -> (&'static str, u32) {
        let cap = max_mode_ma.max(500);
        if soc >= 100 {
            ("bypass_100", 0)
        } else if soc >= 96 {
            ("tapering_96", 1200u32.min(cap))
        } else if soc >= 93 {
            ("tapering_93", 1800u32.min(cap))
        } else if soc >= 90 {
            ("tapering_90", 2400u32.min(cap))
        } else if soc >= 80 || vbat_mv >= 4470 {
            ("tapering_80", 3000u32.min(cap))
        } else {
            ("standard", cap)
        }
    }

    /// Authentic battery temperature in Celsius with automatic scale normalization.
    pub fn read_authentic_battery_temp_c() -> f32 {
        if let Some(raw) = Self::read_i64(&format!("{}/temp", BATT_DIR)) {
            let val = raw.abs();
            if val > 1000 {
                return (val as f32) / 1000.0;
            } else if val > 100 {
                return (val as f32) / 10.0;
            } else if val > 0 {
                return val as f32;
            }
        }
        if let Some(raw) = Self::read_i64(BATT_TEMP_NODE) {
            let val = raw.abs();
            if val > 100 {
                return (val as f32) / 10.0;
            } else if val > 0 {
                return val as f32;
            }
        }
        35.0 // Safe nominal fallback
    }

    /// Read PMIC / quiet_therm die temperature in Celsius across Qualcomm & MTK.
    pub fn read_pmic_or_quiet_therm_c() -> Option<f32> {
        if let Ok(entries) = fs::read_dir("/sys/class/thermal") {
            for entry in entries.flatten() {
                let name = entry.file_name();
                let name_str = name.to_string_lossy();
                if name_str.starts_with("thermal_zone") {
                    let type_path = format!("/sys/class/thermal/{}/type", name_str);
                    if let Ok(t) = fs::read_to_string(&type_path) {
                        let t_lower = t.trim().to_lowercase();
                        if t_lower.contains("quiet-therm") || t_lower.contains("pm660") || t_lower.contains("pmic") {
                            let temp_path = format!("/sys/class/thermal/{}/temp", name_str);
                            if let Some(raw) = Self::read_i64(&temp_path) {
                                let val = raw.abs();
                                if val > 1000 {
                                    return Some((val as f32) / 1000.0);
                                } else if val > 100 {
                                    return Some((val as f32) / 10.0);
                                } else if val > 0 {
                                    return Some(val as f32);
                                }
                            }
                        }
                    }
                }
            }
        }
        None
    }

    /// Intelligent Two-Phase Adaptive & Thermal Paced Charging Regulator:
    ///
    /// Phase 1: Constant Current (CC) Ultra-Boost (< 78% SoC and < 4380 mV):
    /// - Battery & PMIC Cool (< 48.5°C): Full peak current (3500mA on RN7 / 6500mA on MTK).
    /// - Pacing Zone (48.5°C - 51.5°C batt or 49.5°C - 52.5°C PMIC): Locks current to the hardware
    ///   sweet-spot (2950-3000mA on RN7 / 4000mA on MTK). This eliminates thermal oscillation by
    ///   preventing PM660 analog circuit from tripping at 54°C!
    /// - Soft Cooling (> 51.5°C batt or > 52.5°C PMIC): Graceful taper to 2600mA (QCOM) / 3000mA (MTK).
    ///
    /// Phase 2: Constant Voltage (CV) Natural Saturation (>= 78% SoC or >= 4380 mV):
    /// - Matches the electrochemical absorption headroom as cell approaches 4.40V float limit.
    /// - Eliminates SPMI register fighting and prevents artificial float disruption.
    pub fn calculate_adaptive_charge_current_ma(
        base_peak_ma: u32,
        cur_soc: u32,
        cell_mv: u32,
        is_qcom: bool,
        has_qcom_cp: bool,
    ) -> u32 {
        if cur_soc >= 100 && (is_qcom || cell_mv >= 4450) {
            return 100; // Anti-Flapping Single-Path Float Floor
        }

        #[cfg(not(test))]
        let laptop_cap = if Self::is_laptop_port() { Some(1500u32) } else { None };
        #[cfg(test)]
        let laptop_cap: Option<u32> = None;

        // --- Phase 2 & Phase 3: Constant Voltage (CV) & Step-Down Saturation Curve ---
        let raw_target_ma = if is_qcom && !has_qcom_cp {
            // Qualcomm Single-PMIC (PM660 / SD660): maintain full CC peak below 85% SoC
            // (do NOT drop on under-load voltage_now IR drop during cold 3000mA charging;
            // PM660 hardware 4.40V FV loop handles electrochemical tapering smoothly).
            if cur_soc >= 95 {
                1200
            } else if cur_soc >= 90 {
                1800
            } else if cur_soc >= 85 {
                2400
            } else {
                0
            }
        } else {
            // MediaTek Direct Charge Pump (RT9759 + RT9471) & Dual Charge Pump 3-Phase Curve:
            // - Phase 1 (0% - 84%): Full Hyper Boost (handled below with thermal pacing)
            // - Phase 2 (85% - 94%): Fast Step-Down (85-89% -> 3500mA, 90-94% -> 2500mA)
            // - Phase 3 (95% - 99%): Smooth Saturation Tapering (1800mA >= 1500mA so hyper_charge stays active)
            if cur_soc >= 95 {
                1800
            } else if cur_soc >= 90 {
                2500
            } else if cur_soc >= 85 {
                3500
            } else {
                0
            }
        };

        if raw_target_ma > 0 {
            return match laptop_cap {
                Some(cap) => raw_target_ma.min(cap),
                None => raw_target_ma,
            };
        }

        // --- Phase 1: Constant Current (CC) with Intelligent Thermal Pacing ---
        #[cfg(not(test))]
        let batt_temp = Self::read_authentic_battery_temp_c();
        #[cfg(test)]
        let batt_temp = 35.0f32;
        #[cfg(not(test))]
        let pmic_temp = Self::read_pmic_or_quiet_therm_c().unwrap_or(batt_temp);
        #[cfg(test)]
        let pmic_temp = 35.0f32;

        let cc_ma = if is_qcom && !has_qcom_cp {
            // Qualcomm Single-PMIC Architecture (PM660 / SD660 / SD845 / SM8150 single):
            // Preserve full peak across normal cold/warm charging, easing gently above 50°C.
            if batt_temp >= 53.0 || pmic_temp >= 54.0 {
                2600
            } else if batt_temp >= 50.0 || pmic_temp >= 52.0 {
                base_peak_ma.min(2950)
            } else {
                base_peak_ma
            }
        } else {
            // Dual Charge Pump / MediaTek Direct Pump (Infinix Helio G96 SC / Xiaomi Dual CP):
            if batt_temp >= 50.0 || pmic_temp >= 52.0 {
                3000
            } else if batt_temp >= 48.0 || pmic_temp >= 50.0 {
                base_peak_ma.min(4000)
            } else {
                base_peak_ma
            }
        };

        match laptop_cap {
            Some(cap) => cc_ma.min(cap),
            None => cc_ma,
        }
    }

    /// Universal Hardware Bypass Purge:
    /// Completely restores kernel PMIC power paths, battery charging registers,
    /// ODM in-call states, and clears bypass markers so normal or hyper charging resumes instantly.
    pub fn clear_bypass_hardware_state() {
        LAST_BYPASS_TELEMETRY_EPOCH.store(0, Ordering::Relaxed);
        let was_bypass = Path::new("/dev/lynx_bypass_active").exists()
            || (Self::has_lynx_kernel_bypass()
                && Self::is_flag_enabled(Self::read_node(LYNX_KERNEL_BYPASS_NODE).as_deref()));
        let _ = fs::remove_file("/dev/lynx_bypass_active");
        let _ = fs::remove_file("/dev/lynx_charging_state");
        let _ = fs::remove_file("/dev/lynx_standard_charging");
        let _ = fs::remove_file("/dev/lynx_stalled_5v_count");
        let _ = fs::remove_file("/dev/lynx_soft_reconnect_done");
        if was_bypass {
            let _ = std::process::Command::new("dumpsys").args(["battery", "reset"]).output();
        }

        // 1. Direct kernel bypass clear + unlatch (clear_lynx_kernel_manual_bypass already clears g_lynx_full_bypass_latched)
        Self::clear_lynx_kernel_manual_bypass();
        if Path::new(LYNX_KERNEL_FULL_BYPASS_NODE).exists() {
            let auto_cut = ConfigStore::load_charging_config().auto_cut_enabled;
            Self::set_perm(LYNX_KERNEL_FULL_BYPASS_NODE, 0o644);
            Self::write_node(LYNX_KERNEL_FULL_BYPASS_NODE, if auto_cut { "1" } else { "0" });
        }
        Self::ensure_mtk_power_path_enabled();

        // 2. Transsion / ODM call state unlock & clear
        Self::set_perm("/sys/devices/platform/odm/odm:tran_battery/Charging_CallState", 0o644);
        Self::write_node("/sys/devices/platform/odm/odm:tran_battery/Charging_CallState", "0");
        Self::set_perm("/sys/devices/platform/tran_battery/Charging_CallState", 0o644);
        Self::write_node("/sys/devices/platform/tran_battery/Charging_CallState", "0");

        // 3. Unlock and restore MTK charger current, pump, and protocol nodes
        for node in &[
            format!("{}/input_current", MTK_DIR),
            format!("{}/chg1_current", MTK_DIR),
            format!("{}/chg2_current", MTK_DIR),
            format!("{}/sc_ibat_limit", MTK_DIR),
            format!("{}/enable_sc", MTK_DIR),
            format!("{}/pe20", MTK_DIR),
            format!("{}/pe40", MTK_DIR),
            format!("{}/Pump_Express", MTK_DIR),
            format!("{}/bypass_charger", MTK_DIR),
            format!("{}/tran_charger_full", MTK_DIR),
            format!("{}/BatteryNotify", MTK_DIR),
            format!("{}/BN_TestMode", MTK_DIR),
            format!("{}/sw_jeita", MTK_DIR),
        ] {
            if Path::new(node).exists() {
                Self::set_perm(node, 0o644);
            }
        }
        let max_hex = Self::format_mtk_charger_hex_ua(7000);
        if was_bypass {
            Self::write_node(&format!("{}/input_current", MTK_DIR), &max_hex);
            Self::write_node(&format!("{}/chg1_current", MTK_DIR), &max_hex);
            Self::write_node(&format!("{}/chg2_current", MTK_DIR), &max_hex);
            Self::write_node(&format!("{}/sc_ibat_limit", MTK_DIR), "7000");
        }
        Self::write_node(&format!("{}/bypass_charger", MTK_DIR), "0");
        if was_bypass {
            Self::write_node(&format!("{}/pe20", MTK_DIR), "1");
            Self::write_node(&format!("{}/pe40", MTK_DIR), "1");
        }

        // 4. Reset hardware bypass OEM nodes (ROG, Sony, Pixel, Samsung, MediaTek, etc.)
        if let Some(byp_node) = Self::detect_hw_bypass_node() {
            if byp_node != LYNX_KERNEL_BYPASS_NODE {
                Self::set_perm(byp_node, 0o644);
                if byp_node.contains("charge_stop_level") {
                    Self::write_node(byp_node, "100");
                } else if byp_node.contains("current_cmd") {
                    Self::write_node(byp_node, "1 0");
                } else {
                    Self::write_node(byp_node, "0");
                }
            }
        }

        // 5. Ensure charging rails and input suspend are unblocked
        Self::set_perm(&format!("{}/charging_enabled", BATT_DIR), 0o644);
        Self::write_node(&format!("{}/charging_enabled", BATT_DIR), "1");
        Self::set_perm(&format!("{}/input_suspend", BATT_DIR), 0o644);
        Self::write_node(&format!("{}/input_suspend", BATT_DIR), "0");

        // 6. Qualcomm Snapdragon un-restrict and direct charging restore
        if Self::is_qualcomm_soc() {
            Self::write_node(&format!("{}/restricted_charging", QC_DIR), "0");
            Self::write_node(&format!("{}/restricted_charging", BATT_DIR), "0");
            let ceiling_ma = (Self::probe_silicon_charge_ceiling_ua() / 1000).to_string();
            Self::write_node(&format!("{}/restrict_cur", QC_DIR), &ceiling_ma);
            let direct_val = if Self::has_qcom_direct_charge_pump() { "1" } else { "0" };
            Self::write_node(&format!("{}/direct_charging", QC_DIR), direct_val);
            Self::write_node(&format!("{}/system_temp_level", QC_DIR), "0");
            Self::write_node(&format!("{}/system_temp_level", BATT_DIR), "0");
            Self::write_node(&format!("{}/thermal_input_current_limit", BATT_DIR), "-1");

            if was_bypass {
                let now_sec = SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_secs()).unwrap_or(0);
                PLUGGED_AT_EPOCH.store(now_sec, Ordering::Relaxed);
                let _ = fs::remove_file("/dev/lynx_cold_plug_kicked");
                let _ = fs::remove_file("/dev/lynx_cold_plug_verified");
                let _ = fs::remove_file("/dev/lynx_last_aicl_kick");
                let _ = fs::remove_file("/dev/lynx_qcom_aicl_attempts");
            }
        }
    }

    /// Universal High-Current USB Power Delivery (USB-PD / PPS / Type-C) Handshake & Rail Uncap
    /// Unlocks full USB Power Delivery (PDO/APDO negotiation up to 20V / 6A / 120W+),
    /// clears AICL droop clamps, enables HVDCP3 / Quick Charge 4+, and sets Xiaomi TurboCharge flags.
    pub fn uncap_usb_pd_protocol(target_ma: u32) {
        let is_qcom = Self::is_qualcomm_soc();
        let is_qcom_single = is_qcom && !Self::has_qcom_direct_charge_pump();
        let is_pd_active = Self::is_usb_pd_active();
        let safe_target_ma = target_ma.clamp(500, 25000);
        let target_ma_str = safe_target_ma.to_string();

        // 1. Universal USB Power Delivery Permission Flags (Allow PDOs & APDO negotiation)
        for node in &[
            format!("{}/pd_allowed", USB_DIR),
            format!("{}/pd_allowed", BATT_DIR),
            format!("{}/pd_allowed", MAIN_DIR),
            "/sys/class/power_supply/battery/subsystem/usb/pd_allowed".to_string(),
            "/sys/class/power_supply/allow_hvdcp3".to_string(),
            format!("{}/allow_hvdcp3", USB_DIR),
            format!("{}/allow_hvdcp3", BATT_DIR),
            format!("{}/hvdcp_opti_allowed", USB_DIR),
            "/sys/kernel/fast_charge/force_fast_charge".to_string(),
            format!("{}/boost_current", USB_DIR),
            format!("{}/boost_current", BATT_DIR),
            format!("{}/fast_charge", BATT_DIR),
            format!("{}/fastcharge_mode", BATT_DIR),
        ] {
            if Path::new(node).exists() {
                Self::set_perm(node, 0o644);
                Self::write_node(node, "1");
            }
        }

        // 2 & 3. High-Voltage & High-Current PD Ceilings (Skip writing 20V/6A on non-PD single-PMIC SMB2)
        if !is_qcom_single || is_pd_active {
            for node in &[
                format!("{}/pd_voltage_max", USB_DIR),
                format!("{}/pd_voltage_max", BATT_DIR),
            ] {
                if Path::new(node).exists() {
                    Self::set_perm(node, 0o644);
                    Self::write_node(node, "20000000");
                }
            }

            let pd_cur_limit = (safe_target_ma as u64 * 1000).max(6_000_000).to_string();
            for node in &[
                format!("{}/pd_current_max", USB_DIR),
                format!("{}/pd_limit_current", USB_DIR),
                format!("{}/pd_current_max", BATT_DIR),
                format!("{}/apdo_max", USB_DIR),
            ] {
                if Path::new(node).exists() {
                    Self::set_perm(node, 0o644);
                    Self::write_node(node, &pd_cur_limit);
                }
            }
        }

        // 4. MediaTek Power Delivery Controller (PDC) & Voltage Boundaries
        if Path::new(MTK_DIR).exists() {
            Self::set_perm(&format!("{}/pdc_max_watt", MTK_DIR), 0o644);
            Self::write_node(&format!("{}/pdc_max_watt", MTK_DIR), "120");

            for (node, val) in &[
                (format!("{}/pd_vbus_upper_bound", MTK_DIR), "20000"),
                (format!("{}/pd_vbus_low_bound", MTK_DIR), "5000"),
                (format!("{}/pd_input_current", MTK_DIR), "6000"),
                (format!("{}/pdc_mode", MTK_DIR), "1"),
            ] {
                if Path::new(node).exists() {
                    Self::set_perm(node, 0o644);
                    Self::write_node(node, val);
                }
            }
        }

        // 5. Xiaomi / POCO / HyperOS TurboCharge & PD Boost
        for (node, val) in &[
            (format!("{}/turbo_power", BATT_DIR), "1"),
            (format!("{}/is_turbo_charging", BATT_DIR), "1"),
            (format!("{}/soc_decimal", BATT_DIR), "1"),
            (format!("{}/night_charging", BATT_DIR), "0"),
            (format!("{}/smart_chg", BATT_DIR), "0"),
        ] {
            if Path::new(node).exists() {
                Self::set_perm(node, 0o644);
                Self::write_node(node, val);
            }
        }

        // 6. Neutralize Thermal Input Throttling & Clamped Voters
        for node in &[
            format!("{}/thermal_input_current_limit", BATT_DIR),
            format!("{}/thermal_input_current_limit", USB_DIR),
            format!("{}/thermal_input_current_limit", MAIN_DIR),
        ] {
            if Path::new(node).exists() {
                Self::set_perm(node, 0o644);
                Self::write_node(node, "-1");
            }
        }

        for node in &[
            format!("{}/system_temp_level", BATT_DIR),
            format!("{}/temp_state", BATT_DIR),
            format!("{}/step_charging_enabled", BATT_DIR),
            format!("{}/charge_control_limit", BATT_DIR),
        ] {
            if Path::new(node).exists() {
                Self::set_perm(node, 0o644);
                Self::write_node(node, "0");
            }
        }

        if is_qcom {
            Self::write_node(&format!("{}/restricted_charging", QC_DIR), "0");
            Self::write_node(&format!("{}/restrict_cur", QC_DIR), &target_ma_str);
            Self::write_node(&format!("{}/system_temp_level", QC_DIR), "0");
        }
    }

    /// Mode: request the fastest charging mode supported by hardware without arbitrary limits.
    /// Supports up to 240W, dual-cell 2S, and un-caps third-party USB-PD / PPS chargers (Ugreen, Anker, etc.).
    pub fn apply_extreme_charging(target_soc: u32, allow_lockout_bypass: bool, requested_ma: u32) {
        Self::apply_extreme_charging_inner(target_soc, allow_lockout_bypass, requested_ma, true);
    }

    fn apply_extreme_charging_inner(
        target_soc: u32,
        _allow_lockout_bypass: bool,
        requested_ma: u32,
        persist_as_hyper: bool,
    ) {
        let cfg_before = ConfigStore::load_charging_config();
        let cur_cap = Self::read_i64(&format!("{}/capacity", BATT_DIR)).unwrap_or(50) as u32;
        if cfg_before.auto_cut_enabled && cur_cap >= 99 && Self::is_lynx_kernel_full_bypass_latched() {
            // Kernel 100% AutoCut is already latched cleanly: never clear bypass or force CHG_EN=1 back on.
            Self::write_node("/proc/lynx/hyper_charge", "1");
            Self::write_node(&format!("{}/input_current", MTK_DIR), "3200000");
            Self::write_node(&format!("{}/input_suspend", BATT_DIR), "0");
            return;
        }

        Self::capture_charging_session_baseline();

        // 1. Completely clear bypass hardware state & markers
        Self::clear_bypass_hardware_state();

        if persist_as_hyper {
            let _ = ConfigStore::set_batch(&[
                ("charging.charging_mode".to_string(), "hyper".to_string(), Some("str".to_string())),
                ("charging.bypass_enabled".to_string(), "false".to_string(), Some("bool".to_string())),
                ("charging.extreme_charging_enabled".to_string(), "true".to_string(), Some("bool".to_string())),
                ("charging.limit_current_ma".to_string(), "12000".to_string(), Some("val".to_string())),
                ("charging.is_unconstrained_max_hw".to_string(), "true".to_string(), Some("bool".to_string())),
            ]);
        } else {
            let _ = ConfigStore::set_batch(&[
                ("charging.charging_mode".to_string(), "custom".to_string(), Some("str".to_string())),
                ("charging.bypass_enabled".to_string(), "false".to_string(), Some("bool".to_string())),
                ("charging.extreme_charging_enabled".to_string(), "false".to_string(), Some("bool".to_string())),
                ("charging.limit_current_ma".to_string(), requested_ma.to_string(), Some("val".to_string())),
                ("charging.is_unconstrained_max_hw".to_string(), "false".to_string(), Some("bool".to_string())),
            ]);
        }
        let _ = fs::remove_file("/dev/lynx_standard_charging");

        let volt_raw = Self::read_i64(&format!("{}/voltage_now", BATT_DIR)).unwrap_or(0);
        let v_clean_mv = if volt_raw.abs() >= 10_000 { volt_raw.abs() / 1000 } else { volt_raw.abs() } as u32;

        let (_platform, _, _) = Self::detect_charging_platform();
        let is_qcom = Self::is_qualcomm_soc();

        let hw_ceiling = Self::probe_hardware_ceiling_ma();
        let has_qcom_cp = Self::has_qcom_direct_charge_pump();
        let silicon_cap_ma = if is_qcom && !has_qcom_cp {
            (Self::probe_silicon_charge_ceiling_ua() / 1000) as u32
        } else {
            hw_ceiling
        };
        let target_peak_ma = if is_qcom && !has_qcom_cp {
            // Single-PMIC Qualcomm without direct charge pump (e.g. PM660/PM8150):
            // Honor verified silicon ceiling (<= 3.2A on qpnp-smb2 so USB_ICL_VOTABLE never collapses to 1.5A).
            if requested_ma >= 2000 {
                requested_ma.min(silicon_cap_ma)
            } else {
                silicon_cap_ma
            }
        } else if !persist_as_hyper {
            // Custom mode: honor user's requested cap clamped to hardware ceiling instead of forcing max
            requested_ma.min(hw_ceiling.max(requested_ma))
        } else if requested_ma >= 2000 {
            requested_ma.max(hw_ceiling)
        } else {
            hw_ceiling.max(12000)
        };

        // Intelligent Two-Phase Adaptive & Thermal Paced Charging Regulation:
        let effective_ma = if target_soc > 0 && target_soc < 100 && cur_cap >= target_soc {
            let (_, taper_ma) = if persist_as_hyper {
                Self::determine_taper_state(cur_cap, v_clean_mv)
            } else {
                Self::determine_standard_taper_state(cur_cap, v_clean_mv, target_peak_ma)
            };
            let safe_taper = taper_ma.max(100);
            target_peak_ma.min(safe_taper)
        } else {
            Self::calculate_adaptive_charge_current_ma(
                target_peak_ma,
                cur_cap,
                v_clean_mv,
                is_qcom,
                has_qcom_cp,
            )
        };
        let adpv_probe = Self::read_i64(&format!("{}/voltage_now", USB_DIR))
            .or_else(|| Self::read_i64(&format!("{}/charger_voltage", BATT_DIR)))
            .or_else(|| Self::read_i64(&format!("{}/voltage_now", MAIN_DIR)))
            .unwrap_or(0);
        let adpv_probe_mv = if adpv_probe > 100_000 { adpv_probe / 1000 } else { adpv_probe };
        let is_pd_active_cold = Self::is_usb_pd_active();
        let now_sec_cold = SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_secs()).unwrap_or(0);
        let plugged_at_cold = PLUGGED_AT_EPOCH.load(Ordering::Relaxed);
        let plugged_elapsed_cold = if plugged_at_cold > 0 { now_sec_cold.saturating_sub(plugged_at_cold) } else { 999 };
        let real_type_cold = Self::read_node(&format!("{}/real_type", USB_DIR)).unwrap_or_default();
        let hold_coldplug = Self::should_hold_qcom_coldplug_soft_ramp(
            is_qcom && !has_qcom_cp,
            plugged_elapsed_cold,
            adpv_probe_mv,
            is_pd_active_cold,
            Self::is_laptop_port(),
            cur_cap,
            &real_type_cold,
        );

        let platform_ma = if is_qcom && !has_qcom_cp {
            let capped = effective_ma.min(silicon_cap_ma);
            if hold_coldplug { capped.min(1500) } else { capped }
        } else if !is_qcom {
            // On MediaTek before kernel AutoCut latches, never choke ICHG/hyper_charge below 1800mA:
            // UI_SOC reaches 100% around ~92.6% physical SOC while RT9471 hardware CV (4450mV)
            // safely tapers current down to IEOC (200mA) and triggers kernel AutoCut.
            effective_ma.max(1800)
        } else {
            effective_ma
        };
        let mtk_aicr_ma = if Self::is_laptop_port() {
            platform_ma.clamp(500, 1500)
        } else {
            platform_ma.max(3200).clamp(1800, 7000)
        };
        let effective_ua_str = (platform_ma as u64 * 1000).to_string();
        let effective_ma_str = platform_ma.to_string();

        let _ = fs::write("/dev/lynx_extreme_charging", format!("hyper-{}", platform_ma));

        // 1. Clear input suspend and enable native charging rails
        Self::set_perm(&format!("{}/input_suspend", BATT_DIR), 0o644);
        Self::write_node(&format!("{}/input_suspend", BATT_DIR), "0");
        Self::set_perm(&format!("{}/charging_enabled", BATT_DIR), 0o644);
        Self::write_node(&format!("{}/charging_enabled", BATT_DIR), "1");
        Self::write_node(&format!("{}/fastcharge_mode", BATT_DIR), "1");
        Self::write_node(&format!("{}/fast_charge", BATT_DIR), "1");
        Self::write_node(&format!("{}/boost_current", BATT_DIR), "1");

        // 1b. Proactively uncap USB Power Delivery (USB-PD / PPS) across all platforms & vendors
        Self::uncap_usb_pd_protocol(platform_ma);

        // MediaTek PMIC Power Path: ensure battery charging is permitted without disturbing active DV2 pump!
        Self::ensure_mtk_power_path_enabled();

        // 2. MediaTek Platform Enforcements & Dual Pump (Thermal & JEITA completely bypassed!)
        Self::set_bcct_throttle(false);

        let is_trickle = platform_ma < 1500;
        let pe_protocol = if is_trickle { "0" } else { "1" };

        let adpv = Self::read_i64(&format!("{}/ADC_Charger_Voltage", MTK_DIR))
            .or_else(|| Self::read_i64("/sys/devices/platform/odm/odm:tran_battery/Pump_Express_VCharger"))
            .or_else(|| Self::read_i64(&format!("{}/voltage_now", USB_DIR)))
            .unwrap_or(0);
        let adpv_clean = if adpv > 100_000 { adpv / 1000 } else { adpv };
        let is_voltage_boosted = adpv_clean >= 6500;
        let pump_enable = if !is_trickle && is_voltage_boosted { "1" } else { "0" };

        Self::write_node(&format!("{}/pe20", MTK_DIR), pe_protocol);
        Self::write_node(&format!("{}/pe40", MTK_DIR), pe_protocol);
        Self::write_node(&format!("{}/enable_sc", MTK_DIR), pump_enable);
        Self::set_perm("/proc/lynx/hyper_charge", 0o644);
        Self::write_node("/proc/lynx/hyper_charge", if is_trickle { "0" } else { "1" });
        Self::write_node(&format!("{}/BatteryNotify", MTK_DIR), "0");
        Self::write_node(&format!("{}/BN_TestMode", MTK_DIR), "0");
        Self::write_node(&format!("{}/tran_charger_full", MTK_DIR), "0");
        Self::write_node(&format!("{}/tran_game_mode", MTK_DIR), "0");
        Self::write_node(&format!("{}/bypass_charger", MTK_DIR), "0");
        Self::write_node(&format!("{}/sw_jeita", MTK_DIR), "0");
        Self::write_node(&format!("{}/sc_tuisoc", MTK_DIR), "100");
        Self::set_perm("/sys/devices/platform/odm/odm:tran_battery/Charging_CallState", 0o644);
        Self::write_node("/sys/devices/platform/odm/odm:tran_battery/Charging_CallState", "0");
        Self::set_perm("/sys/devices/platform/tran_battery/Charging_CallState", 0o644);
        Self::write_node("/sys/devices/platform/tran_battery/Charging_CallState", "0");

        // R2 Thermal Neutralization
        Self::apply_charger_thermal_neutralization();

        // Active Maximum Push to MediaTek hardware registers:
        // Never choke adapter AICR (`input_current`) below `mtk_aicr_ma` so VSYS and CV saturation never starve.
        let mtk_input_hex = Self::format_mtk_charger_hex_ua(mtk_aicr_ma);
        let mtk_chg_hex = Self::format_mtk_charger_hex_ua(platform_ma.clamp(500, 7000));
        Self::write_node(&format!("{}/input_current", MTK_DIR), &mtk_input_hex);
        Self::write_node(&format!("{}/sc_ibat_limit", MTK_DIR), &effective_ma_str);
        Self::write_node(&format!("{}/chg1_current", MTK_DIR), &mtk_chg_hex);
        Self::write_node(&format!("{}/chg2_current", MTK_DIR), &mtk_chg_hex);

        // Dynamically uncap pdc_max_watt once per plug session on PD / high-voltage adapters (avoids 1Hz dmesg spam)
        if !Self::is_laptop_port() && (Self::is_usb_pd_active() || adpv_clean >= 6500) {
            let current_pdc = Self::read_i64(&format!("{}/pdc_max_watt", MTK_DIR)).unwrap_or(0);
            if current_pdc < 120
                && Path::new(&format!("{}/pdc_max_watt", MTK_DIR)).exists()
                && !Path::new("/dev/lynx_pdc_uncapped").exists()
            {
                Self::write_node_lock(&format!("{}/pdc_max_watt", MTK_DIR), "120");
                let _ = fs::write("/dev/lynx_pdc_uncapped", "1");
            }
        }

        // 3. Universal Linux & Qualcomm Uncaps (Ugreen / Anker PD PPS 5A uncap)
        let usb_current_cap_ua = if hold_coldplug {
            "1800000".to_string()
        } else if is_qcom && !has_qcom_cp {
            Self::probe_silicon_usb_current_max_ua().to_string()
        } else {
            (effective_ma as u64 * 1000).max(6_000_000).to_string()
        };

        let direct_val = if has_qcom_cp { "1" } else { "0" };
        let main_current_ua = if hold_coldplug {
            "1800000".to_string()
        } else if is_qcom && !has_qcom_cp {
            // On single-PMIC Qualcomm (PM660), allow the main buck converter full silicon headroom
            // so heavy system loads (gaming, CPU/GPU spikes) draw 100% from the charger without depleting the battery!
            usb_current_cap_ua.clone()
        } else {
            (effective_ma as u64 * 1000).max(3_000_000).to_string()
        };
        let qc_restrict_str = effective_ma.max(100).to_string();

        let qcom_vmax_uv_str = if has_qcom_cp {
            "12000000".to_string()
        } else {
            let design_uv = Self::read_i64(&format!("{}/voltage_max_design", USB_DIR)).unwrap_or(9_000_000);
            let norm = if design_uv > 100_000 { design_uv } else { design_uv * 1000 };
            norm.clamp(9_000_000, 12_000_000).to_string()
        };

        if is_qcom {
            Self::write_node(&format!("{}/current_max", USB_DIR), &usb_current_cap_ua);
            Self::write_node(&format!("{}/current_max", MAIN_DIR), &main_current_ua);
            Self::write_node(&format!("{}/input_current_limit", USB_DIR), &usb_current_cap_ua);
            Self::write_node(&format!("{}/input_current_limit", MAIN_DIR), &usb_current_cap_ua);
            Self::write_node(&format!("{}/voltage_max", USB_DIR), &qcom_vmax_uv_str);
            if has_qcom_cp {
                Self::write_node(&format!("{}/voltage_max_limit", USB_DIR), &qcom_vmax_uv_str);
            }
            Self::write_node(&format!("{}/voltage_max", MAIN_DIR), &qcom_vmax_uv_str);
            Self::write_node(&format!("{}/constant_charge_current_max", BATT_DIR), &effective_ua_str);
            Self::write_node(&format!("{}/constant_charge_current", BATT_DIR), &effective_ua_str);
            Self::write_node(&format!("{}/input_current_limit", BATT_DIR), &usb_current_cap_ua);

            Self::write_node(&format!("{}/direct_charging", QC_DIR), direct_val);
            Self::write_node(&format!("{}/restricted_charging", QC_DIR), "0");
            Self::write_node(&format!("{}/restricted_charging", BATT_DIR), "0");
            Self::write_node(&format!("{}/restrict_cur", QC_DIR), &qc_restrict_str);
            Self::write_node(&format!("{}/system_temp_level", QC_DIR), "0");
            Self::write_node(&format!("{}/system_temp_level", BATT_DIR), "0");
            Self::write_node(&format!("{}/temp_state", BATT_DIR), "0");
            Self::write_node(&format!("{}/thermal_input_current_limit", BATT_DIR), "-1");
            Self::write_node(&format!("{}/step_charging_enabled", BATT_DIR), "0");
            Self::write_node(&format!("{}/sw_jeita_enabled", BATT_DIR), "0");
            // Cold-plug APSD/HVDCP settles over the first few seconds; tick() shields initial ramp
            // so VBUS steps cleanly to 9V before uncapping full silicon current.
        } else {
            Self::write_node_lock(&format!("{}/current_max", USB_DIR), &usb_current_cap_ua);
            Self::write_node_lock(&format!("{}/current_max", MAIN_DIR), &effective_ua_str);
            Self::write_node_lock(&format!("{}/constant_charge_current_max", BATT_DIR), &effective_ua_str);
            Self::write_node_lock(&format!("{}/constant_charge_current", BATT_DIR), &effective_ua_str);
            Self::write_node_lock(&format!("{}/input_current_limit", BATT_DIR), &usb_current_cap_ua);

            if Path::new(&format!("{}/direct_charging", QC_DIR)).exists() {
                Self::write_node(&format!("{}/direct_charging", QC_DIR), direct_val);
                Self::write_node(&format!("{}/restricted_charging", QC_DIR), "0");
                Self::write_node_lock(&format!("{}/restrict_cur", QC_DIR), &effective_ma_str);
                Self::write_node_lock(&format!("{}/thermal_input_current_limit", BATT_DIR), "-1");
            }
        }

        // 4. Dynamic Sysfs Charger Topology Uncap Sweeper (Universally unthrottles ANY unknown chip or node)
        for node in Self::crawl_dynamic_power_supply_nodes() {
            if is_qcom && node.contains("pc_port") {
                continue;
            }
            let leaf = Path::new(&node).file_name().and_then(|n| n.to_str()).unwrap_or("");
            match leaf {
                "constant_charge_current_max" | "constant_charge_current" | "current_max" => {
                    let is_usb_input_node = node.contains("/usb/") || node.contains("/main/");
                    let val_to_write = if is_usb_input_node { &usb_current_cap_ua } else { &effective_ua_str };
                    if is_qcom {
                        Self::write_node(&node, val_to_write);
                    } else {
                        Self::write_node_lock(&node, val_to_write);
                    }
                }
                "input_current_limit" => {
                    if is_qcom {
                        Self::write_node(&node, &usb_current_cap_ua);
                    } else {
                        Self::write_node_lock(&node, &usb_current_cap_ua);
                    }
                }
                "charge_control_limit" => {
                    Self::clear_charge_control_limit(&node, &effective_ua_str);
                }
                "fastcharge_mode" | "fast_charge" | "boost_current" | "turbo_power" | "is_turbo_charging" | "soc_decimal" => {
                    if is_qcom {
                        Self::write_node(&node, "1");
                    } else {
                        Self::write_node_lock(&node, "1");
                    }
                }
                "pd_allowed" | "allow_hvdcp3" | "hvdcp_opti_allowed" => {
                    if is_qcom {
                        Self::write_node(&node, "1");
                    } else {
                        Self::write_node_lock(&node, "1");
                    }
                }
                "pd_voltage_max" => {
                    if !is_qcom {
                        Self::write_node_lock(&node, "20000000");
                    } else if has_qcom_cp || is_pd_active_cold {
                        Self::write_node(&node, "20000000");
                    }
                }
                "pd_current_max" | "pd_limit_current" | "apdo_max" => {
                    if !is_qcom {
                        Self::write_node_lock(&node, "6000000");
                    } else if has_qcom_cp || is_pd_active_cold {
                        Self::write_node(&node, "6000000");
                    }
                }
                "pd_vbus_upper_bound" => {
                    if is_qcom { Self::write_node(&node, "20000"); } else { Self::write_node_lock(&node, "20000"); }
                }
                "pd_vbus_low_bound" => {
                    if is_qcom { Self::write_node(&node, "5000"); } else { Self::write_node_lock(&node, "5000"); }
                }
                "pd_input_current" => {
                    if is_qcom { Self::write_node(&node, "6000"); } else { Self::write_node_lock(&node, "6000"); }
                }
                "pdc_max_watt" => {
                    if is_qcom { Self::write_node(&node, "120"); } else { Self::write_node_lock(&node, "120"); }
                }
                "pdc_mode" => {
                    if is_qcom { Self::write_node(&node, "1"); } else { Self::write_node_lock(&node, "1"); }
                }
                "charging_enabled" => {
                    Self::write_node(&node, "1");
                }
                "input_suspend" | "night_charging" | "smart_chg" => {
                    Self::write_node(&node, "0");
                }
                "thermal_input_current_limit" => {
                    if is_qcom { Self::write_node(&node, "-1"); } else { Self::write_node_lock(&node, "-1"); }
                }
                "system_temp_level" | "temp_state" | "step_charging_enabled" | "sw_jeita_enabled" | "restricted_charging" => {
                    if is_qcom { Self::write_node(&node, "0"); } else { Self::write_node_lock(&node, "0"); }
                }
                "temp_warm" => {
                    if is_qcom { Self::write_node(&node, "650"); } else { Self::write_node_lock(&node, "650"); }
                }
                "temp_hot" => {
                    if is_qcom { Self::write_node(&node, "750"); } else { Self::write_node_lock(&node, "750"); }
                }
                "temp_cool" => {
                    if is_qcom { Self::write_node(&node, "50"); } else { Self::write_node_lock(&node, "50"); }
                }
                "temp_cold" => {
                    if is_qcom { Self::write_node(&node, "0"); } else { Self::write_node_lock(&node, "0"); }
                }
                "restrict_cur" => {
                    if is_qcom { Self::write_node(&node, &effective_ma_str); } else { Self::write_node_lock(&node, &effective_ma_str); }
                }
                _ => {}
            }
        }
    }

    /// Reasserts fast-charge negotiation and locks.
    pub fn reapply_lock() {
        if !Self::is_hardware_plugged() {
            Self::handle_disconnect();
            return;
        }

        let cfg = ConfigStore::load_charging_config();
        match cfg.charging_mode.as_str() {
            "cool" => Self::apply_cool_mode(cfg.limit_current_ma as u32),
            "hyper" => Self::apply_hyper_mode(),
            "custom" => Self::apply_custom_mode(cfg.custom_limit_current_ma as u32),
            "standard" => Self::apply_standard_mode(),
            _ => {
                if cfg.charging_mode.is_empty() && cfg.extreme_charging_enabled {
                    Self::apply_hyper_mode();
                } else {
                    Self::apply_standard_mode();
                }
            }
        }
    }

    /// Software Re-Handshake (Zero-Touch Soft Reconnect):
    /// Momentarily toggles input charging FET or kicks Pump_Express / rerun_aicl
    /// to reset PMIC Type-C / BC1.2 state machine without physical cable replugging.
    pub fn trigger_charger_soft_reconnect() {
        // Never pulse if connected to a PC / laptop USB port or if USB-PD contract is active
        if Self::is_laptop_port() || Self::is_usb_pd_active() {
            return;
        }

        if !can_soft_reconnect() {
            return;
        }

        if Self::is_qualcomm_soc() {
            let has_cp = Self::has_qcom_direct_charge_pump();
            let silicon_ceiling_ua = Self::probe_silicon_charge_ceiling_ua();
            let silicon_ceiling_ma = (silicon_ceiling_ua / 1000) as u32;
            let usb_cap_ua = if has_cp {
                "6000000".to_string()
            } else {
                Self::probe_silicon_usb_current_max_ua().to_string()
            };
            let target_ua = if has_cp { "6000000".to_string() } else { silicon_ceiling_ua.to_string() };
            let restrict_cur_val = if has_cp { "6000".to_string() } else { silicon_ceiling_ma.to_string() };
            let direct_val = if has_cp { "1" } else { "0" };

            // 1. Pre-uncap registers in kernel memory before handshake trigger (never write hw_current_max or 0444 lock on QCOM)
            for node in &[
                format!("{}/constant_charge_current_max", BATT_DIR),
                format!("{}/constant_charge_current", BATT_DIR),
                format!("{}/current_max", MAIN_DIR),
            ] {
                if Path::new(node).exists() {
                    Self::set_perm(node, 0o644);
                    Self::write_node(node, &target_ua);
                }
            }
            for node in &[
                format!("{}/current_max", USB_DIR),
                format!("{}/input_current_limit", BATT_DIR),
            ] {
                if Path::new(node).exists() {
                    Self::set_perm(node, 0o644);
                    Self::write_node(node, &usb_cap_ua);
                }
            }
            Self::write_node(&format!("{}/direct_charging", QC_DIR), direct_val);
            Self::write_node(&format!("{}/restricted_charging", QC_DIR), "0");
            Self::write_node(&format!("{}/restrict_cur", QC_DIR), &restrict_cur_val);
            Self::write_node(&format!("{}/system_temp_level", QC_DIR), "0");
            Self::write_node(&format!("{}/system_temp_level", BATT_DIR), "0");
            Self::write_node(&format!("{}/temp_state", BATT_DIR), "0");
            Self::write_node(&format!("{}/thermal_input_current_limit", BATT_DIR), "-1");

            // 2. Qualcomm Safe Re-Handshake (Zero Flapping):
            // NEVER pulse input_suspend or allow_hvdcp3 on Qualcomm single-PMIC (PM660)!
            // Keep allow_hvdcp3 & hvdcp_opti_allowed strictly locked at 1 and input_suspend at 0.
            Self::write_node(&format!("{}/input_suspend", BATT_DIR), "0");
            Self::write_node(&format!("{}/input_suspend", USB_DIR), "0");
            Self::write_node(&format!("{}/hvdcp_opti_allowed", USB_DIR), "1");

            for hvdcp in &[
                format!("{}/allow_hvdcp3", USB_DIR),
                format!("{}/allow_hvdcp3", BATT_DIR),
                format!("{}/allow_hvdcp3", MAIN_DIR),
                "/sys/class/power_supply/allow_hvdcp3".to_string(),
            ] {
                if Path::new(hvdcp).exists() {
                    Self::set_perm(hvdcp, 0o644);
                    Self::write_node(hvdcp, "1");
                }
            }

            // CRITICAL: NEVER write rerun_apsd during active charging!
            // Rerunning APSD resets D+/D- lines, which causes QC 3.0 / HVDCP chargers to collapse back to 5V standard DCP.
            // Use `rerun_aicl` only to re-ramp input current safely.
            for rerun in &[
                format!("{}/rerun_aicl", USB_DIR),
                format!("{}/rerun_aicl", BATT_DIR),
                format!("{}/rerun_aicl", MAIN_DIR),
            ] {
                if Path::new(rerun).exists() {
                    Self::set_perm(rerun, 0o644);
                    Self::write_node(rerun, "1");
                }
            }
            let en_node = format!("{}/charging_enabled", BATT_DIR);
            if Path::new(&en_node).exists() {
                Self::set_perm(&en_node, 0o644);
                Self::write_node(&en_node, "1");
            }
            Self::write_node(&format!("{}/input_suspend", BATT_DIR), "0");

            let _ = std::process::Command::new("dumpsys").args(["battery", "reset"]).output();
            return;
        }

        let chg_type = Self::read_node(&format!("{}/Charger_Type", MTK_DIR)).unwrap_or_default();
        if chg_type == "1" || chg_type == "2" || chg_type == "3" {
            // Standard host, charging host, or non-standard charger: do NOT pulse!
            return;
        }

        // If high-voltage Pump Express / Direct Charge (>= 6.5V) or high current (>= 1500mA) is already active,
        // do NOT disturb the PMIC or DV2 state machine!
        let adpv = Self::read_i64(&format!("{}/ADC_Charger_Voltage", MTK_DIR))
            .or_else(|| Self::read_i64("/sys/devices/platform/odm/odm:tran_battery/Pump_Express_VCharger"))
            .or_else(|| Self::read_i64(&format!("{}/voltage_now", USB_DIR)))
            .unwrap_or(0);
        let adpv_clean = if adpv > 100_000 { adpv / 1000 } else { adpv };
        let cur_now_raw = Self::read_i64(&format!("{}/current_now", BATT_DIR)).unwrap_or(0).abs();
        let cur_now_ma = if cur_now_raw > 10_000 { cur_now_raw / 1000 } else { cur_now_raw };
        if adpv_clean >= 6500 || cur_now_ma >= 1500 {
            return;
        }

        // 1. Ensure PMIC power path and battery charging are permitted with open permissions
        Self::ensure_mtk_power_path_enabled();
        Self::set_perm("/sys/devices/platform/odm/odm:tran_battery/Charging_CallState", 0o644);
        Self::write_node("/sys/devices/platform/odm/odm:tran_battery/Charging_CallState", "0");
        Self::set_perm("/sys/devices/platform/tran_battery/Charging_CallState", 0o644);
        Self::write_node("/sys/devices/platform/tran_battery/Charging_CallState", "0");

        // 2. Re-assert Pump Express protocols and clear UI notify test mode
        Self::set_perm(&format!("{}/pe20", MTK_DIR), 0o644);
        Self::write_node(&format!("{}/pe20", MTK_DIR), "1");
        Self::set_perm(&format!("{}/pe40", MTK_DIR), 0o644);
        Self::write_node(&format!("{}/pe40", MTK_DIR), "1");
        Self::set_perm(&format!("{}/BatteryNotify", MTK_DIR), 0o644);
        Self::write_node(&format!("{}/BatteryNotify", MTK_DIR), "0");
        Self::set_perm(&format!("{}/BN_TestMode", MTK_DIR), 0o644);
        Self::write_node(&format!("{}/BN_TestMode", MTK_DIR), "0");

        // 3. Kick Qualcomm rerun_aicl if present (generic platform fallback)
        let rerun_node = format!("{}/rerun_aicl", USB_DIR);
        if Path::new(&rerun_node).exists() {
            Self::write_node(&rerun_node, "1");
        }

        // CRITICAL MEDIATEK SAFETY:
        // NEVER write "1" to /sys/devices/platform/charger/Pump_Express during active charging!
        // In the MediaTek RT9471 driver, writing to Pump_Express forces rt9471_enable_powerpath=0
        // and rt9471_enable_hz=1 (Hi-Z), which disconnects VBUS and causes chg_in=0, permanently
        // breaking charging until the user physically replugs the USB cable!

        Self::write_node(&format!("{}/input_suspend", BATT_DIR), "0");
        Self::write_node(&format!("{}/charging_enabled", BATT_DIR), "1");
    }

    /// Full hardware charger & PMIC restart (Qualcomm PM660/PM8150 + MediaTek MT63xx).
    /// Clears latched voters, triggers AICL rerun, resets input FET, and restores healthy current ceilings.
    pub fn force_restart_charger() {
        // 1. Kick AICL renegotiation across all candidate nodes
        for node in &[
            format!("{}/rerun_aicl", USB_DIR),
            format!("{}/rerun_aicl", BATT_DIR),
            format!("{}/rerun_aicl", MAIN_DIR),
        ] {
            if Path::new(node).exists() {
                Self::set_perm(node, 0o644);
                Self::write_node(node, "1");
            }
        }

        // 2. Clear lingering markers
        let _ = fs::remove_file("/dev/lynx_charging_guard");
        let _ = fs::remove_file("/dev/lynx_hyper_warm_cap");
        let _ = fs::remove_file("/dev/lynx_extreme_charging");
        let _ = fs::remove_file("/dev/lynx_standard_charging");
        let _ = fs::remove_file("/dev/lynx_bypass_active");
        let _ = fs::remove_file("/dev/lynx_orig_chg_max");
        let _ = fs::remove_file("/dev/lynx_stalled_5v_count");
        let _ = fs::remove_file("/dev/lynx_soft_reconnect_done");

        let is_qcom = Self::is_qualcomm_soc();

        // 3. VBUS input suspend pulse (only on non-Qualcomm; on Qualcomm it drops VBUS completely)
        if !is_qcom {
            let suspend_node = format!("{}/input_suspend", BATT_DIR);
            if Path::new(&suspend_node).exists() {
                Self::set_perm(&suspend_node, 0o644);
                let _ = fs::write(&suspend_node, "1");
                std::thread::sleep(std::time::Duration::from_millis(300));
                let _ = fs::write(&suspend_node, "0");
            }
        } else {
            Self::write_node(&format!("{}/input_suspend", BATT_DIR), "0");
        }

        // 4. Ensure charging is enabled
        let en_node = format!("{}/charging_enabled", BATT_DIR);
        if Path::new(&en_node).exists() {
            Self::set_perm(&en_node, 0o644);
            Self::write_node(&en_node, "1");
        }

        // 5. Uncap input & charge currents to dynamic silicon ceilings
        let silicon_ceiling_ua = Self::probe_silicon_charge_ceiling_ua();
        let silicon_ceiling_ma = (silicon_ceiling_ua / 1000) as u32;
        let target_ua = if is_qcom { silicon_ceiling_ua.to_string() } else { "4500000".to_string() };
        let target_usb_ua = if is_qcom && !Self::has_qcom_direct_charge_pump() {
            Self::probe_silicon_usb_current_max_ua().to_string()
        } else {
            target_ua.clone()
        };
        for node in &[
            format!("{}/constant_charge_current_max", BATT_DIR),
            format!("{}/constant_charge_current", BATT_DIR),
            format!("{}/current_max", MAIN_DIR),
        ] {
            if Path::new(node).exists() {
                Self::set_perm(node, 0o644);
                Self::write_node(node, &target_ua);
            }
        }
        for node in &[
            format!("{}/current_max", USB_DIR),
            format!("{}/input_current_limit", BATT_DIR),
        ] {
            if Path::new(node).exists() {
                Self::set_perm(node, 0o644);
                Self::write_node(node, &target_usb_ua);
            }
        }

        if is_qcom {
            let direct_val = if Self::has_qcom_direct_charge_pump() { "1" } else { "0" };
            Self::write_node(&format!("{}/direct_charging", QC_DIR), direct_val);
            Self::write_node(&format!("{}/restricted_charging", QC_DIR), "0");
            Self::write_node(&format!("{}/restrict_cur", QC_DIR), &silicon_ceiling_ma.to_string());
            Self::write_node(&format!("{}/system_temp_level", QC_DIR), "0");
            Self::write_node(&format!("{}/system_temp_level", BATT_DIR), "0");
            Self::write_node(&format!("{}/temp_state", BATT_DIR), "0");
            Self::write_node(&format!("{}/thermal_input_current_limit", BATT_DIR), "-1");
        }

        // 6. Reset Android BatteryService broadcast state
        let _ = std::process::Command::new("dumpsys").args(["battery", "reset"]).output();
        Self::unlock_bcct();
    }

    /// Calculates the safe PMIC input bus current limit (in mA) based on adapter VBUS voltage.
    /// Prevents 9V/10V adapter voltage from doubling or tripling battery current when direct pump is disabled.
    #[inline]
    pub fn calculate_regulated_input_current_ma(requested_battery_ma: u32, vbus_mv: i64) -> u32 {
        if vbus_mv >= 6000 {
            // Power equivalence: P_in * 0.90 = P_bat -> V_bus * I_bus * 0.90 = V_bat * I_bat
            // I_bus = (I_bat * 4200) / V_bus
            let scaled = (requested_battery_ma as u64 * 4200) / (vbus_mv as u64);
            scaled.max(350).min(requested_battery_ma as u64) as u32
        } else {
            requested_battery_ma
        }
    }

    /// Regulated charging with active requested current limit.
    pub fn apply_regulated_charging(requested_ma: u32) {
        let _ = fs::remove_file("/dev/lynx_extreme_charging");
        Self::clear_bypass_hardware_state();
        let _ = fs::write("/dev/lynx_standard_charging", format!("regulated-{}", requested_ma));

        let effective_ma = if Self::is_laptop_port() {
            requested_ma.min(1500)
        } else {
            requested_ma.clamp(500, 25000)
        };
        let effective_ua_str = (effective_ma as u64 * 1000).to_string();
        let effective_ma_str = effective_ma.to_string();
        let is_qcom = Self::is_qualcomm_soc();

        Self::ensure_mtk_power_path_enabled();
        Self::set_perm("/proc/lynx/hyper_charge", 0o644);
        let hyper_flag = if effective_ma >= 3500 { "1" } else { "0" };
        let pe_flag = if effective_ma > 1500 { "1" } else { "0" };
        Self::write_node("/proc/lynx/hyper_charge", hyper_flag);
        Self::write_node(&format!("{}/pe20", MTK_DIR), pe_flag);
        Self::write_node(&format!("{}/pe40", MTK_DIR), pe_flag);
        Self::write_node(&format!("{}/enable_sc", MTK_DIR), "0");
        Self::write_node(&format!("{}/bypass_charger", MTK_DIR), "0");
        Self::write_node(&format!("{}/tran_charger_full", MTK_DIR), "0");
        Self::write_node(&format!("{}/BN_TestMode", MTK_DIR), "0");
        Self::write_node(&format!("{}/BatteryNotify", MTK_DIR), "0");
        Self::write_node(&format!("{}/sw_jeita", MTK_DIR), "1");
        Self::write_node(&format!("{}/input_suspend", BATT_DIR), "0");
        Self::write_node(&format!("{}/charging_enabled", BATT_DIR), "1");
        if effective_ma >= 2000 || is_qcom {
            Self::write_node(&format!("{}/fastcharge_mode", BATT_DIR), "1");
            Self::write_node(&format!("{}/fast_charge", BATT_DIR), "1");
        } else {
            Self::write_node(&format!("{}/fastcharge_mode", BATT_DIR), "0");
            Self::write_node(&format!("{}/fast_charge", BATT_DIR), "0");
        }
        Self::write_node(&format!("{}/direct_charging", QC_DIR), "0");

        let adpv = Self::read_i64(&format!("{}/ADC_Charger_Voltage", MTK_DIR))
            .or_else(|| Self::read_i64("/sys/devices/platform/odm/odm:tran_battery/Pump_Express_VCharger"))
            .or_else(|| Self::read_i64(&format!("{}/voltage_now", USB_DIR)))
            .unwrap_or(0);
        let adpv_clean = if adpv > 100_000 { adpv / 1000 } else { adpv };

        // Clamping logic:
        if effective_ma <= 1500 {
            // Tight Cool Mode throttling (strictly clamps to ~1.0A 5V, suppresses direct pump)
            Self::set_bcct_throttle(true);
            Self::write_node(&format!("{}/enable_sc", MTK_DIR), "0");
            Self::write_node(&format!("{}/pdc_max_watt", MTK_DIR), "10");
            Self::write_node("/sys/devices/platform/odm/odm:tran_battery/Charging_CallState", "2");
            Self::write_node("/sys/devices/platform/tran_battery/Charging_CallState", "2");
        } else {
            Self::set_bcct_throttle(false);
            let watt = ((effective_ma * 5) / 1000).max(10).min(68);
            Self::write_node(&format!("{}/pdc_max_watt", MTK_DIR), &watt.to_string());
            Self::write_node("/sys/devices/platform/odm/odm:tran_battery/Charging_CallState", "0");
            Self::write_node("/sys/devices/platform/tran_battery/Charging_CallState", "0");
        }

        let mtk_input_ma = Self::calculate_regulated_input_current_ma(effective_ma, adpv_clean);
        let mtk_input_str = mtk_input_ma.to_string();
        let mtk_input_ua_str = (mtk_input_ma as u64 * 1000).to_string();

        let (usb_max_ua_str, input_limit_ua_str, qc_restrict_str, qc_restricted) = if is_qcom {
            // Qualcomm PM660 / SMB1380 / SMB1351 USB-PD:
            // Do NOT downscale USB input current with MTK Pump Express formula!
            // PD contract allows 3.0A at 5V/9V.
            let qcom_usb_ua = if effective_ma <= 1500 {
                (effective_ma as u64 * 1000).to_string()
            } else {
                "3000000".to_string()
            };
            let qcom_in_ua = (effective_ma as u64 * 1000).to_string();
            // CRITICAL: restricted_charging must NEVER be set to "1" during active charging (Cool / Custom / Smart Tapering)!
            // In Qualcomm kernel smb-lib.c, restricted_charging=1 is Store Demo Mode, activating RESTRICTED_CHARGING_VOTER
            // which drops fv_votable (Float Voltage) from 4.40V down to 4.20V.
            // On a 4.40V BN4A Li-Po cell, 4.20V corresponds to exactly ~97-98% SoC. Once the cell hits 4.20V,
            // current drops to 0mA and the PMIC NEVER sees the 4.40V termination threshold (status: Full),
            // causing charging to permanently stall at 98%!
            let restrict = "0";
            (qcom_usb_ua, qcom_in_ua, effective_ma_str.clone(), restrict)
        } else {
            (mtk_input_ua_str.clone(), mtk_input_ua_str.clone(), mtk_input_str.clone(), "0")
        };

        if is_qcom {
            // Qualcomm Snapdragon PM660 / QPNP-SMB2:
            // Write nodes with normal write permissions (0666/0644). Do NOT lock to 0444!
            // The kernel smb-lib power supply worker and Android Health HAL require write access
            // during CV phase to naturally adapt current down to the termination threshold (iterm ~150mA).
            Self::write_node(&format!("{}/constant_charge_current_max", BATT_DIR), &effective_ua_str);
            Self::write_node(&format!("{}/constant_charge_current", BATT_DIR), &effective_ua_str);
            Self::write_node(&format!("{}/current_max", USB_DIR), &usb_max_ua_str);
            Self::write_node(&format!("{}/current_max", MAIN_DIR), &effective_ua_str);
            Self::write_node(&format!("{}/input_current_limit", BATT_DIR), &input_limit_ua_str);
            Self::write_node(&format!("{}/restrict_cur", QC_DIR), &qc_restrict_str);
            Self::write_node(&format!("{}/restricted_charging", QC_DIR), "0");
            Self::write_node(&format!("{}/restricted_charging", BATT_DIR), "0");
            Self::write_node(&format!("{}/system_temp_level", QC_DIR), "0");
            Self::write_node(&format!("{}/system_temp_level", BATT_DIR), "0");
            Self::write_node(&format!("{}/thermal_input_current_limit", BATT_DIR), "-1");
            Self::write_node("/sys/class/thermal/thermal_message/boost", "1");
            Self::write_node("/sys/class/thermal/thermal_message/sconfig", "0");
            Self::write_node("/sys/class/thermal/thermal_message/temp_state", "0");
        } else {
            // MediaTek: Write limits to hardware registers (base-16 uA) while preserving write permissions (0666)!
            // Locking to 0444 prevents driver update workers and breaks subsequent mode switches!
            let mtk_input_hex = Self::format_mtk_charger_hex_ua(mtk_input_ma.clamp(350, 7000));
            let mtk_chg_hex = Self::format_mtk_charger_hex_ua(effective_ma.clamp(500, 7000));
            Self::set_perm(&format!("{}/input_current", MTK_DIR), 0o644);
            Self::write_node(&format!("{}/input_current", MTK_DIR), &mtk_input_hex);
            Self::set_perm(&format!("{}/sc_ibat_limit", MTK_DIR), 0o644);
            Self::write_node(&format!("{}/sc_ibat_limit", MTK_DIR), &effective_ma_str);
            Self::set_perm(&format!("{}/chg1_current", MTK_DIR), 0o644);
            Self::write_node(&format!("{}/chg1_current", MTK_DIR), &mtk_chg_hex);
            Self::set_perm(&format!("{}/chg2_current", MTK_DIR), 0o644);
            Self::write_node(&format!("{}/chg2_current", MTK_DIR), &mtk_chg_hex);

            Self::set_perm(&format!("{}/constant_charge_current_max", BATT_DIR), 0o644);
            Self::write_node(&format!("{}/constant_charge_current_max", BATT_DIR), &effective_ua_str);
            Self::set_perm(&format!("{}/constant_charge_current", BATT_DIR), 0o644);
            Self::write_node(&format!("{}/constant_charge_current", BATT_DIR), &effective_ua_str);
            Self::set_perm(&format!("{}/current_max", USB_DIR), 0o644);
            Self::write_node(&format!("{}/current_max", USB_DIR), &usb_max_ua_str);
            Self::set_perm(&format!("{}/current_max", MAIN_DIR), 0o644);
            Self::write_node(&format!("{}/current_max", MAIN_DIR), &effective_ua_str);
            Self::set_perm(&format!("{}/input_current_limit", BATT_DIR), 0o644);
            Self::write_node(&format!("{}/input_current_limit", BATT_DIR), &input_limit_ua_str);
            Self::write_node(&format!("{}/restrict_cur", QC_DIR), &qc_restrict_str);
            Self::write_node(&format!("{}/restricted_charging", QC_DIR), qc_restricted);
        }

        // Dynamic Sysfs Charger Topology Regulation Sweeper
        let qcom_single = is_qcom && !Self::has_qcom_direct_charge_pump();
        let custom_usb_ua_str = if qcom_single {
            (effective_ma as u64 * 1000)
                .min(Self::probe_silicon_usb_current_max_ua())
                .to_string()
        } else {
            usb_max_ua_str.clone()
        };
        for node in Self::crawl_dynamic_power_supply_nodes() {
            let leaf = Path::new(&node).file_name().and_then(|n| n.to_str()).unwrap_or("");
            match leaf {
                "constant_charge_current_max" | "constant_charge_current" => {
                    Self::set_perm(&node, 0o644);
                    Self::write_node(&node, &effective_ua_str);
                }
                "current_max" | "input_current_limit" => {
                    Self::set_perm(&node, 0o644);
                    Self::write_node(&node, &custom_usb_ua_str);
                }
                "fastcharge_mode" | "fast_charge" => {
                    Self::write_node(&node, if is_qcom && effective_ma >= 2000 { "1" } else { "0" });
                }
                "charging_enabled" => {
                    Self::write_node(&node, "1");
                }
                "input_suspend" => {
                    Self::write_node(&node, "0");
                }
                "thermal_input_current_limit" => {
                    if is_qcom { Self::write_node(&node, "-1"); } else { Self::write_node_lock(&node, "-1"); }
                }
                "system_temp_level" | "temp_state" => {
                    if is_qcom { Self::write_node(&node, "0"); } else { Self::write_node_lock(&node, "0"); }
                }
                "step_charging_enabled" | "sw_jeita_enabled" => {
                    // Keep OEM step-charging and JEITA protections intact in regulated (non-Hyper) modes.
                    Self::write_node(&node, "1");
                }
                _ => {}
            }
        }

        // Always restore thermal safety and unfreeze daemons when in regulated mode
        Self::restore_charger_thermal_safety();
    }

    /// Mode 1: Cool Mode (1000–1200 mA strict limit, cold & safe)
    pub fn apply_cool_mode(limit_ma: u32) {
        let target = if limit_ma > 0 && limit_ma <= 3500 { limit_ma } else { 1000 };
        let cur_cap = Self::read_i64(&format!("{}/capacity", BATT_DIR)).unwrap_or(50);
        Self::publish_global_charging_mode(1);
        Self::apply_regulated_charging(target);
        let _ = fs::write("/dev/lynx_charging_state", format!("state=cool cap={}\n", cur_cap));
    }

    /// Mode 2: Standard Mode (OEM adaptive normal fast charging)
    pub fn apply_standard_mode() {
        let _ = fs::remove_file("/dev/lynx_extreme_charging");
        Self::clear_bypass_hardware_state();
        let _ = fs::write("/dev/lynx_standard_charging", "standard\n");
        Self::write_node("/proc/lynx/hyper_charge", "0");
        Self::publish_global_charging_mode(0);

        Self::unlock_extreme_nodes();
        Self::restore_charger_thermal_safety();
        Self::unlock_bcct();

        // Restore standard charging flags
        Self::clear_lynx_kernel_manual_bypass();
        Self::ensure_mtk_power_path_enabled();
        Self::write_node(&format!("{}/bypass_charger", MTK_DIR), "0");
        Self::write_node(&format!("{}/tran_charger_full", MTK_DIR), "0");
        Self::write_node(&format!("{}/BN_TestMode", MTK_DIR), "0");
        Self::write_node(&format!("{}/BatteryNotify", MTK_DIR), "0");
        Self::set_perm(&format!("{}/sw_jeita", MTK_DIR), 0o644);
        Self::write_node(&format!("{}/sw_jeita", MTK_DIR), "1");
        if let Some(baseline_pdc) = Self::get_session_baseline_value(&format!("{}/pdc_max_watt", MTK_DIR)) {
            Self::write_node(&format!("{}/pdc_max_watt", MTK_DIR), &baseline_pdc);
        } else {
            let cur = Self::read_i64(&format!("{}/pdc_max_watt", MTK_DIR)).unwrap_or(0);
            if cur == 0 || cur > 120 {
                Self::write_node(&format!("{}/pdc_max_watt", MTK_DIR), "68");
            }
        }
        Self::write_node(&format!("{}/pe20", MTK_DIR), "1");
        Self::write_node(&format!("{}/pe40", MTK_DIR), "1");
        Self::write_node(&format!("{}/input_suspend", BATT_DIR), "0");
        Self::write_node(&format!("{}/charging_enabled", BATT_DIR), "1");
        Self::write_node(&format!("{}/fastcharge_mode", BATT_DIR), "1");
        Self::write_node(&format!("{}/fast_charge", BATT_DIR), "1");
        Self::write_node(&format!("{}/boost_current", BATT_DIR), "1");
        Self::write_node(&format!("{}/pd_allowed", USB_DIR), "1");
        Self::write_node(&format!("{}/allow_hvdcp3", USB_DIR), "1");
        Self::write_node("/sys/class/power_supply/allow_hvdcp3", "1");
        let is_qcom = Self::is_qualcomm_soc();
        if is_qcom {
            let direct_val = if Self::has_qcom_direct_charge_pump() { "1" } else { "0" };
            Self::write_node(&format!("{}/direct_charging", QC_DIR), direct_val);
            Self::write_node(&format!("{}/restricted_charging", QC_DIR), "0");
            Self::write_node(&format!("{}/restrict_cur", QC_DIR), "3000");
            Self::write_node(&format!("{}/restricted_charging", QC_DIR), "0");
            Self::write_node(&format!("{}/restricted_charging", BATT_DIR), "0");
            Self::write_node(&format!("{}/system_temp_level", QC_DIR), "0");
            Self::write_node(&format!("{}/system_temp_level", BATT_DIR), "0");
            Self::write_node(&format!("{}/thermal_input_current_limit", BATT_DIR), "-1");
            Self::write_node(&format!("{}/step_charging_enabled", BATT_DIR), "1");
            Self::write_node(&format!("{}/sw_jeita_enabled", BATT_DIR), "1");
            Self::write_node("/sys/class/thermal/thermal_message/boost", "1");
            Self::write_node("/sys/class/thermal/thermal_message/sconfig", "0");
            Self::write_node("/sys/class/thermal/thermal_message/temp_state", "0");
        } else {
            Self::write_node(&format!("{}/direct_charging", QC_DIR), "0");
            Self::write_node(&format!("{}/restricted_charging", QC_DIR), "0");
            Self::write_node(&format!("{}/step_charging_enabled", BATT_DIR), "1");
            Self::write_node(&format!("{}/sw_jeita_enabled", BATT_DIR), "1");
        }

        // Unthrottle throttled PMIC current registers to clean baseline fast charging
        // while strictly separating battery FCC ceiling from USB/SMB2 input current limit.
        let batt_limit_ua = if is_qcom {
            Self::probe_silicon_charge_ceiling_ua().to_string()
        } else {
            "2500000".to_string()
        };
        let usb_limit_ua = if is_qcom {
            let max_usb = Self::probe_silicon_usb_current_max_ua();
            if Self::is_laptop_port() { max_usb.min(1_500_000) } else { max_usb }.to_string()
        } else {
            "2500000".to_string()
        };
        for node in &[
            format!("{}/constant_charge_current_max", BATT_DIR),
            format!("{}/constant_charge_current", BATT_DIR),
            format!("{}/current_max", MAIN_DIR),
        ] {
            if Path::new(node).exists() {
                Self::set_perm(node, 0o644);
                Self::write_node(node, &batt_limit_ua);
            }
        }
        for node in &[
            format!("{}/current_max", USB_DIR),
            format!("{}/input_current_limit", BATT_DIR),
        ] {
            if Path::new(node).exists() {
                Self::set_perm(node, 0o644);
                Self::write_node(node, &usb_limit_ua);
            }
        }

        // Unlock all sysfs charger nodes permissions and restore unthrottled MTK base-16 uA ceilings
        for node in &[
            format!("{}/input_current", MTK_DIR),
            format!("{}/sc_ibat_limit", MTK_DIR),
            format!("{}/chg1_current", MTK_DIR),
            format!("{}/chg2_current", MTK_DIR),
            format!("{}/enable_sc", MTK_DIR),
            format!("{}/pe20", MTK_DIR),
            format!("{}/pe40", MTK_DIR),
            format!("{}/restrict_cur", QC_DIR),
        ] {
            Self::set_perm(node, 0o644);
        }
        let max_hex = Self::format_mtk_charger_hex_ua(7000);
        Self::write_node(&format!("{}/input_current", MTK_DIR), &max_hex);
        Self::write_node(&format!("{}/chg1_current", MTK_DIR), &max_hex);
        Self::write_node(&format!("{}/chg2_current", MTK_DIR), &max_hex);
        Self::write_node(&format!("{}/sc_ibat_limit", MTK_DIR), "7000");

        let cur_cap = Self::read_i64(&format!("{}/capacity", BATT_DIR)).unwrap_or(50);
        let _ = fs::write("/dev/lynx_charging_state", format!("state=standard cap={}\n", cur_cap));
    }

    /// Mode 3: Hyper Mode (100% dynamic peak, unconstrained)
    pub fn apply_hyper_mode() {
        let cur_cap = Self::read_i64(&format!("{}/capacity", BATT_DIR)).unwrap_or(50);
        Self::write_node("/proc/lynx/hyper_charge", "1");
        Self::publish_global_charging_mode(2);
        Self::apply_extreme_charging(100, true, 12000);
        let _ = fs::write("/dev/lynx_charging_state", format!("state=hyper cap={}\n", cur_cap));

        // Immediate Zero-Touch Soft-Reconnect on manual mode activation ONLY if charger is already settled
        // (>= 6s plugged) and genuinely stalled at low current (< 1550mA at < 6.5V):
        let now_sec = SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_secs()).unwrap_or(0);
        let plugged_at = PLUGGED_AT_EPOCH.load(Ordering::Relaxed);
        let plugged_elapsed = now_sec.saturating_sub(plugged_at);

        if Self::is_hardware_plugged()
            && !Self::is_laptop_port()
            && !Self::is_usb_pd_active()
            && cur_cap < 85
            && plugged_at > 0
            && plugged_elapsed >= 6
        {
            let adpv = Self::read_i64(&format!("{}/ADC_Charger_Voltage", MTK_DIR))
                .or_else(|| Self::read_i64("/sys/devices/platform/odm/odm:tran_battery/Pump_Express_VCharger"))
                .or_else(|| Self::read_i64(&format!("{}/voltage_now", USB_DIR)))
                .unwrap_or(0);
            let adpv_clean = if adpv > 100_000 { adpv / 1000 } else { adpv };
            let cur_now_raw = Self::read_i64(&format!("{}/current_now", BATT_DIR)).unwrap_or(0).abs();
            let cur_now_ma = if cur_now_raw > 10_000 { cur_now_raw / 1000 } else { cur_now_raw };

            if Self::is_qualcomm_soc() {
                if adpv_clean > 3500 && adpv_clean < 6500 && cur_now_ma > 0 && cur_now_ma < 1550 {
                    Self::trigger_charger_soft_reconnect();
                }
            } else {
                let rfc_ta_active = Self::read_node("/proc/lynx/status")
                    .map(|s| s.contains("Transsion RFC Fast TA    : 1"))
                    .unwrap_or(false);
                // Never interrupt active 9V/12V HV, active RFC 33W TA, or healthy charging current (>= 300 mA)
                if !rfc_ta_active && adpv_clean > 3500 && adpv_clean <= 6500 && cur_now_ma < 300 {
                    Self::trigger_charger_soft_reconnect();
                }
            }
        }
    }

    /// Mode 4: Custom Mode (User-defined exact limit in mA)
    pub fn apply_custom_mode(target_ma: u32) {
        let clamped = target_ma.clamp(500, 25000);
        let cur_cap = Self::read_i64(&format!("{}/capacity", BATT_DIR)).unwrap_or(50);
        let _ = fs::write("/dev/lynx_charging_state", format!("state=custom_{} cap={}\n", clamped, cur_cap));
        Self::uncap_usb_pd_protocol(clamped);
        if clamped >= 5000 {
            Self::apply_extreme_charging_inner(100, true, clamped, false);
        } else {
            Self::apply_regulated_charging(clamped);
        }
    }

    /// Neutralizes all charging thermal throttling stages and trip points (R2):
    /// 1. Overrides Transsion PCB thermal derating with calibrated 3-stage curve:
    ///    - < 48°C: Full 33W pump (6000mA)
    ///    - 48°C - 50°C: 18W Sweet Spot (4000mA)
    ///    - > 50°C: 10W OEM Protection fallback (2500mA / 1500mA)
    ///    Format: [48,4000,50,2500,1500]
    /// 2. Overrides DV2 direct pump in-memory thermal tables:
    ///    - [101,48,50,52,4000,2500,1500]
    ///    - [102,75,80,85,600,900,1200]
    /// 3. Synchronizes authentic Battery_Temperature for accurate stage transitions.
    /// 4. Neutralizes MediaTek ABCCT PID controllers (clabcct & clabcct_lcmoff -> policy 0, locked 0444).
    /// 5. Locks cooling devices 53-57 (abcct, mtk-cl-bcct00..02) cur_state to 0 (locked 0444).
    /// 6. Overrides Qualcomm system_temp_level and thermal_input_current_limit.
    /// 7. Suspends aggressive OEM thermal daemons (joyose, mi_thermald, thermal-engine).
    ///    Note: thermalloadalgod is intentionally excluded on Transsion to keep the TA netlink socket alive.
    /// 8. Overrides Android framework thermal status to 0 (THERMAL_STATUS_NONE).
    pub const THERMAL_PROCESS_NAMES: &[&str] = &[
        "com.xiaomi.joyose",
        "mi_thermald",
    ];

    pub fn apply_charger_thermal_neutralization() {
        // 1. Transsion Motherboard PCB Thermal Throttling: In Hyper Mode, allow full 7000mA at all temps
        for node in &[
            format!("{}/pcb_thermal_debug", TRAN_BATTERY_ODM_DIR),
            format!("{}/pcb_thermal_debug", TRAN_BATTERY_DIR),
        ] {
            if Path::new(node).exists() {
                let cur = Self::read_node(node).unwrap_or_default();
                if !cur.contains("7000") && !cur.contains("6000") {
                    Self::write_node_lock(node, "[95,7000,100,7000,7000000]");
                }
            }
        }

        // 2. Transsion Direct Charge Pump DV2 In-Memory Thermal Table: Override thresholds & currents to 7000mA
        // CRITICAL IDEMPOTENCY GUARD:
        // Kernel driver store_dv2_thermal dispatches usb_switch_psy_notifier_cb event=0 which resets charger
        // state machine back to standard 5V DCP (chrtype=4)! Writing this repeatedly aborts dv2_algo_task!
        // ONLY write once if not already configured!
        let dv2_debug = format!("{}/dv2_debug", PCA_DV2_DIR);
        if Path::new(&dv2_debug).exists() {
            let cur_dv2 = Self::read_node(&dv2_debug).unwrap_or_default();
            if !cur_dv2.contains("85") || (!cur_dv2.contains("7000") && !cur_dv2.contains("6000")) {
                Self::write_node_lock(&dv2_debug, "[101,85,88,90,7000,7000,7000]");
                Self::write_node_lock(&dv2_debug, "[102,85,88,90,7000,7000,7000]");
            }
        }

        // 3. Lock Charging_CallState to 0 to prevent dv2_algo_task screen-on clamp (1500mA)
        for call_state in &[
            "/sys/devices/platform/odm/odm:tran_battery/Charging_CallState",
            "/sys/devices/platform/tran_battery/Charging_CallState",
        ] {
            if Path::new(call_state).exists() {
                if Self::read_node(call_state).unwrap_or_default() != "0" {
                    Self::write_node_lock(call_state, "0");
                }
            }
        }

        // 4. Always preserve authentic NTC battery temperature so fuelgauged/PMIC
        // uses accurate thermal impedance, ZCV tables, and hardware thermal protection.
        Self::sync_authentic_battery_temp();

        // 5. MediaTek ABCCT PID & BCCT Thermal Derater Neutralization:
        // CRITICAL HARDWARE SAFETY GUARD:
        // /proc/driver/thermal/tzbts and tzbtspa are board & RF modem PA zones (cam00/kshutdown02)
        // that have ZERO battery cooling devices. Writing to tzbtspa triggers MTK kernel mtkts_btsmdpa_write
        // which attempts cooler unregistration and crashes with ERR_PTR(-13) dereference at strncpy+0xc (Kernel Panic).
        // Battery fast charge current is governed purely via clbcct, clabcct, SC pump, and BCCT cooling devices below.

        // A. Uncap battery charging current limits in clbcct (idempotent write)
        let clbcct_node = "/proc/driver/thermal/clbcct";
        if Path::new(clbcct_node).exists() {
            let cur_cl = Self::read_node(clbcct_node).unwrap_or_default();
            if !cur_cl.contains("7000") {
                Self::write_node(clbcct_node, "0 7000 7000 7000");
            }
        }

        // C. PID controllers for clabcct (12 args) and clabcct_lcmoff (9 args)
        if Path::new(CLABCCT_LCMOFF_NODE).exists() {
            Self::write_node_lock(CLABCCT_LCMOFF_NODE, "1 70000 1000 200000 7000 7000 0 7000 0");
        }
        if Path::new(CLABCCT_NODE).exists() {
            Self::write_node_lock(CLABCCT_NODE, "70000 1000 200000 7000 7000 0 1 1 0 7000 7000 0");
        }

        // D. Transsion BatteryNotify & BN_TestMode: keep BatteryNotify=0 and BN_TestMode=0 (BN_TestMode=1 forces CHG_VBUS_OV_STATUS)
        Self::write_node_lock(&format!("{}/BatteryNotify", MTK_DIR), "0");
        Self::write_node_lock(&format!("{}/BN_TestMode", MTK_DIR), "0");
        let adpv = Self::read_i64(&format!("{}/ADC_Charger_Voltage", MTK_DIR))
            .or_else(|| Self::read_i64("/sys/devices/platform/odm/odm:tran_battery/Pump_Express_VCharger"))
            .or_else(|| Self::read_i64(&format!("{}/voltage_now", USB_DIR)))
            .unwrap_or(0);
        let adpv_clean = if adpv > 100_000 { adpv / 1000 } else { adpv };
        if adpv_clean >= 6500 {
            Self::write_node(&format!("{}/enable_sc", MTK_DIR), "1");
        }
        let _ = fs::remove_file("/dev/lynx_standard_charging");

        // 6. Freeze BCCT & ABCCT Cooling Devices (53-57) to state 0 locked
        Self::set_bcct_throttle(false);

        // Safe battery thermal zone policy adjustment
        if let Ok(entries) = fs::read_dir("/sys/class/thermal") {
            for entry in entries.flatten() {
                let name = entry.file_name();
                let name_str = name.to_string_lossy();
                if name_str.starts_with("thermal_zone") {
                    let type_path = format!("/sys/class/thermal/{}/type", name_str);
                    if let Ok(t) = fs::read_to_string(&type_path) {
                        let t_lower = t.trim().to_lowercase();
                        // CRITICAL HARDWARE SAFETY GUARD:
                        // Strictly target ONLY battery/bms charging zones.
                        // NEVER touch PMIC, SoC, CPU, GPU, modem, or AP sensors (pm660, pmic, smb, mtktsap, tsens)
                        let is_battery_zone = (t_lower == "battery"
                            || t_lower == "bms"
                            || t_lower == "mtktsbattery"
                            || t_lower.starts_with("battery_")
                            || t_lower.starts_with("bms_"))
                            && !t_lower.contains("pmic")
                            && !t_lower.contains("pm660")
                            && !t_lower.contains("smb")
                            && !t_lower.contains("cpu")
                            && !t_lower.contains("ap");

                        if is_battery_zone {
                            let avail_path = format!("/sys/class/thermal/{}/available_policies", name_str);
                            let policy_path = format!("/sys/class/thermal/{}/policy", name_str);
                            if let Ok(avail) = fs::read_to_string(&avail_path) {
                                if avail.contains("user_space") {
                                    Self::write_node_lock(&policy_path, "user_space");
                                } else if avail.contains("low_limits_floor") {
                                    Self::write_node_lock(&policy_path, "low_limits_floor");
                                }
                            }
                        }
                    }
                } else if name_str.starts_with("cooling_device") {
                    let type_path = format!("/sys/class/thermal/{}/type", name_str);
                    if let Ok(t) = fs::read_to_string(&type_path) {
                        let t_lower = t.trim().to_lowercase();
                        if t_lower.contains("sysrst") || t_lower.contains("shutdown") || t_lower.contains("rst") {
                            continue;
                        }
                        if t_lower.contains("bcct") || t_lower.contains("abcct") {
                            let cur_path = format!("/sys/class/thermal/{}/cur_state", name_str);
                            Self::write_node_lock(&cur_path, "0");
                        } else if t_lower.contains("battery") || t_lower.contains("isolate") || t_lower.contains("thermal-cpufreq") {
                            let cur_path = format!("/sys/class/thermal/{}/cur_state", name_str);
                            Self::set_perm(&cur_path, 0o644);
                            Self::write_node(&cur_path, "0");
                        }
                    }
                }
            }
        }

        // 7. Qualcomm Snapdragon Platform Thermal Uncaps & BMS JEITA Expansion
        let write_thermal_node = |path: &str, val: &str| {
            if Self::is_qualcomm_soc() {
                Self::write_node(path, val);
            } else {
                Self::write_node_lock(path, val);
            }
        };
        write_thermal_node(&format!("{}/system_temp_level", QC_DIR), "0");
        write_thermal_node(&format!("{}/system_temp_level", BATT_DIR), "0");
        Self::write_node(&format!("{}/temp_state", BATT_DIR), "0");
        write_thermal_node(&format!("{}/thermal_input_current_limit", BATT_DIR), "-1");
        let fv_uv_str = Self::probe_hardware_voltage_ceiling_uv().to_string();
        Self::write_node(&format!("{}/step_charging_enabled", BATT_DIR), "0");
        Self::write_node(&format!("{}/sw_jeita_enabled", BATT_DIR), "0");
        Self::write_node(&format!("{}/constant_charge_voltage", BATT_DIR), &fv_uv_str);
        Self::write_node(&format!("{}/constant_charge_voltage_max", BATT_DIR), &fv_uv_str);
        Self::write_node(&format!("{}/voltage_max", BATT_DIR), &fv_uv_str);
        let silicon_ceiling_ma = (Self::probe_silicon_charge_ceiling_ua() / 1000) as u32;
        let restrict_cur_str = silicon_ceiling_ma.to_string();
        write_thermal_node(&format!("{}/restricted_charging", QC_DIR), "0");
        write_thermal_node(&format!("{}/restricted_charging", BATT_DIR), "0");
        Self::write_node(&format!("{}/restrict_cur", QC_DIR), &restrict_cur_str);

        // Relax BMS / Battery JEITA temperature thresholds dynamically across any device
        if let Ok(entries) = fs::read_dir(PS_DIR) {
            for entry in entries.flatten() {
                let p = entry.path();
                if p.is_dir() {
                    let dir_name = p.file_name().and_then(|n| n.to_str()).unwrap_or("");
                    if dir_name == "pc_port" {
                        continue;
                    }
                    let warm_path = p.join("temp_warm");
                    if warm_path.exists() {
                        Self::write_node(&warm_path.to_string_lossy(), "650");
                    }
                    let hot_path = p.join("temp_hot");
                    if hot_path.exists() {
                        Self::write_node(&hot_path.to_string_lossy(), "750");
                    }
                    let cool_path = p.join("temp_cool");
                    if cool_path.exists() {
                        Self::write_node(&cool_path.to_string_lossy(), "50");
                    }
                    let cold_path = p.join("temp_cold");
                    if cold_path.exists() {
                        Self::write_node(&cold_path.to_string_lossy(), "0");
                    }
                }
            }
        }

        // Fast charge and power negotiation boost flags
        Self::write_node("/sys/kernel/fast_charge/force_fast_charge", "1");
        Self::write_node("/sys/class/power_supply/usb/boost_current", "1");
        Self::write_node("/sys/class/power_supply/usb/pd_allowed", "1");
        Self::write_node("/sys/class/power_supply/allow_hvdcp3", "1");
        Self::write_node("/sys/class/power_supply/battery/subsystem/usb/pd_allowed", "1");
        Self::write_node("/sys/class/power_supply/battery/safety_timer_enabled", "0");

        // 7b. Qualcomm Snapdragon Dynamic Thermal Engine Live Bind-Mount & Trip Point Expansion
        Self::apply_qcom_thermal_engine_bind_mount();

        // 7c. Preserve all CPU cores online and prevent thermal isolation while charging
        for i in 0..16 {
            let cpu_isolate = format!("/sys/devices/system/cpu/cpu{}/isolate", i);
            let cpu_online = format!("/sys/devices/system/cpu/cpu{}/online", i);
            if Path::new(&cpu_isolate).exists() {
                Self::write_node(&cpu_isolate, "0");
            }
            if Path::new(&cpu_online).exists() {
                Self::write_node(&cpu_online, "1");
            }
        }

        // 7d. Xiaomi Thermal Message & Fastcharge hardware unclamp
        if Path::new("/sys/class/thermal/thermal_message/sconfig").exists() {
            Self::write_node_lock("/sys/class/thermal/thermal_message/sconfig", "0");
        }
        if Path::new("/sys/class/thermal/thermal_message/boost").exists() {
            Self::write_node_lock("/sys/class/thermal/thermal_message/boost", "1");
        }
        if Path::new("/sys/class/thermal/thermal_message/temp_state").exists() {
            Self::write_node_lock("/sys/class/thermal/thermal_message/temp_state", "0");
        }

        // 8. Suspend aggressive userspace thermal throttlers via SIGSTOP (Transsion/MTK/etc.)
        // On Qualcomm Snapdragon, thermal-engine communicates via IPC sockets with Android Thermal HAL.
        // Freezing thermal-engine causes IPC deadlock and thermal service failure!
        if !Self::is_qualcomm_soc() {
            Self::signal_processes(Self::THERMAL_PROCESS_NAMES, true);
        } else {
            Self::signal_processes(&["thermal-engine", "thermal-engine-v2"], false);
        }

        // 9. Override Android framework thermal status to 0 (THERMAL_STATUS_NONE)
        let _ = std::process::Command::new("cmd")
            .args(["thermalservice", "override-status", "0"])
            .output();
    }

    /// Restores all charging thermal controls, trip points, daemons, and framework status (R4 / R2 reversion):
    pub fn restore_charger_thermal_safety() {
        // 1. Restore Transsion PCB thermal thresholds to OEM defaults
        for node in &[
            format!("{}/pcb_thermal_debug", TRAN_BATTERY_ODM_DIR),
            format!("{}/pcb_thermal_debug", TRAN_BATTERY_DIR),
        ] {
            if Path::new(node).exists() {
                Self::set_perm(node, 0o644);
                let _ = fs::write(node, "45000 200 50000 200 1000000");
                Self::set_perm(node, 0o644);
            }
        }

        // 2. Restore Transsion DV2 thermal tables to OEM defaults
        let dv2_debug = format!("{}/dv2_debug", PCA_DV2_DIR);
        if Path::new(&dv2_debug).exists() {
            Self::set_perm(&dv2_debug, 0o644);
            let _ = fs::write(&dv2_debug, "[101,43,45,50,500,1000,1500]");
            let _ = fs::write(&dv2_debug, "[102,70,75,80,300,600,900]");
            Self::set_perm(&dv2_debug, 0o644);
        }

        // 3. Unlock Charging_CallState
        Self::set_perm("/sys/devices/platform/odm/odm:tran_battery/Charging_CallState", 0o644);
        Self::write_node("/sys/devices/platform/odm/odm:tran_battery/Charging_CallState", "0");
        Self::set_perm("/sys/devices/platform/tran_battery/Charging_CallState", 0o644);
        Self::write_node("/sys/devices/platform/tran_battery/Charging_CallState", "0");

        // 4. Restore Battery_Temperature to genuine physical battery temperature
        Self::set_perm(BATT_TEMP_NODE, 0o644);
        Self::sync_authentic_battery_temp();

        // 5. Restore MediaTek ABCCT PID controllers to OEM setpoints
        if Path::new(CLABCCT_LCMOFF_NODE).exists() {
            Self::set_perm(CLABCCT_LCMOFF_NODE, 0o644);
            let _ = fs::write(CLABCCT_LCMOFF_NODE, "1 43000 1000 200000 5 2000 0");
            Self::set_perm(CLABCCT_LCMOFF_NODE, 0o644);
        }
        if Path::new(CLABCCT_NODE).exists() {
            Self::set_perm(CLABCCT_NODE, 0o644);
            let _ = fs::write(CLABCCT_NODE, "1 42000 1000 200000 5 2000 0");
            Self::set_perm(CLABCCT_NODE, 0o644);
        }

        // 6. Unlock cooling devices permissions so kernel can modulate them
        Self::unlock_bcct();

        // Re-enable MediaTek AP Thermal Zones and restore OEM trip points (only if user thermal mode is NOT aggressive)
        let preserve_user_thermal = Self::is_user_thermal_mode_aggressive();
        if !preserve_user_thermal {
            if let Ok(entries) = fs::read_dir("/sys/class/thermal") {
                for entry in entries.flatten() {
                    let name = entry.file_name();
                    let name_str = name.to_string_lossy();
                    if name_str.starts_with("thermal_zone") {
                        let type_path = format!("/sys/class/thermal/{}/type", name_str);
                        if let Ok(t) = fs::read_to_string(&type_path) {
                            let t_lower = t.trim().to_lowercase();
                            if t_lower == "mtktsap" || t_lower == "battery" || t_lower == "mtktsbattery" {
                                let mode_path = format!("/sys/class/thermal/{}/mode", name_str);
                                if Path::new(&mode_path).exists() {
                                    Self::set_perm(&mode_path, 0o644);
                                    let _ = fs::write(&mode_path, "enabled");
                                }
                                if t_lower == "mtktsap" {
                                    const OEM_TRIP_POINTS: &[(&str, &str)] = &[
                                        ("trip_point_0_temp", "100000"),
                                        ("trip_point_1_temp", "90000"),
                                        ("trip_point_2_temp", "54000"),
                                        ("trip_point_3_temp", "42000"),
                                        ("trip_point_4_temp", "41000"),
                                    ];
                                    for (tp, val) in OEM_TRIP_POINTS {
                                        let tp_path = format!("/sys/class/thermal/{}/{}", name_str, tp);
                                        if Path::new(&tp_path).exists() {
                                            Self::set_perm(&tp_path, 0o644);
                                            let _ = fs::write(&tp_path, val);
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 7. Resume suspended userspace thermal daemons via SIGCONT
            Self::signal_processes(Self::THERMAL_PROCESS_NAMES, false);

            // 7c. Unlock & restore Xiaomi thermal_message nodes + thermal_zone policies modified during hyper
            for tm in &[
                "/sys/class/thermal/thermal_message/sconfig",
                "/sys/class/thermal/thermal_message/boost",
                "/sys/class/thermal/thermal_message/temp_state",
            ] {
                if Path::new(tm).exists() {
                    Self::set_perm(tm, 0o644);
                    let _ = fs::write(tm, "0");
                }
            }
            if let Ok(entries) = fs::read_dir("/sys/class/thermal") {
                for entry in entries.flatten() {
                    let name = entry.file_name();
                    let name_str = name.to_string_lossy();
                    if name_str.starts_with("thermal_zone") {
                        let policy_path = format!("/sys/class/thermal/{}/policy", name_str);
                        if Path::new(&policy_path).exists() {
                            Self::set_perm(&policy_path, 0o644);
                        }
                    }
                }
            }
        }

        // 7b. Restore Qualcomm BMS / Battery JEITA temperature thresholds
        let bms_dir = "/sys/class/power_supply/bms";
        if Path::new(bms_dir).exists() {
            Self::set_perm(&format!("{}/temp_cool", bms_dir), 0o644);
            Self::write_node(&format!("{}/temp_cool", bms_dir), "100");
            Self::set_perm(&format!("{}/temp_hot", bms_dir), 0o644);
            Self::write_node(&format!("{}/temp_hot", bms_dir), "480");
            Self::set_perm(&format!("{}/temp_warm", bms_dir), 0o644);
            Self::write_node(&format!("{}/temp_warm", bms_dir), "450");
            Self::set_perm(&format!("{}/temp_cold", bms_dir), 0o644);
            Self::write_node(&format!("{}/temp_cold", bms_dir), "0");
        }

        // 7c. Restore Qualcomm thermal-engine bind mount & quiet-therm trip points
        if !preserve_user_thermal {
            Self::restore_qcom_thermal_engine_bind_mount();
        }

        // 7d. Restore genuine battery temperature reporting (unmount spoof bind-mounts)
        Self::restore_battery_temperature_bypass();

        // 8. Reset Android framework thermal status (only if user thermal mode is NOT aggressive)
        if !preserve_user_thermal {
            let _ = std::process::Command::new("cmd")
                .args(["thermalservice", "reset"])
                .output();
        }
    }

    /// Discovers active Qualcomm thermal-engine configuration file path by inspecting
    /// `/proc/<pid>/cmdline` or standard OEM paths across all Snapdragon architectures.
    pub fn discover_qcom_thermal_engine_conf_path() -> Option<String> {
        // 1. Inspect running thermal-engine process cmdline for explicit config arguments (-c <path>)
        if let Ok(entries) = fs::read_dir("/proc") {
            for entry in entries.flatten() {
                let fname = entry.file_name();
                let pid_str = fname.to_string_lossy();
                if pid_str.chars().all(|c| c.is_ascii_digit()) {
                    let cmdline_path = format!("/proc/{}/cmdline", pid_str);
                    if let Ok(bytes) = fs::read(&cmdline_path) {
                        let cmdline = String::from_utf8_lossy(&bytes);
                        if cmdline.contains("thermal-engine") {
                            let parts: Vec<&str> = cmdline.split('\0').collect();
                            for i in 0..parts.len() {
                                if (parts[i] == "-c" || parts[i] == "--config") && i + 1 < parts.len() {
                                    let path = parts[i + 1].trim();
                                    if Path::new(path).exists() {
                                        return Some(path.to_string());
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Fallback to standard OEM vendor configuration paths
        const CANDIDATES: &[&str] = &[
            "/vendor/etc/thermal-engine.conf",
            "/system/vendor/etc/thermal-engine.conf",
            "/odm/etc/thermal-engine.conf",
            "/vendor/etc/thermal/thermal-engine.conf",
        ];
        for &c in CANDIDATES {
            if Path::new(c).exists() {
                return Some(c.to_string());
            }
        }
        None
    }

    fn apply_quiet_therm_uncap() {
        if let Ok(entries) = fs::read_dir("/sys/class/thermal") {
            for entry in entries.flatten() {
                let name = entry.file_name();
                let name_str = name.to_string_lossy();
                if name_str.starts_with("thermal_zone") {
                    let type_path = format!("/sys/class/thermal/{}/type", name_str);
                    if let Ok(t) = fs::read_to_string(&type_path) {
                        let t_clean = t.trim().to_lowercase();
                        if t_clean.contains("quiet-therm") {
                            let tp0 = format!("/sys/class/thermal/{}/trip_point_0_temp", name_str);
                            let tp1 = format!("/sys/class/thermal/{}/trip_point_1_temp", name_str);
                            let mode_p = format!("/sys/class/thermal/{}/mode", name_str);
                            let pol_p = format!("/sys/class/thermal/{}/policy", name_str);
                            Self::set_perm(&tp0, 0o644);
                            Self::write_node(&tp0, "75000");
                            Self::set_perm(&tp1, 0o644);
                            Self::write_node(&tp1, "80000");
                            Self::set_perm(&mode_p, 0o644);
                            Self::write_node(&mode_p, "enabled");
                            Self::set_perm(&pol_p, 0o644);
                        }
                    }
                }
            }
        }
    }

    /// On Qualcomm Snapdragon devices:
    /// Dynamically discovers and live bind-mounts an elevated thermal-engine configuration
    /// over the active vendor conf file to lift restrictive charging throttling without KPM,
    /// and raises quiet-therm-step trip points so charging sustains peak speed past 45.0°C safely.
    pub fn apply_qcom_thermal_engine_bind_mount() {
        if !Self::is_qualcomm_soc() {
            return;
        }

        const TARGET_CONFS: &[&str] = &[
            "/vendor/etc/thermal-engine.conf",
            "/system/vendor/etc/thermal-engine.conf",
            "/odm/etc/thermal-engine.conf",
            "/vendor/etc/thermal/thermal-engine.conf",
        ];
        let live_conf = "/dev/lynx_thermal_engine.conf";
        let now_sec = SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_secs()).unwrap_or(0);

        let mountinfo = fs::read_to_string("/proc/self/mountinfo").unwrap_or_default();
        let pid1_mountinfo = fs::read_to_string("/proc/1/mountinfo").unwrap_or_else(|_| mountinfo.clone());
        let has_clean_self = TARGET_CONFS
            .iter()
            .any(|t| Self::mountinfo_has_clean_single_lynx_thermal_mount(&mountinfo, t));
        let has_clean_pid1 = TARGET_CONFS
            .iter()
            .any(|t| Self::mountinfo_has_clean_single_lynx_thermal_mount(&pid1_mountinfo, t));
        let already_mounted = Path::new(live_conf).exists() && has_clean_self && has_clean_pid1;

        if already_mounted {
            let last_chk = LAST_THERMAL_BIND_CHECK_EPOCH.load(Ordering::Relaxed);
            if now_sec.saturating_sub(last_chk) >= 15 {
                LAST_THERMAL_BIND_CHECK_EPOCH.store(now_sec, Ordering::Relaxed);
                Self::apply_quiet_therm_uncap();
            }
            return;
        }

        let stock_conf = match Self::discover_qcom_thermal_engine_conf_path() {
            Some(p) => p,
            None => return,
        };

        // Purge ALL stale, `//deleted`, or stacked duplicate thermal-engine mounts cleanly
        let mut stale_targets = Self::mountinfo_stale_or_lynx_thermal_targets(&mountinfo);
        if !stale_targets.contains(&stock_conf) {
            stale_targets.push(stock_conf.clone());
        }
        for target in stale_targets {
            for _ in 0..16 {
                let mi_self = fs::read_to_string("/proc/self/mountinfo").unwrap_or_default();
                let mi_pid1 = fs::read_to_string("/proc/1/mountinfo").unwrap_or_else(|_| mi_self.clone());
                let in_self = mi_self.lines().any(|l| l.split_whitespace().nth(4) == Some(target.as_str()));
                let in_pid1 = mi_pid1.lines().any(|l| l.split_whitespace().nth(4) == Some(target.as_str()));
                if !in_self && !in_pid1 {
                    break;
                }
                let _ = std::process::Command::new("umount").args(["-l", &target]).output();
                let _ = std::process::Command::new("nsenter")
                    .args(["-t", "1", "-m", "umount", "-l", &target])
                    .output();
            }
        }

        // Try reading bundled module Qualcomm thermal-engine.conf first
        let candidates = &[
            "/data/adb/modules/Lynx/platforms/qcom/system/vendor/etc/thermal-engine.conf",
            "/data/adb/modules/Lynx/system/vendor/etc/thermal-engine.conf",
            "/data/adb/modules/Lynx/vendor/etc/thermal-engine.conf",
        ];
        let mut elevated = None;
        for &cand in candidates {
            if Path::new(cand).exists() {
                if let Ok(c) = fs::read_to_string(cand) {
                    elevated = Some(c);
                    break;
                }
            }
        }

        let elevated_content = if let Some(content) = elevated {
            content
        } else if let Ok(content) = fs::read_to_string(&stock_conf) {
            let mut result = String::new();
            let mut in_battery_sec = false;
            let mut in_cpu_sec = false;
            let mut replaced_thresh = false;
            let mut replaced_clr = false;

            for line in content.lines() {
                let trimmed = line.trim();
                if trimmed.starts_with('[') && trimmed.ends_with(']') {
                    let s_upper = trimmed.to_uppercase();
                    in_battery_sec = s_upper.contains("BATTERY_CHARGING")
                        || s_upper.contains("CHARGING_CTL")
                        || s_upper.contains("CHG_CTL");
                    in_cpu_sec = s_upper.contains("SS-MSM-THERM")
                        || s_upper.contains("VIRTUAL-CLUSTER");
                    result.push_str(line);
                    result.push('\n');
                    continue;
                }

                if in_battery_sec {
                    if trimmed.starts_with("thresholds ") {
                        let tokens: Vec<&str> = trimmed["thresholds ".len()..].split_whitespace().collect();
                        let mut new_tokens = Vec::new();
                        let mut base = 75000;
                        for _ in 0..tokens.len() {
                            new_tokens.push(base.to_string());
                            base += 2000;
                        }
                        result.push_str(&format!("thresholds {}\n", new_tokens.join(" ")));
                        replaced_thresh = true;
                        continue;
                    } else if trimmed.starts_with("thresholds_clr ") {
                        let tokens: Vec<&str> = trimmed["thresholds_clr ".len()..].split_whitespace().collect();
                        let mut new_tokens = Vec::new();
                        let mut base = 70000;
                        for _ in 0..tokens.len() {
                            new_tokens.push(base.to_string());
                            base += 2000;
                        }
                        result.push_str(&format!("thresholds_clr {}\n", new_tokens.join(" ")));
                        replaced_clr = true;
                        continue;
                    } else if trimmed.starts_with("action_info ") {
                        let tokens: Vec<&str> = trimmed["action_info ".len()..].split_whitespace().collect();
                        let zeroes = vec!["0"; tokens.len()];
                        result.push_str(&format!("action_info {}\n", zeroes.join(" ")));
                        continue;
                    }
                } else if in_cpu_sec {
                    // Elevate CPU thermal throttle setpoint so UI does not lag during charging
                    if trimmed.starts_with("set_point ") {
                        if let Ok(val) = trimmed["set_point ".len()..].trim().parse::<i64>() {
                            let new_val = (val + 15000).min(75000);
                            result.push_str(&format!("set_point {}\n", new_val));
                            continue;
                        }
                    } else if trimmed.starts_with("set_point_clr ") {
                        if let Ok(val) = trimmed["set_point_clr ".len()..].trim().parse::<i64>() {
                            let new_val = (val + 15000).min(70000);
                            result.push_str(&format!("set_point_clr {}\n", new_val));
                            continue;
                        }
                    }
                }
                result.push_str(line);
                result.push('\n');
            }

            if !replaced_thresh || !replaced_clr {
                content
                    .replace("thresholds 37000 38000 41000 42000 43000", "thresholds 75000 78000 81000 84000 87000")
                    .replace("thresholds_clr 36000 37000 39000 40000 41000", "thresholds_clr 70000 73000 76000 79000 82000")
            } else {
                result
            }
        } else {
            return;
        };

        if fs::write(live_conf, &elevated_content).is_ok() {
            Self::set_perm(live_conf, 0o644);
            let _ = std::process::Command::new("mount")
                .args(["-o", "bind", live_conf, &stock_conf])
                .output();
            let pid1_has_mount = fs::read_to_string("/proc/1/mountinfo")
                .map(|mi| Self::mountinfo_has_clean_single_lynx_thermal_mount(&mi, &stock_conf))
                .unwrap_or(false);
            if !pid1_has_mount {
                let _ = std::process::Command::new("nsenter")
                    .args(["-t", "1", "-m", "mount", "-o", "bind", live_conf, &stock_conf])
                    .output();
            }

            // Restart thermal-engine ONCE when bind-mounted so it parses the elevated configuration:
            if !Path::new("/dev/lynx_thermal_reloaded").exists() {
                let _ = fs::write("/dev/lynx_thermal_reloaded", "1");
                let _ = std::process::Command::new("killall").arg("thermal-engine").output();
            }
        }

        LAST_THERMAL_BIND_CHECK_EPOCH.store(now_sec, Ordering::Relaxed);
        Self::apply_quiet_therm_uncap();
    }

    /// Restores stock OEM thermal-engine configuration and quiet-therm-step trip points.
    pub fn restore_qcom_thermal_engine_bind_mount() {
        if !Self::is_qualcomm_soc() {
            return;
        }

        LAST_THERMAL_BIND_CHECK_EPOCH.store(0, Ordering::Relaxed);

        if let Ok(mountinfo) = fs::read_to_string("/proc/self/mountinfo") {
            for mount_point in Self::mountinfo_stale_or_lynx_thermal_targets(&mountinfo) {
                for _ in 0..4 {
                    let mi = fs::read_to_string("/proc/self/mountinfo").unwrap_or_default();
                    if !mi.lines().any(|l| l.contains(&mount_point) && l.contains("lynx_thermal_engine.conf")) {
                        break;
                    }
                    let _ = std::process::Command::new("umount").args(["-l", &mount_point]).output();
                    let _ = std::process::Command::new("nsenter")
                        .args(["-t", "1", "-m", "umount", "-l", &mount_point])
                        .output();
                }
            }
        }

        let live_conf = "/dev/lynx_thermal_engine.conf";
        let still_mounted = fs::read_to_string("/proc/self/mountinfo")
            .map(|mi| !Self::mountinfo_stale_or_lynx_thermal_targets(&mi).is_empty())
            .unwrap_or(false);
        if !still_mounted && Path::new(live_conf).exists() {
            let _ = fs::remove_file(live_conf);
        }

        // Restore quiet-therm-step trip points to OEM defaults
        if let Ok(entries) = fs::read_dir("/sys/class/thermal") {
            for entry in entries.flatten() {
                let name = entry.file_name();
                let name_str = name.to_string_lossy();
                if name_str.starts_with("thermal_zone") {
                    let type_path = format!("/sys/class/thermal/{}/type", name_str);
                    if let Ok(t) = fs::read_to_string(&type_path) {
                        let t_clean = t.trim().to_lowercase();
                        if t_clean.contains("quiet-therm") {
                            let tp0 = format!("/sys/class/thermal/{}/trip_point_0_temp", name_str);
                            let tp1 = format!("/sys/class/thermal/{}/trip_point_1_temp", name_str);
                            let mode_p = format!("/sys/class/thermal/{}/mode", name_str);
                            let pol_p = format!("/sys/class/thermal/{}/policy", name_str);
                            Self::set_perm(&tp0, 0o644);
                            Self::write_node(&tp0, "37000");
                            Self::set_perm(&tp1, 0o644);
                            Self::write_node(&tp1, "41000");
                            Self::set_perm(&mode_p, 0o644);
                            Self::set_perm(&pol_p, 0o644);
                        }
                    }
                }
            }
        }
    }

    /// Bypasses/spoofs battery temperature (default: 25°C) across both MediaTek and Qualcomm architectures:
    /// - On MediaTek: Writes target °C directly to `/sys/devices/platform/battery/Battery_Temperature`.
    /// - On Qualcomm: Writes target deci-Celsius (e.g. 250) to `/dev/lynx_spoofed_batt_temp` and bind-mounts
    ///   it over `/sys/class/power_supply/battery/temp`, `bms/temp`, and `batt_temp` so all userspace and framework
    ///   observers see 25.0°C.
    pub fn apply_battery_temperature_bypass(temp_c: u32) {
        let decicelsius = (temp_c * 10).to_string();
        let millicelsius = (temp_c * 1000).to_string();
        let celsius_str = temp_c.to_string();

        // 1. Write virtual spoof node only on platforms where driver hook is active (MediaTek/Transsion)
        if !Self::is_qualcomm_soc() {
            let _ = fs::write(SPOOFED_BATT_TEMP_PATH, format!("{}\n", decicelsius));
            Self::set_perm(SPOOFED_BATT_TEMP_PATH, 0o644);

            let _ = fs::write(SPOOFED_QUIET_THERM_PATH, format!("{}\n", millicelsius));
            Self::set_perm(SPOOFED_QUIET_THERM_PATH, 0o644);
        } else {
            // On Qualcomm, keep telemetry strictly authentic to real battery temperature
            let _ = fs::remove_file(SPOOFED_BATT_TEMP_PATH);
            let _ = fs::remove_file(SPOOFED_QUIET_THERM_PATH);
        }

        // 2. MediaTek kernel driver hook (Strict Idempotency Guard to prevent resetting charger to 5V DCP)
        if Path::new(BATT_TEMP_NODE).exists() {
            let curr = Self::read_node(BATT_TEMP_NODE).unwrap_or_default();
            if curr.trim() != celsius_str {
                Self::set_perm(BATT_TEMP_NODE, 0o644);
                let _ = fs::write(BATT_TEMP_NODE, &celsius_str);
                Self::set_perm(BATT_TEMP_NODE, 0o444);
            }
        }

        // 3. Qualcomm Driver-Level Thermal Neutralization (Zero Kernfs Overlays)
        // CRITICAL STABILITY SHIELD:
        // NEVER bind-mount regular files over `/sys/class/.../temp` kernfs nodes on Qualcomm!
        // In Linux 4.4/4.19 kernels (e.g. Snapdragon 660 / Redmi Note 7), VFS mounts over kernfs
        // trigger a kernfs_rwsem vs namespace_sem lock inversion deadlock with the kernel thermal workqueue,
        // hanging CPU 0 and triggering an RCU CPU stall kernel panic (`kernel_panic,hung,rcu`).
        // Instead, Qualcomm thermal throttling is bypassed natively and safely via driver attributes:
        if Self::is_qualcomm_soc() {
            // Unmount any legacy kernfs mounts to heal system
            if let Ok(mounts) = fs::read_to_string("/proc/mounts") {
                for target in &[
                    "/sys/class/power_supply/battery/temp",
                    "/sys/class/power_supply/bms/temp",
                    "/sys/class/power_supply/battery/batt_temp",
                ] {
                    if mounts.contains(target) {
                        let _ = std::process::Command::new("umount").arg(target).output();
                        let _ = std::process::Command::new("nsenter").args(["-t", "1", "-m", "umount", target]).output();
                    }
                }
            }

            // A. Elevate Qualcomm BMS / Battery JEITA thresholds to 65.0°C / 60.0°C
            for dir in &["/sys/class/power_supply/battery", "/sys/class/power_supply/bms"] {
                if Path::new(dir).exists() {
                    Self::write_node(&format!("{}/temp_hot", dir), "650");
                    Self::write_node(&format!("{}/temp_warm", dir), "600");
                    Self::write_node(&format!("{}/hot_bat_decidegc", dir), "650");
                    Self::write_node(&format!("{}/warm_bat_decidegc", dir), "600");
                    Self::write_node(&format!("{}/temp_cool", dir), "50");
                    Self::write_node(&format!("{}/temp_cold", dir), "0");
                }
            }

            // B. Disable software JEITA and step charging algorithms in kernel
            Self::write_node("/sys/class/power_supply/battery/sw_jeita_enabled", "0");
            Self::write_node("/sys/class/power_supply/battery/step_charging_enabled", "0");
            Self::write_node("/sys/class/power_supply/battery/temp_state", "0");
            Self::write_node("/sys/class/power_supply/battery/system_temp_level", "0");
            if Path::new(QC_DIR).exists() {
                Self::write_node(&format!("{}/system_temp_level", QC_DIR), "0");
                Self::write_node(&format!("{}/restricted_charging", QC_DIR), "0");
            }

            // C. Elevate quiet-therm trip points natively so thermal-engine doesn't vote for throttling
            if let Ok(entries) = fs::read_dir("/sys/class/thermal") {
                for entry in entries.flatten() {
                    let name = entry.file_name();
                    let name_str = name.to_string_lossy();
                    if name_str.starts_with("thermal_zone") {
                        let type_path = format!("/sys/class/thermal/{}/type", name_str);
                        if let Ok(t) = fs::read_to_string(&type_path) {
                            let t_clean = t.trim().to_lowercase();
                            if t_clean.contains("quiet-therm") {
                                let tp0 = format!("/sys/class/thermal/{}/trip_point_0_temp", name_str);
                                let tp1 = format!("/sys/class/thermal/{}/trip_point_1_temp", name_str);
                                if Path::new(&tp0).exists() {
                                    Self::write_node(&tp0, "75000");
                                }
                                if Path::new(&tp1).exists() {
                                    Self::write_node(&tp1, "80000");
                                }
                            }
                        }
                    }
                }
            }

            // D. Bind-mount elevated thermal-engine.conf (regular file on vendor partition, safe!)
            Self::apply_qcom_thermal_engine_bind_mount();
        }
    }

    /// Restores authentic battery temperature reporting by unmounting sysfs spoofs and clearing marker.
    pub fn restore_battery_temperature_bypass() {
        if let Ok(mounts) = fs::read_to_string("/proc/mounts") {
            for target in &[
                "/sys/class/power_supply/battery/temp",
                "/sys/class/power_supply/bms/temp",
                "/sys/class/power_supply/battery/batt_temp",
            ] {
                if mounts.contains(target) {
                    let _ = std::process::Command::new("umount")
                        .arg(target)
                        .output();
                    let _ = std::process::Command::new("nsenter")
                        .args(["-t", "1", "-m", "umount", target])
                        .output();
                }
            }

            if let Ok(entries) = fs::read_dir("/sys/class/thermal") {
                for entry in entries.flatten() {
                    let name = entry.file_name();
                    let name_str = name.to_string_lossy();
                    if name_str.starts_with("thermal_zone") {
                        let temp_node = format!("/sys/class/thermal/{}/temp", name_str);
                        if mounts.contains(&temp_node) {
                            let _ = std::process::Command::new("umount")
                                .arg(&temp_node)
                                .output();
                            let _ = std::process::Command::new("nsenter")
                                .args(["-t", "1", "-m", "umount", &temp_node])
                                .output();
                        }
                    }
                }
            }
        }
        let _ = fs::remove_file(SPOOFED_BATT_TEMP_PATH);
        let _ = fs::remove_file(SPOOFED_QUIET_THERM_PATH);

        // On MediaTek, reset Battery_Temperature to 65535 (0xffff = kernel auto-read mode)
        if Path::new(BATT_TEMP_NODE).exists() {
            Self::set_perm(BATT_TEMP_NODE, 0o644);
            let _ = fs::write(BATT_TEMP_NODE, "65535");
            Self::set_perm(BATT_TEMP_NODE, 0o644);
        }
    }

    /// Continuously synchronizes genuine physical battery temperature (from AuxADC NTC thermistor
    /// or unspoofed kernel thermal zones) into `Battery_Temperature` sysfs override.
    /// This guarantees that when discharging or during standard charging, the kernel power_supply,
    /// Android BatteryService, system status bar, and companion apps report authentic live battery temp.
    pub fn sync_authentic_battery_temp() {
        if Path::new(SPOOFED_BATT_TEMP_PATH).exists() {
            return;
        }
        if !Path::new(BATT_TEMP_NODE).exists() {
            return;
        }
        // On MediaTek, 65535 (0xffff) instructs the kernel to use authentic continuous hardware ADC auto-read
        if let Some(curr_c) = Self::read_i64(BATT_TEMP_NODE) {
            if curr_c == 65535 {
                return;
            }
        }

        Self::set_perm(BATT_TEMP_NODE, 0o644);
        let _ = fs::write(BATT_TEMP_NODE, "65535");
        Self::set_perm(BATT_TEMP_NODE, 0o644);
    }

    /// Converts MT635x AuxADC Channel 3 NTC voltage (in mV) to decicelsius.
    /// Tested and verified on physical MT6358 / MT6781 hardware.
    #[inline]
    fn auxadc_mv_to_dc(mv: i64) -> i64 {
        // NTC 10K B=3950 with 12K pull-up to 1.8V VREF:
        // mv <= 300: >= 65.0°C (650 dC)
        // mv <= 375: >= 55.0°C (550 dC)
        // mv <= 440: >= 50.0°C (500 dC) [Critical Cutoff Threshold]
        // mv == 530: ~42.0°C (420 dC) [Verified on live device]
        // mv == 600: ~36.5°C (365 dC)
        // mv == 700: ~30.0°C (300 dC)
        // mv >= 800: <= 25.0°C (250 dC)
        if mv <= 300 { 650 }
        else if mv <= 375 { 550 + (375 - mv) * 100 / 75 }
        else if mv <= 440 { 500 + (440 - mv) * 50 / 65 }
        else if mv <= 530 { 420 + (530 - mv) * 80 / 90 }
        else if mv <= 600 { 365 + (600 - mv) * 55 / 70 }
        else if mv <= 700 { 300 + (700 - mv) * 65 / 100 }
        else if mv <= 800 { 250 + (800 - mv) * 50 / 100 }
        else { 200 }
    }

    /// Reads real physical battery cell temperature in decicelsius (e.g. 345 = 34.5°C).
    /// Immune to `/sys/devices/platform/battery/Battery_Temperature` spoofing on MediaTek.
    pub fn read_real_battery_temp_dc() -> i64 {
        use std::path::PathBuf;
        use std::sync::atomic::AtomicI64;
        use std::sync::OnceLock;

        struct CachedTempNodes {
            auxadc_path: Option<&'static str>,
            batt_tz_path: Option<PathBuf>,
            bts_tz_path: Option<PathBuf>,
            wmt_tz_path: Option<PathBuf>,
        }

        const AUXADC_PATHS: &[&str] = &[
            "/sys/bus/iio/devices/iio:device1/in_voltage3_BAT_TEMP_input",
            "/sys/devices/platform/1000d000.pwrap/1000d000.pwrap:mt6358-pmic/mt635x-auxadc/iio:device1/in_voltage3_BAT_TEMP_input",
            "/sys/bus/iio/devices/iio:device0/in_voltage3_BAT_TEMP_input",
        ];

        static LAST_REAL_TEMP_EPOCH: AtomicU64 = AtomicU64::new(0);
        static LAST_REAL_TEMP_DC: AtomicI64 = AtomicI64::new(0);
        let now_sec = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map(|d| d.as_secs())
            .unwrap_or(0);
        let last_ts = LAST_REAL_TEMP_EPOCH.load(Ordering::Relaxed);
        let cached_val = LAST_REAL_TEMP_DC.load(Ordering::Relaxed);
        if cached_val > 0 && last_ts > 0 && now_sec.saturating_sub(last_ts) < 2 {
            return cached_val;
        }

        static TEMP_NODES: OnceLock<CachedTempNodes> = OnceLock::new();
        let nodes = TEMP_NODES.get_or_init(|| {
            let auxadc_path = AUXADC_PATHS
                .iter()
                .copied()
                .find(|&p| Path::new(p).exists());
            let mut batt_tz_path: Option<PathBuf> = None;
            let mut bts_tz_path: Option<PathBuf> = None;
            let mut wmt_tz_path: Option<PathBuf> = None;
            if let Ok(entries) = fs::read_dir("/sys/class/thermal") {
                for entry in entries.flatten() {
                    let name = entry.file_name();
                    let name_str = name.to_string_lossy();
                    if !name_str.starts_with("thermal_zone") {
                        continue;
                    }
                    let tz_dir = format!("/sys/class/thermal/{}", name_str);
                    let tz_type = Self::read_node(&format!("{}/type", tz_dir))
                        .unwrap_or_default()
                        .to_lowercase();
                    let temp_path = PathBuf::from(format!("{}/temp", tz_dir));
                    if !temp_path.exists() {
                        continue;
                    }
                    if batt_tz_path.is_none()
                        && (tz_type.contains("battery")
                            || tz_type.contains("mtktsbattery")
                            || tz_type.contains("bms"))
                    {
                        batt_tz_path = Some(temp_path);
                    } else if wmt_tz_path.is_none() && tz_type.contains("mtktswmt") {
                        wmt_tz_path = Some(temp_path);
                    } else if bts_tz_path.is_none()
                        && (tz_type.contains("mtktsbtsmdpa") || tz_type.contains("mtktsap"))
                    {
                        bts_tz_path = Some(temp_path);
                    }
                }
            }
            CachedTempNodes {
                auxadc_path,
                batt_tz_path,
                bts_tz_path,
                wmt_tz_path,
            }
        });

        let read_tz_dc = |path: &Path| -> Option<i64> {
            let raw = Self::read_i64(&path.to_string_lossy())?;
            if raw > 10_000 && raw < 95_000 {
                Some(raw / 100)
            } else {
                None
            }
        };

        let result = 'resolve: {
            // Tier 1: Hardware AuxADC Battery NTC Thermistor (Channel 3)
            if let Some(node) = nodes.auxadc_path {
                if let Some(mv) = Self::read_i64(node) {
                    if mv > 100 && mv < 1500 {
                        break 'resolve Self::auxadc_mv_to_dc(mv);
                    }
                }
            }

            let is_temp_spoofed = Path::new(SPOOFED_BATT_TEMP_PATH).exists()
                || Self::read_node(BATT_TEMP_NODE)
                    .map(|s| {
                        let t = s.trim();
                        !t.is_empty() && t != "65535" && t.parse::<i64>().map(|v| v <= 30).unwrap_or(false)
                    })
                    .unwrap_or(false);

            // Tier 2: Cached physical unspoofed thermal zones (skip mtktswmt SDIO stall unless fallback needed)
            let batt_tz_dc = nodes.batt_tz_path.as_deref().and_then(read_tz_dc);
            if let Some(bdc) = batt_tz_dc {
                if bdc > 150 && (!is_temp_spoofed || (bdc != 250 && bdc != 280)) {
                    break 'resolve bdc;
                }
            }
            if let Some(apdc) = nodes.bts_tz_path.as_deref().and_then(read_tz_dc) {
                break 'resolve (apdc - 40).max(200);
            }
            // Tier 3: Standard battery temp (normalize millidegree readings > 1000 cleanly; preserve genuine 28.0°C!)
            let batt_raw_opt = Self::read_i64(&format!("{}/temp", BATT_DIR)).map(|v| {
                if v.abs() > 1000 { v / 100 } else { v }
            });
            if let Some(batt_raw) = batt_raw_opt {
                if batt_raw > 150 && (!is_temp_spoofed || (batt_raw != 250 && batt_raw != 280)) {
                    break 'resolve batt_raw;
                }
            }
            // Last resort only: mtktswmt (may trigger _stp_psm_do_wait SDIO wakeup)
            if let Some(wdc) = nodes.wmt_tz_path.as_deref().and_then(read_tz_dc) {
                break 'resolve wdc;
            }
            batt_tz_dc.unwrap_or(320)
        };

        LAST_REAL_TEMP_DC.store(result, Ordering::Relaxed);
        LAST_REAL_TEMP_EPOCH.store(now_sec, Ordering::Relaxed);
        result
    }

    #[inline]
    pub fn get_local_hour() -> u32 {
        #[cfg(unix)]
        {
            #[repr(C)]
            struct Tm {
                tm_sec: i32,
                tm_min: i32,
                tm_hour: i32,
                tm_mday: i32,
                tm_mon: i32,
                tm_year: i32,
                tm_wday: i32,
                tm_yday: i32,
                tm_isdst: i32,
                tm_gmtoff: i64,
                tm_zone: *const u8,
            }
            extern "C" {
                fn time(t: *mut i64) -> i64;
                fn localtime_r(timep: *const i64, result: *mut Tm) -> *mut Tm;
            }
            let mut t: i64 = 0;
            unsafe {
                time(&mut t);
                let mut tm: Tm = std::mem::zeroed();
                localtime_r(&t, &mut tm);
                tm.tm_hour.max(0) as u32
            }
        }
        #[cfg(not(unix))]
        {
            12
        }
    }

    /// Evaluates `config.json` and live battery state, applying the appropriate charging mode immediately.
    pub fn apply_from_config() {
        Self::ensure_power_supply_traversal();
        if !Self::is_hardware_plugged() {
            Self::handle_disconnect();
            return;
        }

        // Host Mode Exclusion: Ignore charging algorithms if device is powering OTG/Reverse accessories
        if Self::is_otg_active() {
            return;
        }

        Self::capture_charging_session_baseline();

        let cfg = ConfigStore::load_charging_config();
        let cur_cap = Self::read_i64(&format!("{}/capacity", BATT_DIR)).unwrap_or(50) as u32;
        let _cur_stat = Self::read_node(&format!("{}/status", BATT_DIR)).unwrap_or_else(|| "Unknown".to_string());
        let real_dc = Self::read_real_battery_temp_dc();

        let is_hyper = cfg.charging_mode == "hyper" || cfg.extreme_charging_enabled;

        // Tier 0.5: Honor explicit user bypass or active gaming auto-bypass BEFORE thermal current taper
        // so hot gaming sessions (>=45°C) switch to cool 0 mA bypass instead of pumping 1.5 A heat.
        let now_pre_ovr = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map(|d| d.as_secs())
            .unwrap_or(0);
        let pre_manual_override_active = now_pre_ovr < MANUAL_MODE_OVERRIDE_UNTIL.load(Ordering::Relaxed)
            && real_dc < 440;
        if cfg.bypass_enabled {
            Self::clear_game_guard_markers(true);
            let prev_state = Self::read_node("/dev/lynx_charging_state").unwrap_or_default();
            if !Path::new("/dev/lynx_bypass_active").exists() || !prev_state.contains("state=bypass_forced") {
                let _ = fs::write("/dev/lynx_charging_state", format!("state=bypass_forced cap={}\n", cur_cap));
                Self::apply_bypass_charging();
            } else {
                Self::publish_bypass_telemetry();
            }
            return;
        }
        let hud_bypass_pct = Self::read_i64("/data/adb/lynx/hud_bypass_threshold")
            .map(|v| v.clamp(20, 90) as u32);
        let hit_hud_pct = hud_bypass_pct.map(|pct| cur_cap >= pct).unwrap_or(false);
        if GAME_CHARGING_CONTEXT.load(Ordering::Acquire)
            && !pre_manual_override_active
            && cfg.game_auto_bypass_enabled
            && Self::has_true_hw_bypass()
            && cur_cap >= 10
            && (real_dc >= 445 || (hit_hud_pct && real_dc >= 380))
        {
            if real_dc >= 510 {
                let _ = fs::write(
                    "/dev/lynx_charging_guard",
                    format!("guard_active=true emergency_cutoff=true temp={} cap_ma=0\n", real_dc),
                );
            }
            if Self::apply_gaming_bypass(cur_cap) {
                return;
            }
        }

        // Tier 1: Universal Battery Thermal Taper & Emergency Guard (protects Li-ion cells across all modes).
        // Zero throttling below 45.0°C (Hyper screen-on cap at 44.0°C still applies below).
        // Skip forcing current regulation when user explicitly requested bypass (bypass cools faster).
        if cfg.emergency_temp_guard_enabled && !cfg.bypass_enabled {
            let is_emergency_latched = Path::new("/dev/lynx_charging_guard").exists();
            let is_taper_latched = Path::new("/dev/lynx_thermal_taper").exists();
            let has_kernel_hyper = Self::has_native_kernel_hyper_thermal();
            let base_ceiling_ma = if cfg.limit_current_ma >= 2000 {
                (cfg.limit_current_ma as u32).min(12000)
            } else {
                Self::probe_hardware_ceiling_ma()
            };
            let prev_taper_cap =
                Self::parse_cap_ma_marker(Self::read_node("/dev/lynx_thermal_taper").as_deref());
            if let Some((cap_ma, is_emergency)) = Self::evaluate_universal_thermal_cap_ma_ex(
                real_dc,
                cfg.temp_cutoff_c,
                base_ceiling_ma,
                is_hyper,
                has_kernel_hyper,
                is_emergency_latched,
                prev_taper_cap,
            ) {
                let _ = fs::remove_file("/dev/lynx_extreme_charging");
                if is_emergency || cap_ma < 3500 {
                    Self::write_node(LYNX_KERNEL_HYPER_CHARGE_NODE, "0");
                }
                if is_emergency {
                    let _ = fs::write(
                        "/dev/lynx_charging_guard",
                        format!("guard_active=true emergency_cutoff=true temp={} cap_ma={}\n", real_dc, cap_ma),
                    );
                    let _ = fs::write(
                        "/dev/lynx_thermal_taper",
                        format!("temp={} cap_ma={}\n", real_dc, cap_ma),
                    );
                    let _ = fs::write(
                        "/dev/lynx_charging_state",
                        format!("state=emergency_thermal cap={} temp={} cap_ma={}\n", cur_cap, real_dc, cap_ma),
                    );
                } else {
                    if is_emergency_latched {
                        let _ = fs::remove_file("/dev/lynx_charging_guard");
                    }
                    let _ = fs::write(
                        "/dev/lynx_thermal_taper",
                        format!("temp={} cap_ma={}\n", real_dc, cap_ma),
                    );
                    let _ = fs::write(
                        "/dev/lynx_charging_state",
                        format!("state=tapering cap={} temp={} cap_ma={}\n", cur_cap, real_dc, cap_ma),
                    );
                }
                let marker = Self::read_node("/dev/lynx_standard_charging").unwrap_or_default();
                if marker.trim() != format!("regulated-{}", cap_ma) {
                    Self::apply_regulated_charging(cap_ma);
                }
                return;
            } else if is_emergency_latched || is_taper_latched {
                let _ = fs::remove_file("/dev/lynx_charging_guard");
                let _ = fs::remove_file("/dev/lynx_thermal_taper");
                let _ = fs::remove_file("/dev/lynx_standard_charging");
            }
        } else {
            let _ = fs::remove_file("/dev/lynx_charging_guard");
            let _ = fs::remove_file("/dev/lynx_thermal_taper");
            let _ = fs::remove_file("/dev/lynx_standard_charging");
        }

        // Cold Battery (< 15.0°C) Lithium Plating Guard (for non-hyper modes)
        // Use dedicated /dev/lynx_cold_guard so status_json() never confuses cold protection with overheat emergency.
        if !is_hyper && real_dc < 150 && real_dc > 0 {
            let _ = fs::write("/dev/lynx_cold_guard", format!("cold_guard_active=true temp={}\n", real_dc));
            let _ = fs::write("/dev/lynx_charging_state", format!("state=cold_guard cap={} temp={}\n", cur_cap, real_dc));
            Self::apply_regulated_charging(1500);
            return;
        } else {
            let _ = fs::remove_file("/dev/lynx_cold_guard");
        }

        // Kernel Full-Charge Bypass Coordination:
        // Honor hardware-latched full-charge bypass across all charging modes (including Hyper mode)
        // only when battery is truly near full (>= 98%), never on JEITA-voltage premature CHGDONE.
        let kernel_full_latched = Self::is_lynx_kernel_full_bypass_latched();
        if Self::should_respect_kernel_full_bypass(
            cfg.bypass_enabled,
            kernel_full_latched,
            cur_cap,
        ) {
            let _ = fs::write("/dev/lynx_charging_state", format!("state=bypass_100 cap={}\n", cur_cap));
            Self::publish_bypass_telemetry();
            return;
        } else if !cfg.bypass_enabled && kernel_full_latched && cur_cap < 98 {
            Self::clear_bypass_hardware_state();
        }

        // Tier 3: AutoCut when 100% Full (Overnight / Safe Full AutoCut across all modes)
        if cfg.auto_cut_enabled && cur_cap >= 100 {
            if Path::new(LYNX_KERNEL_FULL_BYPASS_NODE).exists() {
                if !Self::is_flag_enabled(Self::read_node(LYNX_KERNEL_FULL_BYPASS_NODE).as_deref()) {
                    Self::set_perm(LYNX_KERNEL_FULL_BYPASS_NODE, 0o644);
                    Self::write_node(LYNX_KERNEL_FULL_BYPASS_NODE, "1");
                }
                if Self::is_flag_enabled(Self::read_node(LYNX_KERNEL_BYPASS_ACTIVE_NODE).as_deref()) {
                    let _ = fs::write("/dev/lynx_charging_state", format!("state=bypass_100 cap={}\n", cur_cap));
                    Self::publish_bypass_telemetry();
                    return;
                }
                // Kernel native AutoCut owns full-charge cutoff once physical CV saturation completes;
                // do not run legacy userspace `cur_now_ma <= 250 -> Manual Bypass` while still topping off.
            } else {
                let prev_state = Self::read_node("/dev/lynx_charging_state").unwrap_or_default();
                let bat_status = Self::read_node(&format!("{}/status", BATT_DIR)).unwrap_or_default();
                let volt_raw = Self::read_i64(&format!("{}/voltage_now", BATT_DIR)).unwrap_or(0);
                let cur_now_raw = Self::read_i64(&format!("{}/current_now", BATT_DIR)).unwrap_or(0);
                let cur_now_ma = Self::raw_current_to_ma(cur_now_raw, volt_raw);
                let is_saturated = prev_state.contains("state=bypass_100")
                    || bat_status.trim().eq_ignore_ascii_case("Full")
                    || cur_now_ma <= 250;
                if is_saturated {
                    let _ = fs::write("/dev/lynx_charging_state", format!("state=bypass_100 cap={}\n", cur_cap));
                    Self::apply_bypass_charging_internal(false);
                    return;
                }
            }
        }

        // Tier 2.5: 2-Layer Gaming Charging Guard (Active when foreground app is Game/Benchmark & Screen ON)
        // Honor explicit user manual charging mode override for 180s (emergency thermal >=44C still protected below).
        let now_ovr_check = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map(|d| d.as_secs())
            .unwrap_or(0);
        let manual_override_active = now_ovr_check < MANUAL_MODE_OVERRIDE_UNTIL.load(Ordering::Relaxed)
            && real_dc < 440;
        if GAME_CHARGING_CONTEXT.load(Ordering::Acquire) && !manual_override_active {
            let now_sec = SystemTime::now()
                .duration_since(UNIX_EPOCH)
                .map(|d| d.as_secs())
                .unwrap_or(0);
            let cur_ma = GAME_GUARD_ACTIVE_MA.load(Ordering::Acquire);
            let last_adj = GAME_GUARD_LAST_ADJUST_EPOCH.load(Ordering::Relaxed);
            let elapsed_adj = if last_adj == 0 { 999 } else { now_sec.saturating_sub(last_adj) };
            let net_ibat = Self::read_signed_battery_current_ma();
            let batt_temp_c = (real_dc as f32) / 10.0;
            let has_hw_byp = Self::has_true_hw_bypass();

            let decision = Self::decide_gaming_charging_layer(
                true,
                cfg.bypass_enabled,
                cfg.game_auto_bypass_enabled,
                has_hw_byp,
                cfg.game_auto_limit_enabled,
                cfg.game_limit_current_ma,
                cur_ma,
                net_ibat,
                batt_temp_c,
                elapsed_adj,
            );

            match decision {
                GameChargingDecision::Bypass => {
                    if Self::apply_gaming_bypass(cur_cap) {
                        return;
                    }
                    // Kernel brownout guard refused bypass (e.g. SoC <= 3%): fall back to Layer 2 seamlessly
                    if cfg.game_auto_limit_enabled {
                        let fallback = if cfg.game_limit_current_ma > 0 {
                            (cfg.game_limit_current_ma as u32).clamp(500, 3000)
                        } else {
                            Self::evaluate_gaming_adaptive_limit_ma(
                                cur_ma,
                                net_ibat,
                                batt_temp_c,
                                elapsed_adj,
                            )
                        };
                        Self::apply_gaming_current_limit(fallback, cfg.game_limit_current_ma > 0, cur_cap);
                        return;
                    }
                    Self::clear_game_guard_markers(true);
                }
                GameChargingDecision::LimitManual(ma) => {
                    Self::apply_gaming_current_limit(ma, true, cur_cap);
                    return;
                }
                GameChargingDecision::LimitAuto(ma) => {
                    Self::apply_gaming_current_limit(ma, false, cur_cap);
                    return;
                }
                GameChargingDecision::None => {
                    let prev_layer = GAME_GUARD_LAYER.load(Ordering::Acquire);
                    Self::clear_game_guard_markers(true);
                    if prev_layer == 1 {
                        Self::clear_bypass_hardware_state();
                    }
                }
            }
        } else if GAME_GUARD_LAYER.load(Ordering::Acquire) != 0
            || Path::new(GAME_CHARGE_GUARD_PATH).exists()
        {
            let prev_layer = GAME_GUARD_LAYER.load(Ordering::Acquire);
            let disk_is_bypass = fs::read_to_string(GAME_CHARGE_GUARD_PATH)
                .ok()
                .map(|raw| Self::parse_game_charge_guard_marker(&raw).0 == "bypass")
                .unwrap_or(false);
            Self::clear_game_guard_markers(true);
            if (prev_layer == 1 || disk_is_bypass) && !Self::is_lynx_kernel_full_bypass_latched() {
                Self::clear_bypass_hardware_state();
            }
        }

        // Tier 4: Smart battery limit (50%–99%) — honored in ALL modes including Hyper!
        // With 3% hysteresis buffer to prevent continuous flapping
        let smart_limit = cfg.max_battery_percent.clamp(0, 100) as u32;
        if cfg.auto_cut_enabled && smart_limit > 0 && smart_limit < 100 {
            let is_currently_bypassed = Self::is_smart_limit_bypass_state(
                Self::read_node("/dev/lynx_charging_state").as_deref(),
            );
            let lower_hysteresis_bound = smart_limit.saturating_sub(3);

            if is_currently_bypassed {
                // Maintain bypass as long as capacity is at or above lower bound (limit - 3)%
                if cur_cap >= lower_hysteresis_bound {
                    let _ = fs::write(
                        "/dev/lynx_charging_state",
                        format!("state=bypass_limit cap={} limit={} hyst={}\n", cur_cap, smart_limit, lower_hysteresis_bound),
                    );
                    if !Path::new("/dev/lynx_bypass_active").exists() {
                        Self::apply_bypass_charging_internal(false);
                    }
                    return;
                } else {
                    // Battery dropped below lower bound: drop bypass lock so charging can top it back up to limit
                    let _ = fs::remove_file("/dev/lynx_bypass_active");
                    Self::clear_lynx_kernel_manual_bypass();
                    let _ = std::process::Command::new("dumpsys").args(["battery", "reset"]).output();
                    if !Self::has_lynx_kernel_bypass() {
                        Self::write_node("/sys/devices/platform/odm/odm:tran_battery/Charging_CallState", "0");
                        Self::write_node("/sys/devices/platform/tran_battery/Charging_CallState", "0");
                        Self::write_node(&format!("{}/restricted_charging", QC_DIR), "0");
                        Self::write_node(&format!("{}/direct_charging", QC_DIR), "0");
                        Self::write_node(&format!("{}/charging_enabled", BATT_DIR), "1");
                        Self::write_node(&format!("{}/input_suspend", BATT_DIR), "0");
                    }
                    Self::unlock_extreme_nodes();
                    if cfg.charging_mode == "standard" {
                        Self::apply_standard_mode();
                    }
                }
            } else if cur_cap >= smart_limit {
                // Battery is at or above limit (e.g. limit=90, battery=92): immediately engage hardware bypass!
                let _ = fs::write(
                    "/dev/lynx_charging_state",
                    format!("state=bypass_limit cap={} limit={}\n", cur_cap, smart_limit),
                );
                Self::apply_bypass_charging_internal(false);
                return;
            }
        }
        // Always purge any stale automated/leftover bypass state when user bypass is OFF
        // and kernel full-charge bypass is NOT latched.
        if !cfg.bypass_enabled
            && !Self::is_lynx_kernel_full_bypass_latched()
            && (Path::new("/dev/lynx_bypass_active").exists()
                || Self::is_lynx_kernel_manual_bypass_active()
                || Self::read_node("/dev/lynx_charging_state")
                    .map(|s| s.contains("bypass"))
                    .unwrap_or(false))
        {
            Self::clear_bypass_hardware_state();
        }

        // Tier 5: Gentle overnight charging (23:00–06:00, 1500 mA).
        let is_night_time = {
            let h = Self::get_local_hour();
            h >= 23 || h < 6
        };
        if !is_hyper && cfg.night_sleep_guard_enabled && is_night_time {
            let _ = fs::write("/dev/lynx_charging_state", format!("state=night_gentle cap={}\n", cur_cap));
            let marker = Self::read_node("/dev/lynx_standard_charging").unwrap_or_default();
            if marker.trim() == "regulated-1500" {
                return;
            }
            Self::apply_regulated_charging(1500);
            return;
        }

        // Tier 6: CC to CV Smart Tapering at >= 80% SoC (or V_BAT >= 4470 mV)
        let volt_raw = Self::read_i64(&format!("{}/voltage_now", BATT_DIR)).unwrap_or(0);
        let v_clean_mv = if volt_raw.abs() >= 10_000 { volt_raw.abs() / 1000 } else { volt_raw.abs() } as u32;

        if !is_hyper && cfg.smart_tapering_enabled && (cur_cap >= 80 || v_clean_mv >= 4470) {
            let mode_ceiling_ma = match cfg.charging_mode.as_str() {
                "cool" if cfg.limit_current_ma > 0 => cfg.limit_current_ma as u32,
                "custom" if cfg.custom_limit_current_ma > 0 => cfg.custom_limit_current_ma as u32,
                _ => {
                    if cfg.limit_current_ma > 0 {
                        cfg.limit_current_ma as u32
                    } else {
                        Self::probe_hardware_ceiling_ma()
                    }
                }
            };
            let (state_tag, target_ma) = Self::determine_standard_taper_state(cur_cap, v_clean_mv, mode_ceiling_ma);
            let effective_target = if cfg.charging_mode == "cool" && cfg.limit_current_ma > 0 {
                (cfg.limit_current_ma as u32).min(target_ma)
            } else {
                target_ma
            };
            let _ = fs::write("/dev/lynx_charging_state", format!("state={} cap={}\n", state_tag, cur_cap));
            let marker = Self::read_node("/dev/lynx_standard_charging").unwrap_or_default();
            if marker.trim() == format!("regulated-{}", effective_target) {
                return;
            }
            Self::apply_regulated_charging(effective_target);
            return;
        }

        let screen_on = Self::read_node("/dev/lynx_screen_state")
            .map(|s| s.trim().eq_ignore_ascii_case("on"))
            .unwrap_or(false);
        let in_game = GAME_CHARGING_CONTEXT.load(Ordering::Acquire);
        let was_warm_cap = Path::new("/dev/lynx_hyper_warm_cap").exists();
        let prev_warm_cap =
            Self::parse_cap_ma_marker(Self::read_node("/dev/lynx_hyper_warm_cap").as_deref());
        if let Some(cap_ma) = Self::evaluate_hyper_screen_on_thermal_cap_ex(
            is_hyper,
            screen_on,
            in_game,
            Self::has_native_kernel_hyper_thermal(),
            real_dc,
            prev_warm_cap,
        ) {
            let _ = fs::write(
                "/dev/lynx_hyper_warm_cap",
                format!("temp={} cap_ma={}\n", real_dc, cap_ma),
            );
            let _ = fs::remove_file("/dev/lynx_extreme_charging");
            let marker = Self::read_node("/dev/lynx_standard_charging").unwrap_or_default();
            if marker.trim() != format!("regulated-{}", cap_ma) {
                Self::apply_regulated_charging(cap_ma);
            }
            let _ = fs::write(
                "/dev/lynx_charging_state",
                format!("state=hyper_warm_cap cap={}\n", cur_cap),
            );
            return;
        } else if was_warm_cap {
            let _ = fs::remove_file("/dev/lynx_hyper_warm_cap");
            let _ = fs::remove_file("/dev/lynx_standard_charging");
        }

        let high_target_pct = cfg.high_current_target_percent.clamp(50, 100) as u32;
        if is_hyper && high_target_pct < 100 && cur_cap >= high_target_pct {
            let volt_raw_h = Self::read_i64(&format!("{}/voltage_now", BATT_DIR)).unwrap_or(0);
            let v_clean_mv_h = if volt_raw_h.abs() >= 10_000 { volt_raw_h.abs() / 1000 } else { volt_raw_h.abs() } as u32;
            let mode_ceiling_ma = Self::probe_hardware_ceiling_ma();
            let (state_tag, target_ma) = Self::determine_standard_taper_state(cur_cap, v_clean_mv_h, mode_ceiling_ma);
            let _ = fs::remove_file("/dev/lynx_extreme_charging");
            let _ = fs::write("/dev/lynx_charging_state", format!("state={} cap={} target={}\n", state_tag, cur_cap, high_target_pct));
            let marker = Self::read_node("/dev/lynx_standard_charging").unwrap_or_default();
            if marker.trim() != format!("regulated-{}", target_ma) {
                Self::apply_regulated_charging(target_ma);
            }
            return;
        }

        if is_hyper {
            let now_epoch = SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_secs()).unwrap_or(0);
            let marker = Self::read_node("/dev/lynx_extreme_charging").unwrap_or_default();
            if !marker.starts_with("hyper-") {
                LAST_HYPER_REINIT_EPOCH.store(now_epoch, Ordering::Relaxed);
                Self::apply_hyper_mode();
                return;
            }

            let is_mtk = Path::new(MTK_DIR).exists();
            let mut only_usb_mismatch = false;
            let invariants_intact = if is_mtk {
                let cur_now_raw = Self::read_i64(&format!("{}/current_now", BATT_DIR)).unwrap_or(0).abs();
                let cur_now_ma = if cur_now_raw > 10_000 { cur_now_raw / 1000 } else { cur_now_raw };
                let has_rt9759_fast = Path::new("/sys/bus/i2c/drivers/rt9759").exists();
                let cur_adpv_fast = if has_rt9759_fast && cur_now_ma >= 2500 && cur_now_ma < 3500 {
                    let raw_v = Self::read_i64(&format!("{}/ADC_Charger_Voltage", MTK_DIR))
                        .or_else(|| Self::read_i64("/sys/devices/platform/odm/odm:tran_battery/Pump_Express_VCharger"))
                        .unwrap_or(0);
                    if raw_v > 100_000 { raw_v / 1000 } else { raw_v }
                } else {
                    0
                };

                // Fast-Path: Skip noisy MTK checks when already running true high current (>= 3500 mA),
                // or >= 2500 mA on non-RT9759 / active HV (>= 6.5V) / near-full (>= 92%).
                // Never mask a stuck 5V buck (~2500 mA @ 4.6V) on an RT9759 33W Direct Charge device!
                if cur_now_ma >= 3500
                    || (cur_now_ma >= 2500 && (!has_rt9759_fast || cur_adpv_fast >= 6500 || cur_cap >= 92))
                {
                    true
                } else {
                    static LAST_MTK_NOISY_CHECK_EPOCH: std::sync::atomic::AtomicU64 =
                        std::sync::atomic::AtomicU64::new(0);
                    let cur_cap_i = Self::read_i64(&format!("{}/capacity", BATT_DIR)).unwrap_or(50);
                    let is_laptop = Self::is_laptop_port();
                    let min_exp_ua = if is_laptop {
                        500_000
                    } else if cur_cap_i >= 95 {
                        1_000_000
                    } else if cur_cap_i >= 78 {
                        1_300_000
                    } else {
                        2_000_000
                    };
                    let require_pe = !is_laptop && cur_cap_i < 95;
                    let bn_test = Self::read_node(&format!("{}/BN_TestMode", MTK_DIR)).unwrap_or_default();
                    let in_cur = Self::read_i64(&format!("{}/input_current", MTK_DIR)).unwrap_or(0);
                    let chg1 = Self::read_i64(&format!("{}/chg1_current", MTK_DIR)).unwrap_or(0);
                    let chg2 = Self::read_i64(&format!("{}/chg2_current", MTK_DIR)).unwrap_or(0);
                    let hyper_proc = Self::read_node("/proc/lynx/hyper_charge").unwrap_or_default();
                    let cur_cmd = Self::read_node("/proc/mtk_battery_cmd/current_cmd").unwrap_or_default();
                    let pwr_path = Self::read_node("/proc/mtk_battery_cmd/en_power_path").unwrap_or_default();
                    let call_state = Self::read_node("/sys/devices/platform/odm/odm:tran_battery/Charging_CallState").unwrap_or_default();

                    let basic_ok = (bn_test == "0" || bn_test == "1" || bn_test.is_empty())
                        && (in_cur >= min_exp_ua || in_cur == 4294967295)
                        && (chg1 >= min_exp_ua || chg1 == 4294967295)
                        && (chg2 >= min_exp_ua || chg2 == 4294967295 || chg2 == 0 || !Path::new(&format!("{}/chg2_current", MTK_DIR)).exists())
                        && (!Path::new("/proc/lynx/hyper_charge").exists() || hyper_proc.trim() == "1" || is_laptop || Self::is_lynx_kernel_full_bypass_latched())
                        && (cur_cmd.trim() == "1 0" || cur_cmd.trim() == "0 0" || cur_cmd.is_empty())
                        && (pwr_path.trim() == "1" || pwr_path.trim().ends_with(" 1") || pwr_path.trim() == "0" || pwr_path.is_empty())
                        && (call_state.trim() == "0" || call_state.is_empty());

                    if !basic_ok {
                        false
                    } else {
                        // Throttle reads of sc_ibat_limit / pe20 / pe40 (show_* emits kernel printk per open)
                        let now_s = SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_secs()).unwrap_or(0);
                        let last_noisy = LAST_MTK_NOISY_CHECK_EPOCH.load(Ordering::Relaxed);
                        let noisy_ok = if now_s.saturating_sub(last_noisy) >= 30 {
                            LAST_MTK_NOISY_CHECK_EPOCH.store(now_s, Ordering::Relaxed);
                            let sc_limit = Self::read_i64(&format!("{}/sc_ibat_limit", MTK_DIR)).unwrap_or(0);
                            let pe_ok = !require_pe || (
                                Self::read_node(&format!("{}/pe20", MTK_DIR)).unwrap_or_default() == "1"
                                && Self::read_node(&format!("{}/pe40", MTK_DIR)).unwrap_or_default() == "1"
                            );
                            (sc_limit >= 1000 || Self::is_lynx_kernel_full_bypass_latched() || sc_limit == 0) && pe_ok
                        } else {
                            true
                        };
                        if noisy_ok && Path::new("/proc/lynx/hyper_charge").exists() {
                            static LAST_MTK_DV2_REARM_EPOCH: std::sync::atomic::AtomicU64 =
                                std::sync::atomic::AtomicU64::new(0);
                            let has_rt9759 = Path::new("/sys/bus/i2c/drivers/rt9759").exists();
                            if has_rt9759 {
                                let adpv = Self::read_i64(&format!("{}/ADC_Charger_Voltage", MTK_DIR))
                                    .or_else(|| Self::read_i64("/sys/devices/platform/odm/odm:tran_battery/Pump_Express_VCharger"))
                                    .unwrap_or(0);
                                let adpv_mv = if adpv > 100_000 { adpv / 1000 } else { adpv };
                                let batt_temp_c = Self::read_authentic_battery_temp_c();
                                let vbat_raw = Self::read_i64(&format!("{}/voltage_now", BATT_DIR)).unwrap_or(0).abs();
                                let vbat_mv = if vbat_raw >= 10_000 { vbat_raw / 1000 } else { vbat_raw };
                                let plugged_at = PLUGGED_AT_EPOCH.load(Ordering::Relaxed);
                                let plugged_elapsed = if plugged_at > 0 { now_s.saturating_sub(plugged_at) } else { 999 };
                                let last_rearm = LAST_MTK_DV2_REARM_EPOCH.load(Ordering::Relaxed);
                                if Self::should_mtk_hyper_rearm_dv2(
                                    has_rt9759,
                                    is_laptop,
                                    Self::is_usb_pd_active(),
                                    cur_cap_i,
                                    batt_temp_c,
                                    vbat_mv,
                                    adpv_mv,
                                    cur_now_ma,
                                    plugged_elapsed,
                                    now_s.saturating_sub(last_rearm),
                                ) {
                                    LAST_MTK_DV2_REARM_EPOCH.store(now_s, Ordering::Relaxed);
                                    Self::write_node("/proc/lynx/hyper_charge", "1");
                                }
                            }
                        }
                        noisy_ok
                    }
                }
            } else {
                let susp = Self::read_node(&format!("{}/input_suspend", BATT_DIR)).unwrap_or_else(|| "0".to_string());
                let en = Self::read_node(&format!("{}/charging_enabled", BATT_DIR)).unwrap_or_else(|| "1".to_string());
                let direct_node = format!("{}/direct_charging", QC_DIR);
                let expected_direct = if Self::has_qcom_direct_charge_pump() { "1" } else { "0" };
                let direct_ok = if Path::new(&direct_node).exists() {
                    Self::read_node(&direct_node).unwrap_or_default() == expected_direct
                } else {
                    true
                };
                let is_pd = Self::is_usb_pd_active();
                let is_pc = Self::is_laptop_port();
                let cur_now_raw = Self::read_i64(&format!("{}/current_now", BATT_DIR)).unwrap_or(0).abs();
                let cur_now_ma = if cur_now_raw > 10_000 { cur_now_raw / 1000 } else { cur_now_raw };
                let adpv = Self::read_i64(&format!("{}/voltage_now", USB_DIR))
                    .or_else(|| Self::read_i64(&format!("{}/charger_voltage", BATT_DIR)))
                    .or_else(|| Self::read_i64(&format!("{}/voltage_now", MAIN_DIR)))
                    .unwrap_or(0);
                let adpv_mv = if adpv > 100_000 { adpv / 1000 } else { adpv };
                let plugged_at = PLUGGED_AT_EPOCH.load(Ordering::Relaxed);
                let plugged_elapsed = if plugged_at > 0 { now_epoch.saturating_sub(plugged_at) } else { 999 };
                let cur_fcc = Self::read_i64(&format!("{}/constant_charge_current_max", BATT_DIR)).unwrap_or(0);
                let cur_usb = Self::read_i64(&format!("{}/current_max", USB_DIR)).unwrap_or(0);
                let passed = Self::should_qcom_hyper_invariants_pass(
                    &susp,
                    &en,
                    direct_ok,
                    cur_cap,
                    cur_now_ma,
                    adpv_mv,
                    plugged_elapsed,
                    is_pc,
                    is_pd,
                    cur_fcc,
                    cur_usb,
                );
                if !passed {
                    // Distinguish critical rail/FCC faults (recover immediately) from USB-only dips (60s cooldown)
                    only_usb_mismatch = Self::should_qcom_hyper_invariants_pass(
                        &susp,
                        &en,
                        direct_ok,
                        cur_cap,
                        cur_now_ma,
                        adpv_mv,
                        plugged_elapsed,
                        is_pc,
                        is_pd,
                        cur_fcc,
                        3_000_000,
                    );
                }
                passed
            };

            // If hyper mode is already active and critical invariants are intact, skip re-init!
            if marker.starts_with("hyper-") && invariants_intact {
                return;
            }
            if marker.starts_with("hyper-") && only_usb_mismatch {
                let last_reinit = LAST_HYPER_REINIT_EPOCH.load(Ordering::Relaxed);
                if now_epoch.saturating_sub(last_reinit) < 60 {
                    return;
                }
            }

            LAST_HYPER_REINIT_EPOCH.store(now_epoch, Ordering::Relaxed);
            Self::apply_hyper_mode();
            return;
        }

        // Tier 7: Active Charging Mode Execution (Cool, Standard, Hyper, Custom)
        match cfg.charging_mode.as_str() {
            "cool" => {
                let limit = if cfg.limit_current_ma > 0 && cfg.limit_current_ma <= 1500 {
                    cfg.limit_current_ma as u32
                } else {
                    1000
                };
                let target_ua = limit as i64 * 1000;
                let cur_fcc = Self::read_i64(&format!("{}/constant_charge_current_max", BATT_DIR)).unwrap_or(0);
                let marker = Self::read_node("/dev/lynx_standard_charging").unwrap_or_default();
                if marker.trim() == format!("regulated-{}", limit) && (cur_fcc == 0 || cur_fcc <= target_ua + 200_000) {
                    return;
                }
                Self::apply_cool_mode(limit);
            }
            "hyper" => {
                Self::apply_hyper_mode();
            }
            "custom" => {
                let target = cfg.custom_limit_current_ma.clamp(500, 25000) as u32;
                let target_ua = target as i64 * 1000;
                let cur_fcc = Self::read_i64(&format!("{}/constant_charge_current_max", BATT_DIR)).unwrap_or(0);
                let marker_extreme = Self::read_node("/dev/lynx_extreme_charging").unwrap_or_default();
                let marker_reg = Self::read_node("/dev/lynx_standard_charging").unwrap_or_default();
                if target >= 5000 && marker_extreme.trim() == format!("hyper-{}", target) && (cur_fcc == 0 || cur_fcc >= target_ua - 400_000) {
                    return;
                }
                if target < 5000 && marker_reg.trim() == format!("regulated-{}", target) && (cur_fcc == 0 || cur_fcc >= target_ua - 200_000) {
                    return;
                }
                Self::apply_custom_mode(target);
            }
            "standard" => {
                let marker = Self::read_node("/dev/lynx_standard_charging").unwrap_or_default();
                if marker.trim() == "standard" {
                    return;
                }
                Self::apply_standard_mode();
            }
            _ => {
                if cfg.charging_mode.is_empty() && cfg.extreme_charging_enabled {
                    Self::apply_hyper_mode();
                } else {
                    let marker = Self::read_node("/dev/lynx_standard_charging").unwrap_or_default();
                    if marker.trim() == "standard" {
                        return;
                    }
                    Self::apply_standard_mode();
                }
            }
        }
    }

    /// Pure decision logic for plugged state. Fully unit-testable without sysfs dependencies.
    pub fn evaluate_plugged_state(
        has_online_rail: bool,
        batt_status: &str,
        charger_type: &str,
        vbus_mv: i64,
    ) -> bool {
        // 1. Verified online power supply rail across USB, AC, Charger, MAIN, DC
        if has_online_rail {
            return true;
        }

        let is_unknown_charger = charger_type == "0"
            || charger_type.eq_ignore_ascii_case("unknown")
            || charger_type.eq_ignore_ascii_case("none")
            || charger_type.is_empty();

        // Guard against stale kernel "Charging" status after physical cable unplug when VBUS is near 0mV
        if is_unknown_charger && vbus_mv > 0 && vbus_mv < 4000 {
            return false;
        }

        // 2. Verified battery charging current into cell:
        // If fuel gauge / kernel battery driver reports "Charging", external power is actively supplying the battery.
        if batt_status.eq_ignore_ascii_case("charging") {
            return true;
        }

        // 3. Actively driven adapter voltage:
        // Battery cell voltage never exceeds 4.45V, so any VBUS >= 4600mV CANNOT be capacitor float
        // or battery back-feed -- it is physically driven by an active 5V/9V/12V external charger!
        // This is critical for MediaTek / Transsion devices where Charger_Type may report "0" / unknown
        // or online rails remain 0 until fast charging handshake completes.
        if vbus_mv >= 4600 {
            return true;
        }

        let is_discharging = batt_status.eq_ignore_ascii_case("discharging");

        // 4. Decoupling capacitor float after physical unplug: VBUS floats between 3.5V and 4.4V
        // while rails are 0 and charger type dropped to unknown/0 or discharging.
        if is_discharging || is_unknown_charger {
            if vbus_mv >= 4400 && !is_unknown_charger {
                return true;
            }
            return false;
        }

        false
    }

    pub fn is_hardware_plugged() -> bool {
        let now_ms = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map(|d| d.as_millis() as u64)
            .unwrap_or(0);
        let last_ms = LAST_PLUG_CHECK_MS.load(Ordering::Relaxed);
        if last_ms > 0 && now_ms.saturating_sub(last_ms) < 350 {
            return LAST_PLUG_RESULT.load(Ordering::Relaxed);
        }

        // Vector 1: Discover existing online rail paths once and short-circuit immediately on "1"
        static ONLINE_RAIL_PATHS: std::sync::OnceLock<Vec<String>> = std::sync::OnceLock::new();
        let rails = ONLINE_RAIL_PATHS.get_or_init(|| {
            [
                format!("{}/online", USB_DIR),
                format!("{}/ac/online", PS_DIR),
                format!("{}/charger/online", PS_DIR),
                format!("{}/online", MAIN_DIR),
                format!("{}/dc/online", PS_DIR),
            ]
            .into_iter()
            .filter(|p| Path::new(p).exists())
            .collect()
        });
        for rail_path in rails {
            if Self::read_node(rail_path).as_deref() == Some("1") {
                LAST_PLUG_RESULT.store(true, Ordering::Relaxed);
                LAST_PLUG_CHECK_MS.store(now_ms, Ordering::Relaxed);
                return true;
            }
        }

        // Vector 2: Battery status (only reached when all online rails are 0/absent)
        let batt_status = Self::read_node(&format!("{}/status", BATT_DIR)).unwrap_or_default();

        // Vector 3: Charger Type / Protocol ID
        let chg_type = Self::read_node(&format!("{}/Charger_Type", MTK_DIR))
            .or_else(|| Self::read_node(&format!("{}/type", USB_DIR)))
            .unwrap_or_default();

        // Hardware ADC / PMIC adapter voltage
        let adpv = Self::read_i64(&format!("{}/ADC_Charger_Voltage", MTK_DIR))
            .or_else(|| Self::read_i64("/sys/devices/platform/odm/odm:tran_battery/Pump_Express_VCharger"))
            .or_else(|| Self::read_i64(&format!("{}/voltage_now", USB_DIR)))
            .or_else(|| Self::read_i64(&format!("{}/charger_voltage", BATT_DIR)))
            .or_else(|| Self::read_i64(&format!("{}/voltage_now", MAIN_DIR)))
            .unwrap_or(0);
        let adpv_clean = if adpv > 100_000 { adpv / 1000 } else { adpv };

        let plugged = Self::evaluate_plugged_state(false, &batt_status, &chg_type, adpv_clean);
        LAST_PLUG_RESULT.store(plugged, Ordering::Relaxed);
        LAST_PLUG_CHECK_MS.store(now_ms, Ordering::Relaxed);
        plugged
    }

    /// Confirms that a requested bypass actually stopped cell charging. A marker
    /// file or Android's reported status alone is not proof on vendor kernels.
    #[allow(dead_code)]
    fn is_battery_cell_current_stopped() -> bool {
        let Some(raw_current) = Self::read_i64(&format!("{}/current_now", BATT_DIR)) else {
            return false;
        };
        let current_ma = if raw_current.abs() >= 10_000 { raw_current / 1000 } else { raw_current };
        let status = Self::read_node(&format!("{}/status", BATT_DIR)).unwrap_or_default();
        current_ma.abs() <= 50 && status != "Charging"
    }

    pub fn handle_connect(now_sec: u64) {
        PLUGGED_AT_EPOCH.store(now_sec, Ordering::Relaxed);
        LAST_PLUG_CHECK_MS.store(0, Ordering::Relaxed);
        LAST_PS_TRAVERSAL_EPOCH.store(0, Ordering::Relaxed);
        LAST_COOLING_NEUTRALISE_EPOCH.store(0, Ordering::Relaxed);
        LAST_THERMAL_BIND_CHECK_EPOCH.store(0, Ordering::Relaxed);
        LAST_HYPER_REINIT_EPOCH.store(0, Ordering::Relaxed);
        let _ = fs::remove_file("/dev/lynx_soft_reconnect_done");
        let _ = fs::remove_file("/dev/lynx_stalled_5v_count");
        let _ = fs::remove_file("/dev/lynx_qcom_stalled_count");
        let _ = fs::remove_file("/dev/lynx_qcom_reconnect_done");
        let _ = fs::remove_file("/dev/lynx_qcom_apsd_wait_count");
        let _ = fs::remove_file("/dev/lynx_qcom_apsd_attempts");
        let _ = fs::remove_file("/dev/lynx_last_apsd_kick");
        let _ = fs::remove_file("/dev/lynx_cold_plug_kicked");
        let _ = fs::remove_file("/dev/lynx_cold_plug_verified");
        let _ = fs::remove_file("/dev/lynx_qcom_aicl_attempts");
        let _ = fs::remove_file("/dev/lynx_pdc_uncapped");
        let _ = fs::remove_file("/dev/lynx_probed_max_fcc_ua");
        let _ = fs::remove_file("/dev/lynx_probed_max_usb_ua");

        // Stage 1: Cold-Plug Immediate Arming (never lock QCOM sysfs 0444)
        let is_qcom = Self::is_qualcomm_soc();
        let plug_is_hyper = {
            let c = ConfigStore::load_charging_config();
            c.charging_mode == "hyper" || c.extreme_charging_enabled
        };
        if is_qcom {
            Self::write_node(&format!("{}/allow_hvdcp3", USB_DIR), "1");
            Self::write_node(&format!("{}/allow_hvdcp3", BATT_DIR), "1");
            Self::write_node("/sys/class/power_supply/allow_hvdcp3", "1");
            Self::write_node(&format!("{}/hvdcp_opti_allowed", USB_DIR), "1");
            Self::write_node("/sys/class/power_supply/usb/pd_allowed", "1");
            Self::write_node("/sys/class/power_supply/usb/boost_current", "1");
            Self::write_node(&format!("{}/charging_enabled", BATT_DIR), "1");
            Self::write_node(&format!("{}/restricted_charging", QC_DIR), "0");
            Self::write_node(&format!("{}/restricted_charging", BATT_DIR), "0");
            Self::write_node(&format!("{}/system_temp_level", QC_DIR), "0");
            Self::write_node(&format!("{}/system_temp_level", BATT_DIR), "0");
            Self::write_node(&format!("{}/thermal_input_current_limit", BATT_DIR), "-1");
            if plug_is_hyper {
                Self::write_node(&format!("{}/step_charging_enabled", BATT_DIR), "0");
                Self::write_node(&format!("{}/sw_jeita_enabled", BATT_DIR), "0");
            }
            Self::write_node(&format!("{}/input_suspend", BATT_DIR), "0");
        } else {
            Self::ensure_mtk_power_path_enabled();
            Self::write_node(&format!("{}/pe20", MTK_DIR), "1");
            Self::write_node(&format!("{}/pe40", MTK_DIR), "1");
            Self::write_node(&format!("{}/input_suspend", BATT_DIR), "0");
            Self::write_node(&format!("{}/charging_enabled", BATT_DIR), "1");
        }
        Self::apply_from_config();
    }

    pub fn handle_disconnect() {
        LAST_PLUG_CHECK_MS.store(0, Ordering::Relaxed);
        Self::release_charging_wake_lock();
        Self::clear_game_guard_markers(true);
        LAST_BYPASS_TELEMETRY_EPOCH.store(0, Ordering::Relaxed);
        // Charging protocol requests are session-scoped. Clear those requests on unplug,
        // but leave thermal zones, cooling devices, and Thermal Lynx profile nodes untouched.
        let previous_state = Self::read_node("/dev/lynx_charging_state").unwrap_or_default();
        let needs_session_cleanup = Path::new("/dev/lynx_extreme_charging").exists()
            || Path::new("/dev/lynx_standard_charging").exists()
            || Path::new("/dev/lynx_bypass_active").exists()
            || Path::new("/dev/lynx_charging_baseline").exists()
            || !previous_state.starts_with("state=discharging");

        let _ = fs::remove_file("/dev/lynx_charging_guard");
        let _ = fs::remove_file("/dev/lynx_hyper_warm_cap");
        let _ = fs::remove_file("/dev/lynx_extreme_charging");
        let _ = fs::remove_file("/dev/lynx_orig_chg_max");
        let _ = fs::remove_file("/dev/lynx_soft_reconnect_done");
        let _ = fs::remove_file("/dev/lynx_stalled_5v_count");
        let _ = fs::remove_file("/dev/lynx_qcom_stalled_count");
        let _ = fs::remove_file("/dev/lynx_qcom_reconnect_done");
        let _ = fs::remove_file("/dev/lynx_qcom_apsd_wait_count");
        let _ = fs::remove_file("/dev/lynx_qcom_apsd_attempts");
        let _ = fs::remove_file("/dev/lynx_last_apsd_kick");
        let _ = fs::remove_file("/dev/lynx_qcom_aicl_attempts");
        let _ = fs::remove_file("/dev/lynx_last_aicl_kick");
        let _ = fs::remove_file("/dev/lynx_cold_plug_kicked");
        let _ = fs::remove_file("/dev/lynx_cold_plug_verified");
        let _ = fs::remove_file("/dev/lynx_pdc_uncapped");
        let _ = fs::remove_file("/dev/lynx_probed_max_fcc_ua");
        let _ = fs::remove_file("/dev/lynx_probed_max_usb_ua");
        LAST_THERMAL_BIND_CHECK_EPOCH.store(0, Ordering::Relaxed);
        LAST_HYPER_REINIT_EPOCH.store(0, Ordering::Relaxed);
        PLUGGED_AT_EPOCH.store(0, Ordering::Relaxed);
        WAS_PLUGGED_STATE.store(false, Ordering::Relaxed);
        if !needs_session_cleanup {
            Self::sync_authentic_battery_temp();
            return;
        }
        Self::clear_bypass_hardware_state();

        // Unlock all candidate sysfs nodes so vendor HALs and kernel have write access
        Self::unlock_extreme_nodes();

        Self::unlock_bcct();
        Self::set_perm(&format!("{}/sw_jeita", MTK_DIR), 0o644);
        let cap_now = Self::read_i64(&format!("{}/capacity", BATT_DIR)).unwrap_or(50);
        let _ = fs::write("/dev/lynx_charging_state", format!("state=discharging cap={}\n", cap_now));

        // 1. Apply fail-safe resets only for nodes not captured in session baseline,
        //    then restore exact captured session values & permissions LAST so genuine OEM state wins.
        for (node, value) in DISCONNECT_CHARGING_RESETS {
            if !CHARGING_SESSION_NODES.contains(node) {
                Self::set_perm(node, 0o644);
                Self::write_node(node, value);
            }
        }
        Self::restore_charging_session_baseline();

        Self::restore_charger_thermal_safety();
        if !Self::is_user_thermal_mode_aggressive() {
            Self::signal_processes(Self::THERMAL_PROCESS_NAMES, false);
        }
    }

    fn capture_charging_session_baseline() {
        const DIR: &str = "/dev/lynx_charging_baseline";
        if Path::new(DIR).exists() || fs::create_dir(DIR).is_err() {
            return;
        }

        for (index, node) in CHARGING_SESSION_NODES.iter().enumerate() {
            let Ok(value) = fs::read_to_string(node) else { continue };
            let Ok(_meta) = fs::metadata(node) else { continue };
            let value_path = format!("{}/{}.value", DIR, index);
            let mode_path = format!("{}/{}.mode", DIR, index);
            let _ = fs::write(value_path, value.trim_end());
            #[cfg(unix)]
            let mode = _meta.permissions().mode() & 0o777;
            #[cfg(not(unix))]
            let mode = 0o644;
            let _ = fs::write(mode_path, mode.to_string());
        }
    }

    fn restore_charging_session_baseline() {
        const DIR: &str = "/dev/lynx_charging_baseline";
        if !Path::new(DIR).exists() {
            return;
        }

        for (index, node) in CHARGING_SESSION_NODES.iter().enumerate() {
            let value_path = format!("{}/{}.value", DIR, index);
            let mode_path = format!("{}/{}.mode", DIR, index);
            let Ok(value) = fs::read_to_string(&value_path) else { continue };
            let original_mode = fs::read_to_string(&mode_path)
                .ok()
                .and_then(|s| s.trim().parse::<u32>().ok());
            Self::set_perm(node, 0o644);
            let _ = fs::write(node, value.trim_end());
            if let Some(mode) = original_mode {
                Self::set_perm(node, mode);
            }
        }

        let _ = fs::remove_dir_all(DIR);
    }

    fn get_session_baseline_value(node: &str) -> Option<String> {
        let index = CHARGING_SESSION_NODES.iter().position(|&n| n == node)?;
        let path = format!("/dev/lynx_charging_baseline/{}.value", index);
        fs::read_to_string(path).ok().map(|s| s.trim().to_string())
    }

    fn get_device_brand() -> (String, String) {
        let brand = std::process::Command::new("getprop")
            .arg("ro.product.brand")
            .output()
            .ok()
            .and_then(|o| String::from_utf8(o.stdout).ok())
            .unwrap_or_default()
            .trim()
            .to_uppercase();
        let mfg = std::process::Command::new("getprop")
            .arg("ro.product.manufacturer")
            .output()
            .ok()
            .and_then(|o| String::from_utf8(o.stdout).ok())
            .unwrap_or_default()
            .trim()
            .to_uppercase();
        (brand, mfg)
    }

    /// Checks whether the underlying physical hardware is a Qualcomm Snapdragon SoC.
    pub(crate) fn soc0_indicates_qualcomm(family: &str, machine: &str, vendor: &str) -> bool {
        let f = family.trim().to_lowercase();
        let m = machine.trim().to_lowercase();
        let v = vendor.trim().to_lowercase();
        if f.contains("mediatek") || f.contains("mtk") || v.contains("mediatek") {
            return false;
        }
        f.contains("snapdragon")
            || f.contains("qualcomm")
            || f.contains("qcom")
            || v.contains("qualcomm")
            || v.contains("qcom")
            || m.starts_with("sm")
            || m.starts_with("sdm")
            || m.starts_with("msm")
            || m.starts_with("apq")
            || m.starts_with("qcs")
    }

    pub fn is_qualcomm_soc() -> bool {
        static IS_QCOM: std::sync::OnceLock<bool> = std::sync::OnceLock::new();
        *IS_QCOM.get_or_init(|| {
            if Self::is_mediatek_soc() {
                return false;
            }
            if let Ok(raw) = fs::read("/sys/firmware/devicetree/base/compatible")
                .or_else(|_| fs::read("/proc/device-tree/compatible"))
            {
                let lower = String::from_utf8_lossy(&raw).to_lowercase();
                if lower.contains("qcom") || lower.contains("qualcomm") {
                    return true;
                }
            }
            let soc0_is_qcom = Path::new("/sys/devices/soc0").exists() && {
                let family = fs::read_to_string("/sys/devices/soc0/family").unwrap_or_default();
                let machine = fs::read_to_string("/sys/devices/soc0/machine").unwrap_or_default();
                let vendor = fs::read_to_string("/sys/devices/soc0/vendor").unwrap_or_default();
                Self::soc0_indicates_qualcomm(&family, &machine, &vendor)
            };
            Path::new("/sys/class/qcom-battery").exists()
                || Path::new("/sys/class/power_supply/bms").exists()
                || soc0_is_qcom
                || Path::new("/sys/class/kgsl").exists()
                || Path::new("/dev/kgsl-3d0").exists()
                || Path::new("/sys/bus/platform/drivers/qcom,qpnp-smb2").exists()
                || Path::new("/sys/bus/platform/drivers/pm8150b_charger").exists()
                || Path::new("/sys/bus/platform/drivers/pm660_charger").exists()
                || Path::new("/sys/bus/platform/drivers/qpnp-pdphy").exists()
        })
    }

    /// Checks whether the Qualcomm hardware has a physical direct Switched-Capacitor (SC) charge pump
    /// (such as SMB1390, SMB1396, or discrete charge pump master).
    /// Single-PMIC devices (like PM660 on Redmi Note 7) DO NOT have this hardware, and setting
    /// `direct_charging = 1` causes the primary buck converter to shut down, killing VBUS and halting charging.
    pub fn has_qcom_direct_charge_pump() -> bool {
        Path::new("/sys/class/power_supply/smb1390").exists()
            || Path::new("/sys/class/power_supply/smb1396").exists()
            || Path::new("/sys/class/power_supply/smb1398").exists()
            || Path::new("/sys/class/power_supply/charge_pump").exists()
            || Path::new("/sys/class/power_supply/charge_pump_master").exists()
            || Path::new("/sys/class/power_supply/cp_master").exists()
            || Path::new("/sys/class/power_supply/cp_standalone").exists()
            || Path::new("/sys/class/power_supply/ln8000").exists()
            || Path::new("/sys/class/power_supply/ln8410").exists()
            || Path::new("/sys/class/power_supply/sc8551").exists()
            || Path::new("/sys/class/power_supply/sc8541").exists()
            || Path::new("/sys/class/power_supply/bq25970").exists()
            || Path::new("/sys/class/power_supply/bq25980").exists()
            || Path::new("/sys/class/power_supply/pca9468").exists()
            || Path::new("/sys/class/power_supply/nu2105").exists()
            || Path::new("/sys/bus/i2c/drivers/smb1390").exists()
            || Path::new("/sys/bus/i2c/drivers/smb1398").exists()
            || Path::new("/sys/bus/i2c/drivers/ln8000").exists()
            || Path::new("/sys/bus/i2c/drivers/ln8410").exists()
            || Path::new("/sys/bus/i2c/drivers/sc8551").exists()
            || Path::new("/sys/bus/i2c/drivers/sc8541").exists()
            || Path::new("/sys/bus/i2c/drivers/bq25970").exists()
            || Path::new("/sys/bus/i2c/drivers/bq25980").exists()
            || Path::new("/sys/bus/i2c/drivers/pca9468").exists()
            || Path::new("/sys/bus/i2c/drivers/nu2105").exists()
            || Path::new("/sys/bus/platform/drivers/smb1390").exists()
            || Path::new("/sys/bus/platform/drivers/smb1396").exists()
            || Path::new("/sys/bus/platform/drivers/smb1398").exists()
    }

    /// Checks whether the underlying physical hardware is a MediaTek SoC.
    pub fn is_mediatek_soc() -> bool {
        static IS_MTK: std::sync::OnceLock<bool> = std::sync::OnceLock::new();
        *IS_MTK.get_or_init(|| {
            if let Ok(raw) = fs::read("/sys/firmware/devicetree/base/compatible")
                .or_else(|_| fs::read("/proc/device-tree/compatible"))
            {
                let lower = String::from_utf8_lossy(&raw).to_lowercase();
                if lower.contains("mediatek") || lower.contains("mtk") {
                    return true;
                }
            }
            if let Ok(family) = fs::read_to_string("/sys/devices/soc0/family") {
                let lower = family.trim().to_lowercase();
                if lower.contains("mediatek") || lower.contains("mtk") {
                    return true;
                }
            }
            Path::new("/sys/devices/platform/charger").exists()
                || Path::new("/sys/devices/platform/mt_charger").exists()
                || Path::new("/proc/ppm").exists()
                || Path::new("/proc/ged").exists()
                || Path::new("/dev/ged").exists()
                || Path::new("/dev/mali0").exists()
        })
    }

    /// Ground Truth Hardware Platform Detection (Immune to User-Space Props Spoofing).
    ///
    /// Spoofing modules (Game Unlocker, Play Integrity Fix, MagiskHide Props Config,
    /// GLTools, Device Faker) can alter product manufacturer/model properties, but
    /// cannot change the physical kernel drivers or DTB-derived sysfs nodes.
    ///
    /// Tier 1: Physical kernel driver nodes are authoritative.
    /// Tier 2: Product properties are used only when kernel evidence is inconclusive.
    ///
    /// Returns: (Platform, is_spoofed, spoof_details)
    pub fn detect_charging_platform() -> (ChargingHardwarePlatform, bool, String) {
        let (brand, mfg) = Self::get_device_brand();

        // 1. Tier 1: Ground Truth Hardware Nodes
        let has_tran_hw = Path::new("/sys/devices/platform/odm/odm:tran_battery").exists()
            || Path::new("/sys/devices/platform/tran_battery").exists()
            || Path::new("/sys/bus/i2c/drivers/rt9759").exists()
            || Path::new("/sys/devices/platform/charger/BN_TestMode").exists();

        let has_qcom_hw = Self::is_qualcomm_soc();

        let has_xiaomi_hw = Path::new("/sys/class/power_supply/battery/fastcharge_mode").exists()
            || Path::new("/sys/class/thermal/thermal_message").exists()
            || Path::new("/sys/class/power_supply/battery/turbo_power").exists()
            || Path::new("/sys/bus/i2c/drivers/ln8000").exists()
            || Path::new("/sys/bus/i2c/drivers/sc8551").exists();

        let has_oplus_hw = Path::new("/sys/class/power_supply/battery/vooc_charging").exists()
            || Path::new("/sys/class/oplus_chg").exists()
            || Path::new("/sys/class/power_supply/battery/fast_charge_user_type").exists();

        let has_samsung_hw = Path::new("/sys/class/power_supply/sec-battery").exists()
            || Path::new("/sys/class/sec/sec-battery").exists()
            || Path::new("/sys/class/power_supply/battery/afc_result").exists();

        let has_pixel_hw = Path::new("/sys/devices/platform/google,battery").exists()
            || Path::new("/sys/devices/platform/google,charger").exists()
            || Path::new("/sys/bus/i2c/drivers/max77759").exists();

        let platform = if has_tran_hw {
            ChargingHardwarePlatform::Transsion
        } else if has_qcom_hw {
            ChargingHardwarePlatform::QualcommGeneric
        } else if has_xiaomi_hw {
            ChargingHardwarePlatform::Xiaomi
        } else if has_oplus_hw {
            ChargingHardwarePlatform::Oplus
        } else if has_samsung_hw {
            ChargingHardwarePlatform::Samsung
        } else if has_pixel_hw {
            ChargingHardwarePlatform::GooglePixel
        } else {
            // Tier 2: System Properties Fallback
            if brand.contains("INFINIX") || brand.contains("TECNO") || brand.contains("ITEL")
                || mfg.contains("INFINIX") || mfg.contains("TECNO") || mfg.contains("TRANSSION")
            {
                ChargingHardwarePlatform::Transsion
            } else if brand.contains("XIAOMI") || brand.contains("REDMI") || brand.contains("POCO")
                || mfg.contains("XIAOMI")
            {
                ChargingHardwarePlatform::Xiaomi
            } else if brand.contains("OPPO") || brand.contains("REALME") || brand.contains("ONEPLUS")
                || mfg.contains("OPPO") || mfg.contains("REALME")
            {
                ChargingHardwarePlatform::Oplus
            } else if brand.contains("SAMSUNG") || mfg.contains("SAMSUNG") {
                ChargingHardwarePlatform::Samsung
            } else if brand.contains("GOOGLE") || mfg.contains("GOOGLE") {
                ChargingHardwarePlatform::GooglePixel
            } else if brand.contains("SONY") || mfg.contains("SONY") || brand.contains("MOTO") || mfg.contains("MOTOROLA") || brand.contains("ASUS") || mfg.contains("ASUS") {
                ChargingHardwarePlatform::QualcommGeneric
            } else {
                ChargingHardwarePlatform::GenericLinux
            }
        };

        // Detect if props are spoofed
        let mut is_spoofed = false;
        let mut spoof_details = String::new();

        let prop_is_xiaomi = brand.contains("XIAOMI") || brand.contains("REDMI") || brand.contains("POCO") || mfg.contains("XIAOMI");
        let prop_is_transsion = brand.contains("INFINIX") || brand.contains("TECNO") || brand.contains("ITEL") || mfg.contains("INFINIX") || mfg.contains("TECNO") || mfg.contains("TRANSSION");
        let prop_is_pixel = brand.contains("GOOGLE") || mfg.contains("GOOGLE");
        let prop_is_asus = brand.contains("ASUS") || mfg.contains("ASUS");
        let prop_is_sony = brand.contains("SONY") || mfg.contains("SONY");

        if platform == ChargingHardwarePlatform::Transsion && (prop_is_xiaomi || prop_is_pixel || prop_is_asus || prop_is_sony) {
            is_spoofed = true;
            spoof_details = format!("Props spoofed to {} / {}, verified physical hardware: Transsion (RT9759 / tran_battery)", mfg, brand);
        } else if platform == ChargingHardwarePlatform::Xiaomi && (prop_is_transsion || prop_is_pixel || prop_is_asus || prop_is_sony) {
            is_spoofed = true;
            spoof_details = format!("Props spoofed to {} / {}, verified physical hardware: Xiaomi (mi_pump / turbo_power)", mfg, brand);
        } else if platform == ChargingHardwarePlatform::QualcommGeneric && (prop_is_transsion || prop_is_xiaomi) {
            is_spoofed = true;
            spoof_details = format!("Props spoofed to {} / {}, verified physical hardware: Qualcomm Snapdragon (PMIC BMS)", mfg, brand);
        } else if platform != ChargingHardwarePlatform::Transsion && prop_is_transsion {
            is_spoofed = true;
            spoof_details = format!("Props spoofed to Transsion, verified physical hardware: {}", platform.as_str());
        }

        (platform, is_spoofed, spoof_details)
    }

    /// Periodic tick called inside `DaemonRunner::run()` every cycle.
    fn publish_global_charging_mode(mode_id: u8) {
        if LAST_PUBLISHED_CHG_MODE.load(Ordering::Relaxed) == mode_id {
            return;
        }
        let val = mode_id.to_string();
        let fb_val = if Self::read_node(LYNX_KERNEL_FULL_BYPASS_NODE)
            .map(|s| s.trim() == "1")
            .unwrap_or(true)
        {
            "1"
        } else {
            "0"
        };
        let lim_val = Self::read_node(LYNX_KERNEL_CHARGE_LIMIT_NODE)
            .and_then(|s| s.trim().parse::<u32>().ok())
            .filter(|&v| v >= 500 && v <= 3500);
        std::thread::spawn(move || {
            let ok = std::process::Command::new("/system/bin/settings")
                .args(["put", "global", "infinix_charging_mode", &val])
                .stdin(std::process::Stdio::null())
                .stdout(std::process::Stdio::null())
                .stderr(std::process::Stdio::null())
                .status()
                .map(|s| s.success())
                .unwrap_or(false);
            if ok {
                LAST_PUBLISHED_CHG_MODE.store(mode_id, Ordering::Relaxed);
            }
            let _ = std::process::Command::new("/system/bin/settings")
                .args(["put", "global", "infinix_full_bypass", fb_val])
                .stdin(std::process::Stdio::null())
                .stdout(std::process::Stdio::null())
                .stderr(std::process::Stdio::null())
                .status();
            if let Some(lim) = lim_val {
                let _ = std::process::Command::new("/system/bin/settings")
                    .args(["put", "global", "infinix_charge_limit_ma", &lim.to_string()])
                    .stdin(std::process::Stdio::null())
                    .stdout(std::process::Stdio::null())
                    .stderr(std::process::Stdio::null())
                    .status();
            }
        });
    }

    pub(crate) fn is_smart_limit_bypass_state(raw_state: Option<&str>) -> bool {
        raw_state
            .map(|s| s.contains("state=bypass_limit"))
            .unwrap_or(false)
    }

    fn sync_external_full_bypass_only() {
        let fb_ts_raw = match std::process::Command::new("/system/bin/settings")
            .args(["get", "global", "infinix_full_bypass_sync_ts"])
            .output()
        {
            Ok(out) => String::from_utf8_lossy(&out.stdout).trim().to_string(),
            Err(_) => return,
        };
        let fb_ts = match fb_ts_raw.parse::<u64>() {
            Ok(v) if v > 0 => v,
            _ => {
                EXTERNAL_FB_SYNC_INIT.store(true, Ordering::Relaxed);
                return;
            }
        };
        if !EXTERNAL_FB_SYNC_INIT.swap(true, Ordering::AcqRel) {
            LAST_EXTERNAL_FB_SYNC_TS.store(fb_ts, Ordering::Relaxed);
            return;
        }
        if fb_ts <= LAST_EXTERNAL_FB_SYNC_TS.load(Ordering::Relaxed) {
            return;
        }
        LAST_EXTERNAL_FB_SYNC_TS.store(fb_ts, Ordering::Relaxed);
        if let Some(fb) = std::process::Command::new("/system/bin/settings")
            .args(["get", "global", "infinix_full_bypass"])
            .output()
            .ok()
            .and_then(|o| String::from_utf8_lossy(&o.stdout).trim().parse::<u8>().ok())
        {
            let enabled = fb == 1;
            let _ = ConfigStore::set(
                "charging.auto_cut_enabled",
                if enabled { "true" } else { "false" },
                "bool",
            );
            Self::write_node(LYNX_KERNEL_FULL_BYPASS_NODE, if enabled { "1" } else { "0" });
        }
    }

    /// Zero-fork gate: skip spawning `/system/bin/settings` when `settings_global.xml`'s
    /// modification timestamp is unchanged. Falls back to a 10s interval when unreadable.
    pub(crate) fn settings_global_changed_or_fallback(
        xml_path: &Path,
        initialized: bool,
        last_mtime_ns: &AtomicU64,
        now_sec: u64,
        last_fallback_sec: &AtomicU64,
    ) -> bool {
        let mtime_ns = fs::metadata(xml_path)
            .ok()
            .and_then(|m| m.modified().ok())
            .and_then(|t| t.duration_since(UNIX_EPOCH).ok())
            .map(|d| d.as_nanos() as u64)
            .unwrap_or(0);
        if mtime_ns > 0 {
            let prev = last_mtime_ns.load(Ordering::Relaxed);
            if initialized && prev == mtime_ns {
                return false;
            }
            last_mtime_ns.store(mtime_ns, Ordering::Relaxed);
            return true;
        }
        let last_fb = last_fallback_sec.load(Ordering::Relaxed);
        if initialized && last_fb > 0 && now_sec.saturating_sub(last_fb) < 10 {
            return false;
        }
        last_fallback_sec.store(now_sec, Ordering::Relaxed);
        true
    }

    fn sync_external_charging_request() -> bool {
        let now_sec = SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_secs()).unwrap_or(0);
        let last_poll = LAST_EXTERNAL_CHG_POLL_EPOCH.load(Ordering::Relaxed);
        if now_sec.saturating_sub(last_poll) < 2 {
            return false;
        }
        LAST_EXTERNAL_CHG_POLL_EPOCH.store(now_sec, Ordering::Relaxed);

        let xml_path = Path::new("/data/system/users/0/settings_global.xml");
        let initialized = EXTERNAL_CHG_SYNC_INIT.load(Ordering::Relaxed);
        if !Self::settings_global_changed_or_fallback(
            xml_path,
            initialized,
            &LAST_SETTINGS_GLOBAL_MTIME_NS,
            now_sec,
            &LAST_SETTINGS_GLOBAL_FALLBACK_EPOCH,
        ) {
            return false;
        }

        Self::sync_external_full_bypass_only();

        let ts_raw = match std::process::Command::new("/system/bin/settings")
            .args(["get", "global", "infinix_charging_sync_ts"])
            .output()
        {
            Ok(out) => String::from_utf8_lossy(&out.stdout).trim().to_string(),
            Err(_) => return false,
        };
        let ts = match ts_raw.parse::<u64>() {
            Ok(v) if v > 0 => v,
            _ => {
                EXTERNAL_CHG_SYNC_INIT.store(true, Ordering::Relaxed);
                return false;
            }
        };
        if !EXTERNAL_CHG_SYNC_INIT.swap(true, Ordering::AcqRel) {
            let persisted = fs::read_to_string(LAST_EXT_CHG_TS_PATH)
                .ok()
                .and_then(|s| s.trim().parse::<u64>().ok())
                .unwrap_or(0);
            LAST_EXTERNAL_CHG_SYNC_TS.store(persisted, Ordering::Relaxed);
            if ts <= persisted {
                return false;
            }
        }
        if ts <= LAST_EXTERNAL_CHG_SYNC_TS.load(Ordering::Relaxed) {
            return false;
        }
        LAST_EXTERNAL_CHG_SYNC_TS.store(ts, Ordering::Relaxed);
        let _ = fs::write(LAST_EXT_CHG_TS_PATH, ts.to_string());
        // Clear any active gaming guard so user's explicit choice from Charging Anim / InfinixParts takes effect immediately!
        Self::clear_game_guard_markers(false);
        MANUAL_MODE_OVERRIDE_UNTIL.store(now_sec.saturating_add(180), Ordering::Relaxed);

        let mode_id = std::process::Command::new("/system/bin/settings")
            .args(["get", "global", "infinix_charging_mode"])
            .output()
            .ok()
            .and_then(|o| String::from_utf8_lossy(&o.stdout).trim().parse::<u8>().ok())
            .unwrap_or(0);
        let limit_ma = std::process::Command::new("/system/bin/settings")
            .args(["get", "global", "infinix_charge_limit_ma"])
            .output()
            .ok()
            .and_then(|o| String::from_utf8_lossy(&o.stdout).trim().parse::<u32>().ok())
            .unwrap_or(1500);
        let full_bypass = std::process::Command::new("/system/bin/settings")
            .args(["get", "global", "infinix_full_bypass"])
            .output()
            .ok()
            .and_then(|o| String::from_utf8_lossy(&o.stdout).trim().parse::<u8>().ok());

        if let Some(fb) = full_bypass {
            let enabled = fb == 1;
            let _ = ConfigStore::set(
                "charging.auto_cut_enabled",
                if enabled { "true" } else { "false" },
                "bool",
            );
            Self::write_node(LYNX_KERNEL_FULL_BYPASS_NODE, if enabled { "1" } else { "0" });
        }

        LAST_PUBLISHED_CHG_MODE.store(mode_id, Ordering::Relaxed);
        match mode_id {
            1 => {
                let lim = limit_ma.clamp(500, 3500);
                let _ = ConfigStore::set_batch(&[
                    ("charging.charging_mode".to_string(), "cool".to_string(), Some("str".to_string())),
                    ("charging.bypass_enabled".to_string(), "false".to_string(), Some("bool".to_string())),
                    ("charging.extreme_charging_enabled".to_string(), "false".to_string(), Some("bool".to_string())),
                    ("charging.limit_current_ma".to_string(), lim.to_string(), Some("val".to_string())),
                    ("charging.is_unconstrained_max_hw".to_string(), "false".to_string(), Some("bool".to_string())),
                ]);
                if Self::is_hardware_plugged() {
                    Self::apply_cool_mode(lim);
                }
            }
            2 => {
                let _ = ConfigStore::set_batch(&[
                    ("charging.charging_mode".to_string(), "hyper".to_string(), Some("str".to_string())),
                    ("charging.bypass_enabled".to_string(), "false".to_string(), Some("bool".to_string())),
                    ("charging.extreme_charging_enabled".to_string(), "true".to_string(), Some("bool".to_string())),
                    ("charging.limit_current_ma".to_string(), "12000".to_string(), Some("val".to_string())),
                    ("charging.is_unconstrained_max_hw".to_string(), "true".to_string(), Some("bool".to_string())),
                ]);
                if Self::is_hardware_plugged() {
                    Self::apply_hyper_mode();
                } else {
                    Self::write_node(LYNX_KERNEL_HYPER_CHARGE_NODE, "1");
                }
            }
            3 => {
                let _ = ConfigStore::set_batch(&[
                    ("charging.charging_mode".to_string(), "bypass".to_string(), Some("str".to_string())),
                    ("charging.bypass_enabled".to_string(), "true".to_string(), Some("bool".to_string())),
                    ("charging.extreme_charging_enabled".to_string(), "false".to_string(), Some("bool".to_string())),
                ]);
                if Self::is_hardware_plugged() {
                    Self::apply_bypass_charging();
                }
            }
            _ => {
                let _ = ConfigStore::set_batch(&[
                    ("charging.charging_mode".to_string(), "standard".to_string(), Some("str".to_string())),
                    ("charging.bypass_enabled".to_string(), "false".to_string(), Some("bool".to_string())),
                    ("charging.extreme_charging_enabled".to_string(), "false".to_string(), Some("bool".to_string())),
                    ("charging.limit_current_ma".to_string(), "2000".to_string(), Some("val".to_string())),
                    ("charging.is_unconstrained_max_hw".to_string(), "false".to_string(), Some("bool".to_string())),
                ]);
                if Self::is_hardware_plugged() {
                    Self::apply_standard_mode();
                } else {
                    Self::write_node(LYNX_KERNEL_HYPER_CHARGE_NODE, "0");
                    Self::write_node(LYNX_KERNEL_CHARGE_LIMIT_NODE, "0");
                }
            }
        }
        true
    }

    pub fn tick() {
        static LAST_STEADY_TICK_EPOCH: AtomicU64 = AtomicU64::new(0);
        static LAST_TICK_GAME_CTX: AtomicBool = AtomicBool::new(false);

        let mut trigger_fired = false;
        if Path::new(CHARGING_REAPPLY_TRIGGER_PATH).exists() {
            let _ = fs::remove_file(CHARGING_REAPPLY_TRIGGER_PATH);
            Self::apply_from_config();
            trigger_fired = true;
        }
        let ext_changed = Self::sync_external_charging_request();
        let is_plugged = Self::is_hardware_plugged();
        let was_plugged = WAS_PLUGGED_STATE.swap(is_plugged, Ordering::AcqRel);

        if !is_plugged {
            LAST_STEADY_TICK_EPOCH.store(0, Ordering::Relaxed);
            Self::handle_disconnect();
            return;
        }

        let now_sec = SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_secs()).unwrap_or(0);
        if !was_plugged {
            LAST_STEADY_TICK_EPOCH.store(0, Ordering::Relaxed);
            Self::handle_connect(now_sec);
        }

        let plugged_at = PLUGGED_AT_EPOCH.load(Ordering::Relaxed);
        let plugged_elapsed = now_sec.saturating_sub(plugged_at);

        let game_ctx_now = GAME_CHARGING_CONTEXT.load(Ordering::Acquire);
        let prev_game_ctx = LAST_TICK_GAME_CTX.swap(game_ctx_now, Ordering::Relaxed);
        if was_plugged
            && plugged_elapsed >= 10
            && !trigger_fired
            && !ext_changed
            && game_ctx_now == prev_game_ctx
        {
            let last_steady = LAST_STEADY_TICK_EPOCH.load(Ordering::Relaxed);
            if last_steady > 0 && now_sec.saturating_sub(last_steady) < 3 {
                return;
            }
        }
        LAST_STEADY_TICK_EPOCH.store(now_sec, Ordering::Relaxed);

        let is_qcom_single = Self::is_qualcomm_soc() && !Self::has_qcom_direct_charge_pump();
        let is_pc_cold = Self::is_laptop_port();
        let is_pd_cold = Self::is_usb_pd_active();
        let adpv_cold = Self::read_i64(&format!("{}/voltage_now", USB_DIR))
            .or_else(|| Self::read_i64(&format!("{}/charger_voltage", BATT_DIR)))
            .or_else(|| Self::read_i64(&format!("{}/voltage_now", MAIN_DIR)))
            .unwrap_or(0);
        let adpv_cold_mv = if adpv_cold > 100_000 { adpv_cold / 1000 } else { adpv_cold };
        let cur_cap_cold = Self::read_i64(&format!("{}/capacity", BATT_DIR)).unwrap_or(50) as u32;
        let real_type_cold = Self::read_node(&format!("{}/real_type", USB_DIR)).unwrap_or_default();
        let hold_coldplug = Self::should_hold_qcom_coldplug_soft_ramp(
            is_qcom_single,
            plugged_elapsed,
            adpv_cold_mv,
            is_pd_cold,
            is_pc_cold,
            cur_cap_cold,
            &real_type_cold,
        );

        let cfg = ConfigStore::load_charging_config();
        let is_hyper = cfg.charging_mode == "hyper" || cfg.extreme_charging_enabled;
        let cur_cap = Self::read_i64(&format!("{}/capacity", BATT_DIR)).unwrap_or(50) as u32;
        let real_dc_tick = Self::read_real_battery_temp_dc();
        let cur_hour_tick = Self::get_local_hour();
        let is_night_tick = cfg.night_sleep_guard_enabled && (cur_hour_tick >= 23 || cur_hour_tick < 6);
        let is_thermal_taper_tick = Path::new("/dev/lynx_charging_guard").exists()
            || Path::new("/dev/lynx_thermal_taper").exists()
            || (cfg.emergency_temp_guard_enabled
                && real_dc_tick
                    >= Self::thermal_guard_threshold_dc(
                        cfg.temp_cutoff_c,
                        is_hyper,
                        Self::has_native_kernel_hyper_thermal(),
                    ));
        let is_cold_guard_tick = !is_hyper && real_dc_tick > 0 && real_dc_tick < 150;
        let is_game_tick = GAME_CHARGING_CONTEXT.load(Ordering::Acquire)
            || GAME_GUARD_LAYER.load(Ordering::Relaxed) != 0;
        let is_auto_cut_tick = cfg.auto_cut_enabled && cur_cap >= cfg.max_battery_percent.max(0) as u32;
        let is_regulated_mode_tick = cfg.charging_mode == "cool"
            || cfg.charging_mode == "custom"
            || is_night_tick
            || is_thermal_taper_tick
            || is_cold_guard_tick
            || is_game_tick
            || is_auto_cut_tick;

        // Stage 2: Automated Zero-Touch Uncap Post Cold-Plug Negotiation
        // Hold 1.5A only during 0-2s initial APSD (or up to 4s for active HVDCP at 4.7-6.0V)
        // so `hvdcp_opti` passes `S_OPTI_DP_PULSE` cleanly, then uncap ONLY when no user/thermal guard is active.
        if !hold_coldplug
            && plugged_elapsed >= 2
            && !is_regulated_mode_tick
            && !cfg.bypass_enabled
            && !(cfg.smart_tapering_enabled && !is_hyper && cur_cap >= 80)
            && !Path::new("/dev/lynx_cold_plug_kicked").exists()
        {
            let _ = fs::write("/dev/lynx_cold_plug_kicked", "1");
            if Self::is_qualcomm_soc() && !is_pc_cold {
                let ceiling_ua_val = Self::probe_silicon_charge_ceiling_ua();
                let ceiling_ua = ceiling_ua_val.to_string();
                let ceiling_ma_str = (ceiling_ua_val / 1000).to_string();
                let usb_cap_ua = if !is_qcom_single {
                    "6000000".to_string()
                } else {
                    Self::probe_silicon_usb_current_max_ua().to_string()
                };
                for node in &[
                    format!("{}/constant_charge_current_max", BATT_DIR),
                    format!("{}/constant_charge_current", BATT_DIR),
                ] {
                    if Path::new(node).exists() {
                        Self::set_perm(node, 0o644);
                        Self::write_node(node, &ceiling_ua);
                    }
                }
                for node in &[
                    format!("{}/current_max", USB_DIR),
                    format!("{}/current_max", MAIN_DIR),
                    format!("{}/input_current_limit", BATT_DIR),
                ] {
                    if Path::new(node).exists() {
                        Self::set_perm(node, 0o644);
                        Self::write_node(node, &usb_cap_ua);
                    }
                }
                Self::write_node(&format!("{}/restrict_cur", QC_DIR), &ceiling_ma_str);
                Self::write_node(&format!("{}/restricted_charging", QC_DIR), "0");
                Self::write_node(&format!("{}/restricted_charging", BATT_DIR), "0");
                Self::write_node(&format!("{}/system_temp_level", QC_DIR), "0");
                Self::write_node(&format!("{}/system_temp_level", BATT_DIR), "0");
                Self::write_node(&format!("{}/thermal_input_current_limit", BATT_DIR), "-1");
                let high_target_pct = cfg.high_current_target_percent.clamp(50, 100) as u32;
        if is_hyper && high_target_pct < 100 && cur_cap >= high_target_pct {
            let volt_raw_h = Self::read_i64(&format!("{}/voltage_now", BATT_DIR)).unwrap_or(0);
            let v_clean_mv_h = if volt_raw_h.abs() >= 10_000 { volt_raw_h.abs() / 1000 } else { volt_raw_h.abs() } as u32;
            let mode_ceiling_ma = Self::probe_hardware_ceiling_ma();
            let (state_tag, target_ma) = Self::determine_standard_taper_state(cur_cap, v_clean_mv_h, mode_ceiling_ma);
            let _ = fs::remove_file("/dev/lynx_extreme_charging");
            let _ = fs::write("/dev/lynx_charging_state", format!("state={} cap={} target={}\n", state_tag, cur_cap, high_target_pct));
            let marker = Self::read_node("/dev/lynx_standard_charging").unwrap_or_default();
            if marker.trim() != format!("regulated-{}", target_ma) {
                Self::apply_regulated_charging(target_ma);
            }
            return;
        }

        if is_hyper {
                    Self::write_node(&format!("{}/step_charging_enabled", BATT_DIR), "0");
                    Self::write_node(&format!("{}/sw_jeita_enabled", BATT_DIR), "0");
                }
                Self::write_node(&format!("{}/allow_hvdcp3", USB_DIR), "1");
                Self::write_node(&format!("{}/hvdcp_opti_allowed", USB_DIR), "1");
                Self::write_node("/sys/class/power_supply/allow_hvdcp3", "1");
                Self::clear_charge_control_limit(&format!("{}/charge_control_limit", BATT_DIR), &ceiling_ua);
            }
        }

        let reconnect_already_done = Path::new("/dev/lynx_soft_reconnect_done").exists();
        let is_pd_active = is_pd_cold;

        let is_game_guard_active = GAME_GUARD_LAYER.load(Ordering::Relaxed) != 0
            || GAME_CHARGING_CONTEXT.load(Ordering::Relaxed);
        let is_fast_mode = is_hyper || cfg.charging_mode == "custom";
        if is_fast_mode && !is_game_guard_active && !reconnect_already_done && cur_cap < 90 && !Self::is_laptop_port() && !is_pd_active {
            let adpv = Self::read_i64(&format!("{}/ADC_Charger_Voltage", MTK_DIR))
                .or_else(|| Self::read_i64("/sys/devices/platform/odm/odm:tran_battery/Pump_Express_VCharger"))
                .or_else(|| Self::read_i64(&format!("{}/voltage_now", USB_DIR)))
                .or_else(|| Self::read_i64(&format!("{}/charger_voltage", BATT_DIR)))
                .or_else(|| Self::read_i64(&format!("{}/voltage_now", MAIN_DIR)))
                .unwrap_or(0);
            let adpv_clean = if adpv > 100_000 { adpv / 1000 } else { adpv };

            let cur_usb = Self::read_i64(&format!("{}/current_max", USB_DIR)).unwrap_or(2000000);
            let cur_fcc = Self::read_i64(&format!("{}/constant_charge_current_max", BATT_DIR)).unwrap_or(2000000);
            let cur_now_raw = Self::read_i64(&format!("{}/current_now", BATT_DIR)).unwrap_or(0).abs();
            let cur_now_ma = if cur_now_raw > 10000 { cur_now_raw / 1000 } else { cur_now_raw };

            // Stalled check: Only consider stalled if voltage is present (> 3500 mV)
            // but charging is virtually stopped / choked (< 400 mA) AND PMIC registers are choked (< 1000 mA).
            // A current of 1500–2200 mA on standard 5V USB is healthy, normal charging!
            let is_stalled_5v = adpv_clean > 3500 && cur_now_ma < 400
                && (cur_usb <= 1000000 && cur_fcc <= 1000000);

            if is_stalled_5v {
                let marker_path = "/dev/lynx_stalled_5v_count";
                let count = Self::read_i64(marker_path).unwrap_or(0);
                if count >= 3 {
                    let _ = fs::remove_file(marker_path);
                    let _ = fs::write("/dev/lynx_soft_reconnect_done", "1");
                    Self::uncap_usb_pd_protocol(12000);
                    Self::trigger_charger_soft_reconnect();
                } else {
                    let _ = fs::write(marker_path, (count + 1).to_string());
                }
            } else {
                let _ = fs::remove_file("/dev/lynx_stalled_5v_count");
            }
        } else {
            let _ = fs::remove_file("/dev/lynx_stalled_5v_count");
        }

        // Qualcomm Autonomous Anti-Throttle & Guarded AICL Recovery:
        // After cold-plug settle (>= 10s), smoothly un-choke throttled sysfs voters without spamming
        // `rerun_aicl = 1` every 60s or kicking AICL when VBUS has already sagged < 4.6V under load.
        let is_bypass_mode = cfg.bypass_enabled || Path::new("/dev/lynx_bypass_active").exists();
        let is_regulated_low = is_regulated_mode_tick
            || (cfg.smart_tapering_enabled && !is_hyper && cur_cap >= 80);
        let _ = fs::remove_file("/dev/lynx_qcom_apsd_wait_count");
        if Self::is_qualcomm_soc()
            && !Self::is_laptop_port()
            && !is_pd_active
            && !is_bypass_mode
            && !is_regulated_low
            && !is_game_guard_active
            && plugged_elapsed >= 10
        {
            let cur_usb = Self::read_i64(&format!("{}/current_max", USB_DIR)).unwrap_or(2000000);
            let cur_fcc = Self::read_i64(&format!("{}/constant_charge_current_max", BATT_DIR)).unwrap_or(2000000);
            let cur_now_raw = Self::read_i64(&format!("{}/current_now", BATT_DIR)).unwrap_or(0).abs();
            let cur_now_ma = if cur_now_raw > 10_000 { cur_now_raw / 1000 } else { cur_now_raw };
            let adpv = Self::read_i64(&format!("{}/voltage_now", USB_DIR))
                .or_else(|| Self::read_i64(&format!("{}/charger_voltage", BATT_DIR)))
                .or_else(|| Self::read_i64(&format!("{}/voltage_now", MAIN_DIR)))
                .unwrap_or(0);
            let adpv_clean = if adpv > 100_000 { adpv / 1000 } else { adpv };
            let is_high_voltage = adpv_clean >= 6500;

            let has_cp = Self::has_qcom_direct_charge_pump();
            let volt_raw = Self::read_i64(&format!("{}/voltage_now", BATT_DIR)).unwrap_or(0);
            let v_clean_mv = if volt_raw.abs() >= 10_000 { volt_raw.abs() / 1000 } else { volt_raw.abs() } as u32;
            let base_ceiling_ma = if has_cp { 6000 } else { (Self::probe_silicon_charge_ceiling_ua() / 1000) as u32 };
            let adaptive_ma = Self::calculate_adaptive_charge_current_ma(base_ceiling_ma, cur_cap, v_clean_mv, true, has_cp);
            let adaptive_ua = (adaptive_ma as u64) * 1000;
            let target_limit_str = adaptive_ua.to_string();
            let usb_cap_ua = if has_cp {
                6_000_000i64
            } else {
                Self::probe_silicon_usb_current_max_ua() as i64
            };
            let usb_cap_str = usb_cap_ua.to_string();
            let main_cap_str = if has_cp { &target_limit_str } else { &usb_cap_str };
            let target_ma_str = adaptive_ma.to_string();
            let now_ts = SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_secs()).unwrap_or(0);

            let last_kick = Self::read_i64("/dev/lynx_last_aicl_kick").unwrap_or(0).max(0) as u64;
            let kick_attempts = Self::read_i64("/dev/lynx_qcom_aicl_attempts").unwrap_or(0);
            let qcom_needs_aicl_kick = Self::should_trigger_qcom_aicl_kick(
                cur_cap,
                cur_now_ma,
                cur_usb,
                adpv_clean,
                plugged_elapsed,
                now_ts.saturating_sub(last_kick),
                kick_attempts,
            );
            let is_choked_register = cur_fcc > 0 && cur_fcc < (adaptive_ua as i64 - 200_000);
            let is_choked_usb = !is_high_voltage && (adpv_clean == 0 || adpv_clean >= 4600) && cur_usb > 0 && cur_usb < 1_500_000;
            let qcom_stalled = qcom_needs_aicl_kick || (cur_cap < 95 && (is_choked_register || is_choked_usb));

            if qcom_stalled {
                let marker_path = "/dev/lynx_qcom_stalled_count";
                let count = Self::read_i64(marker_path).unwrap_or(0);
                if count >= 2 {
                    let _ = fs::remove_file(marker_path);

                    if qcom_needs_aicl_kick {
                        let _ = fs::write("/dev/lynx_last_aicl_kick", now_ts.to_string());
                        let _ = fs::write("/dev/lynx_qcom_aicl_attempts", (kick_attempts + 1).to_string());
                        for rerun in &[
                            format!("{}/rerun_aicl", USB_DIR),
                            format!("{}/rerun_aicl", BATT_DIR),
                            format!("{}/rerun_aicl", MAIN_DIR),
                        ] {
                            if Path::new(rerun).exists() {
                                Self::set_perm(rerun, 0o644);
                                Self::write_node(rerun, "1");
                            }
                        }
                    }

                    for node in &[
                        format!("{}/constant_charge_current_max", BATT_DIR),
                        format!("{}/constant_charge_current", BATT_DIR),
                    ] {
                        if Path::new(node).exists() {
                            Self::set_perm(node, 0o644);
                            Self::write_node(node, &target_limit_str);
                        }
                    }
                    Self::write_node(&format!("{}/current_max", MAIN_DIR), main_cap_str);
                    if !is_high_voltage {
                        for node in &[
                            format!("{}/current_max", USB_DIR),
                            format!("{}/input_current_limit", BATT_DIR),
                        ] {
                            if Path::new(node).exists() {
                                Self::set_perm(node, 0o644);
                                Self::write_node(node, &usb_cap_str);
                            }
                        }
                    }
                    let direct_val = if has_cp { "1" } else { "0" };
                    Self::write_node(&format!("{}/direct_charging", QC_DIR), direct_val);
                    Self::write_node(&format!("{}/restricted_charging", QC_DIR), "0");
                    Self::write_node(&format!("{}/restricted_charging", BATT_DIR), "0");
                    Self::write_node(&format!("{}/restrict_cur", QC_DIR), &target_ma_str);
                    Self::write_node(&format!("{}/system_temp_level", QC_DIR), "0");
                    Self::write_node(&format!("{}/system_temp_level", BATT_DIR), "0");
                    Self::write_node(&format!("{}/temp_state", BATT_DIR), "0");
                    Self::write_node(&format!("{}/thermal_input_current_limit", BATT_DIR), "-1");
                    let high_target_pct = cfg.high_current_target_percent.clamp(50, 100) as u32;
        if is_hyper && high_target_pct < 100 && cur_cap >= high_target_pct {
            let volt_raw_h = Self::read_i64(&format!("{}/voltage_now", BATT_DIR)).unwrap_or(0);
            let v_clean_mv_h = if volt_raw_h.abs() >= 10_000 { volt_raw_h.abs() / 1000 } else { volt_raw_h.abs() } as u32;
            let mode_ceiling_ma = Self::probe_hardware_ceiling_ma();
            let (state_tag, target_ma) = Self::determine_standard_taper_state(cur_cap, v_clean_mv_h, mode_ceiling_ma);
            let _ = fs::remove_file("/dev/lynx_extreme_charging");
            let _ = fs::write("/dev/lynx_charging_state", format!("state={} cap={} target={}\n", state_tag, cur_cap, high_target_pct));
            let marker = Self::read_node("/dev/lynx_standard_charging").unwrap_or_default();
            if marker.trim() != format!("regulated-{}", target_ma) {
                Self::apply_regulated_charging(target_ma);
            }
            return;
        }

        if is_hyper {
                        Self::write_node(&format!("{}/step_charging_enabled", BATT_DIR), "0");
                        Self::write_node(&format!("{}/sw_jeita_enabled", BATT_DIR), "0");
                    }
                    Self::write_node(&format!("{}/allow_hvdcp3", USB_DIR), "1");
                    Self::write_node("/sys/class/power_supply/allow_hvdcp3", "1");
                    Self::write_node(&format!("{}/hvdcp_opti_allowed", USB_DIR), "1");
                    Self::clear_charge_control_limit(&format!("{}/charge_control_limit", BATT_DIR), &target_limit_str);
                    Self::write_node("/sys/class/thermal/thermal_message/boost", "1");
                    Self::write_node("/sys/class/thermal/thermal_message/sconfig", "0");
                    Self::write_node("/sys/class/thermal/thermal_message/temp_state", "0");
                    Self::neutralise_battery_cooling_devices();
                } else {
                    let _ = fs::write(marker_path, (count + 1).to_string());
                }
            } else {
                let _ = fs::remove_file("/dev/lynx_qcom_stalled_count");
            }
        }

        Self::enforce_live_charging_invariants();
        Self::apply_from_config();
    }

    /// Generates the complete JSON telemetry output in < 1.5 ms with zero subprocess forks.
    pub fn status_json() -> String {
        let cfg = ConfigStore::load_charging_config();
        let cap = Self::read_i64(&format!("{}/capacity", BATT_DIR)).unwrap_or(0);
        let stat = Self::read_node(&format!("{}/status", BATT_DIR)).unwrap_or_else(|| "Unknown".to_string());
        let hlth = Self::read_node(&format!("{}/health", BATT_DIR)).unwrap_or_else(|| "Good".to_string());
        let temp_raw = Self::read_i64(&format!("{}/temp", BATT_DIR)).unwrap_or(280);
        let volt_raw = Self::read_i64(&format!("{}/voltage_now", BATT_DIR)).unwrap_or(0);
        let cur_raw = Self::read_i64(&format!("{}/current_now", BATT_DIR)).unwrap_or(0);

        // Adapter Voltage (mV)
        let mut adpv = Self::read_i64(&format!("{}/ADC_Charger_Voltage", MTK_DIR))
            .or_else(|| Self::read_i64("/sys/devices/platform/odm/odm:tran_battery/Pump_Express_VCharger"))
            .or_else(|| Self::read_i64(&format!("{}/voltage_now", USB_DIR)))
            .or_else(|| Self::read_i64(&format!("{}/charger_voltage", BATT_DIR)))
            .or_else(|| Self::read_i64(&format!("{}/voltage_now", MAIN_DIR)))
            .unwrap_or(0);
        if adpv > 100_000 {
            adpv /= 1000;
        }
        if adpv < 1000 {
            adpv = 0;
        }

        // Adapter Current (mA)
        let mut ibus_val = Self::read_i64("/sys/devices/platform/odm/odm:tran_battery/Pump_Express_ICharger")
            .map(|v| if v > 10 && v < 1000 { v * 10 } else { v })
            .or_else(|| Self::read_first_i2c_node("/sys/bus/i2c/drivers/rt9759", "Ibus"))
            .or_else(|| Self::read_i64(&format!("{}/current_now", USB_DIR)))
            .or_else(|| Self::read_i64(&format!("{}/input_current_now", USB_DIR)))
            .or_else(|| Self::read_i64(&format!("{}/current_now", MAIN_DIR)))
            .unwrap_or(0);
        if ibus_val > 4_000_000_000 {
            ibus_val = (ibus_val as u32 as i32) as i64;
        }
        if ibus_val > 10_000 {
            ibus_val /= 1000;
        }
        if ibus_val < 0 || adpv == 0 {
            ibus_val = 0;
        }

        let chgtyp = Self::read_node(&format!("{}/Charger_Type", MTK_DIR))
            .or_else(|| Self::read_node(&format!("{}/type", USB_DIR)))
            .unwrap_or_default();

        let rfc_val = Self::read_first_i2c_node("/sys/bus/i2c/drivers/rt9759", "rfc_dcp_ta")
            .unwrap_or(0);
        let kernel_rfc_auth = Self::read_node("/proc/lynx/status")
            .map(|s| s.lines().any(|line| line.contains("Transsion RFC Fast TA") && line.trim_end().ends_with(": 1")))
            .unwrap_or(false);
        let rfc_auth = rfc_val == 1 || kernel_rfc_auth;

        let real_dc = Self::read_real_battery_temp_dc();

        let v_clean = if volt_raw.abs() >= 10_000 { volt_raw / 1000 } else { volt_raw };
        let dual_mult = cfg.dual_cell_multiplier.clamp(1, 2);
        let pack_voltage_mv = if dual_mult == 2 && (2500..=5000).contains(&v_clean) {
            v_clean * 2
        } else {
            v_clean
        };
        let mut c_clean = Self::raw_current_to_ma(cur_raw, volt_raw);
        if stat == "Charging" && c_clean < 0 {
            c_clean = c_clean.abs();
        }
        let estimated_watt = if pack_voltage_mv > 0 && c_clean != 0 {
            (pack_voltage_mv.abs() as f64 * c_clean.abs() as f64) / 1_000_000.0
        } else {
            0.0
        };

        let is_chg = c_clean > 50 || stat == "Charging" || (stat == "Full" && adpv >= 4500);

        let topology = Self::scan_charging_hardware_chips();
        let dynamic_nodes = Self::crawl_dynamic_power_supply_nodes();
        let dynamic_nodes_count = dynamic_nodes.len();

        let (platform, is_spoofed, spoof_details) = Self::detect_charging_platform();
        let is_transsion = platform == ChargingHardwarePlatform::Transsion;
        let is_xiaomi = platform == ChargingHardwarePlatform::Xiaomi;
        let is_oppo_realme = platform == ChargingHardwarePlatform::Oplus;
        let is_samsung = platform == ChargingHardwarePlatform::Samsung;

        let is_pd_active = Self::read_node(&format!("{}/pd_active", USB_DIR)).map(|v| v.trim() != "0" && !v.is_empty()).unwrap_or(false)
            || Self::read_node("/sys/class/typec/port0-partner/supports_usb_power_delivery").map(|v| v.trim() == "yes").unwrap_or(false)
            || chgtyp.to_uppercase().contains("PD");

        let guard_state = Path::new("/dev/lynx_charging_guard").exists();
        let cold_guard_state = Path::new("/dev/lynx_cold_guard").exists();
        let chg_state = Self::read_node("/dev/lynx_charging_state").unwrap_or_default();
        let kernel_manual_bypass = Self::is_flag_enabled(Self::read_node(LYNX_KERNEL_BYPASS_NODE).as_deref());
        let kernel_bypass_active = Self::is_flag_enabled(Self::read_node(LYNX_KERNEL_BYPASS_ACTIVE_NODE).as_deref());
        let kernel_full_bypass_latched = Self::is_lynx_kernel_full_bypass_latched();
        let bypass_requested = Path::new("/dev/lynx_bypass_active").exists() || kernel_manual_bypass || kernel_bypass_active;
        let is_overnight_latch = (kernel_full_bypass_latched && cap >= 98)
            || chg_state.contains("bypass_100")
            || (cap >= 100 && bypass_requested)
            || (stat == "Full" && cap >= 98);
        let is_limit_latched = chg_state.contains("bypass_limit")
            && cfg.max_battery_percent > 0
            && cfg.max_battery_percent < 100
            && cap >= cfg.max_battery_percent as i64;
        let is_bypass_active = bypass_requested || is_overnight_latch || is_limit_latched;
        let is_tapering = chg_state.contains("tapering");

        let has_transsion_pump_node = Path::new("/sys/bus/i2c/drivers/rt9759").exists()
            || Path::new("/sys/devices/platform/odm/odm:tran_battery").exists();
        let has_smb1390 = Path::new("/sys/class/power_supply/smb1390").exists()
            || Path::new("/sys/class/power_supply/charge_pump").exists();
        let has_xiaomi_pump_node = Path::new("/sys/bus/i2c/drivers/ln8000").exists()
            || Path::new("/sys/bus/i2c/drivers/sc8551").exists();
        let is_qcom = Path::new("/sys/class/qcom-battery").exists() || Self::is_qualcomm_soc();

        let is_powered_for_ic = is_chg || (is_bypass_active && adpv >= 4000);
        let active_ic = Self::resolve_active_ic(
            is_powered_for_ic,
            adpv,
            c_clean,
            is_bypass_active || stat == "Full",
            is_transsion,
            rfc_auth,
            &chgtyp,
            &topology,
            is_xiaomi,
            is_samsung,
            is_pd_active,
            has_transsion_pump_node,
            has_smb1390,
            has_xiaomi_pump_node,
            is_qcom,
        );

        let protocol = if is_bypass_active && adpv >= 4000 {
            if adpv <= 6500 {
                "Hardware Bypass (5V VSYS)"
            } else {
                "Hardware Bypass (VSYS)"
            }
        } else if is_chg {
            if is_transsion && (rfc_auth || (chgtyp == "9" && adpv > 8000)) {
                if adpv > 9500 && c_clean >= 4000 {
                    "Transsion 45W / 68W Super Charge (PE+)"
                } else if adpv > 8500 && c_clean >= 2000 {
                    "Transsion 33W Super Charge (PE+)"
                } else {
                    "Transsion Super Charge (PE+)"
                }
            } else if is_xiaomi && (adpv > 8000 || Path::new("/sys/class/power_supply/battery/fastcharge_mode").exists()) {
                if c_clean >= 4500 || adpv > 15000 {
                    "Xiaomi 67W / 120W HyperCharge (PD/PPS)"
                } else if c_clean >= 2500 || adpv > 9500 {
                    "Xiaomi 33W TurboCharge (PD)"
                } else if is_pd_active || adpv > 8000 {
                    "Xiaomi Fast Charge (PD / QC)"
                } else {
                    "Xiaomi TurboCharge"
                }
            } else if is_oppo_realme && Path::new("/sys/class/power_supply/battery/vooc_charging").exists() {
                "SuperVOOC / Dart Charge"
            } else if is_samsung && adpv > 8000 {
                if c_clean >= 3500 {
                    "Samsung Super Fast Charging 2.0 (45W PD)"
                } else {
                    "Samsung Super Fast Charging (25W PD)"
                }
            } else if chgtyp == "8"
                || chgtyp.to_uppercase().contains("PUMP")
                || Self::read_node(&format!("{}/Pump_Express", MTK_DIR)).map(|v| v.trim() == "1").unwrap_or(false)
            {
                if adpv >= 10000 {
                    "MTK Pump Express+ (12V HV)"
                } else {
                    "MTK Pump Express+ (9V HV)"
                }
            } else if is_pd_active || chgtyp.to_uppercase().contains("PD") {
                if adpv > 15000 {
                    "USB Power Delivery (15V/20V High-Power)"
                } else if adpv > 9500 {
                    "USB Power Delivery (12V Fast Charge)"
                } else if adpv > 8000 {
                    "USB Power Delivery (9V Fast Charge)"
                } else if c_clean >= 2500 {
                    "USB Power Delivery (PPS High Current)"
                } else {
                    "USB Power Delivery / PPS"
                }
            } else if (Path::new("/sys/class/qcom-battery").exists() || Self::is_qualcomm_soc()) && adpv > 8000 {
                "Qualcomm Quick Charge (QC 3.0 / 4+)"
            } else if adpv > 8500 {
                "High-Voltage Fast Charge (9V-12V)"
            } else if adpv > 8000 {
                "High-Voltage Fast Charge (9V)"
            } else if adpv > 4500 && c_clean >= 2000 {
                "Fast Charge (High Current 5V)"
            } else if adpv > 4000 {
                "Standard USB Fast Charge (5V)"
            } else {
                "Standard Charging"
            }
        } else {
            "Battery Power"
        };

        let _now = SystemTime::now().duration_since(UNIX_EPOCH).unwrap_or_default().as_secs();
        let norm_temp_raw_dc = if temp_raw.abs() > 1000 { temp_raw / 100 } else { temp_raw };
        let effective_temp_dc = if norm_temp_raw_dc > 0 { norm_temp_raw_dc } else { real_dc };
        let kernel_hyper_charge = Self::is_flag_enabled(
            Self::read_node(LYNX_KERNEL_HYPER_CHARGE_NODE).as_deref(),
        );
        let (capacity_centi, precise_soc_source) = Self::resolve_precise_soc_centi(cap);
        let has_true_hw_bypass = Self::has_true_hw_bypass();
        let atomic_layer = GAME_GUARD_LAYER.load(Ordering::Relaxed);
        let (guard_layer_str, guard_ma_val) = if atomic_layer != 0 {
            let l = match atomic_layer {
                1 => "bypass",
                2 => "limit_auto",
                3 => "limit_manual",
                _ => "none",
            };
            (l, GAME_GUARD_ACTIVE_MA.load(Ordering::Relaxed))
        } else if let Some(raw) = Self::read_node(GAME_CHARGE_GUARD_PATH) {
            Self::parse_game_charge_guard_marker(&raw)
        } else {
            ("none", 0)
        };
        let hyper_decimal_active = Self::is_hyper_decimal_eligible(
            is_chg,
            is_bypass_active,
            &stat,
            cap,
            v_clean,
            c_clean,
            adpv,
            ibus_val,
            rfc_auth,
            is_pd_active,
            protocol,
            &cfg.charging_mode,
            cfg.extreme_charging_enabled,
            kernel_hyper_charge,
        );

        format!(
            "{{\n  \"capacity\": {},\n  \"capacity_centi\": {},\n  \"capacity_precise\": {:.2},\n  \"precise_soc_source\": \"{}\",\n  \"hyper_decimal_active\": {},\n  \"status\": \"{}\",\n  \"health\": \"{}\",\n  \"temperature_c\": {:.1},\n  \"real_physical_temp_c\": {:.1},\n  \"voltage_mv\": {},\n  \"pack_voltage_mv\": {},\n  \"dual_cell_multiplier\": {},\n  \"estimated_watt\": {:.2},\n  \"current_ma\": {},\n  \"adapter_voltage_mv\": {},\n  \"adapter_current_ma\": {},\n  \"active_ic\": \"{}\",\n  \"detected_hardware_chips\": \"{}\",\n  \"dynamic_scanned_nodes_count\": {},\n  \"fast_charge_protocol\": \"{}\",\n  \"rfc_authenticated\": {},\n  \"hardware_platform\": \"{}\",\n  \"is_props_spoofed\": {},\n  \"spoof_detail\": \"{}\",\n  \"emergency_guard_active\": {},\n  \"cold_guard_active\": {},\n  \"overnight_bypass_latched\": {},\n  \"smart_limit_latched\": {},\n  \"bypass_active\": {},\n  \"smart_tapering_active\": {},\n  \"pd_contract_active\": {},\n  \"has_true_hw_bypass\": {},\n  \"game_auto_bypass_enabled\": {},\n  \"game_auto_limit_enabled\": {},\n  \"game_limit_current_ma\": {},\n  \"game_charge_guard_layer\": \"{}\",\n  \"game_charge_guard_ma\": {},\n  \"charging_mode\": \"{}\",\n  \"bypass_enabled\": {},\n  \"extreme_charging_enabled\": {},\n  \"limit_current_ma\": {},\n  \"max_battery_percent\": {},\n  \"high_current_target_percent\": {},\n  \"temp_cutoff_c\": {},\n  \"thermal_lockout_bypass_enabled\": {},\n  \"smart_tapering_enabled\": {},\n  \"emergency_temp_guard_enabled\": {},\n  \"night_sleep_guard_enabled\": {},\n  \"auto_cut_enabled\": {}\n}}",
            cap,
            capacity_centi,
            (capacity_centi as f64) / 100.0,
            precise_soc_source,
            hyper_decimal_active,
            stat,
            hlth,
            (effective_temp_dc as f64) / 10.0,
            (real_dc as f64) / 10.0,
            v_clean,
            pack_voltage_mv,
            dual_mult,
            estimated_watt,
            c_clean,
            adpv,
            ibus_val,
            active_ic.replace('\"', "\\\""),
            topology.summary.replace('\"', "\\\""),
            dynamic_nodes_count,
            protocol,
            rfc_auth,
            platform.as_str(),
            is_spoofed,
            spoof_details.replace('\"', "\\\""),
            guard_state,
            cold_guard_state,
            is_overnight_latch,
            is_limit_latched,
            is_bypass_active,
            is_tapering,
            is_pd_active,
            has_true_hw_bypass,
            cfg.game_auto_bypass_enabled,
            cfg.game_auto_limit_enabled,
            cfg.game_limit_current_ma,
            guard_layer_str,
            guard_ma_val,
            cfg.charging_mode,
            cfg.bypass_enabled,
            cfg.extreme_charging_enabled,
            cfg.limit_current_ma,
            cfg.max_battery_percent,
            cfg.high_current_target_percent,
            cfg.temp_cutoff_c,
            false, // Thermal lockout bypass is intentionally disabled for hardware safety
            cfg.smart_tapering_enabled,
            cfg.emergency_temp_guard_enabled,
            cfg.night_sleep_guard_enabled,
            cfg.auto_cut_enabled
        )
    }

    fn read_first_i2c_node(driver_dir: &str, leaf: &str) -> Option<i64> {
        let entries = fs::read_dir(driver_dir).ok()?;
        for entry in entries.flatten() {
            let candidate = entry.path().join(leaf);
            if candidate.exists() {
                if let Some(val) = Self::read_i64(&candidate.to_string_lossy()) {
                    return Some(val);
                }
            }
        }
        None
    }

    /// Parses `/proc/lynx/soc_centi` (`ui_soc_centi=<N> ...`) and locks it strictly inside `[cap*100, min(cap*100+99, 10000)]`
    /// so the integer part (`capacity_centi / 100`) never contradicts Android `capacity`.
    pub fn parse_kernel_soc_centi(raw: &str, cap: i64) -> Option<i64> {
        let clamped_cap = cap.clamp(0, 100);
        let low = clamped_cap * 100;
        let high = if clamped_cap >= 100 { 10_000 } else { low + 99 };

        for token in raw.split_whitespace() {
            if let Some(val_str) = token.strip_prefix("ui_soc_centi=") {
                if let Ok(centi) = val_str.trim().parse::<i64>() {
                    if (0..=10_000).contains(&centi) {
                        return Some(centi.clamp(low, high));
                    }
                }
            }
        }
        None
    }

    /// Computes true sub-percent SOC from fuel-gauge `charge_counter` / `charge_full` (uAh)
    /// only when hardware exposes real finer-than-1% resolution and agrees within +/-1.50% of UI SOC.
    pub fn resolve_subpercent_from_coulomb(
        charge_counter_uah: i64,
        charge_full_uah: i64,
        cap: i64,
    ) -> Option<i64> {
        if charge_full_uah <= 100_000 || charge_counter_uah <= 0 {
            return None;
        }
        // Reject integer-quantized fuel gauges (e.g., MTK GM30 exposes charge_counter = ui_soc * charge_full / 100).
        if (charge_counter_uah * 100) % charge_full_uah == 0 {
            return None;
        }
        let clamped_cap = cap.clamp(0, 100);
        let low = clamped_cap * 100;
        let high = if clamped_cap >= 100 { 10_000 } else { low + 99 };
        let centi = ((charge_counter_uah as i128 * 10_000) / charge_full_uah as i128) as i64;
        if (centi - low).abs() > 150 {
            return None;
        }
        Some(centi.clamp(low, high))
    }

    /// Universal 3-tier precise 0.01% SOC resolver:
    /// 1) `kernel_gm30_centi`: Sol Kernel `/proc/lynx/soc_centi`
    /// 2) `fg_charge_counter`: Qualcomm/Pixel/modern BMS true sub-percent Coulomb counter
    /// 3) `integer_anchor`: Safe `capacity * 100` anchor
    pub fn resolve_precise_soc_centi(cap: i64) -> (i64, &'static str) {
        let clamped_cap = cap.clamp(0, 100);
        if let Some(raw) = Self::read_node(LYNX_KERNEL_SOC_CENTI_NODE) {
            if let Some(centi) = Self::parse_kernel_soc_centi(&raw, clamped_cap) {
                return (centi, "kernel_gm30_centi");
            }
        }

        let normalize_uah = |raw: i64| -> i64 {
            if raw > 100_000 { raw } else { raw.saturating_mul(1000) }
        };
        let bms_dir = "/sys/class/power_supply/bms";
        let cnt = Self::read_i64(&format!("{}/charge_counter", BATT_DIR))
            .or_else(|| Self::read_i64(&format!("{}/charge_counter", bms_dir)))
            .map(normalize_uah)
            .unwrap_or(0);
        let full = Self::read_i64(&format!("{}/charge_full", BATT_DIR))
            .or_else(|| Self::read_i64(&format!("{}/charge_full", bms_dir)))
            .map(normalize_uah)
            .unwrap_or(0);
        if let Some(centi) = Self::resolve_subpercent_from_coulomb(cnt, full, clamped_cap) {
            return (centi, "fg_charge_counter");
        }

        (clamped_cap * 100, "integer_anchor")
    }

    /// Strict Hyper/Turbo Charge eligibility gate for 2-decimal precision display:
    /// active ONLY while charging (not bypass/discharging) under real Hyper mode or fast/high-watt charging.
    #[allow(clippy::too_many_arguments)]
    pub fn is_hyper_decimal_eligible(
        is_chg: bool,
        is_bypass_active: bool,
        status: &str,
        cap: i64,
        vbat_mv: i64,
        ibat_ma: i64,
        adpv_mv: i64,
        ibus_ma: i64,
        rfc_auth: bool,
        is_pd_active: bool,
        protocol: &str,
        charging_mode: &str,
        extreme_charging_enabled: bool,
        kernel_hyper_charge: bool,
    ) -> bool {
        if !is_chg || is_bypass_active || status.eq_ignore_ascii_case("Discharging") {
            return false;
        }
        if ibat_ma <= 50 && !(status.eq_ignore_ascii_case("Full") && cap >= 100) {
            return false;
        }

        let batt_mw = vbat_mv.max(0).saturating_mul(ibat_ma.max(0)) / 1000;
        let adp_mw = adpv_mv.max(0).saturating_mul(ibus_ma.max(0)) / 1000;
        let peak_mw = batt_mw.max(adp_mw);

        let proto_upper = protocol.to_ascii_uppercase();
        let is_fast_proto = !proto_upper.contains("STANDARD")
            && !proto_upper.contains("STANDAR")
            && !proto_upper.contains("BATTERY")
            && !proto_upper.contains("PC")
            && (proto_upper.contains("SUPER")
                || proto_upper.contains("TURBO")
                || proto_upper.contains("HYPER")
                || proto_upper.contains("PD")
                || proto_upper.contains("PPS")
                || proto_upper.contains("QUICK CHARGE")
                || proto_upper.contains("QC")
                || proto_upper.contains("VOOC")
                || proto_upper.contains("DART")
                || proto_upper.contains("PE+")
                || proto_upper.contains("PUMP")
                || proto_upper.contains("SFC")
                || proto_upper.contains("HIGH CURRENT"));

        let hyper_mode_active = charging_mode.eq_ignore_ascii_case("hyper")
            || extreme_charging_enabled
            || kernel_hyper_charge;
        let fast_adapter_hw = rfc_auth || is_pd_active || adpv_mv >= 7500;

        (hyper_mode_active && (peak_mw >= 10_000 || ibat_ma >= 1800 || fast_adapter_hw))
            || (fast_adapter_hw && (peak_mw >= 4_000 || ibat_ma >= 300 || cap >= 85))
            || (is_fast_proto && (peak_mw >= 12_000 || ibat_ma >= 2000))
            || peak_mw >= 15_000
    }
}

#[cfg(test)]
mod tests {
    use super::{ChargingHardwarePlatform, ChargingRegulator, CHARGING_SESSION_NODES, DISCONNECT_CHARGING_RESETS};

    #[test]
    fn disconnect_resets_only_charging_protocol_nodes() {
        assert!(DISCONNECT_CHARGING_RESETS.iter().all(|(path, _)| {
            let path = path.to_lowercase();
            !path.contains("thermal") && !path.contains("trip_point") && !path.contains("cooling_device")
        }));
    }

    #[test]
    fn test_disconnect_resets_contains_r1_and_game_nodes() {
        let map: std::collections::HashMap<_, _> = DISCONNECT_CHARGING_RESETS.iter().cloned().collect();
        assert_eq!(map.get("/sys/devices/platform/charger/BN_TestMode"), Some(&"0"));
        assert_eq!(map.get("/sys/devices/platform/charger/BatteryNotify"), Some(&"0"));
        assert_eq!(map.get("/sys/devices/platform/charger/tran_charger_full"), Some(&"0"));
        assert_eq!(map.get("/sys/devices/platform/charger/tran_game_mode"), Some(&"0"));
        assert_eq!(map.get("/sys/devices/platform/charger/sw_jeita"), Some(&"1"));
        assert_eq!(map.get("/sys/devices/platform/charger/input_current"), Some(&"6000000"));
        assert_eq!(map.get("/sys/devices/platform/charger/sc_ibat_limit"), Some(&"2000"));
        assert_eq!(map.get("/sys/devices/platform/charger/chg1_current"), Some(&"6000000"));
        assert_eq!(map.get("/sys/devices/platform/charger/chg2_current"), Some(&"6000000"));
        assert_eq!(map.get("/sys/class/power_supply/battery/boost_current"), Some(&"0"));
        assert_eq!(map.get("/sys/class/power_supply/battery/constant_charge_current_max"), Some(&"4500000"));
    }

    #[test]
    fn test_settings_global_mtime_gate_and_fallback() {
        use std::sync::atomic::{AtomicU64, Ordering};
        let tmp = std::env::temp_dir().join("lynx_test_settings_global_gate.xml");
        std::fs::write(&tmp, "<settings/>").expect("write tmp xml");
        let last_mtime = AtomicU64::new(0);
        let last_fb = AtomicU64::new(0);

        // First call before init always runs
        assert!(ChargingRegulator::settings_global_changed_or_fallback(&tmp, false, &last_mtime, 100, &last_fb));
        // Unchanged mtime after init skips forks
        assert!(!ChargingRegulator::settings_global_changed_or_fallback(&tmp, true, &last_mtime, 102, &last_fb));
        // Simulate changed mtime (force stored mtime to a different non-zero value)
        last_mtime.store(1, Ordering::Relaxed);
        assert!(ChargingRegulator::settings_global_changed_or_fallback(&tmp, true, &last_mtime, 104, &last_fb));
        let _ = std::fs::remove_file(&tmp);

        // Missing file falls back to 10s throttle
        let missing = std::env::temp_dir().join("lynx_missing_settings_global_xyz.xml");
        let fb_mtime = AtomicU64::new(0);
        let fb_ts = AtomicU64::new(0);
        assert!(ChargingRegulator::settings_global_changed_or_fallback(&missing, false, &fb_mtime, 200, &fb_ts));
        assert!(!ChargingRegulator::settings_global_changed_or_fallback(&missing, true, &fb_mtime, 205, &fb_ts));
        assert!(ChargingRegulator::settings_global_changed_or_fallback(&missing, true, &fb_mtime, 210, &fb_ts));
    }

    #[test]
    fn test_format_mtk_charger_hex_ua() {
        // Microamperes formatted as decimal uA for MTK kernel drivers
        assert_eq!(ChargingRegulator::format_mtk_charger_hex_ua(7000), "7000000");
        assert_eq!(ChargingRegulator::format_mtk_charger_hex_ua(6000), "6000000");
        assert_eq!(ChargingRegulator::format_mtk_charger_hex_ua(2500), "2500000");
        assert_eq!(ChargingRegulator::format_mtk_charger_hex_ua(1000), "1000000");
    }

    #[test]
    fn test_session_nodes_contains_r1_nodes() {
        assert!(CHARGING_SESSION_NODES.contains(&"/sys/devices/platform/charger/tran_game_mode"));
        assert!(CHARGING_SESSION_NODES.contains(&"/sys/devices/platform/charger/tran_charger_full"));
        assert!(CHARGING_SESSION_NODES.contains(&"/sys/devices/platform/charger/BN_TestMode"));
        assert!(CHARGING_SESSION_NODES.contains(&"/sys/devices/platform/charger/BatteryNotify"));
    }

    #[test]
    fn test_soc0_qualcomm_detection_ignores_mediatek() {
        assert!(!ChargingRegulator::soc0_indicates_qualcomm("Mediatek", "MT6781V/CD", ""));
        assert!(!ChargingRegulator::soc0_indicates_qualcomm("MTK", "", "MediaTek"));
        assert!(ChargingRegulator::soc0_indicates_qualcomm("Snapdragon", "SDM660", "Qualcomm"));
        assert!(ChargingRegulator::soc0_indicates_qualcomm("", "SM8550", ""));
    }

    #[test]
    fn test_auxadc_conversion_table() {
        // High thermal extreme: <= 300 mV -> >= 650 dC
        assert_eq!(ChargingRegulator::auxadc_mv_to_dc(250), 650);
        assert_eq!(ChargingRegulator::auxadc_mv_to_dc(300), 650);

        // Hazardous zone: 375 mV -> 550 dC (55.0°C)
        assert_eq!(ChargingRegulator::auxadc_mv_to_dc(375), 550);

        // Emergency cutoff boundary: 440 mV -> 500 dC (50.0°C)
        assert_eq!(ChargingRegulator::auxadc_mv_to_dc(440), 500);

        // Warm / nominal fast charge: 530 mV -> 420 dC (42.0°C, verified on live device)
        assert_eq!(ChargingRegulator::auxadc_mv_to_dc(530), 420);

        // Ambient operating: 600 mV -> 365 dC (36.5°C)
        assert_eq!(ChargingRegulator::auxadc_mv_to_dc(600), 365);

        // Room ambient: 700 mV -> 300 dC (30.0°C)
        assert_eq!(ChargingRegulator::auxadc_mv_to_dc(700), 300);

        // Cool: 800 mV -> 250 dC (25.0°C)
        assert_eq!(ChargingRegulator::auxadc_mv_to_dc(800), 250);

        // Cold: > 800 mV -> 200 dC (20.0°C)
        assert_eq!(ChargingRegulator::auxadc_mv_to_dc(900), 200);
    }

    #[test]
    fn test_node_permission_helpers() {
        let tmp = std::env::temp_dir().join("lynx_test_node_perm.tmp");
        let tmp_str = tmp.to_str().unwrap();
        let _ = std::fs::write(&tmp, "initial");

        // Write and lock
        assert!(ChargingRegulator::write_node_lock(tmp_str, "test_val_1"));
        assert_eq!(ChargingRegulator::read_node(tmp_str), Some("test_val_1".to_string()));

        // Unlock and rewrite
        assert!(ChargingRegulator::unlock_node(tmp_str));
        assert!(ChargingRegulator::write_node(tmp_str, "test_val_2"));
        assert_eq!(ChargingRegulator::read_node(tmp_str), Some("test_val_2".to_string()));

        let _ = std::fs::remove_file(tmp);
    }

    #[test]
    fn test_rt9759_pump_math_and_net_current() {
        const ETA: f64 = 0.97; // 97% switched-capacitor efficiency

        // 1. Adapter at 3000 mA input:
        // I_pump = 2 * 3000 * 0.97 = 5820 mA
        let pump_3000 = ChargingRegulator::calculate_pump_output_ma(3000, ETA);
        assert_eq!(pump_3000, 5820);

        // 2. Adapter at 3300 mA input (nominal RFC fast charge):
        // I_pump = 2 * 3300 * 0.97 = 6402 mA
        let pump_3300 = ChargingRegulator::calculate_pump_output_ma(3300, ETA);
        assert_eq!(pump_3300, 6402);

        // 3. Adapter at 3317 mA input (MediaTek register step 33170):
        // I_pump = 2 * 3317 * 0.97 = 6434.98 -> 6435 mA
        let pump_3317 = ChargingRegulator::calculate_pump_output_ma(3317, ETA);
        assert_eq!(pump_3317, 6435);

        // 4. Net battery current across R_SENSE with 350 mA active system load:
        // I_net = 6435 - 350 = 6085 mA -> 6,085,000 uA (> 6,000,000 uA / 6.0 A)
        let net_ua = ChargingRegulator::calculate_net_battery_current_ua(3317, 350, ETA);
        assert_eq!(net_ua, 6_085_000);
        assert!(net_ua >= 6_000_000);

        // 5. Doubling ratio verification:
        let ratio = (pump_3300 as f64) / 3300.0;
        assert!(ratio >= 1.85 && ratio <= 2.05);
        assert!((ratio - 1.94).abs() < 0.01);
    }

    #[test]
    fn test_standard_taper_never_returns_hyper_12a() {
        assert_eq!(ChargingRegulator::determine_standard_taper_state(80, 4450, 3000), ("tapering_80", 3000));
        assert_eq!(ChargingRegulator::determine_standard_taper_state(85, 4455, 2500), ("tapering_80", 2500));
        assert_eq!(ChargingRegulator::determine_standard_taper_state(89, 4470, 5000), ("tapering_80", 3000));
        assert_eq!(ChargingRegulator::determine_standard_taper_state(91, 4475, 3000), ("tapering_90", 2400));
        assert_eq!(ChargingRegulator::determine_standard_taper_state(94, 4480, 3000), ("tapering_93", 1800));
        assert_eq!(ChargingRegulator::determine_standard_taper_state(97, 4490, 3000), ("tapering_96", 1200));
        assert_eq!(ChargingRegulator::determine_standard_taper_state(100, 4500, 3000), ("bypass_100", 0));
    }

    #[test]
    fn test_mtk_hyper_dv2_rearm_guards() {
        // Active 5V fallback on RT9759 (even at 2550mA 5V buck!) below 47.0C (under 48C ceiling) & 4360mV -> re-arm!
        assert!(ChargingRegulator::should_mtk_hyper_rearm_dv2(
            true, false, false, 30, 36.5, 4120, 4570, 1200, 120, 60
        ));
        assert!(ChargingRegulator::should_mtk_hyper_rearm_dv2(
            true, false, false, 38, 46.5, 4250, 4598, 2550, 120, 60
        ));
        // Late-CV cell already >= 4360mV (even if UI cap lagged < 90%) -> NEVER re-arm (anti-bounce)!
        assert!(!ChargingRegulator::should_mtk_hyper_rearm_dv2(
            true, false, false, 86, 32.0, 4410, 4900, 800, 120, 60
        ));
        // Qualcomm / RN7 (has_rt9759 = false) -> NEVER triggers!
        assert!(!ChargingRegulator::should_mtk_hyper_rearm_dv2(
            false, false, false, 30, 36.5, 4120, 4570, 1200, 120, 60
        ));
        // Already running 9V Direct Pump -> do not touch!
        assert!(!ChargingRegulator::should_mtk_hyper_rearm_dv2(
            true, false, false, 30, 40.0, 4200, 8950, 5400, 120, 60
        ));
        // Still hot (>= 47.0C) -> wait for hysteresis cooldown under 48C kernel limit!
        assert!(!ChargingRegulator::should_mtk_hyper_rearm_dv2(
            true, false, false, 30, 47.0, 4200, 4570, 1200, 120, 60
        ));
        // High SoC (>= 90%) or laptop/PD or within 60s cooldown -> do not re-arm!
        assert!(!ChargingRegulator::should_mtk_hyper_rearm_dv2(
            true, false, false, 90, 36.0, 4300, 4570, 1200, 120, 60
        ));
        assert!(!ChargingRegulator::should_mtk_hyper_rearm_dv2(
            true, true, false, 30, 36.0, 4100, 4570, 1200, 120, 60
        ));
        assert!(!ChargingRegulator::should_mtk_hyper_rearm_dv2(
            true, false, true, 30, 36.0, 4100, 4570, 1200, 120, 60
        ));
        assert!(!ChargingRegulator::should_mtk_hyper_rearm_dv2(
            true, false, false, 30, 36.0, 4100, 4570, 1200, 120, 30
        ));
    }

    #[test]
    fn test_calculate_regulated_input_current_ma() {
        // Standard 5V adapter: 1:1 passthrough
        assert_eq!(ChargingRegulator::calculate_regulated_input_current_ma(1000, 5000), 1000);
        assert_eq!(ChargingRegulator::calculate_regulated_input_current_ma(1500, 5000), 1500);
        assert_eq!(ChargingRegulator::calculate_regulated_input_current_ma(2000, 5200), 2000);

        // 9V fast charger with 1000 mA Cool target:
        // Scaled to (1000 * 4200) / 9000 = 466 mA (approx 4.19W -> ~1000 mA into 4V battery)
        let scaled_9v_1000 = ChargingRegulator::calculate_regulated_input_current_ma(1000, 9000);
        assert_eq!(scaled_9v_1000, 466);

        // 10V fast charger with 1000 mA Cool target:
        // Scaled to (1000 * 4200) / 10000 = 420 mA (approx 4.2W)
        let scaled_10v_1000 = ChargingRegulator::calculate_regulated_input_current_ma(1000, 10000);
        assert_eq!(scaled_10v_1000, 420);

        // Clamping to minimum 350 mA floor
        let scaled_12v_500 = ChargingRegulator::calculate_regulated_input_current_ma(500, 12000);
        assert_eq!(scaled_12v_500, 350);
    }

    #[test]
    fn test_cc_cv_soc_boundaries_and_tapering_thresholds() {
        // Below 90% SoC: Full Max Watt unconstrained peak (>4000mA PE5.0 target)
        assert_eq!(ChargingRegulator::determine_taper_state(3, 3400), ("hyper", 12000));
        assert_eq!(ChargingRegulator::determine_taper_state(15, 3800), ("hyper", 12000));
        assert_eq!(ChargingRegulator::determine_taper_state(45, 3950), ("hyper", 12000));
        assert_eq!(ChargingRegulator::determine_taper_state(65, 4150), ("hyper", 12000));
        assert_eq!(ChargingRegulator::determine_taper_state(78, 4470), ("hyper", 12000));
        assert_eq!(ChargingRegulator::determine_taper_state(80, 4450), ("hyper", 12000));
        assert_eq!(ChargingRegulator::determine_taper_state(85, 4455), ("hyper", 12000));
        assert_eq!(ChargingRegulator::determine_taper_state(89, 4470), ("hyper", 12000));

        // High-SoC Saturation Phase: 90% to 92% SoC -> 3000 mA
        assert_eq!(ChargingRegulator::determine_taper_state(90, 4472), ("tapering_90", 3000));
        assert_eq!(ChargingRegulator::determine_taper_state(92, 4475), ("tapering_90", 3000));

        // Late-Stage Decay: 93% to 95% SoC -> 2000 mA
        assert_eq!(ChargingRegulator::determine_taper_state(93, 4478), ("tapering_93", 2000));
        assert_eq!(ChargingRegulator::determine_taper_state(95, 4480), ("tapering_93", 2000));

        // Saturation Trickle: 96% to 99% SoC -> 1200 mA
        assert_eq!(ChargingRegulator::determine_taper_state(96, 4485), ("tapering_96", 1200));
        assert_eq!(ChargingRegulator::determine_taper_state(98, 4490), ("tapering_96", 1200));
        assert_eq!(ChargingRegulator::determine_taper_state(99, 4495), ("tapering_96", 1200));

        // Full battery AutoCut: 100% SoC -> bypass 0 mA
        assert_eq!(ChargingRegulator::determine_taper_state(100, 4500), ("bypass_100", 0));
        assert_eq!(ChargingRegulator::determine_taper_state(101, 4500), ("bypass_100", 0));
    }

    #[test]
    fn test_evaluate_plugged_state_decouple_capacitor_float() {
        // Decouple capacitor float after physical unplug: VBUS floats > 3.5V (3800 mV)
        // while online rails are 0, Charger_Type dropped to 0, status is Discharging
        assert!(!ChargingRegulator::evaluate_plugged_state(false, "Discharging", "0", 3800));
        assert!(!ChargingRegulator::evaluate_plugged_state(false, "discharging", "0", 4200));

        // Qualcomm decouple float: usb/type is "Unknown" or empty
        assert!(!ChargingRegulator::evaluate_plugged_state(false, "Discharging", "Unknown", 4100));
        assert!(!ChargingRegulator::evaluate_plugged_state(false, "Discharging", "", 3900));

        // Decouple float when status is "Not charging" but Charger_Type dropped to 0
        assert!(!ChargingRegulator::evaluate_plugged_state(false, "Not charging", "0", 3700));
    }

    #[test]
    fn test_game_charge_guard_never_bypasses_when_auto_bypass_disabled() {
        for temp in [35.0f32, 40.0, 45.0, 47.5, 49.0] {
            let dec_auto = ChargingRegulator::decide_gaming_charging_layer(
                true, false, false, true, true, 0, 1500, 100, temp, 10,
            );
            assert!(
                matches!(dec_auto, super::GameChargingDecision::LimitAuto(_)),
                "temp={temp} expected LimitAuto, got {dec_auto:?}"
            );
            let dec_manual = ChargingRegulator::decide_gaming_charging_layer(
                true, false, false, true, true, 1500, 1500, 100, temp, 10,
            );
            assert_eq!(dec_manual, super::GameChargingDecision::LimitManual(1500));
        }
    }

    #[test]
    fn test_evaluate_gaming_adaptive_limit_thermal_stepdown() {
        assert_eq!(
            ChargingRegulator::evaluate_gaming_adaptive_limit_ma(0, 0, 47.5, 10),
            900
        );
        assert_eq!(
            ChargingRegulator::evaluate_gaming_adaptive_limit_ma(1600, 100, 47.5, 2),
            1400
        );
        assert_eq!(
            ChargingRegulator::evaluate_gaming_adaptive_limit_ma(1500, 150, 46.0, 10),
            1400
        );
    }

    #[test]
    fn test_smart_limit_bypass_state_ignores_game_bypass_marker() {
        assert!(ChargingRegulator::is_smart_limit_bypass_state(Some("state=bypass_limit cap=80 limit=80\n")));
        assert!(!ChargingRegulator::is_smart_limit_bypass_state(Some("state=bypass_game cap=63\n")));
        assert!(!ChargingRegulator::is_smart_limit_bypass_state(Some("state=bypass_forced cap=63\n")));
        assert!(!ChargingRegulator::is_smart_limit_bypass_state(None));
    }

    #[test]
    fn test_evaluate_plugged_state_bypass_charging() {
        // Bypass charging: online rail is active, charger type is valid fast charger,
        // but battery cell is bypassed so fuel gauge reports Discharging or Not charging
        assert!(ChargingRegulator::evaluate_plugged_state(true, "Discharging", "9", 9000));
        assert!(ChargingRegulator::evaluate_plugged_state(true, "Not charging", "9", 9000));
        assert!(ChargingRegulator::evaluate_plugged_state(true, "Discharging", "USB_PD", 9000));
    }

    #[test]
    fn test_evaluate_plugged_state_active_charging() {
        // Active fast charging: online rail is 1, status is Charging, adapter 9V
        assert!(ChargingRegulator::evaluate_plugged_state(true, "Charging", "9", 9000));
        assert!(ChargingRegulator::evaluate_plugged_state(true, "charging", "USB_PD", 9500));

        // Active standard charging: online rail is 1, status is Charging, adapter 5V
        assert!(ChargingRegulator::evaluate_plugged_state(true, "Charging", "4", 5000));

        // Battery reports Charging even before online rail sysfs updates
        assert!(ChargingRegulator::evaluate_plugged_state(false, "Charging", "9", 5000));

        // MediaTek / Transsion: rails remain 0, Charger_Type reports "0", but VBUS is 5200mV and status is Charging
        assert!(ChargingRegulator::evaluate_plugged_state(false, "Charging", "0", 5200));

        // MediaTek / Transsion in bypass mode: rails 0, Charger_Type "0", Discharging, but active 5.2V adapter present
        assert!(ChargingRegulator::evaluate_plugged_state(false, "Discharging", "0", 5200));
    }

    #[test]
    fn test_authentic_temp_sync_clamping_and_fallback() {
        // AuxADC conversion clamping bounds
        let cold = ChargingRegulator::auxadc_mv_to_dc(900);
        assert!(cold >= 200 && cold <= 250); // <= 25.0°C

        let normal = ChargingRegulator::auxadc_mv_to_dc(600);
        assert_eq!(normal, 365); // 36.5°C

        let warm = ChargingRegulator::auxadc_mv_to_dc(530);
        assert_eq!(warm, 420); // 42.0°C

        let critical = ChargingRegulator::auxadc_mv_to_dc(440);
        assert_eq!(critical, 500); // 50.0°C

        // Target Celsius clamped bounds for Battery_Temperature sysfs node
        let c_cold = (cold / 10).clamp(15, 50);
        assert_eq!(c_cold, 20);

        let c_warm = (warm / 10).clamp(15, 50);
        assert_eq!(c_warm, 42);

        let c_critical = (critical / 10).clamp(15, 50);
        assert_eq!(c_critical, 50);
    }

    #[test]
    fn test_charging_hardware_platform_and_anti_spoofing() {
        assert_eq!(ChargingHardwarePlatform::Transsion.as_str(), "Transsion");
        assert_eq!(ChargingHardwarePlatform::Xiaomi.as_str(), "Xiaomi");
        assert_eq!(ChargingHardwarePlatform::QualcommGeneric.as_str(), "Qualcomm");
        assert_eq!(ChargingHardwarePlatform::Oplus.as_str(), "OPPO/Realme/OnePlus");
        assert_eq!(ChargingHardwarePlatform::Samsung.as_str(), "Samsung");
        assert_eq!(ChargingHardwarePlatform::GooglePixel.as_str(), "Google Pixel");
        assert_eq!(ChargingHardwarePlatform::GenericLinux.as_str(), "Generic Linux");

        let (platform, is_spoofed, detail) = ChargingRegulator::detect_charging_platform();
        // The test environment should not panic and produce a valid platform
        assert!(!platform.as_str().is_empty());
        if is_spoofed {
            assert!(!detail.is_empty());
        }
    }

    #[test]
    fn test_dynamic_charger_topology_scanner() {
        let topology = ChargingRegulator::scan_charging_hardware_chips();
        assert!(!topology.summary.is_empty());
        // Verify summary is coherent
        if let Some(buck) = &topology.primary_buck {
            assert!(!buck.is_empty());
        }
    }

    #[test]
    fn test_crawl_dynamic_power_supply_nodes() {
        let nodes = ChargingRegulator::crawl_dynamic_power_supply_nodes();
        // Nodes should be sorted and unique
        let mut sorted = nodes.clone();
        sorted.sort();
        sorted.dedup();
        assert_eq!(nodes, sorted);
    }

    #[test]
    fn test_status_json_includes_topology_fields() {
        let json = ChargingRegulator::status_json();
        assert!(json.contains("\"detected_hardware_chips\":"));
        assert!(json.contains("\"dynamic_scanned_nodes_count\":"));
        assert!(json.contains("\"active_ic\":"));
    }

    #[test]
    fn test_charging_wake_lock_and_live_invariants() {
        // Must not panic on host test environments
        ChargingRegulator::acquire_charging_wake_lock();
        ChargingRegulator::release_charging_wake_lock();
        ChargingRegulator::neutralise_battery_cooling_devices();
        ChargingRegulator::enforce_live_charging_invariants();
    }

    #[test]
    fn test_adaptive_charge_current_and_thermal_pacing() {
        // Qualcomm Single-PMIC: preserve full CC peak below 85% (even when IR-drop pushes V_bat >= 4380 mV)
        assert_eq!(ChargingRegulator::calculate_adaptive_charge_current_ma(3150, 30, 4100, true, false), 3150);
        assert_eq!(ChargingRegulator::calculate_adaptive_charge_current_ma(3150, 75, 4385, true, false), 3150);
        assert_eq!(ChargingRegulator::calculate_adaptive_charge_current_ma(3150, 84, 4390, true, false), 3150);
        assert_eq!(ChargingRegulator::calculate_adaptive_charge_current_ma(3150, 85, 4385, true, false), 2400);
        assert_eq!(ChargingRegulator::calculate_adaptive_charge_current_ma(3150, 90, 4390, true, false), 1800);
        assert_eq!(ChargingRegulator::calculate_adaptive_charge_current_ma(3150, 95, 4395, true, false), 1200);
        assert_eq!(ChargingRegulator::calculate_adaptive_charge_current_ma(3150, 100, 4400, true, false), 100);

        // MediaTek Direct Charge Pump 3-Phase Curve (0-84% Hyper, 85-94% Step-Down, 95-99% Taper >= 1500mA)
        assert_eq!(ChargingRegulator::calculate_adaptive_charge_current_ma(6500, 75, 4410, false, false), 6500);
        assert_eq!(ChargingRegulator::calculate_adaptive_charge_current_ma(6500, 84, 4420, false, false), 6500);
        assert_eq!(ChargingRegulator::calculate_adaptive_charge_current_ma(6500, 85, 4420, false, false), 3500);
        assert_eq!(ChargingRegulator::calculate_adaptive_charge_current_ma(6500, 89, 4430, false, false), 3500);
        assert_eq!(ChargingRegulator::calculate_adaptive_charge_current_ma(6500, 90, 4435, false, false), 2500);
        assert_eq!(ChargingRegulator::calculate_adaptive_charge_current_ma(6500, 94, 4438, false, false), 2500);
        assert_eq!(ChargingRegulator::calculate_adaptive_charge_current_ma(6500, 95, 4440, false, false), 1800);
        assert_eq!(ChargingRegulator::calculate_adaptive_charge_current_ma(6500, 99, 4445, false, false), 1800);
        // MTK UI_SOC=100 before reaching 4450mV CV still maintains 1800mA saturation headroom
        assert_eq!(ChargingRegulator::calculate_adaptive_charge_current_ma(6500, 100, 4410, false, false), 1800);
        assert_eq!(ChargingRegulator::calculate_adaptive_charge_current_ma(6500, 100, 4450, false, false), 100);
    }

    #[test]
    fn test_qcom_direct_charge_pump_logic_and_cooldown() {
        // Host without Qualcomm hardware sysfs returns false
        assert!(!ChargingRegulator::has_qcom_direct_charge_pump());

        // Cooldown mechanism allows at most one reconnect per 30s
        let _first = super::can_soft_reconnect();
        let second = super::can_soft_reconnect();
        // The first call consumes the slot, second must be false (in cooldown)
        assert!(!second);
    }

    #[test]
    fn test_battery_temperature_bypass_node_format() {
        let temp_c = 25u32;
        let decicelsius = (temp_c * 10).to_string();
        assert_eq!(decicelsius, "250");
        assert_eq!(temp_c.to_string(), "25");
        assert_eq!(super::SPOOFED_BATT_TEMP_PATH, "/dev/lynx_spoofed_batt_temp");
        assert_eq!(super::SPOOFED_QUIET_THERM_PATH, "/dev/lynx_spoofed_quiet_therm");
    }

    #[test]
    fn test_kernel_full_bypass_latch_and_coordination_logic() {
        assert!(!ChargingRegulator::is_flag_enabled(None));
        assert!(!ChargingRegulator::is_flag_enabled(Some("0\n")));
        assert!(ChargingRegulator::is_flag_enabled(Some("1\n")));

        // Latched at EOC when bypass_active=1, manual=0, full_bypass=1
        assert!(ChargingRegulator::is_full_bypass_latched_from_nodes(
            Some("0\n"),
            Some("1\n"),
            Some("1\n"),
        ));
        // If manual bypass is explicitly 1, it is manual bypass rather than full-charge latch
        assert!(!ChargingRegulator::is_full_bypass_latched_from_nodes(
            Some("1\n"),
            Some("1\n"),
            Some("1\n"),
        ));
        // Disabled if full_bypass=0 or bypass_active=0 or absent kernel nodes
        assert!(!ChargingRegulator::is_full_bypass_latched_from_nodes(
            Some("0"),
            Some("1"),
            Some("0"),
        ));
        assert!(!ChargingRegulator::is_full_bypass_latched_from_nodes(
            Some("0"),
            Some("0"),
            Some("1"),
        ));
        assert!(!ChargingRegulator::is_full_bypass_latched_from_nodes(None, None, None));

        // Respect policy: respect full-charge latch only when user didn't force manual bypass AND SoC >= 98%
        assert!(ChargingRegulator::should_respect_kernel_full_bypass(false, true, 98));
        assert!(ChargingRegulator::should_respect_kernel_full_bypass(false, true, 100));
        assert!(!ChargingRegulator::should_respect_kernel_full_bypass(false, true, 62));
        assert!(!ChargingRegulator::should_respect_kernel_full_bypass(false, true, 97));
        assert!(!ChargingRegulator::should_respect_kernel_full_bypass(true, true, 100));
        assert!(!ChargingRegulator::should_respect_kernel_full_bypass(false, false, 100));
    }

    #[test]
    fn test_hyper_screen_on_thermal_comfort_cap() {
        // Native kernel Hyper thermal controller delegates Screen-ON taper to kernel pca_dv2_algo.c (zero 5V abort).
        assert_eq!(ChargingRegulator::evaluate_hyper_screen_on_thermal_cap_ex(true, true, false, true, 460, None), None);
        assert_eq!(ChargingRegulator::evaluate_hyper_screen_on_thermal_cap_ex(true, true, false, true, 520, Some(2200)), None);

        // Inactive when not hyper, screen is OFF, or inside a game (handled by Gaming Charge Guard)
        assert_eq!(ChargingRegulator::evaluate_hyper_screen_on_thermal_cap_ex(false, true, false, false, 460, None), None);
        assert_eq!(ChargingRegulator::evaluate_hyper_screen_on_thermal_cap_ex(true, false, false, false, 460, Some(3000)), None);
        assert_eq!(ChargingRegulator::evaluate_hyper_screen_on_thermal_cap_ex(true, true, true, false, 460, Some(3000)), None);

        // Universal (no native kernel Hyper) smooth 2-step taper: None (<45C) -> 3000 (>=45C) -> 2200 (>=47C)
        assert_eq!(ChargingRegulator::evaluate_hyper_screen_on_thermal_cap_ex(true, true, false, false, 449, None), None);
        assert_eq!(ChargingRegulator::evaluate_hyper_screen_on_thermal_cap_ex(true, true, false, false, 450, None), Some(3000));
        assert_eq!(ChargingRegulator::evaluate_hyper_screen_on_thermal_cap_ex(true, true, false, false, 435, Some(3000)), Some(3000));
        assert_eq!(ChargingRegulator::evaluate_hyper_screen_on_thermal_cap_ex(true, true, false, false, 430, Some(3000)), None);
        assert_eq!(ChargingRegulator::evaluate_hyper_screen_on_thermal_cap_ex(true, true, false, false, 470, Some(3000)), Some(2200));
        assert_eq!(ChargingRegulator::evaluate_hyper_screen_on_thermal_cap_ex(true, true, false, false, 455, Some(2200)), Some(2200));
        // Steps back up cleanly to 3000 mA at 45.0C before releasing at <= 43.0C
        assert_eq!(ChargingRegulator::evaluate_hyper_screen_on_thermal_cap_ex(true, true, false, false, 450, Some(2200)), Some(3000));
    }

    #[test]
    fn test_kernel_bypass_helpers_safe_when_nodes_absent() {
        if !ChargingRegulator::has_lynx_kernel_bypass() {
            assert!(!ChargingRegulator::is_lynx_kernel_full_bypass_latched());
            assert!(!ChargingRegulator::engage_lynx_kernel_manual_bypass(true));
            assert!(!ChargingRegulator::engage_lynx_kernel_manual_bypass(false));
        }
        ChargingRegulator::clear_lynx_kernel_manual_bypass();
        ChargingRegulator::apply_bypass_charging();
    }

    #[test]
    fn test_probe_readback_fallthrough_and_qcom_fcc_guard() {
        assert!(ChargingRegulator::should_retry_probe_readback(1_500_000));
        assert!(ChargingRegulator::should_retry_probe_readback(2_799_999));
        assert!(!ChargingRegulator::should_retry_probe_readback(2_800_000));
        assert!(!ChargingRegulator::should_retry_probe_readback(3_150_000));

        // Throttled below target -> reapplies upward
        assert!(ChargingRegulator::should_reapply_qcom_fcc(1_500_000, 3_150_000, 40, 44.0));
        // Normal warm Hyper operation (<= 55°C) must preserve current speed without downward clamp
        assert!(!ChargingRegulator::should_reapply_qcom_fcc(3_150_000, 2_950_000, 40, 50.8));
        assert!(!ChargingRegulator::should_reapply_qcom_fcc(3_150_000, 2_600_000, 53, 53.8));
        // Overheat emergency (>= 55.5°C) or 100% SoC float -> enforces downward step
        assert!(ChargingRegulator::should_reapply_qcom_fcc(3_150_000, 2_600_000, 55, 55.8));
        assert!(ChargingRegulator::should_reapply_qcom_fcc(3_150_000, 100_000, 100, 40.0));
    }

    #[test]
    fn test_qcom_hyper_invariants_and_charge_control_limit() {
        // Cold-plug negotiation (< 8s) with usb=1.5A must NOT trigger 1Hz apply_hyper_mode() re-init storm
        assert!(ChargingRegulator::should_qcom_hyper_invariants_pass(
            "0", "1", true, 30, 800, 5200, 2, false, false, 3_150_000, 1_500_000
        ));
        // Active 9V HVDCP (adpv >= 6.5V) where usb/current_max legitimately sits at 1.8A-2.0A -> intact
        assert!(ChargingRegulator::should_qcom_hyper_invariants_pass(
            "0", "1", true, 40, 2950, 9000, 25, false, false, 3_150_000, 1_800_000
        ));
        // Active >= 2.5A cell current -> intact
        assert!(ChargingRegulator::should_qcom_hyper_invariants_pass(
            "0", "1", true, 45, 2980, 5400, 20, false, false, 3_150_000, 2_000_000
        ));
        // Late CV phase (85-89% -> FCC 2.4A, 90-94% -> FCC 1.8A) -> intact without 4s re-init spam
        assert!(ChargingRegulator::should_qcom_hyper_invariants_pass(
            "0", "1", true, 86, 1600, 5200, 600, false, false, 2_400_000, 1_800_000
        ));
        assert!(ChargingRegulator::should_qcom_hyper_invariants_pass(
            "0", "1", true, 92, 1200, 5200, 600, false, false, 1_800_000, 1_800_000
        ));
        // Genuine choke: FCC throttled to 1.5A at 35% SoC after cold plug -> must detect & recover
        assert!(!ChargingRegulator::should_qcom_hyper_invariants_pass(
            "0", "1", true, 35, 1300, 5100, 20, false, false, 1_500_000, 1_500_000
        ));
        // Genuine USB ICL choke below 1.5A with healthy VBUS (>= 4.6V) and low batt current -> must recover
        assert!(!ChargingRegulator::should_qcom_hyper_invariants_pass(
            "0", "1", true, 35, 900, 4900, 20, false, false, 3_150_000, 1_000_000
        ));
        // Physical cable/adapter brownout (VBUS < 4.6V, AICL settled at 1.075A) -> do NOT loop apply_hyper_mode every 4s
        assert!(ChargingRegulator::should_qcom_hyper_invariants_pass(
            "0", "1", true, 7, 750, 4120, 60, false, false, 3_150_000, 1_075_000
        ));
        // Input suspended -> must detect & recover
        assert!(!ChargingRegulator::should_qcom_hyper_invariants_pass(
            "1", "1", true, 35, 2800, 5400, 20, false, false, 3_150_000, 3_150_000
        ));

        // Cold-plug QC 3.0 handshake shield: 0-2s APSD window; extend < 4s ONLY for active HVDCP at >= 4.7V
        assert!(ChargingRegulator::should_hold_qcom_coldplug_soft_ramp(true, 1, 5050, false, false, 40, "USB_DCP"));
        assert!(ChargingRegulator::should_hold_qcom_coldplug_soft_ramp(true, 2, 5050, false, false, 40, "USB_HVDCP"));
        assert!(!ChargingRegulator::should_hold_qcom_coldplug_soft_ramp(true, 2, 5050, false, false, 40, "USB_DCP"));
        assert!(!ChargingRegulator::should_hold_qcom_coldplug_soft_ramp(true, 2, 4120, false, false, 40, "USB_HVDCP"));
        assert!(!ChargingRegulator::should_hold_qcom_coldplug_soft_ramp(true, 2, 9000, false, false, 40, "USB_HVDCP_3"));
        assert!(!ChargingRegulator::should_hold_qcom_coldplug_soft_ramp(true, 4, 5100, false, false, 40, "USB_HVDCP"));
        assert!(!ChargingRegulator::should_hold_qcom_coldplug_soft_ramp(true, 2, 5000, true, false, 40, "USB_PD"));
        assert!(!ChargingRegulator::should_hold_qcom_coldplug_soft_ramp(false, 1, 5000, false, false, 40, "USB_DCP"));

        // Guarded AICL kick: never fire when VBUS < 4.6V under load or USB ICL already >= 1.5A
        assert!(!ChargingRegulator::should_trigger_qcom_aicl_kick(72, 1380, 1_850_000, 4199, 120, 400, 0));
        assert!(!ChargingRegulator::should_trigger_qcom_aicl_kick(72, 900, 1_000_000, 4250, 120, 400, 0));
        assert!(!ChargingRegulator::should_trigger_qcom_aicl_kick(72, 800, 500_000, 5000, 5, 400, 0));
        assert!(!ChargingRegulator::should_trigger_qcom_aicl_kick(72, 800, 500_000, 5000, 60, 120, 0));
        assert!(!ChargingRegulator::should_trigger_qcom_aicl_kick(72, 800, 500_000, 5000, 60, 400, 2));
        assert!(ChargingRegulator::should_trigger_qcom_aicl_kick(45, 700, 500_000, 5000, 15, 400, 0));

        // charge_control_limit helper must NEVER write 3_150_000 uA into an integer 0..6 cooling index
        assert_eq!(ChargingRegulator::pick_charge_control_limit_value(Some(7), "3150000"), Some("0".to_string()));
        assert_eq!(ChargingRegulator::pick_charge_control_limit_value(None, "3150000"), Some("0".to_string()));
        assert_eq!(ChargingRegulator::pick_charge_control_limit_value(Some(100), "3150000"), None);
        assert_eq!(
            ChargingRegulator::pick_charge_control_limit_value(Some(6_000_000), "3150000"),
            Some("3150000".to_string())
        );
    }

    #[test]
    fn test_mountinfo_lynx_thermal_engine_detection() {
        let rn7_deleted_mountinfo = "\
9144 43 259:34 /local/tmp/thermal-engine.conf /vendor/etc/thermal-engine.conf rw,nosuid - f2fs /dev/block/mmcblk0p66 rw
8063 96 0:14 /lynx_thermal_engine.conf//deleted /data/local/tmp/thermal-engine.conf rw,nosuid - tmpfs tmpfs rw
7917 9144 0:14 /lynx_thermal_engine.conf//deleted /vendor/etc/thermal-engine.conf rw,nosuid - tmpfs tmpfs rw";

        assert!(!ChargingRegulator::mountinfo_has_active_lynx_thermal_mount(
            rn7_deleted_mountinfo,
            "/vendor/etc/thermal-engine.conf"
        ));
        let stale_targets = ChargingRegulator::mountinfo_stale_or_lynx_thermal_targets(rn7_deleted_mountinfo);
        assert_eq!(
            stale_targets,
            vec![
                "/vendor/etc/thermal-engine.conf".to_string(),
                "/data/local/tmp/thermal-engine.conf".to_string(),
            ]
        );

        let conflicting_or_stacked = "\
9144 43 259:34 /local/tmp/thermal-engine.conf /vendor/etc/thermal-engine.conf rw,nosuid - f2fs /dev/block/mmcblk0p66 rw
7920 9144 0:14 /lynx_thermal_engine.conf /vendor/etc/thermal-engine.conf rw,nosuid - tmpfs tmpfs rw";
        assert!(!ChargingRegulator::mountinfo_has_active_lynx_thermal_mount(
            conflicting_or_stacked,
            "/vendor/etc/thermal-engine.conf"
        ));

        let stacked_lynx = "\
7919 43 0:14 /lynx_thermal_engine.conf /vendor/etc/thermal-engine.conf rw,nosuid - tmpfs tmpfs rw
7920 7919 0:14 /lynx_thermal_engine.conf /vendor/etc/thermal-engine.conf rw,nosuid - tmpfs tmpfs rw";
        assert!(!ChargingRegulator::mountinfo_has_active_lynx_thermal_mount(
            stacked_lynx,
            "/vendor/etc/thermal-engine.conf"
        ));

        let clean_mountinfo = "\
7920 43 0:14 /lynx_thermal_engine.conf /vendor/etc/thermal-engine.conf rw,nosuid - tmpfs tmpfs rw";
        assert!(ChargingRegulator::mountinfo_has_active_lynx_thermal_mount(
            clean_mountinfo,
            "/vendor/etc/thermal-engine.conf"
        ));
        assert!(!ChargingRegulator::mountinfo_has_active_lynx_thermal_mount(
            clean_mountinfo,
            "/odm/etc/thermal-engine.conf"
        ));
    }

    #[test]
    fn test_classify_is_laptop_port_coldplug_and_real_type_priority() {
        // Real type DCP / HVDCP / PD MUST beat transient usb/type="USB"
        assert!(!ChargingRegulator::classify_is_laptop_port("", "USB", "USB_DCP", 500_000, 5000, false, false, false, 1));
        assert!(!ChargingRegulator::classify_is_laptop_port("", "USB", "USB_HVDCP_3", 500_000, 5100, false, false, false, 1));
        assert!(!ChargingRegulator::classify_is_laptop_port("", "USB", "USB_PD", 500_000, 5000, true, true, false, 1));

        // MTK Pump Express / fast AC charger types
        assert!(!ChargingRegulator::classify_is_laptop_port("9", "USB", "", 500_000, 5000, false, false, false, 10));
        assert!(!ChargingRegulator::classify_is_laptop_port("4", "USB", "", 500_000, 5000, false, false, false, 10));

        // Cold-plug APSD transition window (< 3s) without UDC host must NOT clamp bare "USB" to 1500mA
        assert!(!ChargingRegulator::classify_is_laptop_port("", "USB", "USB_FLOAT", 500_000, 4860, false, false, false, 0));
        assert!(!ChargingRegulator::classify_is_laptop_port("", "USB", "USB", 500_000, 5000, false, false, false, 2));

        // Confirmed PC USB host via UDC configured or explicit SDP/CDP/settled PC port
        assert!(ChargingRegulator::classify_is_laptop_port("", "USB", "USB", 500_000, 5000, false, false, true, 0));
        assert!(ChargingRegulator::classify_is_laptop_port("", "USB", "USB_SDP", 500_000, 5000, false, false, false, 1));
        assert!(ChargingRegulator::classify_is_laptop_port("", "USB_CDP", "USB_CDP", 1_500_000, 5000, false, false, false, 1));
        assert!(ChargingRegulator::classify_is_laptop_port("", "USB", "USB_FLOAT", 500_000, 4860, false, false, false, 3));
    }

    #[test]
    fn test_needs_udc_probe_skips_wall_chargers_and_avoids_spam() {
        assert!(!ChargingRegulator::needs_udc_probe("4", "USB", "", 500_000, 5000, false, false));
        assert!(!ChargingRegulator::needs_udc_probe("9", "USB", "", 500_000, 9500, false, false));
        assert!(!ChargingRegulator::needs_udc_probe("", "USB", "USB_DCP", 500_000, 5000, false, false));
        assert!(!ChargingRegulator::needs_udc_probe("", "USB", "USB_PD", 500_000, 9000, true, true));
        assert!(!ChargingRegulator::needs_udc_probe("", "USB", "USB_HVDCP", 500_000, 9000, false, false));
        assert!(!ChargingRegulator::needs_udc_probe("", "USB", "USB", 500_000, 9500, false, false));
        assert!(ChargingRegulator::needs_udc_probe("", "USB", "USB", 500_000, 5000, false, false));
        assert!(ChargingRegulator::needs_udc_probe("", "USB", "USB_FLOAT", 500_000, 4860, false, false));
    }

    #[test]
    fn test_resolve_active_ic_pump_vs_buck_and_bypass() {
        let dual_tran_topo = super::DiscoveredChargerTopology {
            primary_buck: Some("Switching Buck Converter (RT9471)".to_string()),
            charge_pumps: vec!["Direct Charge Pump (RT9759 2:1)".to_string()],
            vendor_controllers: vec!["Transsion Dual-Engine Controller".to_string()],
            summary: "Direct Charge Pump (RT9759 2:1) + Switching Buck Converter (RT9471)".to_string(),
            scanned_nodes_count: 2,
        };

        assert_eq!(
            ChargingRegulator::resolve_active_ic(
                true, 9540, 5200, false, true, true, "9", &dual_tran_topo,
                false, false, false, true, false, false, false,
            ),
            "Direct Charge Pump (RT9759 2:1)"
        );

        assert_eq!(
            ChargingRegulator::resolve_active_ic(
                true, 4702, 850, false, true, true, "9", &dual_tran_topo,
                false, false, false, true, false, false, false,
            ),
            "Switching Buck Converter (RT9471)"
        );

        assert_eq!(
            ChargingRegulator::resolve_active_ic(
                true, 4980, 0, true, true, true, "9", &dual_tran_topo,
                false, false, false, true, false, false, false,
            ),
            "Switching Buck Converter (RT9471)"
        );

        assert_eq!(
            ChargingRegulator::resolve_active_ic(
                true, 11180, 2912, false, true, false, "4", &dual_tran_topo,
                false, false, false, true, false, false, false,
            ),
            "Switching Buck Converter (RT9471)"
        );

        assert_eq!(
            ChargingRegulator::resolve_active_ic(
                false, 0, -450, false, true, false, "0", &dual_tran_topo,
                false, false, false, true, false, false, false,
            ),
            "Unknown / Standby"
        );
    }

    #[test]
    fn test_parse_kernel_soc_centi_alignment_and_clamp() {
        assert_eq!(
            ChargingRegulator::parse_kernel_soc_centi(
                "ui_soc_centi=4599 ui_soc=45 raw_ui_old_soc=4549 fg_soc=4820\n",
                45
            ),
            Some(4599)
        );
        assert_eq!(
            ChargingRegulator::parse_kernel_soc_centi(
                "ui_soc_centi=4600 ui_soc=46 raw_ui_old_soc=4550 fg_soc=4825\n",
                46
            ),
            Some(4600)
        );
        assert_eq!(
            ChargingRegulator::parse_kernel_soc_centi("ui_soc_centi=4620 ui_soc=45", 45),
            Some(4599)
        );
        assert_eq!(
            ChargingRegulator::parse_kernel_soc_centi("ui_soc_centi=10000 ui_soc=100", 100),
            Some(10_000)
        );
        assert_eq!(ChargingRegulator::parse_kernel_soc_centi("invalid", 45), None);
    }

    #[test]
    fn test_resolve_subpercent_from_coulomb_rejects_quantized_gm30() {
        // MTK GM30 exposes charge_counter = capacity * 50000 -> always exact 1% step -> reject
        assert_eq!(
            ChargingRegulator::resolve_subpercent_from_coulomb(1_300_000, 5_000_000, 26),
            None
        );
        // True sub-percent BMS gauge (e.g., 45.73% of 5000mAh = 2,286,500 uAh) -> accepted
        assert_eq!(
            ChargingRegulator::resolve_subpercent_from_coulomb(2_286_500, 5_000_000, 45),
            Some(4573)
        );
        // Wildly desynced FG counter (>1.50% away) -> rejected
        assert_eq!(
            ChargingRegulator::resolve_subpercent_from_coulomb(2_900_000, 5_000_000, 45),
            None
        );
    }

    #[test]
    fn test_is_hyper_decimal_eligible_gates_slow_bypass_and_tapering() {
        // 1. Discharging -> false
        assert!(!ChargingRegulator::is_hyper_decimal_eligible(
            false, false, "Discharging", 50, 3900, -500, 0, 0, false, false,
            "Battery Power", "hyper", true, true
        ));
        // 2. Bypass -> false even on RFC charger
        assert!(!ChargingRegulator::is_hyper_decimal_eligible(
            true, true, "Charging", 50, 4000, 0, 9500, 2000, true, false,
            "Transsion 33W Super Charge (PE+)", "hyper", true, true
        ));
        // 3. Slow 5V / PC USB (5V x 0.5A = 2.5W) -> false even if Lynx Hyper enabled
        assert!(!ChargingRegulator::is_hyper_decimal_eligible(
            true, false, "Charging", 50, 3950, 500, 5000, 500, false, false,
            "USB PC / Laptop", "hyper", true, true
        ));
        // 4. Slow 5V 1A wall adapter (5W) -> false
        assert!(!ChargingRegulator::is_hyper_decimal_eligible(
            true, false, "Charging", 50, 4000, 950, 5050, 1000, false, false,
            "Standard Charging", "standard", false, false
        ));
        // 5. Infinix 33W RFC active -> true
        assert!(ChargingRegulator::is_hyper_decimal_eligible(
            true, false, "Charging", 45, 4200, 5200, 9500, 3000, true, false,
            "Transsion 33W Super Charge (PE+)", "hyper", true, true
        ));
        // 6. Infinix 33W RFC tapering at 94% -> stays true cleanly!
        assert!(ChargingRegulator::is_hyper_decimal_eligible(
            true, false, "Charging", 94, 4440, 750, 8800, 450, true, false,
            "Transsion Super Charge (PE+)", "standard", false, false
        ));
        // 7. Generic 18W USB-PD on standard mode -> true
        assert!(ChargingRegulator::is_hyper_decimal_eligible(
            true, false, "Charging", 40, 4150, 3600, 9000, 2000, false, true,
            "USB Power Delivery (9V Fast Charge)", "standard", false, false
        ));
    }

    #[test]
    fn test_gaming_charging_guard_2layer_decisions() {
        use super::GameChargingDecision;

        // 1. Layer 1 takes exclusive priority when enabled & HW bypass exists
        assert_eq!(
            ChargingRegulator::decide_gaming_charging_layer(
                true, false, true, true, true, 0, 0, -200, 38.0, 10
            ),
            GameChargingDecision::Bypass
        );

        // 2. Hardware does not support true bypass -> Layer 2 Auto Adaptive engages at 1600 mA
        assert_eq!(
            ChargingRegulator::decide_gaming_charging_layer(
                true, false, true, false, true, 0, 0, 0, 38.0, 10
            ),
            GameChargingDecision::LimitAuto(1600)
        );

        // 3. Auto-Bypass disabled by user even on bypass-capable HW -> Layer 2 Auto Adaptive
        assert_eq!(
            ChargingRegulator::decide_gaming_charging_layer(
                true, false, false, true, true, 0, 0, 0, 38.0, 10
            ),
            GameChargingDecision::LimitAuto(1600)
        );

        // 4. User custom flat preference holds strictly flat regardless of load/temp
        assert_eq!(
            ChargingRegulator::decide_gaming_charging_layer(
                true, false, false, true, true, 1400, 1600, -350, 37.0, 10
            ),
            GameChargingDecision::LimitManual(1400)
        );
        assert_eq!(
            ChargingRegulator::decide_gaming_charging_layer(
                true, false, false, true, true, 1400, 1400, 800, 46.0, 10
            ),
            GameChargingDecision::LimitManual(1400)
        );

        // 5. User manual bypass always takes precedence (Layer guard returns None)
        assert_eq!(
            ChargingRegulator::decide_gaming_charging_layer(
                true, true, false, true, true, 0, 0, 0, 38.0, 10
            ),
            GameChargingDecision::None
        );

        // 6. Both Layer 1 & Layer 2 disabled or not in game -> None
        assert_eq!(
            ChargingRegulator::decide_gaming_charging_layer(
                true, false, false, true, false, 0, 0, 0, 38.0, 10
            ),
            GameChargingDecision::None
        );
        assert_eq!(
            ChargingRegulator::decide_gaming_charging_layer(
                false, false, true, true, true, 0, 0, 0, 38.0, 10
            ),
            GameChargingDecision::None
        );
    }

    #[test]
    fn test_gaming_adaptive_current_anti_drain_and_thermal_taper() {
        // Initial entry targets 1600mA (<43°C), 1500mA (>=43°C), 1200mA (>=45.5°C)
        assert_eq!(ChargingRegulator::evaluate_gaming_adaptive_limit_ma(0, 0, 38.0, 0), 1600);
        assert_eq!(ChargingRegulator::evaluate_gaming_adaptive_limit_ma(0, 0, 43.2, 0), 1500);
        assert_eq!(ChargingRegulator::evaluate_gaming_adaptive_limit_ma(0, 0, 45.8, 0), 1200);

        // Heavy gaming drain (IBAT = -250 mA): steps up +200 mA smoothly up to 2400 mA when cool
        let mut ma = 1600;
        ma = ChargingRegulator::evaluate_gaming_adaptive_limit_ma(ma, -250, 39.0, 4);
        assert_eq!(ma, 1800);
        ma = ChargingRegulator::evaluate_gaming_adaptive_limit_ma(ma, -250, 39.0, 4);
        assert_eq!(ma, 2000);
        ma = ChargingRegulator::evaluate_gaming_adaptive_limit_ma(ma, -250, 39.0, 4);
        assert_eq!(ma, 2200);
        ma = ChargingRegulator::evaluate_gaming_adaptive_limit_ma(ma, -250, 39.0, 4);
        assert_eq!(ma, 2400);
        // Capped at 2400
        assert_eq!(ChargingRegulator::evaluate_gaming_adaptive_limit_ma(ma, -250, 39.0, 4), 2400);

        // Cooldown prevents churn (< 3s)
        assert_eq!(ChargingRegulator::evaluate_gaming_adaptive_limit_ma(1600, -250, 39.0, 2), 1600);

        // Light load charging surplus (>600 mA net into battery) tapers back down toward 1500 mA
        assert_eq!(ChargingRegulator::evaluate_gaming_adaptive_limit_ma(1800, 750, 38.0, 6), 1700);
        assert_eq!(ChargingRegulator::evaluate_gaming_adaptive_limit_ma(1500, 750, 38.0, 6), 1500);

        // Hot battery (>= 45.5°C) with charging surplus tapers safely down toward 1200 mA
        assert_eq!(ChargingRegulator::evaluate_gaming_adaptive_limit_ma(1600, 200, 45.6, 6), 1500);
        // Does NOT taper below 1200 mA
        assert_eq!(ChargingRegulator::evaluate_gaming_adaptive_limit_ma(1200, 200, 45.6, 6), 1200);
    }

    #[test]
    fn test_gaming_input_headroom_and_signed_current_normalization() {
        // 5V rail keeps >= 2400 mA input headroom for motherboard VSYS + battery current
        assert_eq!(ChargingRegulator::calculate_gaming_input_headroom_ma(1500, 5000, false), 2400);
        assert_eq!(ChargingRegulator::calculate_gaming_input_headroom_ma(1700, 5000, false), 2500);
        assert_eq!(ChargingRegulator::calculate_gaming_input_headroom_ma(2200, 5000, false), 3000);
        // 9V HV rail scales input current proportionally
        assert_eq!(ChargingRegulator::calculate_gaming_input_headroom_ma(1600, 9000, false), 1120);
        // PC USB port caps at 1500 mA
        assert_eq!(ChargingRegulator::calculate_gaming_input_headroom_ma(1700, 5000, true), 1500);

        // MTK polarity: positive=charging, negative=draining
        assert_eq!(ChargingRegulator::normalize_signed_battery_current_ma(1550, "Charging", false), 1550);
        assert_eq!(ChargingRegulator::normalize_signed_battery_current_ma(-240, "Charging", false), -240);
        assert_eq!(ChargingRegulator::normalize_signed_battery_current_ma(300, "Discharging", false), -300);

        // QCOM QPNP negative-on-charge polarity
        assert_eq!(ChargingRegulator::normalize_signed_battery_current_ma(-1550, "Charging", true), 1550);
        assert_eq!(ChargingRegulator::normalize_signed_battery_current_ma(240, "Charging", true), -240);
        assert_eq!(ChargingRegulator::normalize_signed_battery_current_ma(300, "Discharging", true), -300);
    }

    #[test]
    fn test_parse_game_charge_guard_marker_layers() {
        assert_eq!(
            ChargingRegulator::parse_game_charge_guard_marker("layer=bypass ma=0\n"),
            ("bypass", 0)
        );
        assert_eq!(
            ChargingRegulator::parse_game_charge_guard_marker("layer=limit_auto ma=1650\n"),
            ("limit_auto", 1650)
        );
        assert_eq!(
            ChargingRegulator::parse_game_charge_guard_marker("layer=limit_manual ma=1500"),
            ("limit_manual", 1500)
        );
        assert_eq!(
            ChargingRegulator::parse_game_charge_guard_marker("layer=unknown ma=1600"),
            ("none", 0)
        );
        assert_eq!(
            ChargingRegulator::parse_game_charge_guard_marker(""),
            ("none", 0)
        );
    }

    #[test]
    fn test_normalize_battery_current_ma_from_raw_microamps_and_qcom_polarity() {
        // Qualcomm microamp voltage_now (>=100000) forces microamp scaling even when |cur_raw| < 10000
        assert_eq!(
            ChargingRegulator::normalize_battery_current_ma_from_raw(-7324, 3_900_000, "Charging", true),
            7
        );
        assert_eq!(
            ChargingRegulator::normalize_battery_current_ma_from_raw(-2_145_000, 3_890_000, "Charging", true),
            2145
        );
        assert_eq!(
            ChargingRegulator::normalize_battery_current_ma_from_raw(1_200_000, 3_890_000, "Discharging", true),
            -1200
        );
        // Millivolt / milliamp devices keep raw mA untouched
        assert_eq!(
            ChargingRegulator::normalize_battery_current_ma_from_raw(2145, 3900, "Charging", false),
            2145
        );
    }

    #[test]
    fn test_universal_thermal_cap_thresholds_and_hysteresis() {
        assert_eq!(ChargingRegulator::parse_cap_ma_marker(Some("temp=460 cap_ma=3200\n")), Some(3200));
        assert_eq!(ChargingRegulator::parse_cap_ma_marker(Some("temp=460\n")), None);
        assert_eq!(ChargingRegulator::thermal_guard_threshold_dc(45, true, true), 560);
        assert_eq!(ChargingRegulator::thermal_guard_threshold_dc(45, false, true), 450);
        assert_eq!(ChargingRegulator::thermal_guard_threshold_dc(45, true, false), 450);

        // Native kernel Hyper mode (X698 4.19): preserves 61-min curve across 45-55C, emergency net >= 56C
        assert_eq!(ChargingRegulator::evaluate_universal_thermal_cap_ma_ex(450, 45, 6000, true, true, false, None), None);
        assert_eq!(ChargingRegulator::evaluate_universal_thermal_cap_ma_ex(480, 45, 6000, true, true, false, None), None);
        assert_eq!(ChargingRegulator::evaluate_universal_thermal_cap_ma_ex(510, 45, 6000, true, true, false, None), None);
        assert_eq!(ChargingRegulator::evaluate_universal_thermal_cap_ma_ex(550, 45, 6000, true, true, false, None), None);
        assert_eq!(ChargingRegulator::evaluate_universal_thermal_cap_ma_ex(560, 45, 6000, true, true, false, None), Some((1500, true)));
        assert_eq!(ChargingRegulator::evaluate_universal_thermal_cap_ma_ex(580, 45, 6000, true, true, false, None), Some((500, true)));
        assert_eq!(ChargingRegulator::evaluate_universal_thermal_cap_ma_ex(530, 45, 6000, true, true, true, Some(1500)), Some((1500, true)));
        assert_eq!(ChargingRegulator::evaluate_universal_thermal_cap_ma_ex(520, 45, 6000, true, true, true, Some(1500)), None);

        // Universal / non-Hyper gradual 4-tier ladder (cutoff=45, ceiling=6000): 4200 -> 3200 -> 1200 -> 600
        assert_eq!(ChargingRegulator::evaluate_universal_thermal_cap_ma_ex(0, 45, 6000, false, false, false, None), None);
        assert_eq!(ChargingRegulator::evaluate_universal_thermal_cap_ma_ex(440, 45, 6000, false, false, false, None), None);
        assert_eq!(ChargingRegulator::evaluate_universal_thermal_cap_ma_ex(450, 45, 6000, false, false, false, None), Some((4200, false)));
        // Holds tier 1 at 46.0C with NO premature escalation to tier 2
        assert_eq!(ChargingRegulator::evaluate_universal_thermal_cap_ma_ex(460, 45, 6000, false, false, false, Some(4200)), Some((4200, false)));
        assert_eq!(ChargingRegulator::evaluate_universal_thermal_cap_ma_ex(470, 45, 6000, false, false, false, Some(4200)), Some((3200, false)));
        // Steps back UP to tier 1 at 45.5C before releasing at <= 43.5C
        assert_eq!(ChargingRegulator::evaluate_universal_thermal_cap_ma_ex(455, 45, 6000, false, false, false, Some(3200)), Some((4200, false)));
        assert_eq!(ChargingRegulator::evaluate_universal_thermal_cap_ma_ex(435, 45, 6000, false, false, false, Some(4200)), None);
        assert_eq!(ChargingRegulator::evaluate_universal_thermal_cap_ma_ex(490, 45, 6000, false, false, false, Some(3200)), Some((1200, false)));
        assert_eq!(ChargingRegulator::evaluate_universal_thermal_cap_ma_ex(510, 45, 6000, false, false, false, Some(1200)), Some((600, true)));
        assert_eq!(ChargingRegulator::evaluate_universal_thermal_cap_ma_ex(480, 45, 6000, false, false, true, Some(1200)), Some((600, true)));
        assert_eq!(ChargingRegulator::evaluate_universal_thermal_cap_ma_ex(476, 45, 6000, false, false, false, Some(1200)), Some((1200, false)));
        assert_eq!(ChargingRegulator::evaluate_universal_thermal_cap_ma_ex(475, 45, 6000, false, false, true, Some(1200)), Some((3200, false)));
    }
}

