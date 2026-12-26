// Lynx Universal - WebUI Frontend Logic & 2-Way Sync Engine
let currentState = null;
let isUpdating = false;

// 1. Root Execution Bridge (KernelSU, APatch, or Local HTTP Daemon)
async function execCmd(cmd) {
    if (typeof ksu !== 'undefined' && ksu.exec) {
        return new Promise((resolve) => {
            ksu.exec(cmd, "{}", (errno, stdout, stderr) => {
                resolve({ errno, stdout, stderr });
            });
        });
    } else {
        // Fallback to local HTTP micro-daemon endpoint
        try {
            const res = await fetch(`/api/exec?cmd=${encodeURIComponent(cmd)}`);
            const data = await res.json();
            return { errno: data.errno || 0, stdout: data.stdout || '', stderr: data.stderr || '' };
        } catch (e) {
            console.warn("Stand-alone browser mode: root command unavailable.", cmd);
            return { errno: -1, stdout: '', stderr: 'Root bridge unavailable in standalone browser mode' };
        }
    }
}

function logToConsole(text, type = 'info') {
    const consoleEl = document.getElementById('console');
    if (!consoleEl) return;
    const entry = document.createElement('div');
    entry.className = type;
    const time = new Date().toLocaleTimeString();
    const localizedText = window.LynxI18n ? window.LynxI18n.text(text) : text;
    entry.textContent = `[${time}] ${localizedText}`;
    consoleEl.appendChild(entry);
    consoleEl.scrollTop = consoleEl.scrollHeight;
}

// 2. Fetch and Sync State from config.json
async function syncState() {
    if (isUpdating) return;
    try {
        let jsonStr = '';
        if (typeof ksu !== 'undefined' && ksu.exec) {
            const res = await execCmd("cat /data/adb/modules/Lynx/config.json 2>/dev/null");
            jsonStr = res.stdout;
        } else {
            const res = await fetch('/config.json');
            jsonStr = await res.text();
        }

        if (jsonStr) {
            const state = JSON.parse(jsonStr);
            currentState = state;
            renderUI(state);
        }
    } catch (e) {
        // Ignore JSON parse errors during file rewrite
    }
}

// 3. Render UI Components from State
function renderUI(state) {
    // Status Badge & Info
    const badge = document.getElementById('status-badge');
    const profile = state.active_profile || 'dormant';
    if (badge) {
        badge.textContent = profile.toUpperCase();
        badge.className = `badge ${profile}`;
    }

    // Dormant First-Setup Banner
    const dormantBanner = document.getElementById('dormant-banner');
    if (dormantBanner) {
        dormantBanner.style.display = (profile === 'dormant' || state.setup_pending) ? 'block' : 'none';
    }

    // Profile Buttons
    document.querySelectorAll('.btn-profile').forEach(btn => {
        const p = btn.dataset.profile;
        if (p === profile) {
            btn.classList.add('active');
            if (p === 'extreme') btn.classList.add('extreme');
        } else {
            btn.classList.remove('active', 'extreme');
        }
    });

    // Overclock Settings
    const ocToggle = document.getElementById('oc-toggle');
    if (ocToggle && !ocToggle.matches(':focus')) {
        ocToggle.checked = !!(state.overclock && state.overclock.enabled);
    }
    const shieldToggle = document.getElementById('thermal-shield-toggle');
    if (shieldToggle && !shieldToggle.matches(':focus')) {
        shieldToggle.checked = (state.cpu && state.cpu.anti_heat_mode !== undefined) ? !!state.cpu.anti_heat_mode : true;
    }
    const ocFloor = document.getElementById('oc-floor-slider');
    const ocFloorVal = document.getElementById('oc-floor-val');
    if (ocFloor && !ocFloor.matches(':active')) {
        const val = (state.overclock && state.overclock.cpu_floor_ratio != null) ? state.overclock.cpu_floor_ratio : 85;
        ocFloor.value = val;
        if (ocFloorVal) ocFloorVal.textContent = `${val}%`;
    }

    // Memory Settings
    const zramSlider = document.getElementById('zram-slider');
    const zramVal = document.getElementById('zram-val');
    if (zramSlider && !zramSlider.matches(':active')) {
        const mb = (state.memory && state.memory.zram_size_mb != null) ? state.memory.zram_size_mb : 2048;
        zramSlider.value = mb;
        if (zramVal) zramVal.textContent = `${mb} MB`;
    }

    const swapSlider = document.getElementById('swap-slider');
    const swapVal = document.getElementById('swap-val');
    if (swapSlider && !swapSlider.matches(':active')) {
        const sw = (state.memory && state.memory.swappiness != null) ? state.memory.swappiness : 80;
        swapSlider.value = sw;
        if (swapVal) swapVal.textContent = sw;
    }

    // Charging Settings
    const bypassToggle = document.getElementById('bypass-toggle');
    if (bypassToggle && !bypassToggle.matches(':focus')) {
        bypassToggle.checked = !!(state.charging && state.charging.bypass_enabled);
    }

    const autocutToggle = document.getElementById('autocut-toggle');
    if (autocutToggle && !autocutToggle.matches(':focus')) {
        autocutToggle.checked = !!(state.charging && state.charging.auto_cut_enabled);
    }

    const isAutoCut = !!(state.charging && state.charging.auto_cut_enabled);
    const smartLimitSlider = document.getElementById('smart-limit-slider');
    const smartLimitVal = document.getElementById('smart-limit-val');
    if (smartLimitSlider) {
        smartLimitSlider.disabled = !isAutoCut;
        smartLimitSlider.style.opacity = isAutoCut ? '1' : '0.45';
        if (!smartLimitSlider.matches(':active')) {
            const lim = (state.charging && state.charging.max_battery_percent != null) ? state.charging.max_battery_percent : 80;
            smartLimitSlider.value = lim;
            if (smartLimitVal) {
                if (!isAutoCut) {
                    smartLimitVal.textContent = 'Nonaktif (Normal 100%)';
                } else {
                    smartLimitVal.textContent = lim >= 100 ? '100% (Penuh & AutoCut)' : `${lim}% (Bypass Langsung)`;
                }
            }
        }
    }

    const nightGuardToggle = document.getElementById('night-guard-toggle');
    if (nightGuardToggle && !nightGuardToggle.matches(':focus')) {
        nightGuardToggle.checked = !!(state.charging && state.charging.night_sleep_guard_enabled);
    }

    const smartTaperingToggle = document.getElementById('smart-tapering-toggle');
    if (smartTaperingToggle && !smartTaperingToggle.matches(':focus')) {
        smartTaperingToggle.checked = (state.charging && state.charging.smart_tapering_enabled != null) ? !!state.charging.smart_tapering_enabled : true;
    }

    const tempSlider = document.getElementById('temp-cutoff-slider');
    const tempVal = document.getElementById('temp-cutoff-val');
    if (tempSlider && !tempSlider.matches(':active')) {
        const c = (state.charging && state.charging.temp_cutoff_c != null) ? state.charging.temp_cutoff_c : 45;
        tempSlider.value = c;
        if (tempVal) tempVal.textContent = `${c}°C`;
    }

    const currentSlider = document.getElementById('current-limit-slider');
    const currentVal = document.getElementById('current-limit-val');
    if (currentSlider && !currentSlider.matches(':active')) {
        const ma = (state.charging && state.charging.limit_current_ma != null) ? state.charging.limit_current_ma : 1500;
        currentSlider.value = ma;
        if (currentVal) currentVal.textContent = `${ma} mA`;
    }

    // Advanced Engine Settings
    const wifiToggle = document.getElementById('wifi-ping-toggle');
    if (wifiToggle && !wifiToggle.matches(':focus')) {
        wifiToggle.checked = !!(state.network && state.network.wifi_ping_stabilizer);
    }

    const adbToggle = document.getElementById('adb-keepalive-toggle');
    if (adbToggle && !adbToggle.matches(':focus')) {
        adbToggle.checked = !!(state.adb_keepalive && state.adb_keepalive.enabled);
    }

    const adbPortInput = document.getElementById('adb-custom-port');
    if (adbPortInput && !adbPortInput.matches(':focus')) {
        adbPortInput.value = (state.adb_keepalive && state.adb_keepalive.port) || 5555;
    }

    const audioToggle = document.getElementById('audio-mmap-toggle');
    if (audioToggle && !audioToggle.matches(':focus')) {
        audioToggle.checked = !!(state.audio && state.audio.low_latency_mmap);
    }

    const joyoseToggle = document.getElementById('joyose-toggle');
    if (joyoseToggle && !joyoseToggle.matches(':focus')) {
        joyoseToggle.checked = !!(state.oem_neutralizer && state.oem_neutralizer.joyose_neutralize);
    }

    const thermalToggle = document.getElementById('thermal-bypass-toggle');
    if (thermalToggle && !thermalToggle.matches(':focus')) {
        thermalToggle.checked = !!(state.thermal && state.thermal.full_bypass);
    }

    const uclampSlider = document.getElementById('uclamp-slider');
    const uclampVal = document.getElementById('uclamp-val');
    if (uclampSlider && !uclampSlider.matches(':active')) {
        const u = (state.uclamp && state.uclamp.game_min_ratio) || 70;
        uclampSlider.value = u;
        if (uclampVal) uclampVal.textContent = `${u}%`;
    }

    const customTempSlider = document.getElementById('custom-temp-slider');
    const customTempVal = document.getElementById('custom-temp-val');
    if (customTempSlider && !customTempSlider.matches(':active')) {
        const ct = (state.thermal && state.thermal.custom_temp_limit_c) || 50;
        customTempSlider.value = ct;
        if (customTempVal) customTempVal.textContent = `${ct}°C`;
    }

    // TCP Congestion Active Button
    const tcp = (state.network && state.network.tcp_congestion) || 'bbr';
    document.querySelectorAll('#tcp-container button').forEach(b => b.classList.remove('active'));
    const tcpBtn = document.getElementById(`tcp-${tcp}`);
    if (tcpBtn) tcpBtn.classList.add('active');

    // Display Refresh Rate Active Button (0 = Auto/Unlocked, must NOT coerce to 120!)
    const rr = (state.display_touch && state.display_touch.refresh_rate_lock != null) ? state.display_touch.refresh_rate_lock : 0;
    document.querySelectorAll('#refresh-rate-container button').forEach(b => b.classList.remove('active'));
    const rrBtn = document.getElementById(`rr-${rr}`);
    if (rrBtn) rrBtn.classList.add('active');

    // Hardware / SoC Info
    const socEl = document.getElementById('soc-info');
    if (socEl) {
        if (state.hardware && state.hardware.soc_name) {
            const spoofTag = state.is_spoofed ? ' [Spoofed]' : '';
            socEl.textContent = `${state.hardware.soc_name} (${state.hardware.soc_type || 'unknown'})${spoofTag}`;
        } else if (state.target_soc) {
            const socLabel = state.target_soc === 'qcom' ? 'Qualcomm' :
                             state.target_soc === 'mtk'  ? 'MediaTek'  : 'Generic';
            const spoofTag = state.is_spoofed ? ' [Spoofed]' : '';
            socEl.textContent = `${socLabel}${spoofTag}`;
        }
    }
}

