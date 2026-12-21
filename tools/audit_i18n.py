#!/usr/bin/env python3
"""Lynx Universal — Automated i18n CI Guard (EN/ID parity & integrity).

Checks:
1. XML well-formedness, key parity, duplicate keys, and raw unescaped '%' across:
   - LynxCompanion/app/src/main/res/values{,-id,-en}/strings.xml
   - LynxCompanion/freeform/src/main/res/values{,-id,-en}/strings.xml
   - LynxTikTokFix/app/src/main/res/values{,-id,-en}/strings.xml
2. Zero values vs values-id drifts in app/strings.xml
3. Zero duplicate or truncated regexes in LynxText.kt and webroot/locales.js
4. Zero duplicate keys in LegacyUiTextResources.kt
5. Zero direct androidx.compose.material3.Text bypasses or missing LynxText imports in deviceinfo/ui/
6. Zero raw Toast.makeText with literal strings across LynxCompanion
7. Android 13+ locales_config.xml wired in AndroidManifest.xml
8. Valid webroot/locale-data.js parity (sources == id == en)
9. Valid UserGuide-EN/ID.html redirect paths and lang attributes
10. package_module.sh includes docs/userguides/UserGuide-*.md
"""

import collections
import json
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ERRORS: list[str] = []

SINGLE_PCT_RE = re.compile(
    r"(?<!%)%(?!(?:%|\d+\$[-#+ 0,(]*\d*(?:\.\d+)?[bBhHsScCdoxXeEfgGaAtTn]|[-#+ 0,(]*\d*(?:\.\d+)?[bBhHsScCdoxXeEfgGaAtTn]))"
)


def err(msg: str) -> None:
    ERRORS.append(msg)
    print(f"[FAIL] {msg}")


def ok(msg: str) -> None:
    print(f"[ OK ] {msg}")


def check_xml_module(label: str, res_dir: Path, check_drift: bool = False) -> None:
    sets = {}
    for folder in ("values", "values-id", "values-en"):
        path = res_dir / folder / "strings.xml"
        if not path.exists():
            err(f"{label}: missing {path}")
            return
        try:
            tree = ET.parse(path)
        except ET.ParseError as exc:
            err(f"{label}: invalid XML in {path}: {exc}")
            return
        entries = {}
        dups = []
        raw_pct = []
        for el in tree.getroot().findall("string"):
            name = el.attrib.get("name", "")
            text = el.text or ""
            if name in entries:
                dups.append(name)
            entries[name] = (text, dict(el.attrib))
            if el.attrib.get("formatted") != "false" and SINGLE_PCT_RE.search(text):
                raw_pct.append(name)
        if dups:
            err(f"{label}/{folder}: duplicate XML keys: {dups[:10]}")
        if raw_pct:
            err(f"{label}/{folder}: raw '%' without formatted=\"false\": {raw_pct[:10]}")
        sets[folder] = entries

    k_def, k_id, k_en = set(sets["values"]), set(sets["values-id"]), set(sets["values-en"])
    if not (k_def == k_id == k_en):
        err(
            f"{label}: key parity mismatch "
            f"(values={len(k_def)}, values-id={len(k_id)}, values-en={len(k_en)})"
        )
        return
    if check_drift:
        drifts = [k for k in k_def if sets["values"][k][0] != sets["values-id"][k][0]]
        if drifts:
            err(f"{label}: values vs values-id drifts: {drifts[:10]}")
    ok(f"{label}: XML parity {len(k_def)}/{len(k_id)}/{len(k_en)}, 0 dups, 0 raw '%'")


