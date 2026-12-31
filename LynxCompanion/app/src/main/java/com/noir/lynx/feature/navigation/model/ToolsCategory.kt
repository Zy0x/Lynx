package com.noir.lynx.feature.navigation.model

/**
 * ToolsCategory — Single Source of Truth route IDs for Halaman Alat (Tools & Lab Hub).
 *
 * Centralizes all diagnostic tools, hardware/network test suites, maintenance actions,
 * root utilities, and partition flashers away from live kernel Tuning knobs.
 */
enum class ToolsCategory(val id: String) {
    BATTERY_LAB("battery_lab"),
    BENCHMARK("benchmark"),
    HARDWARE_TESTS("hardware_tests"),
    NETWORK_TESTS("network_tests"),
    FLASHER("flasher"),
    LOG_CENTER("log_center"),
    MAINTENANCE("maintenance"),
    APP_MANAGER("app_manager"),
    SYSTEM_PROPS("system_props"),
    ROOT_MODULES("root_modules"),
    HOSTS_MANAGER("hosts_manager"),
    SCRIPTS_PROCESSES("scripts_processes"),
    MEDIA_CODEC("media_codec")
}
