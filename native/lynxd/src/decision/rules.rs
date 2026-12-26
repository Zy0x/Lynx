use crate::state::device_state::ThermalLevel;
use crate::state::DeviceState;

#[derive(Debug, Clone)]
pub struct SwitchingPolicy {
    pub min_battery_percent: u32,
    pub block_boost_on_throttling: bool,
}

impl Default for SwitchingPolicy {
    fn default() -> Self {
        Self {
            min_battery_percent: 15,
            block_boost_on_throttling: true,
        }
    }
}

#[cfg(test)]
thread_local! {
    static MOCK_HW_PLUGGED: std::cell::Cell<Option<bool>> = const { std::cell::Cell::new(None) };
}

impl SwitchingPolicy {
    #[cfg(test)]
    pub(crate) fn set_mock_hw_plugged(val: Option<bool>) {
        MOCK_HW_PLUGGED.with(|c| c.set(val));
    }

    fn is_hw_plugged_live() -> bool {
        #[cfg(test)]
        if let Some(mock) = MOCK_HW_PLUGGED.with(|c| c.get()) {
            return mock;
        }
        crate::hardware::ChargingRegulator::is_hardware_plugged()
    }

    /// Validates hardware envelope safety before allowing a boost transition to performance/extreme.
    pub fn can_boost_profile(&self, target_profile: &str, telemetry: &DeviceState) -> Result<(), &'static str> {
        // Mode Performance & Extreme: Unrestricted bypass of normal 48°C thermal throttling!
        // Only guard against emergency critical shutdown (<= 5% battery) or catastrophic runaway (>= 60°C).
        if matches!(target_profile, "extreme" | "performance") {
            let is_plugged = matches!(
                telemetry.raw.battery.status.as_str(),
                "Charging" | "Full" | "Not charging"
            ) || Self::is_hw_plugged_live();
            if !is_plugged && telemetry.raw.battery.capacity <= 5 {
                return Err("Battery level <= 5% (Emergency critical battery protection)");
            }
            if telemetry.derived.temp_celsius_float >= 60.0 {
                return Err("Battery temperature >= 60°C (Emergency thermal runaway protection)");
            }
            return Ok(());
        }

        // Other profiles:
        // Guard 1: Battery level safety (prevents sudden battery shutdown at low voltage when on battery)
        let is_plugged = matches!(
            telemetry.raw.battery.status.as_str(),
            "Charging" | "Full" | "Not charging"
        ) || Self::is_hw_plugged_live();

        if !is_plugged && telemetry.raw.battery.capacity <= self.min_battery_percent {
            return Err("Battery level <= 15% (Low battery guard prevents performance boost)");
        }

        // Guard 2: Thermal throttling safety (48°C comfort threshold)
        if self.block_boost_on_throttling
            && telemetry.derived.thermal_level == ThermalLevel::Throttling
        {
            return Err("Thermal throttling active (Boost blocked to protect SoC temperature)");
        }

        Ok(())
    }

    pub fn can_boost(&self, telemetry: &DeviceState) -> Result<(), &'static str> {
        self.can_boost_profile("performance", telemetry)
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::state::device_state::{BatteryRaw, DerivedState, RawState};

    fn make_test_state(battery_pct: u32, thermal: ThermalLevel) -> DeviceState {
        DeviceState {
            timestamp: 100,
            health: Default::default(),
            raw: RawState {
                battery: BatteryRaw {
                    capacity: battery_pct,
                    temp_raw: 350,
                    current_ma: 0,
                    volt_mv: 4000,
                    status: "Discharging".to_string(),
                },
                ..Default::default()
            },
            derived: DerivedState {
                thermal_level: thermal,
                ..Default::default()
            },
        }
    }

    #[test]
    fn test_can_boost_guardrails() {
        SwitchingPolicy::set_mock_hw_plugged(Some(false));
        struct Reset;
        impl Drop for Reset { fn drop(&mut self) { SwitchingPolicy::set_mock_hw_plugged(None); } }
        let _reset = Reset;

        let policy = SwitchingPolicy::default();

        // Safe case
        let ok_state = make_test_state(80, ThermalLevel::Normal);
        assert!(policy.can_boost(&ok_state).is_ok());

        // Performance & Extreme bypass 48°C thermal throttling cleanly
        let hot_state = make_test_state(90, ThermalLevel::Throttling);
        assert!(policy.can_boost(&hot_state).is_ok());
        assert!(policy.can_boost_profile("extreme", &hot_state).is_ok());

        // Emergency critical battery (<= 5%) and catastrophic thermal runaway (>= 60°C) still guard
        let crit_bat_state = make_test_state(5, ThermalLevel::Normal);
        assert!(policy.can_boost(&crit_bat_state).is_err());

        let mut runaway_state = make_test_state(90, ThermalLevel::Throttling);
        runaway_state.derived.temp_celsius_float = 60.5;
        assert!(policy.can_boost(&runaway_state).is_err());
    }
}