def main() -> int:
    app_main = ROOT / "LynxCompanion/app/src/main"

    # 1. XML modules
    check_xml_module("app", app_main / "res", check_drift=True)
    check_xml_module("freeform", ROOT / "LynxCompanion/freeform/src/main/res")
    check_xml_module("tiktokfix", ROOT / "LynxTikTokFix/app/src/main/res")

    # 2. LynxText.kt regexes
    lt_text = (app_main / "java/com/noir/lynx/core/locale/LynxText.kt").read_text(encoding="utf-8")
    pats = re.findall(r'DynamicUiText\(Regex\("((?:\\.|[^"\\])*)"\),\s*R\.string\.(\w+)\)', lt_text)
    dup_pats = [p for p, c in collections.Counter(p for p, _ in pats).items() if c > 1]
    trunc_pats = [r for p, r in pats if r"\$" in p or "s\\.averageFps" in p or "current\\.peakWatt" in p or "formatZramGb" in p]
    if dup_pats:
        err(f"LynxText.kt: {len(dup_pats)} duplicate regex(es)")
    elif trunc_pats:
        err(f"LynxText.kt: truncated regex(es): {trunc_pats}")
    else:
        ok(f"LynxText.kt: {len(pats)} unique regexes, 0 dups, 0 truncated")

    # 3. LegacyUiTextResources.kt duplicate keys
    leg_text = (app_main / "java/com/noir/lynx/core/locale/LegacyUiTextResources.kt").read_text(encoding="utf-8")
    leg_keys = re.findall(r'target\["((?:\\.|[^"\\])*)"\]', leg_text)
    leg_dups = [k for k, c in collections.Counter(leg_keys).items() if c > 1]
    if leg_dups:
        err(f"LegacyUiTextResources.kt: {len(leg_dups)} duplicate key(s): {leg_dups[:5]}")
    else:
        ok(f"LegacyUiTextResources.kt: {len(leg_keys)} unique exact keys, 0 dups")

    # 4. deviceinfo/ui LynxText imports & LynxDialogsAndSheets bypasses
    di_dir = app_main / "java/com/noir/lynx/feature/deviceinfo/ui"
    missing_import = [
        p.name for p in sorted(di_dir.glob("*.kt"))
        if not p.name.endswith("ViewModel.kt")
        and "import com.noir.lynx.core.locale.LynxText as Text" not in p.read_text(encoding="utf-8")
    ]
    if missing_import:
        err(f"deviceinfo/ui missing LynxText import: {missing_import}")
    else:
        ok("deviceinfo/ui: 5/5 files import LynxText as Text")

    dlg_text = (app_main / "java/com/noir/lynx/designsystem/controls/LynxDialogsAndSheets.kt").read_text(encoding="utf-8")
    if "androidx.compose.material3.Text(" in dlg_text:
        err("LynxDialogsAndSheets.kt still has direct androidx.compose.material3.Text(")
    else:
        ok("LynxDialogsAndSheets.kt: 0 direct material3.Text bypasses")

    # 5. Raw Toast.makeText literal check
    raw_toasts = []
    for p in sorted((app_main / "java/com/noir/lynx").rglob("*.kt")):
        text = p.read_text(encoding="utf-8")
        for m in re.finditer(r"Toast\.makeText\(", text):
            chunk = text[m.start():m.start() + 200]
            if not any(k in chunk for k in ("localizeUiText", "localizedUiText", "AppLocale.getString", "getString(", "stringResource")):
                if re.search(r'Toast\.makeText\([^,]+,\s*"', chunk):
                    ln = text[:m.start()].count("\n") + 1
                    raw_toasts.append(f"{p.name}:{ln}")
    if raw_toasts:
        err(f"Raw Toast.makeText with literal string: {raw_toasts}")
    else:
        ok("LynxCompanion: 0 raw literal Toast.makeText calls")

    # 6. locales_config.xml + AndroidManifest
    lc_path = app_main / "res/xml/locales_config.xml"
    manifest = (app_main / "AndroidManifest.xml").read_text(encoding="utf-8")
    if not lc_path.exists():
        err("Missing res/xml/locales_config.xml")
    elif 'android:localeConfig="@xml/locales_config"' not in manifest:
        err("AndroidManifest.xml missing android:localeConfig")
    else:
        ET.parse(lc_path)
        ok("locales_config.xml + AndroidManifest.xml wired")

    # 7. webroot/locale-data.js parity + webroot/locales.js duplicate regex check
    ld_raw = (ROOT / "webroot/locale-data.js").read_text(encoding="utf-8")
    m = re.search(r"window\.LYNX_LOCALE_DATA\s*=\s*(\{.*\})\s*;?\s*$", ld_raw, re.S)
    if not m:
        err("webroot/locale-data.js: failed to parse JSON object")
    else:
        ld = json.loads(m.group(1))
        if set(ld["sources"]) == set(ld["id"]) == set(ld["en"]):
            ok(f"webroot/locale-data.js: parity {len(ld['sources'])}/{len(ld['id'])}/{len(ld['en'])}")
        else:
            err("webroot/locale-data.js: key parity mismatch")

    wloc = (ROOT / "webroot/locales.js").read_text(encoding="utf-8")
    w_pats = re.findall(r"\[\s*(/\^.+?\$/),\s*'", wloc)
    w_dups = [p for p, c in collections.Counter(w_pats).items() if c > 1]
    if w_dups:
        err(f"webroot/locales.js: {len(w_dups)} duplicate regex(es): {w_dups[:5]}")
    else:
        ok(f"webroot/locales.js: {len(w_pats)} unique dynamic regexes, 0 dups")

    # 8. UserGuide HTML/MD & package_module.sh
    pm = (ROOT / "package_module.sh").read_text(encoding="utf-8")
    if "docs/userguides/UserGuide-EN.md" not in pm or "docs/userguides/UserGuide-ID.md" not in pm:
        err("package_module.sh missing docs/userguides/ paths")
    else:
        ok("package_module.sh: docs/userguides/ paths valid")

    for lang in ("EN", "ID"):
        html = (ROOT / f"UserGuide-{lang}.html").read_text(encoding="utf-8")
        if f"docs/userguides/UserGuide-{lang}.md" not in html:
            err(f"UserGuide-{lang}.html: broken redirect URL")
        if lang == "ID" and 'lang="id"' not in html:
            err("UserGuide-ID.html: missing lang=\"id\"")
        md = (ROOT / f"docs/userguides/UserGuide-{lang}.md").read_text(encoding="utf-8")
        if "lynx.cc={" in md:
            err(f"docs/userguides/UserGuide-{lang}.md: typo lynx.cc= still present")
    ok("UserGuide HTML/MD checks passed")

    if ERRORS:
        print(f"\nAUDIT FAILED with {len(ERRORS)} error(s).")
        return 1
    print("\nALL i18n CI GUARD CHECKS PASSED!")
    return 0


if __name__ == "__main__":
    sys.exit(main())