// 4. Save and Mutate State Atomically
const LYNXD = "/data/adb/modules/Lynx/system/bin/lynxd";

function shellQuote(val) {
    return "'" + String(val).replace(/'/g, "'\\''") + "'";
}

function escapeHtml(val) {
    return String(val ?? '')
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;')
        .replace(/'/g, '&#39;');
}

async function updateStateKey(key, value, isString = false) {
    if (key === 'thermal.full_bypass' && (value === true || value === 'true')) {
        if (!confirm('PERINGATAN: Bypass Termal Ekstrem menurunkan perlindungan suhu. Gunakan hanya dengan pendingin eksternal. Lanjutkan?')) {
            await syncState();
            return;
        }
    }
    if (key === 'overclock.enabled' && (value === true || value === 'true')) {
        if (!confirm('PERINGATAN: Mode Kernel Overclock (OC) menaikkan floor clock CPU/GPU sehingga konsumsi daya & suhu meningkat. Lanjutkan?')) {
            await syncState();
            return;
        }
    }
    if (key === 'charging.bypass_enabled' && (value === true || value === 'true')) {
        if (!confirm('PERINGATAN: Bypass Charging menghentikan arus pengisian ke sel baterai (single-path PMIC dapat memutus daya input). Pastikan charger terhubung. Lanjutkan?')) {
            await syncState();
            return;
        }
    }
    isUpdating = true;
    logToConsole(`Updating ${key} -> ${value}...`);
    const type = typeof value === 'boolean' ? 'bool' : isString ? 'str' : 'val';
    const cmd = `${LYNXD} state set ${shellQuote(key)} ${shellQuote(value)} ${shellQuote(type)}`;
    const res = await execCmd(cmd);
    if (res.errno === 0) {
        logToConsole(`Set ${key} = ${value} success`, 'success');
        if (key.startsWith('charging.')) {
            if (key === 'charging.bypass_enabled') {
                if (value === true || value === 'true') {
                    await execCmd(`${LYNXD} charging bypass >/dev/null 2>&1`);
                } else {
                    await execCmd(`${LYNXD} charging apply >/dev/null 2>&1`);
                }
            } else {
                await execCmd(`${LYNXD} charging apply >/dev/null 2>&1`);
            }
        } else if (key === 'thermal.full_bypass') {
            const tMode = (value === true || value === 'true') ? 'extreme' : 'stable';
            await execCmd(`${LYNXD} thermal mode ${shellQuote(tMode)} >/dev/null 2>&1`);
        } else if (key === 'thermal.custom_temp_limit_c') {
            const safeLimit = Math.max(40, Math.min(85, parseInt(value, 10) || 50));
            await execCmd(`${LYNXD} thermal set-limit ${shellQuote(safeLimit)} >/dev/null 2>&1`);
        } else if (key === 'memory.swappiness') {
            await execCmd(`${LYNXD} memory vm-set swappiness ${shellQuote(value)} >/dev/null 2>&1`);
        } else if (key === 'memory.zram_size_mb') {
            await execCmd(`${LYNXD} memory zram-set ${shellQuote('size=' + value + 'MB')} >/dev/null 2>&1`);
        } else if (key === 'network.wifi_ping_stabilizer') {
            const nMode = (value === true || value === 'true') ? 'gaming' : 'oem';
            await execCmd(`${LYNXD} network preset ${shellQuote(nMode)} >/dev/null 2>&1`);
        }
    } else {
        logToConsole(`Failed setting ${key}: ${res.stderr}`, 'error');
    }
    isUpdating = false;
    await syncState();
}

window.toggleAutoCut = function(el) {
    if (el.checked) {
        const msg = "Perhatian Kompatibilitas Hardware:\n\n• Perangkat dengan IC Bypass (Dual-Path PMIC / ROG / Infinix): Daya charger dialirkan langsung ke mesin.\n• Perangkat Tanpa IC Bypass (Single-Path PMIC seperti Redmi Note 7, POCO): Arus charger akan diputus total sehingga ponsel menyala murni dari baterai (Discharging) hingga turun 3% di bawah batas.\n\nApakah Anda memahami hal ini dan ingin mengaktifkan Batas Pengisian Cerdas?";
        if (!confirm(msg)) {
            el.checked = false;
            return;
        }
    }
    updateStateKey('charging.auto_cut_enabled', el.checked);
};

async function toggleAdbKeepAlive(enabled) {
    const portEl = document.getElementById('adb-custom-port');
    const port = Math.max(1024, Math.min(65535, portEl ? parseInt(portEl.value, 10) || 5555 : 5555));
    if (enabled) {
        await execCmd(`${LYNXD} adb enable ${shellQuote(port)}`);
        logToConsole(`ADB Keep-Alive locked on port ${port}`, 'success');
    } else {
        await execCmd(`${LYNXD} adb disable`);
        logToConsole(`ADB Keep-Alive disabled`, 'info');
    }
    await syncState();
}

async function applyAdbPort() {
    const portEl = document.getElementById('adb-custom-port');
    const port = portEl ? parseInt(portEl.value, 10) : 5555;
    if (!port || port < 1024 || port > 65535) {
        logToConsole(`Port tidak valid! Masukkan port 1024 - 65535`, 'error');
        return;
    }
    await execCmd(`${LYNXD} adb set-port ${shellQuote(port)}`);
    logToConsole(`ADB Custom Port locked to ${port}`, 'success');
    await syncState();
}

// Hoisted helper so both pollTelemetry() and pollGpuInfo() can call it safely
function formatWebGpuGovLabel(g, vendor) {
    if (!g) return '';
    const clean = g.trim();
    if (clean.startsWith('ged_mode_')) {
        const m = clean.replace('ged_mode_', '');
        return `GED Mode ${m} (dvfs_loading_mode)`;
    }
    const isMtk = (vendor && (vendor.toLowerCase().includes('mali') || vendor.toLowerCase().includes('mediatek'))) || ['0','1','2'].includes(clean);
    if (isMtk && ['0','1','2'].includes(clean)) {
        return `GED Mode ${clean} (dvfs_loading_mode)`;
    }
    return clean;
}

// 5. User Interaction Handlers
async function setProfile(profile) {
    if (profile === 'extreme') {
        const confirmExtreme = confirm("PERINGATAN MODE EXTREME:\nMode ini membuka batas termal dan mengunci frekuensi CPU/GPU 100%. Disarankan menggunakan cooler pendingin eksternal untuk menjaga suhu silikon SoC. Lanjutkan?");
        if (!confirmExtreme) return;
    }
    const mapped = profile === 'high' ? 'performance' : profile === 'aggressive' ? 'extreme' : profile;
    const baseline = mapped === 'auto' ? 'balance' : mapped;
    await updateStateKey('active_profile', mapped, true);
    await updateStateKey('baseline_profile', baseline, true);
    await updateStateKey('kernel_profile_id', mapped, true);
    await updateStateKey('profile_overrides', '', true);
    await updateStateKey('setup_pending', 'false');
    if (mapped === 'auto') {
        await execCmd(`${LYNXD} daemon status >/dev/null 2>&1 || nohup ${LYNXD} daemon run </dev/null >/dev/null 2>&1 &`);
    } else if (mapped === 'dormant') {
        await execCmd(`${LYNXD} daemon stop >/dev/null 2>&1; ${LYNXD} profile revert`);
    } else {
        await execCmd(`${LYNXD} profile apply ${shellQuote(mapped)}`);
    }
    pollNativeStatus();
}

async function exportBugReport() {
    logToConsole("Membuat arsip diagnostik lengkap...", "warn");
    const res = await execCmd(`${LYNXD} system log-export`);
    if (res.stdout && !res.stdout.startsWith("Error")) {
        const path = res.stdout.trim();
        logToConsole(`Laporan berhasil dibuat: ${path}`, 'success');
        alert(`Laporan Diagnostik Berhasil Diekspor!\nLokasi file: ${path}`);
    } else {
        logToConsole(`Export gagal: ${res.stderr || res.stdout}`, 'error');
    }
}

async function runMaintenance() {
    logToConsole("Menjalankan SQLite VACUUM & Storage TRIM...", "warn");
    const res = await execCmd(`${LYNXD} maintenance run`);
    const output = res.stdout || res.stderr || "Pemeliharaan & optimasi storage selesai.";
    logToConsole(output, res.errno === 0 ? "success" : "error");
}

async function runCCleaner() {
    logToConsole("Running CCleaner & Memory Compaction...", "warn");
    const res = await execCmd(`${LYNXD} memory clean`);
    logToConsole(res.stdout || "Memory compaction complete.", "success");
}

// 6. Lynx Kernel Manager - High-Frequency Telemetry & Dynamic CPU Clusters
let clusterMaxFreqs = {};
let clusterTopology = [];

let telemetryPollTick = 0;

async function pollTelemetry() {
    telemetryPollTick++;
    if (telemetryPollTick % 4 === 0) {
        loadClusterTopology(false);
    }
    try {
        const res = await execCmd(`cat /dev/lynxd_telemetry.json 2>/dev/null || ${LYNXD} telemetry`);
        if (res.errno === 0 && res.stdout) {
            const data = JSON.parse(res.stdout);
            
            // 1. GPU Telemetry
            const gpuFreqEl = document.getElementById('tel-gpu-freq');
            if (gpuFreqEl && data.gpu_freq !== undefined) gpuFreqEl.textContent = data.gpu_freq;
            const clkEl = document.getElementById('web-gpu-clock');
            if (clkEl && data.gpu_freq !== undefined) clkEl.textContent = `${data.gpu_freq} MHz`;

            const gpuBusyEl = document.getElementById('tel-gpu-busy');
            if (gpuBusyEl && data.gpu_busy !== undefined) gpuBusyEl.textContent = data.gpu_busy;
            const loadEl = document.getElementById('web-gpu-load');
            if (loadEl && data.gpu_busy !== undefined) loadEl.textContent = `${data.gpu_busy}%`;

            const vendorEl = document.getElementById('web-gpu-vendor');
            if (vendorEl && data.gpu_vendor) vendorEl.textContent = data.gpu_vendor;

            if (data.gpu_boost !== undefined) {
                const boostLvl = parseInt(data.gpu_boost, 10);
                [0, 1, 2].forEach(b => {
                    const btn = document.getElementById(`web-btn-gpu-${b}`);
                    if (btn) {
                        if (b === boostLvl) btn.classList.add('active');
                        else btn.classList.remove('active');
                    }
                });
            }

            const govSel = document.getElementById('web-gpu-gov-select');
            if (govSel && data.gpu_avail_govs && data.gpu_avail_govs.length > 0) {
                if (govSel.options.length <= 1 || govSel.dataset.loaded !== 'true') {
                    govSel.innerHTML = '';
                    data.gpu_avail_govs.forEach(g => {
                        const opt = document.createElement('option');
                        opt.value = g;
                        opt.textContent = formatWebGpuGovLabel(g, data.gpu_vendor);
                        if (g === data.gpu_cur_gov || (g.startsWith('ged_mode_') && data.gpu_cur_gov === g.replace('ged_mode_', ''))) opt.selected = true;
                        govSel.appendChild(opt);
                    });
                    govSel.dataset.loaded = 'true';
                } else if (document.activeElement !== govSel && data.gpu_cur_gov) {
                    govSel.value = data.gpu_cur_gov;
                }
            }
            
            // 2. Battery & Temp
            const tempEl = document.getElementById('tel-temp');
            if (tempEl && data.temp !== undefined) tempEl.textContent = data.temp;
            const battLvlEl = document.getElementById('tel-batt-lvl');
            if (battLvlEl && data.batt_level !== undefined) battLvlEl.textContent = data.batt_level;
            const battCurEl = document.getElementById('tel-batt-cur');
            if (battCurEl && data.batt_current_ma !== undefined) {
                const prefix = data.batt_current_ma > 0 ? "+" : "";
                battCurEl.textContent = prefix + data.batt_current_ma;
            }

            // 3. RAM & zRAM
            const ramUsedEl = document.getElementById('tel-ram-used');
            if (ramUsedEl && data.ram_used_mb !== undefined) ramUsedEl.textContent = data.ram_used_mb;
            const ramTotEl = document.getElementById('tel-ram-total');
            if (ramTotEl && data.ram_total_mb !== undefined) ramTotEl.textContent = data.ram_total_mb;

            // 4. CPU Cores Grid
            const coresGrid = document.getElementById('cores-grid');
            if (coresGrid && Array.isArray(data.cpu)) {
                if (coresGrid.children.length !== data.cpu.length) {
                    coresGrid.innerHTML = '';
                    data.cpu.forEach((_, idx) => {
                        const div = document.createElement('div');
                        div.className = 'core-meter';
                        div.id = `core-meter-${idx}`;
                        div.innerHTML = `
                            <div class="core-label">CPU ${idx}</div>
                            <div class="core-freq" id="core-freq-${idx}">-- MHz</div>
                            <div class="core-bar-track">
                                <div class="core-bar-fill" id="core-bar-${idx}"></div>
                            </div>
                        `;
                        coresGrid.appendChild(div);
                    });
                }

                data.cpu.forEach((rawFreq, idx) => {
                    const freqEl = document.getElementById(`core-freq-${idx}`);
                    const barEl = document.getElementById(`core-bar-${idx}`);
                    const freq = parseInt(rawFreq, 10);
                    if (freq > 0) {
                        const mhz = Math.round(freq / 1000);
                        if (freqEl) freqEl.textContent = `${mhz} MHz`;
                        const maxF = clusterMaxFreqs[idx] || 2500000;
                        const pct = Math.min(100, Math.max(5, Math.round((freq / maxF) * 100)));
                        if (barEl) barEl.style.width = `${pct}%`;
                    } else {
                        if (freqEl) freqEl.textContent = 'Offline';
                        if (barEl) barEl.style.width = '0%';
                    }
                });
            }

            // 5. Thermal Zones Grid (Unified)
            if (Array.isArray(data.thermal_zones)) {
                renderThermalZones(data.thermal_zones);
            }

            // 6. Engine / Daemon Status Badge & Runtime Modifier
            if (data.daemon) {
                const engineBadge = document.getElementById('engine-status-badge');
                if (engineBadge) {
                    if (data.daemon.running) {
                        const safePid = escapeHtml(data.daemon.pid || '');
                        engineBadge.innerHTML = `<span style="color:var(--accent-cyan);">● lynxd (${safePid})</span>`;
                    } else {
                        engineBadge.innerHTML = `<span style="color:var(--text-secondary);">○ lynxd</span>`;
                    }
                }
            }
            if (data.runtime) {
                const modTag = document.getElementById('runtime-modifier-tag');
                if (modTag) {
                    if (data.runtime.modifier && data.runtime.modifier !== "None") {
                        modTag.textContent = `${data.runtime.modifier}`;
                        modTag.title = data.runtime.modifier_desc || '';
                        modTag.style.display = 'block';
                    } else {
                        modTag.style.display = 'none';
                    }
                }
            }
        }
    } catch (e) {
        // Silently handle parse errors during polling
    }
}

async function pollNativeStatus() {
    try {
        const res = await execCmd(`cat /dev/lynxd_status.json 2>/dev/null || ${LYNXD} status --json`);
        if (res.errno === 0 && res.stdout) {
            const status = JSON.parse(res.stdout);
            const engineBadge = document.getElementById('engine-status-badge');
            if (engineBadge) {
                if (status.daemon && status.daemon.running) {
                    const safePid = escapeHtml(status.daemon.pid || '');
                    engineBadge.innerHTML = `<span style="color:var(--accent-cyan);">● lynxd (${safePid})</span>`;
                } else {
                    engineBadge.innerHTML = `<span style="color:var(--text-secondary);">○ lynxd</span>`;
                }
            }
            const modTag = document.getElementById('runtime-modifier-tag');
            if (modTag && status.runtime) {
                if (status.runtime.modifier && status.runtime.modifier !== "None") {
                    modTag.textContent = `${status.runtime.modifier}`;
                    modTag.title = status.runtime.modifier_desc || '';
                    modTag.style.display = 'block';
                } else {
                    modTag.style.display = 'none';
                }
            }
        }
    } catch (e) {
        // Silently handle parse errors
    }
}

// Linux CPU lists may contain spaces, commas, ranges, or combinations.
function cpuIdsFromList(value) {
    const ids = new Set();
    String(value).trim().split(/[\s,]+/).forEach(part => {
        if (!/^\d+(?:-\d+)?$/.test(part)) return;
        const [start, last] = part.split('-').map(Number);
        const end = last === undefined ? start : last;
        if (!Number.isSafeInteger(start) || !Number.isSafeInteger(end) || end < start || end > 4096) return;
        for (let cpu = start; cpu <= end; cpu++) ids.add(cpu);
    });
    return [...ids].sort((a, b) => a - b);
}

async function loadClusterTopology(forceRebuild = false) {
    const container = document.getElementById('clusters-container');
    if (!container) return;
    try {
        const res = await execCmd(`${LYNXD} cluster topology`);
        if (res.errno === 0 && res.stdout) {
            const data = JSON.parse(res.stdout);
            if (data.clusters && data.clusters.length > 0) {
                clusterTopology = data.clusters;

                // Cache max freqs for core meter bar calculations
                data.clusters.forEach(c => {
                    if (c.cpus) {
                        cpuIdsFromList(c.cpus).forEach(cpu => {
                            clusterMaxFreqs[cpu] = c.cur_max || 2500000;
                        });
                    }
                });

                // In-place 2-way update if already rendered and not forced
                if (container.querySelector('.cluster-item') && !forceRebuild) {
                    data.clusters.forEach(c => {
                        const item = document.getElementById(`cluster-item-${c.id}`);
                        if (!item) return;
                        const lockBtn = item.querySelector('.btn-lock-cluster');
                        if (lockBtn) {
                            lockBtn.innerHTML = c.is_locked 
                                ? '<svg viewBox="0 0 24 24" width="16" height="16" fill="currentColor"><path d="M18 8h-1V6c0-2.76-2.24-5-5-5S7 3.24 7 6v2H6c-1.1 0-2 .9-2 2v10c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V10c0-1.1-.9-2-2-2zm-6 9c-1.1 0-2-.9-2-2s.9-2 2-2 2 .9 2 2-.9 2-2 2zm3.1-9H8.9V6c0-1.71 1.39-3.1 3.1-3.1 1.71 0 3.1 1.39 3.1 3.1v2z"/></svg>'
                                : '<svg viewBox="0 0 24 24" width="16" height="16" fill="currentColor"><path d="M12 17c1.1 0 2-.9 2-2s-.9-2-2-2-2 .9-2 2 .9 2 2 2zm6-9h-1V6c0-2.76-2.24-5-5-5S7 3.24 7 6h1.9c0-1.71 1.39-3.1 3.1-3.1 1.71 0 3.1 1.39 3.1 3.1v2H6c-1.1 0-2 .9-2 2v10c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V10c0-1.1-.9-2-2-2zm0 12H6V10h12v10z"/></svg>';
                            lockBtn.style.color = c.is_locked ? '#00e676' : 'var(--text-secondary)';
                            lockBtn.style.background = c.is_locked ? 'rgba(0,230,118,0.2)' : 'rgba(255,255,255,0.08)';
                            lockBtn.style.borderColor = c.is_locked ? '#00e676' : 'var(--border-subtle)';
                            lockBtn.onclick = () => toggleClusterLock(c.id, !c.is_locked);
                        }
                        const minSelect = item.querySelector('.select-min-freq');
                        if (minSelect && document.activeElement !== minSelect) {
                            minSelect.value = c.cur_min;
                        }
                        const maxSelect = item.querySelector('.select-max-freq');
                        if (maxSelect && document.activeElement !== maxSelect) {
                            maxSelect.value = c.cur_max;
                        }
                        const govSelect = item.querySelector('.select-gov-name');
                        if (govSelect && document.activeElement !== govSelect) {
                            govSelect.value = c.cur_gov;
                        }
                    });
                    return;
                }

                container.innerHTML = '';
                data.clusters.forEach(c => {
                    const item = document.createElement('div');
                    item.className = 'cluster-item';
                    item.id = `cluster-item-${c.id}`;

                    // Governor dropdown options (escaped)
                    const govOptions = (c.avail_govs || []).map(g =>
                        `<option value="${escapeHtml(g)}" ${g === c.cur_gov ? 'selected' : ''}>${escapeHtml(g)}</option>`
                    ).join('');

                    // Frequency options for min & max dropdowns
                    const minOptions = (c.avail_freqs || []).map(f => {
                        const mhz = Math.round(f / 1000);
                        return `<option value="${escapeHtml(f)}" ${f === c.cur_min ? 'selected' : ''}>${mhz} MHz</option>`;
                    }).join('');

                    const maxOptions = (c.avail_freqs || []).map(f => {
                        const mhz = Math.round(f / 1000);
                        return `<option value="${escapeHtml(f)}" ${f === c.cur_max ? 'selected' : ''}>${mhz} MHz</option>`;
                    }).join('');

                    const lockSvg = c.is_locked 
                        ? '<svg viewBox="0 0 24 24" width="16" height="16" fill="currentColor"><path d="M18 8h-1V6c0-2.76-2.24-5-5-5S7 3.24 7 6v2H6c-1.1 0-2 .9-2 2v10c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V10c0-1.1-.9-2-2-2zm-6 9c-1.1 0-2-.9-2-2s.9-2 2-2 2 .9 2 2-.9 2-2 2zm3.1-9H8.9V6c0-1.71 1.39-3.1 3.1-3.1 1.71 0 3.1 1.39 3.1 3.1v2z"/></svg>'
                        : '<svg viewBox="0 0 24 24" width="16" height="16" fill="currentColor"><path d="M12 17c1.1 0 2-.9 2-2s-.9-2-2-2-2 .9-2 2 .9 2 2 2zm6-9h-1V6c0-2.76-2.24-5-5-5S7 3.24 7 6h1.9c0-1.71 1.39-3.1 3.1-3.1 1.71 0 3.1 1.39 3.1 3.1v2H6c-1.1 0-2 .9-2 2v10c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V10c0-1.1-.9-2-2-2zm0 12H6V10h12v10z"/></svg>';

                    item.innerHTML = `
                        <div class="cluster-header">
                            <div>
                                <span class="cluster-name">Policy ${escapeHtml(c.id)}: ${escapeHtml(c.role)}</span>
                                <div style="font-size: 11px; color: var(--text-secondary); margin-top:2px;">Cores: ${escapeHtml(c.cpus)}</div>
                            </div>
                        </div>
                        <div style="display: flex; gap: 8px; align-items: flex-end; margin-top: 10px;">
                            <div style="flex: 1;">
                                <label style="font-size:11px; color:var(--text-secondary); font-weight:600;">Batas Bawah</label>
                                <select class="select-gov select-min-freq" onchange="setClusterFreq(${c.id}, this.value, null)">
                                    ${minOptions}
                                </select>
                            </div>
                            <div style="flex: 1;">
                                <label style="font-size:11px; color:var(--text-secondary); font-weight:600;">Batas Puncak</label>
                                <select class="select-gov select-max-freq" onchange="setClusterFreq(${c.id}, null, this.value)">
                                    ${maxOptions}
                                </select>
                            </div>
                            <button class="btn-lock-cluster" 
                                style="cursor:pointer; width:48px; height:48px; display:flex; align-items:center; justify-content:center; background:${c.is_locked ? 'rgba(0,230,118,0.2)' : 'rgba(255,255,255,0.08)'}; color:${c.is_locked ? '#00e676' : 'var(--text-secondary)'}; border: 1px solid ${c.is_locked ? '#00e676' : 'var(--border-subtle)'}; border-radius:8px; font-size:16px;"
                                title="${c.is_locked ? 'Terkunci (Proteksi Aktif)' : 'Buka Kunci'}"
                                onclick="toggleClusterLock(${c.id}, ${!c.is_locked})">
                                ${lockSvg}
                            </button>
                        </div>
                        <div style="margin-top: 10px;">
                            <label style="font-size:11px; color:var(--text-secondary); font-weight:600;">Governor</label>
                            <select class="select-gov select-gov-name" onchange="setClusterGov(${c.id}, this.value)">
                                ${govOptions}
                            </select>
                        </div>
                    `;
                    container.appendChild(item);
                });
            }
        }
    } catch (e) {
        console.warn("Failed loading cluster topology", e);
    }
}

async function toggleClusterLock(policyId, shouldLock) {
    const cluster = clusterTopology.find(c => c.id === policyId);
    const min = cluster ? cluster.cur_min : 0;
    const max = cluster ? cluster.cur_max : 0;
    const cmd = shouldLock
        ? `${LYNXD} cluster lock ${shellQuote(policyId)} ${shellQuote(min)} ${shellQuote(max)}`
        : `${LYNXD} cluster unlock ${shellQuote(policyId)}`;
    const res = await execCmd(cmd);
    if (res.errno === 0) {
        logToConsole(`Cluster ${policyId} ${shouldLock ? 'locked' : 'unlocked'}.`, 'success');
        await loadClusterTopology(true);
    } else {
        logToConsole(`Failed to change cluster lock: ${res.stderr}`, 'error');
    }
}

async function setClusterFreq(policyId, minFreq, maxFreq) {
    const cluster = clusterTopology.find(c => c.id === policyId);
    const targetMin = minFreq !== null ? minFreq : (cluster ? cluster.cur_min : 0);
    const targetMax = maxFreq !== null ? maxFreq : (cluster ? cluster.cur_max : 0);

    logToConsole(`Setting Policy ${policyId} Freq: Min=${Math.round(targetMin/1000)}MHz Max=${Math.round(targetMax/1000)}MHz...`);
    const cmd = `${LYNXD} cluster set_freq ${shellQuote(policyId)} ${shellQuote(targetMin)} ${shellQuote(targetMax)}`;
    const res = await execCmd(cmd);
    if (res.errno === 0) {
        logToConsole(`Policy ${policyId} frequency applied.`, 'success');
        if (cluster) {
            if (minFreq !== null) cluster.cur_min = parseInt(minFreq, 10);
            if (maxFreq !== null) cluster.cur_max = parseInt(maxFreq, 10);
        }
        await loadClusterTopology(false);
    } else {
        logToConsole(`Failed setting policy ${policyId} frequency: ${res.stderr}`, 'error');
    }
}

async function setClusterGov(policyId, gov) {
    logToConsole(`Setting Policy ${policyId} Governor: ${gov}...`);
    const cmd = `${LYNXD} cluster set-gov ${shellQuote(policyId)} ${shellQuote(gov)}`;
    const res = await execCmd(cmd);
    if (res.errno === 0) {
        logToConsole(`Policy ${policyId} governor set to ${gov}.`, 'success');
        await loadClusterTopology(false);
    } else {
        logToConsole(`Failed setting governor: ${res.stderr}`, 'error');
    }
}

// 7. Navigation Tab Switching (4-Tab Material 3 Mirror)
function switchTab(tabName) {
    document.querySelectorAll('.tab-pane').forEach(el => el.classList.remove('active'));
    document.querySelectorAll('.nav-item').forEach(el => el.classList.remove('active'));

    const targetTab = document.getElementById(`tab-${tabName}`);
    const targetNav = document.getElementById(`nav-${tabName}`);

    if (targetTab) targetTab.classList.add('active');
    if (targetNav) targetNav.classList.add('active');

    window.scrollTo({ top: 0, behavior: 'smooth' });

    if (tabName === 'tools') {
        loadBackups();
        pollWebWakelocks();
    } else if (tabName === 'engine') {
        loadIoDevices();
    }
}

// 8. AnyKernel3 Flasher & Boot Partition Backup/Restore
async function flashAnyKernel() {
    const input = document.getElementById('flasher-zip-path');
    if (!input || !input.value.trim()) {
        alert("Silakan masukkan path lengkap ke berkas ZIP kernel Anda (misal: /sdcard/Download/kernel.zip).");
        return;
    }
    const zipPath = input.value.trim();
    const confirmFlash = confirm(`PERINGATAN FLASHING KERNEL:\nApakah Anda yakin ingin mem-flash kernel dari:\n${zipPath}?\n\nBoot image saat ini akan otomatis dicadangkan terlebih dahulu.`);
    if (!confirmFlash) return;

    logToConsole(`Memulai flashing AnyKernel3: ${zipPath}...`, 'warn');
    const cmd = `${LYNXD} flasher flash ${shellQuote(zipPath)}`;
    const res = await execCmd(cmd);
    const output = res.stdout || res.stderr || "";
    logToConsole(output, res.errno === 0 ? 'success' : 'error');

    if (res.errno === 0) {
        alert("Flashing kernel selesai dengan sukses!\nSilakan reboot perangkat untuk menerapkan kernel baru.");
    } else {
        alert("Flashing kernel gagal. Periksa konsol log untuk detail error.");
    }
    loadBackups();
}

async function backupBootPartition() {
    logToConsole("Mencadangkan partisi boot/init_boot...", "warn");
    const res = await execCmd(`${LYNXD} flasher backup`);
    logToConsole(res.stdout || res.stderr || "Proses backup selesai.", res.errno === 0 ? 'success' : 'error');
    loadBackups();
}

async function loadBackups() {
    const container = document.getElementById('backup-list');
    if (!container) return;

    try {
        const res = await execCmd(`${LYNXD} flasher list_backups`);
        if (res.errno === 0 && res.stdout) {
            const data = JSON.parse(res.stdout);
            if (data.backups && data.backups.length > 0) {
                container.innerHTML = '';
                data.backups.forEach(b => {
                    const mb = (b.size / (1024 * 1024)).toFixed(1);
                    const item = document.createElement('div');
                    item.className = 'backup-item';
                    const info = document.createElement('div');
                    const nameDiv = document.createElement('div');
                    nameDiv.className = 'backup-name';
                    nameDiv.textContent = String(b.name || '');
                    const subDiv = document.createElement('div');
                    subDiv.className = 'backup-sub';
                    subDiv.textContent = `${mb} MB • ${b.date || ''}`;
                    info.appendChild(nameDiv);
                    info.appendChild(subDiv);
                    const btn = document.createElement('button');
                    btn.className = 'btn-small';
                    btn.textContent = 'Restore';
                    btn.addEventListener('click', () => restoreBoot(String(b.path || '')));
                    item.appendChild(info);
                    item.appendChild(btn);
                    container.appendChild(item);
                });
            } else {
                container.innerHTML = '<div style="font-size: 12px; color: var(--text-muted);">Belum ada backup partisi tersimpan.</div>';
            }
        }
    } catch (e) {
        container.innerHTML = '<div style="font-size: 12px; color: var(--text-muted);">Gagal memuat daftar backup.</div>';
    }
}

async function restoreBoot(path) {
    const confirmRestore = confirm(`PERINGATAN RESTORE BOOT:\nApakah Anda yakin ingin memulihkan partisi dari backup:\n${path}?`);
    if (!confirmRestore) return;

    logToConsole(`Memulihkan partisi dari ${path}...`, 'warn');
    const res = await execCmd(`${LYNXD} flasher restore ${shellQuote(path)}`);
    logToConsole(res.stdout || res.stderr || "Restore selesai.", res.errno === 0 ? 'success' : 'error');
}

async function openNativeApp() {
    logToConsole("Meluncurkan aplikasi Lynx Companion...", "info");
    const res = await execCmd("am start -n com.noir.lynx.debug/com.noir.lynx.ui.MainActivity 2>/dev/null || am start -n com.noir.lynx/.ui.MainActivity 2>/dev/null");
    if (res.errno !== 0) {
        alert("Aplikasi Lynx Companion belum terpasang atau tidak dapat diluncurkan.");
    }
}

// ----------------------------------------------------------------
//  Dynamic Refresh Rate, VM Cache, SELinux, and Applist
// ----------------------------------------------------------------

async function setRefreshRate(hz) {
    const safeHz = parseInt(hz, 10);
    if (isNaN(safeHz) || safeHz < 0 || safeHz > 240) return;
    logToConsole(`Mengubah refresh rate ke ${safeHz} Hz...`);
    const res = await execCmd(`${LYNXD} display set-refresh-rate ${shellQuote(safeHz)}`);
    logToConsole(res.stdout || "Refresh rate disetel", 'success');
    document.querySelectorAll('#refresh-rate-container button').forEach(b => b.classList.remove('active'));
    const btn = document.getElementById(`rr-${safeHz}`);
    if (btn) btn.classList.add('active');
}

async function loadWebTouchPrecision() {
    try {
        const res = await execCmd(`${LYNXD} touch-precision status`);
        if (res.errno !== 0 || !res.stdout) return;
        const d = JSON.parse(res.stdout);
        const card = document.getElementById('card-touch-precision');
        if (card) card.style.display = (d.nvt_present || d.touch_irq_supported || d.ktch_present) ? 'block' : 'none';
        const badge = document.getElementById('web-touch-badge');
        if (badge) badge.textContent = d.nvt_present ? 'NVT HARDWARE' : 'TOUCH IRQ';
        const statusEl = document.getElementById('web-touch-status');
        if (statusEl) {
            const gain = d.micro_gain ?? 1;
            const mult = (1.0 + gain * 0.5).toFixed(1);
            const irqStr = d.nvt_irq_big_cores ? 'Big Cores' : 'Semua Core';
            const spiMhz = ((d.spi_speed_hz || 15000000) / 1000000).toFixed(1);
            statusEl.textContent = `Aktif: Gain Lv ${gain} (${mult}x) • Bezel ${d.edge_guard_px ?? 48} px • SPI ${spiMhz} MHz • IRQ ${irqStr}`;
        }
        const gainInput = document.getElementById('web-touch-gain-input');
        const egInput = document.getElementById('web-touch-eg-input');
        const gmChk = document.getElementById('web-touch-game-mode');
        const irqChk = document.getElementById('web-touch-irq-big');
        if (gainInput) gainInput.value = d.micro_gain ?? 1;
        if (egInput) egInput.value = d.edge_guard_px ?? 48;
        if (gmChk) gmChk.checked = d.game_mode !== false;
        if (irqChk) irqChk.checked = d.nvt_irq_big_cores !== false;
        document.querySelectorAll('#web-touch-gain-chips button').forEach(b => b.classList.remove('active'));
        const activeBtn = document.getElementById(`nvt-gain-${d.micro_gain}`);
        if (activeBtn) activeBtn.classList.add('active');
    } catch (e) {
        console.error("loadWebTouchPrecision error:", e);
    }
}

async function setTouchMicroGain(lv) {
    const clamped = Math.max(0, Math.min(12, parseInt(lv, 10) || 0));
    const gainInput = document.getElementById('web-touch-gain-input');
    if (gainInput) gainInput.value = clamped;
    await applyWebTouchPrecision();
}

async function applyWebTouchPrecision() {
    const gainInput = document.getElementById('web-touch-gain-input');
    const egInput = document.getElementById('web-touch-eg-input');
    const gmChk = document.getElementById('web-touch-game-mode');
    const irqChk = document.getElementById('web-touch-irq-big');
    const gain = Math.max(0, Math.min(12, parseInt(gainInput ? gainInput.value : '1', 10) || 0));
    const eg = Math.max(0, Math.min(240, parseInt(egInput ? egInput.value : '48', 10) || 0));
    const gameMode = gmChk ? gmChk.checked : true;
    const irqBig = irqChk ? irqChk.checked : true;
    await execCmd(
        `${LYNXD} state set ${shellQuote(`display_touch.nvt_micro_gain=${gain}`)} ${shellQuote(`display_touch.nvt_edge_guard_px=${eg}`)} ${shellQuote(`display_touch.nvt_game_mode=${gameMode}`)} ${shellQuote(`display_touch.touch_irq_big_cores=${irqBig}`)}`
    );
    const res = await execCmd(`${LYNXD} touch-precision apply-hardware`);
    logToConsole(res.stdout || "Touch Micro-Sense diterapkan", 'success');
    await loadWebTouchPrecision();
}

async function restoreWebTouchDefaults() {
    await execCmd(
        `${LYNXD} state set display_touch.nvt_micro_gain=1 display_touch.nvt_edge_guard_px=48 display_touch.nvt_spi_speed_hz=15000000 display_touch.nvt_game_mode=true display_touch.nvt_hop_fix=true display_touch.touch_irq_big_cores=true`
    );
    const res = await execCmd(`${LYNXD} touch-precision apply-hardware`);
    logToConsole(res.stdout || "Touch Micro-Sense dipulihkan ke Arise default (Lv 1 / 1.5x)", 'success');
    await loadWebTouchPrecision();
}

async function dropCaches() {
    logToConsole("Membebaskan Cache RAM (Drop Caches)...", "warn");
    const res = await execCmd(`${LYNXD} memory clean`);
    logToConsole(res.stdout || "Cache RAM dibebaskan.", 'success');
}

async function loadWebVmTunables() {
    try {
        const res = await execCmd(`${LYNXD} memory vm-info`);
        if (res.errno === 0 && res.stdout) {
            const data = JSON.parse(res.stdout);
            const setSlider = (id, labelId, val, suffix = '') => {
                const slider = document.getElementById(id);
                const label = document.getElementById(labelId);
                if (slider) slider.value = val;
                if (label) label.textContent = val + suffix;
            };
            if (data.dirty_ratio !== undefined) setSlider('dirty-ratio-slider', 'dirty-ratio-val', data.dirty_ratio, '%');
            if (data.dirty_background_ratio !== undefined) setSlider('dirty-bg-ratio-slider', 'dirty-bg-ratio-val', data.dirty_background_ratio, '%');
            if (data.vfs_cache_pressure !== undefined) setSlider('vfs-pressure-slider', 'vfs-pressure-val', data.vfs_cache_pressure);
            if (data.swappiness !== undefined) setSlider('swappiness-slider', 'swappiness-val', data.swappiness);
            if (data.dirty_expire_centisecs !== undefined) setSlider('dirty-expire-slider', 'dirty-expire-val', (data.dirty_expire_centisecs / 100), 's');
            if (data.dirty_writeback_centisecs !== undefined) setSlider('dirty-wb-slider', 'dirty-wb-val', (data.dirty_writeback_centisecs / 100), 's');
            if (data.stat_interval !== undefined) setSlider('stat-interval-slider', 'stat-interval-val', data.stat_interval, 's');
        }
    } catch (e) {
        console.error("loadWebVmTunables error:", e);
    }
}

async function setWebVmTunable(param, val) {
    const res = await execCmd(`${LYNXD} memory vm-set ${shellQuote(param)} ${shellQuote(val)}`);
    logToConsole(res.stdout || `VM ${param} disetel ke ${val}`, 'info');
}

async function applyWebVmPreset(preset) {
    logToConsole(`Menerapkan preset VM '${preset}'...`);
    const res = await execCmd(`${LYNXD} memory vm-preset ${shellQuote(preset)}`);
    logToConsole(res.stdout || `Preset VM '${preset}' diterapkan`, 'success');
    await loadWebVmTunables();
    document.querySelectorAll('#btn-vm-gaming, #btn-vm-balanced, #btn-vm-battery').forEach(b => b.classList.remove('active'));
    const btn = document.getElementById(`btn-vm-${preset}`);
    if (btn) btn.classList.add('active');
}

async function loadTcpCongestion() {
    const container = document.getElementById('tcp-container');
    if (!container) return;
    try {
        const res = await execCmd(`${LYNXD} network info`);
        if (res.errno === 0 && res.stdout) {
            const data = JSON.parse(res.stdout);
            const cur = (data.current || "").trim();
            const avail = (data.available || "cubic reno").trim().split(/\s+/).filter(Boolean);
            container.innerHTML = '';
            avail.forEach(alg => {
                const btn = document.createElement('button');
                btn.className = `btn btn-primary ${alg === cur ? 'active' : ''}`;
                btn.id = `tcp-${alg}`;
                btn.style.cssText = 'flex: 1; min-width: 70px;';
                btn.textContent = alg.toUpperCase();
                btn.onclick = () => setTcpCongestion(alg);
                container.appendChild(btn);
            });
        }
    } catch (e) {
        console.error("loadTcpCongestion error:", e);
    }
}

async function setTcpCongestion(alg) {
    logToConsole(`Menyetel TCP Congestion Control ke ${alg}...`);
    const res = await execCmd(`${LYNXD} network set_algo ${shellQuote(alg)}`);
    logToConsole(res.stdout || `TCP disetel ke ${alg}`, 'success');
    await updateStateKey('network.tcp_congestion', alg, true);
    document.querySelectorAll('#tcp-container button').forEach(b => b.classList.remove('active'));
    const btn = document.getElementById(`tcp-${alg}`);
    if (btn) btn.classList.add('active');
}

async function loadWebBoefflaAndDoze() {
    try {
        const bRes = await execCmd(`${LYNXD} system boeffla-status`);
        const badge = document.getElementById('boeffla-status-badge');
        if (badge && bRes.errno === 0 && bRes.stdout) {
            const bData = JSON.parse(bRes.stdout);
            if (bData.supported) {
                badge.textContent = "DRIVER: ACTIVE";
                badge.style.color = "var(--accent-green)";
                badge.style.borderColor = "var(--accent-green)";
            } else {
                badge.textContent = "DRIVER: UNSUPPORTED";
                badge.style.color = "var(--text-muted)";
                badge.style.borderColor = "var(--border-glass)";
            }
        }

        const dRes = await execCmd(`${LYNXD} system doze-info`);
        const toggle = document.getElementById('doze-toggle');
        if (toggle && dRes.errno === 0 && dRes.stdout) {
            const dData = JSON.parse(dRes.stdout);
            toggle.checked = (dData.state === "IDLE");
        }
    } catch (e) {
        console.error("loadWebBoefflaAndDoze error:", e);
    }
}

async function loadWebSecurityAndPrintk() {
    try {
        const sRes = await execCmd('getenforce 2>/dev/null');
        const label = document.getElementById('selinux-mode-label');
        if (label && sRes.errno === 0 && sRes.stdout) {
            const mode = sRes.stdout.trim().toLowerCase();
            if (mode.includes('enforc')) {
                label.textContent = 'Enforcing';
                label.style.color = 'var(--accent-green)';
            } else if (mode.includes('permiss')) {
                label.textContent = 'Permissive';
                label.style.color = 'var(--accent-red)';
            }
        }
        const pRes = await execCmd('cat /proc/sys/kernel/printk 2>/dev/null');
        const pToggle = document.getElementById('printk-toggle');
        if (pToggle && pRes.errno === 0 && pRes.stdout) {
            const first = parseInt(pRes.stdout.trim().split(/\s+/)[0], 10);
            if (!isNaN(first)) pToggle.checked = first <= 1;
        }
    } catch (e) {}
}

async function toggleWebAggressiveDoze(enabled) {
    const p = enabled ? '1' : '0';
    logToConsole(`Menyetel Aggressive Doze ke ${enabled ? 'Aktif' : 'Nonaktif'}...`);
    const res = await execCmd(`${LYNXD} system set-doze ${shellQuote(p)}`);
    logToConsole(res.stdout || `Aggressive Doze diperbarui`, 'success');
}

async function setSelinux(val) {
    if (String(val) === '0') {
        if (!confirm('PERINGATAN KEAMANAN: Menyetel SELinux ke Permissive menonaktifkan isolasi keamanan Android. Lanjutkan?')) {
            return;
        }
    }
    const safeVal = String(val) === '0' ? '0' : '1';
    const res = await execCmd(`${LYNXD} system set-selinux ${shellQuote(safeVal)}`);
    logToConsole(res.stdout || `SELinux mode updated`, 'info');
    await loadWebSecurityAndPrintk();
}

async function setPrintkSilent(silent) {
    const param = silent ? 'silent' : 'verbose';
    const res = await execCmd(`${LYNXD} system set-printk ${shellQuote(param)}`);
    logToConsole(res.stdout || `Printk set to ${param}`, 'info');
}

async function loadApplist() {
    try {
        const res = await execCmd(`${LYNXD} applist list`);
        const container = document.getElementById('applist-chips');
        if (!container) return;
        container.innerHTML = '';
        if (res.stdout) {
            const apps = res.stdout.trim().split('\n').filter(Boolean);
            apps.forEach(pkg => {
                const chip = document.createElement('div');
                chip.style.cssText = 'background:var(--bg-elevated); border:1px solid var(--border-glass); border-radius:8px; padding:4px 8px; font-size:11px; display:flex; align-items:center; gap:6px; color:var(--accent-green);';
                const label = pkg.split('.').pop() || pkg;
                const nameSpan = document.createElement('span');
                nameSpan.textContent = label;
                const rmSpan = document.createElement('span');
                rmSpan.style.cssText = 'cursor:pointer; color:var(--text-secondary); font-size:16px; min-width:24px; min-height:24px; display:inline-flex; align-items:center; justify-content:center;';
                rmSpan.textContent = '×';
                rmSpan.addEventListener('click', () => removeAppFromWhitelist(pkg));
                chip.appendChild(nameSpan);
                chip.appendChild(rmSpan);
                container.appendChild(chip);
            });
        }
    } catch (e) {}
}

async function addAppToWhitelist() {
    const input = document.getElementById('applist-input');
    if (!input || !input.value.trim()) return;
    const pkg = input.value.trim();
    await execCmd(`${LYNXD} applist add ${shellQuote(pkg)}`);
    input.value = '';
    logToConsole(`Menambahkan ${pkg} ke whitelist game`, 'success');
    loadApplist();
}

async function removeAppFromWhitelist(pkg) {
    await execCmd(`${LYNXD} applist remove ${shellQuote(pkg)}`);
    logToConsole(`Menghapus ${pkg} dari whitelist game`, 'info');
    loadApplist();
}

// ----------------------------------------------------------------
// Universal GPU, Thermal Zones, Wakelock, and I/O Scheduler
// ----------------------------------------------------------------

async function pollGpuInfo() {
    try {
        const res = await execCmd(`${LYNXD} gpu info`);
        if (res.errno === 0 && res.stdout) {
            const data = JSON.parse(res.stdout);
            const clkEl = document.getElementById('web-gpu-clock');
            const loadEl = document.getElementById('web-gpu-load');
            const vendorEl = document.getElementById('web-gpu-vendor');
            const curMhz = data.cur_mhz !== undefined ? data.cur_mhz : (data.cur_freq !== undefined ? data.cur_freq : '--');
            const loadVal = data.load !== undefined ? data.load : (data.busy !== undefined ? data.busy : 0);
            if (clkEl) clkEl.textContent = `${curMhz} MHz`;
            if (loadEl) loadEl.textContent = `${loadVal}%`;
            if (vendorEl && data.vendor) vendorEl.textContent = data.vendor;

            const boostLvl = data.boost !== undefined ? parseInt(data.boost, 10) : 0;
            [0, 1, 2].forEach(b => {
                const btn = document.getElementById(`web-btn-gpu-${b}`);
                if (btn) {
                    if (b === boostLvl) {
                        btn.classList.add('active');
                    } else {
                        btn.classList.remove('active');
                    }
                }
            });

            // Populate GPU governor selector
            const govSel = document.getElementById('web-gpu-gov-select');
            if (govSel && data.avail_govs && data.avail_govs.length > 0) {
                if (govSel.options.length <= 1 || govSel.dataset.loaded !== 'true') {
                    govSel.innerHTML = '';
                    data.avail_govs.forEach(g => {
                        const opt = document.createElement('option');
                        opt.value = g;
                        opt.textContent = formatWebGpuGovLabel(g, data.vendor);
                        if (g === data.cur_gov || (g.startsWith('ged_mode_') && data.cur_gov === g.replace('ged_mode_', ''))) opt.selected = true;
                        govSel.appendChild(opt);
                    });
                    govSel.dataset.loaded = 'true';
                } else if (document.activeElement !== govSel && data.cur_gov) {
                    govSel.value = data.cur_gov;
                }
            }

            // Populate GPU Target OPP Frequency selector
            const freqSel = document.getElementById('web-gpu-freq-select');
            if (freqSel && data.avail_freqs && data.avail_freqs.length > 0) {
                if (freqSel.options.length <= 1 || freqSel.dataset.loaded !== 'true') {
                    const isQcom = (data.vendor && (data.vendor.toLowerCase().includes('adreno') || data.vendor.toLowerCase().includes('qualcomm')));
                    const isMtk = (data.vendor && (data.vendor.toLowerCase().includes('mali') || data.vendor.toLowerCase().includes('mediatek')));
                    const scalingName = isQcom ? 'Devfreq' : (isMtk ? 'DVFS' : 'Scaling');
                    freqSel.innerHTML = `<option value="0">Auto (Dynamic ${escapeHtml(scalingName)} / Hemat Idle)</option>`;
                    // Sort descending for gamer intuition: highest clock first!
                    const sortedFreqs = [...data.avail_freqs].sort((a, b) => b - a);
                    const maxFreq = sortedFreqs[0];
                    sortedFreqs.forEach(f => {
                        const opt = document.createElement('option');
                        opt.value = f;
                        const isMax = f === maxFreq;
                        opt.textContent = `${f} MHz ${isMax ? '⚡ Peak Gaming (Max OPP)' : ''}`;
                        if (f === curMhz) opt.selected = true;
                        freqSel.appendChild(opt);
                    });
                    freqSel.dataset.loaded = 'true';
                }
            }
        }
    } catch (e) {}
}

async function setWebGpuFreq(freqMhz) {
    const freq = parseInt(freqMhz, 10);
    if (isNaN(freq)) return;
    if (freq <= 0) {
        logToConsole("Melepas kuncian frekuensi GPU (Auto Dynamic Scaling)...");
        const res = await execCmd(`${LYNXD} gpu set_freq 0 0`);
        logToConsole(res.stdout || "GPU dikembalikan ke Auto Dynamic Scaling", 'success');
    } else {
        logToConsole(`Mengunci frekuensi GPU ke ${freq} MHz...`);
        const res = await execCmd(`${LYNXD} gpu set_freq ${shellQuote(freq)} ${shellQuote(freq)}`);
        logToConsole(res.stdout || `GPU OPP ${freq} MHz berhasil dikunci`, 'success');
    }
}

async function setWebGpuGov(gov) {
    if (!gov) return;
    const cleanGov = gov.startsWith('ged_mode_') ? gov.replace('ged_mode_', '') : gov;
    logToConsole(`Menyetel governor GPU ke ${gov}...`);
    const res = await execCmd(`${LYNXD} gpu set_gov ${shellQuote(cleanGov)}`);
    logToConsole(res.stdout || `Governor GPU ${gov} diterapkan`, 'success');
}

async function setWebGpuBoost(lvl) {
    const safeLvl = Math.max(0, Math.min(3, parseInt(lvl, 10) || 0));
    logToConsole(`Menyetel tingkat GPU Boost ke Level ${safeLvl}...`);
    const res = await execCmd(`${LYNXD} gpu set_boost ${shellQuote(safeLvl)}`);
    logToConsole(res.stdout || `GPU Boost level ${safeLvl} diterapkan`, 'success');
    [0, 1, 2].forEach(b => {
        const btn = document.getElementById(`web-btn-gpu-${b}`);
        if (btn) {
            if (b === safeLvl) btn.classList.add('active');
            else btn.classList.remove('active');
        }
    });
}

async function setWebGovPreset(preset) {
    logToConsole(`Menerapkan preset governor schedutil: ${preset}...`);
    const res = await execCmd(`${LYNXD} cluster set-schedutil-preset ${shellQuote(preset)}`);
    logToConsole(res.stdout || `Governor preset ${preset} diterapkan`, 'success');
    ['resp', 'bal', 'power'].forEach(p => {
        const btn = document.getElementById(`web-btn-gov-${p}`);
        if (btn) btn.classList.remove('active');
    });
    const activeMap = { 'responsive': 'resp', 'balanced': 'bal', 'powersave': 'power' };
    const activeBtn = document.getElementById(`web-btn-gov-${activeMap[preset] || 'bal'}`);
    if (activeBtn) activeBtn.classList.add('active');
}

function renderThermalZones(zones) {
    const container = document.getElementById('thermal-zones-grid');
    if (!container || !Array.isArray(zones) || zones.length === 0) return;
    container.innerHTML = '';
    zones.forEach(z => {
        const type = z.type || 'unknown';
        const temp = Math.round(z.temp_c !== undefined ? z.temp_c : (z.temp > 1000 ? z.temp / 1000 : z.temp));
        let color = 'var(--accent-green)';
        if (temp >= 65) color = 'var(--accent-red)';
        else if (temp >= 55) color = 'var(--accent-yellow)';
        else if (temp >= 45) color = 'var(--accent-cyan)';

        const item = document.createElement('div');
        item.className = 'thermal-pill';
        const dispType = type.length > 14 ? type.substring(0, 12) + '..' : type;
        item.innerHTML = `
            <span class="thermal-type">${escapeHtml(dispType)}</span>
            <span class="thermal-val" style="color: ${color};">${temp}°C</span>
        `;
        container.appendChild(item);
    });
}

async function pollThermalZones() {
    try {
        const res = await execCmd(`${LYNXD} thermal status`);
        if (res.errno === 0 && res.stdout) {
            const raw = res.stdout.trim();
            if (raw.startsWith('{')) {
                const data = JSON.parse(raw);
                if (Array.isArray(data.thermal_zones)) {
                    renderThermalZones(data.thermal_zones);
                    return;
                }
            }
            const container = document.getElementById('thermal-zones-grid');
            if (!container) return;
            const lines = raw.split('\n').filter(Boolean);
            if (lines.length > 0) {
                container.innerHTML = '';
                lines.forEach(line => {
                    const parts = line.split('|');
                    if (parts.length >= 2) {
                        const type = parts[0].trim();
                        const temp = parseInt(parts[1].trim(), 10);
                        let color = 'var(--accent-green)';
                        if (temp >= 65) color = 'var(--accent-red)';
                        else if (temp >= 55) color = 'var(--accent-yellow)';
                        else if (temp >= 45) color = 'var(--accent-cyan)';

                        const item = document.createElement('div');
                        item.className = 'thermal-pill';
                        const typeSpan = document.createElement('span');
                        typeSpan.className = 'thermal-type';
                        typeSpan.textContent = type.length > 14 ? type.substring(0, 12) + '..' : type;
                        const valSpan = document.createElement('span');
                        valSpan.className = 'thermal-val';
                        valSpan.style.color = color;
                        valSpan.textContent = `${temp}°C`;
                        item.append(typeSpan, valSpan);
                        container.appendChild(item);
                    }
                });
            }
        }
    } catch (e) {}
}

async function pollWebWakelocks() {
    const list = document.getElementById('wakelock-list');
    if (!list) return;
    list.innerHTML = '<div style="font-size: 11px; color: var(--text-muted);">Memindai sensor wakelock kernel...</div>';
    try {
        const res = await execCmd(`${LYNXD} system top-wakelocks`);
        if (res.errno === 0 && res.stdout) {
            const lines = res.stdout.trim().split('\n').filter(Boolean);
            if (lines.length > 0) {
                list.innerHTML = '';
                lines.forEach(line => {
                    const parts = line.split('|');
                    if (parts.length >= 2) {
                        const name = parts[0].trim();
                        const count = parts[1].trim();
                        const ms = parts[2] ? parts[2].trim() : '0';
                        const sec = Math.round(parseInt(ms, 10) / 1000);
                        const item = document.createElement('div');
                        item.className = 'wakelock-item';
                        const nameSpan = document.createElement('span');
                        nameSpan.className = 'wakelock-name';
                        nameSpan.textContent = name;
                        const statSpan = document.createElement('span');
                        statSpan.className = 'wakelock-stat';
                        statSpan.textContent = `${count}x wake • ${sec}s`;
                        item.append(nameSpan, statSpan);
                        list.appendChild(item);
                    }
                });
            } else {
                list.innerHTML = '<div style="font-size: 11px; color: var(--accent-green);">Tidak ada wakelock aktif saat ini (Deep Sleep optimal).</div>';
            }
        } else {
            list.innerHTML = '<div style="font-size: 11px; color: var(--text-muted);">Tidak ada data wakelock kernel.</div>';
        }
    } catch (e) {
        list.innerHTML = '<div style="font-size: 11px; color: var(--accent-red);">Gagal membaca wakelock.</div>';
    }
}

async function loadIoDevices() {
    const container = document.getElementById('io-devices-container');
    if (!container) return;
    try {
        const res = await execCmd(`${LYNXD} io info`);
        if (res.errno === 0 && res.stdout) {
            const data = JSON.parse(res.stdout);
            if (data.devices && data.devices.length > 0) {
                container.innerHTML = '';
                data.devices.forEach(d => {
                    const device = String(d.name || d.device || '');
                    const current = d.current_scheduler || d.cur || '';
                    const scheds = Array.isArray(d.available_schedulers)
                        ? d.available_schedulers : String(d.avail || '').trim().split(/\s+/).filter(Boolean);
                    const card = document.createElement('div');
                    card.className = 'io-device-card';
                    const header = document.createElement('div');
                    header.className = 'io-device-header';
                    const name = document.createElement('span');
                    name.className = 'io-device-name';
                    name.textContent = `/dev/block/${device}`;
                    const readAhead = document.createElement('span');
                    readAhead.className = 'io-device-ra';
                    const kb = d.current_read_ahead_kb ?? d.ra_kb;
                    readAhead.textContent = Number.isFinite(kb) ? `${kb} KiB` : '—';
                    header.append(name, readAhead);
                    const chips = document.createElement('div');
                    chips.className = 'io-sched-chips';
                    scheds.forEach(scheduler => {
                        const button = document.createElement('button');
                        button.className = `io-chip ${scheduler === current ? 'active' : ''}`;
                        button.textContent = scheduler;
                        button.onclick = () => setWebIoSched(device, scheduler);
                        chips.appendChild(button);
                    });
                    card.append(header, chips);
                    container.appendChild(card);
                });
            } else {
                container.innerHTML = '<div style="font-size: 11px; color: var(--text-muted);">Tidak ditemukan block device storage.</div>';
            }
        }
    } catch (e) {
        container.innerHTML = '<div style="font-size: 11px; color: var(--text-muted);">Gagal memuat scheduler storage.</div>';
    }
}

async function setWebIoSched(dev, sched) {
    if (!/^[A-Za-z0-9_-]+$/.test(dev) || !/^[A-Za-z0-9_-]+$/.test(sched)) return;
    logToConsole(`Menyetel scheduler ${dev} ke ${sched}...`);
    const res = await execCmd(`${LYNXD} io set_scheduler ${shellQuote(dev)} ${shellQuote(sched)}`);
    let result = null;
    try { result = JSON.parse(res.stdout); } catch (_) { /* Older engines have no verified result contract. */ }
    if (res.errno === 0 && result?.ok === true && result.updated > 0) {
        logToConsole(`Scheduler ${sched} diterapkan pada ${dev}`, 'success');
    } else {
        logToConsole('Gagal mengubah scheduler storage.', 'error');
    }
    loadIoDevices();
}

// ----------------------------------------------------------------
//  Deep Kernel & System Tunables (Auto-Discovery Engine)
// ----------------------------------------------------------------

let discoveredTunables = [];
let activeTunableFilter = 'all';

async function runDeepScan() {
    const btn = document.getElementById('btn-deep-scan');
    const container = document.getElementById('deep-tunables-container');
    if (!container) return;

    if (btn) {
        btn.textContent = 'Memindai Kernel & Hardware...';
        btn.disabled = true;
    }
    container.innerHTML = '<div style="font-size:12px; color:var(--accent-cyan); text-align:center; padding:20px 0;">Sedang memindai subsistem kernel, vendor OEM, dan sysfs/procfs...</div>';

    try {
        const res = await execCmd(`${LYNXD} inspect scan`);
        if (res.errno === 0 && res.stdout) {
            try {
                discoveredTunables = JSON.parse(res.stdout);
            } catch (err) {
                discoveredTunables = [];
            }

            if (Array.isArray(discoveredTunables) && discoveredTunables.length > 0) {
                logToConsole(`Deep Scan: Menemukan ${discoveredTunables.length} parameter hardware/kernel yang dapat diatur!`, 'success');
                renderDeepTunables();
            } else {
                container.innerHTML = '<div style="font-size:12px; color:var(--text-muted); text-align:center; padding:16px 0;">Tidak ditemukan node sysfs aktif yang cocok dengan profil sistem ini.</div>';
            }
        } else {
            container.innerHTML = '<div style="font-size:12px; color:var(--accent-red); text-align:center; padding:16px 0;">Gagal menjalankan pemindaian sysfs.</div>';
        }
    } catch (e) {
        container.textContent = '';
        const errDiv = document.createElement('div');
        errDiv.style.cssText = 'font-size:12px; color:var(--accent-red); text-align:center; padding:16px 0;';
        errDiv.textContent = `Error: ${e.message}`;
        container.appendChild(errDiv);
    } finally {
        if (btn) {
            btn.textContent = 'Pindai Seluruh Sistem & Hardware (Deep Scan)';
            btn.disabled = false;
        }
    }
}

function filterDeepTunables(cat) {
    activeTunableFilter = cat;
    document.querySelectorAll('#deep-filters .filter-chip').forEach(c => {
        const handler = c.getAttribute('onclick') || '';
        const match = handler.match(/filterDeepTunables\('([^']+)'\)/);
        const chipCat = match ? match[1] : '';
        if (chipCat.toLowerCase() === cat.toLowerCase()) {
            c.classList.add('active');
        } else {
            c.classList.remove('active');
        }
    });
    renderDeepTunables();
}

function renderDeepTunables() {
    const container = document.getElementById('deep-tunables-container');
    if (!container) return;

    const normCat = s => String(s || '').toLowerCase().replace(/&/g, ' ').replace(/\s+/g, ' ').trim();
    const targetCat = normCat(activeTunableFilter);
    const filtered = activeTunableFilter === 'all' ? discoveredTunables :
        discoveredTunables.filter(t => t.category && normCat(t.category).includes(targetCat));

    if (filtered.length === 0) {
        container.innerHTML = `<div style="font-size:12px; color:var(--text-muted); text-align:center; padding:16px 0;">Tidak ada parameter dalam kategori "${escapeHtml(activeTunableFilter)}".</div>`;
        return;
    }

    container.innerHTML = '';
    filtered.forEach((t, idx) => {
        const card = document.createElement('div');
        card.className = 'tunable-card';

        // Description & Tips (escaped against DOM XSS)
        let descHtml = '';
        if (t.desc && t.desc.trim()) {
            descHtml = `<div style="font-size:11px; color:var(--text-secondary); margin-bottom:6px; line-height:1.4;">${escapeHtml(t.desc)}</div>`;
        }
        let recHtml = '';
        if (t.recommendation && t.recommendation.trim()) {
            recHtml = `<div style="font-size:10px; color:var(--accent-green); background:rgba(16,185,129,0.1); border:1px solid rgba(16,185,129,0.25); border-radius:6px; padding:4px 8px; margin-bottom:8px;"><b>Tips:</b> ${escapeHtml(t.recommendation)}</div>`;
        }

        // Help text banner (extracting '#' comment lines)
        let helpHtml = '';
        if (t.help && t.help.trim()) {
            helpHtml = `<div class="tunable-help"><b># Petunjuk Kernel:</b> ${escapeHtml(t.help)}</div>`;
        }

        // Control element based on auto-discovered type
        let ctrlHtml = '';
        if (t.type === 'bool') {
            const isChecked = t.value === '1' || t.value === 'Y' || t.value === 'true' || t.value === 'enabled';
            ctrlHtml = `
                <div style="display:flex; justify-content:space-between; align-items:center; width:100%;">
                    <span style="font-size:11.5px; color:var(--text-secondary);">Status: <b style="color:${isChecked ? 'var(--accent-green)' : 'var(--text-muted)'}">${isChecked ? 'Aktif (1)' : 'Mati (0)'}</b></span>
                    <label class="switch">
                        <input type="checkbox" class="tunable-bool-input" ${isChecked ? 'checked' : ''}>
                        <span class="slider"></span>
                    </label>
                </div>
            `;
        } else if (t.type === 'choice' && Array.isArray(t.options) && t.options.length > 0) {
            const optsHtml = t.options.map(opt => {
                const val = typeof opt === 'object' ? opt.value : opt;
                const lbl = typeof opt === 'object' ? (opt.label || opt.value) : opt;
                return `<option value="${escapeHtml(val)}" ${val === t.value ? 'selected' : ''}>${escapeHtml(lbl)}</option>`;
            }).join('');
            ctrlHtml = `
                <div style="display:flex; gap:8px; width:100%;">
                    <select class="tunable-input tunable-select-input" id="tunable-input-${idx}" style="flex:1;">
                        ${optsHtml}
                    </select>
                </div>
            `;
        } else {
            ctrlHtml = `
                <div class="tunable-ctrl-row">
                    <input type="text" class="tunable-input" id="tunable-input-${idx}" value="${escapeHtml(t.value ?? '')}">
                    <button class="btn-tunable-apply">
                        Terapkan
                    </button>
                </div>
            `;
        }

        card.innerHTML = `
            <div class="tunable-header">
                <div>
                    <div class="tunable-title">${escapeHtml(t.name)}</div>
                    <div class="tunable-path">${escapeHtml(t.path)}</div>
                </div>
                <span class="tunable-cat-badge">${escapeHtml(t.category || 'General')}</span>
            </div>
            ${descHtml}
            ${recHtml}
            ${helpHtml}
            ${ctrlHtml}
        `;
        const boolEl = card.querySelector('.tunable-bool-input');
        if (boolEl) boolEl.addEventListener('change', () => applyDeepTunable(t.path, boolEl.checked ? '1' : '0'));
        const selEl = card.querySelector('.tunable-select-input');
        if (selEl) selEl.addEventListener('change', () => applyDeepTunable(t.path, selEl.value));
        const btnEl = card.querySelector('.btn-tunable-apply');
        if (btnEl) btnEl.addEventListener('click', () => applyDeepTunable(t.path, document.getElementById(`tunable-input-${idx}`).value));
        container.appendChild(card);
    });
}

async function applyDeepTunable(path, value) {
    logToConsole(`Menyetel ${path} -> ${value}...`);
    const res = await execCmd(`${LYNXD} tunable set ${shellQuote(path)} ${shellQuote(value)}`);
    if (res.errno === 0) {
        logToConsole(`Berhasil menyetel ${path} = ${value}`, 'success');
    } else {
        logToConsole(`Gagal menyetel ${path}: ${res.stderr || res.stdout}`, 'error');
    }
}

async function inspectManualNode() {
    const input = document.getElementById('manual-node-input');
    const resultBox = document.getElementById('manual-node-result');
    if (!input || !input.value.trim() || !resultBox) return;

    const path = input.value.trim();
    resultBox.innerHTML = '<div style="font-size:11px; color:var(--text-muted);">Memeriksa node sysfs...</div>';

    const res = await execCmd(`${LYNXD} inspect node ${shellQuote(path)}`);
    if (res.errno === 0 && res.stdout && res.stdout.startsWith('{')) {
        try {
            const data = JSON.parse(res.stdout);
            let helpHtml = data.help ? `<div class="tunable-help" style="margin-top:6px;"><b># Petunjuk Kernel:</b> ${escapeHtml(data.help)}</div>` : '';
            resultBox.innerHTML = `
                <div class="tunable-card" style="margin-top:6px;">
                    <div class="tunable-header">
                        <div>
                            <div class="tunable-title">${escapeHtml(data.name || path)}</div>
                            <div class="tunable-path">${escapeHtml(data.path)}</div>
                        </div>
                        <span class="tunable-cat-badge">${data.writable ? 'Writable' : 'Read-Only'}</span>
                    </div>
                    ${helpHtml}
                    <div class="tunable-ctrl-row">
                        <input type="text" class="tunable-input" id="manual-val-input" value="${escapeHtml(data.value ?? '')}">
                        <button class="btn-tunable-apply" id="manual-val-apply-btn">
                            Terapkan
                        </button>
                    </div>
                </div>
            `;
            const applyBtn = document.getElementById('manual-val-apply-btn');
            if (applyBtn) applyBtn.addEventListener('click', () => applyDeepTunable(data.path, document.getElementById('manual-val-input').value));
        } catch (e) {
            resultBox.innerHTML = '<div style="font-size:11px; color:var(--accent-red);">Gagal mem-parsing data node.</div>';
        }
    } else {
        resultBox.innerHTML = '<div style="font-size:11px; color:var(--accent-red);">Node tidak ditemukan atau tidak dapat dibaca.</div>';
    }
}

// Initialization & Periodic Sync Polling
window.addEventListener('DOMContentLoaded', () => {
    syncState();
    loadClusterTopology();
    pollTelemetry();
    pollNativeStatus();
    loadApplist();
    pollGpuInfo();
    pollThermalZones();
    loadIoDevices();
    pollWebWakelocks();
    loadTcpCongestion();
    loadWebVmTunables();
    loadWebBoefflaAndDoze();
    loadWebSecurityAndPrintk();
    loadWebTouchPrecision();

    setInterval(() => { if (!document.hidden) syncState(); }, 3000);
    setInterval(() => { if (!document.hidden) pollTelemetry(); }, 1500);
    document.addEventListener('visibilitychange', () => {
        if (!document.hidden) {
            syncState();
            pollTelemetry();
        }
    });

    // Check Standalone Warning
    if (typeof ksu === 'undefined' || !ksu.exec) {
        const warn = document.getElementById('standalone-banner');
        if (warn) warn.style.display = 'block';
    }
});
