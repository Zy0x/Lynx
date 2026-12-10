# Lynx Vision AI — Scene Training & Calibration Report (V5 Multi-Topology + Choice + Pick-Up Edition)
> Evaluated **60 captured Genshin scenes** across standard & dimmed dialogues, ranked multi-choice dialogs, CG narrations, black interstitials, open-world loot pick-ups, NPC prompts/menus, remote game menus, and start/loading screens.

- **Dialog vs Non-Dialog Accuracy:** `60/60` (`100.0%`)
- **Auto Pick-Up vs Non-Loot Accuracy:** `60/60` (`100.0%`)

## 1. Classification Summary
| Scene Type | Count | Percentage | Autonomous Action | Vision Signature / Anti-False-Positive Shield |
| :--- | :--- | :--- | :--- | :--- |
| **`OPEN_WORLD`** | 34 | 56.7% | 🛡️ Siaga Hening / Pick-Up Only | Active Green HP Bar Shield / Fullscreen Menu Guard |
| **`NPC_SERVICE_MENU`** | 4 | 6.7% | 🛡️ Siaga Hening (0-Tap Suppressed) | Asymmetric Header (Dimmed Auto + Bright Right Icons) Rejects NPC Service Menus |
| **`START_SCREEN`** | 4 | 6.7% | 🛡️ Siaga Hening (0-Tap Suppressed) | Celestia Sky Profile & Zero Dialogue Anchors |
| **`WHITE_LOADING`** | 1 | 1.7% | 🛡️ Siaga Hening (0-Tap Suppressed) | White Ratio >= 85% |
| **`BLACK_INTERSTITIAL`** | 5 | 8.3% | ⚡ Prompt Confirmation Tap (Coords Narration) | Black Header >= 80% + Margins >= 80% + Gold Prompt/Diamond |
| **`STANDARD_DIALOGUE`** | 11 | 18.3% | ⚡ Fast Cycling (SafeAdvance & Ranked Choices) | Bright Header Cream + Dimmed Luma Rings + Bottom Speaker Gold/Subtitle Shield |
| **`SPECIAL_NARRATION`** | 1 | 1.7% | ⚡ Prompt Confirmation Tap (Coords Narration) | Multi-Row Amber-Gold Prompt Text + Isolated Centered Diamond + No HP Bar |

## 2. Per-Scene Telemetry & Features
| Filename | GT Label | Predicted Scene | Discs (Adj/Split/Single/Dim) | Choices | Loot Pills | HP Bar |
| :--- | :--- | :--- | :--- | :---: | :---: | ---: |
| `Screenshot_20261025-051421_Genshin Impact.png` | **NON_DIALOG** | **`OPEN_WORLD`** | 0 (0/0/0/0) | 0 | 0 | 0 |
| `Screenshot_20261025-051429_Genshin Impact.png` | **NON_DIALOG** | **`OPEN_WORLD`** | 0 (0/0/0/0) | 0 | 0 | 0 |
| `Screenshot_20261112-021815_Genshin Impact.png` | **NON_DIALOG** | **`NPC_SERVICE_MENU`** | 1 (0/0/0/5) | 0 | 0 | 0 |
| `scene_20261028_012101_full.png` | **NON_DIALOG** | **`START_SCREEN`** | 0 (0/0/0/3) | 0 | 0 | 0 |
| `scene_20261028_012707_full.png` | **NON_DIALOG** | **`WHITE_LOADING`** | 0 (0/0/0/0) | 0 | 0 | 0 |
| `scene_20261028_012723_full.png` | **NON_DIALOG** | **`START_SCREEN`** | 0 (0/0/0/3) | 0 | 0 | 0 |
| `scene_20261028_012726_full.png` | **NON_DIALOG** | **`START_SCREEN`** | 0 (0/0/0/3) | 0 | 0 | 0 |
| `scene_20261028_012727_full.png` | **NON_DIALOG** | **`START_SCREEN`** | 0 (0/0/0/3) | 0 | 0 | 0 |
| `scene_20261028_022228_full.png` | **NON_DIALOG** | **`OPEN_WORLD`** | 0 (0/0/0/6) | 0 | 0 | 3943 |
| `scene_20261028_025228_full.png` | **DIALOG** | **`BLACK_INTERSTITIAL`** | 0 (0/0/0/0) | 0 | 0 | 0 |
| `scene_20261028_032655_full.png` | **DIALOG** | **`BLACK_INTERSTITIAL`** | 0 (0/0/0/0) | 0 | 0 | 0 |
| `scene_20261028_033521_full.png` | **DIALOG** | **`BLACK_INTERSTITIAL`** | 0 (0/0/0/0) | 0 | 0 | 0 |
| `scene_20261028_033609_full.png` | **DIALOG** | **`BLACK_INTERSTITIAL`** | 0 (0/0/0/0) | 0 | 0 | 0 |
| `scene_20261028_033638_full.png` | **DIALOG** | **`BLACK_INTERSTITIAL`** | 0 (0/0/0/0) | 0 | 0 | 0 |
| `scene_20261108_194201_full.png` | **DIALOG** | **`STANDARD_DIALOGUE`** | 4 (2/4/0/6) | 0 | 0 | 0 |
| `scene_20261112_021838_full.png` | **NON_DIALOG** | **`NPC_SERVICE_MENU`** | 1 (0/0/0/4) | 0 | 0 | 0 |
| `scene_20261112_022416_full.png` | **NON_DIALOG** | **`OPEN_WORLD`** | 0 (0/0/0/5) | 0 | 0 | 3930 |
| `scene_20261112_022431_full.png` | **NON_DIALOG** | **`NPC_SERVICE_MENU`** | 3 (2/1/0/8) | 0 | 0 | 0 |
| `scene_20261113_145636_full.png` | **NON_DIALOG** | **`OPEN_WORLD`** | 0 (0/0/0/4) | 0 | 0 | 3914 |
| `scene_20261116_153051_full.png` | **NON_DIALOG** | **`OPEN_WORLD`** | 0 (0/0/0/3) | 0 | 0 | 4003 |
| `scene_20261116_154903_full.png` | **NON_DIALOG** | **`OPEN_WORLD`** | 0 (0/0/0/4) | 0 | 0 | 4052 |
| `scene_20261116_155030_full.png` | **NON_DIALOG** | **`OPEN_WORLD`** | 0 (0/0/0/4) | 0 | 0 | 3082 |
| `scene_20261117_193234_full.png` | **NON_DIALOG** | **`OPEN_WORLD`** | 0 (0/0/0/5) | 0 | 0 | 3454 |
| `scene_20261117_193813_full.png` | **NON_DIALOG** | **`OPEN_WORLD`** | 0 (0/0/0/4) | 0 | 0 | 3454 |
| `scene_20261117_200613_full.png` | **DIALOG** | **`STANDARD_DIALOGUE`** | 2 (0/1/0/7) | 0 | 0 | 0 |
| `scene_20261117_200736_full.png` | **DIALOG** | **`SPECIAL_NARRATION`** | 0 (0/0/0/1) | 0 | 0 | 0 |
| `scene_20261117_200803_full.png` | **DIALOG** | **`STANDARD_DIALOGUE`** | 2 (0/1/0/5) | 0 | 0 | 0 |
| `scene_20261117_200819_full.png` | **DIALOG** | **`STANDARD_DIALOGUE`** | 2 (0/1/0/6) | 0 | 0 | 0 |
| `scene_20261117_200847_full.png` | **DIALOG** | **`STANDARD_DIALOGUE`** | 2 (0/1/0/5) | 0 | 0 | 0 |
| `scene_20261117_200916_full.png` | **DIALOG** | **`STANDARD_DIALOGUE`** | 2 (0/1/0/6) | 0 | 0 | 0 |
| `scene_20261118_025335_full.png` | **NON_DIALOG** | **`NPC_SERVICE_MENU`** | 3 (2/1/0/7) | 0 | 0 | 0 |
| `scene_20261129_115454_full.png` | **DIALOG** | **`STANDARD_DIALOGUE`** | 1 (0/0/0/9) | 1 | 0 | 0 |
| `scene_20261129_115857_full.png` | **DIALOG** | **`STANDARD_DIALOGUE`** | 4 (0/0/0/5) | 0 | 0 | 0 |
| `scene_20261129_214705_full.png` | **DIALOG** | **`STANDARD_DIALOGUE`** | 1 (0/0/0/5) | 1 | 0 | 0 |
| `scene_20261203_184943_full.png` | **DIALOG** | **`STANDARD_DIALOGUE`** | 0 (0/0/0/5) | 2 | 0 | 0 |
| `scene_20261203_185951_full.png` | **NON_DIALOG** | **`OPEN_WORLD`** | 5 (1/0/0/3) | 0 | 0 | 0 |
| `scene_20261203_230900_full.png` | **NON_DIALOG** | **`OPEN_WORLD`** | 1 (0/0/1/5) | 0 | 0 | 0 |
| `scene_20261209_163509_full.png` | **DIALOG** | **`STANDARD_DIALOGUE`** | 1 (0/0/0/8) | 1 | 0 | 0 |
| `scene_20261210_134000_full.png` | **PICKUP** | **`OPEN_WORLD`** | 0 (0/0/0/5) | 0 | 1 | 3031 |
| `scene_20261210_134032_full.png` | **PICKUP** | **`OPEN_WORLD`** | 0 (0/0/0/4) | 0 | 3 | 3042 |
| `scene_20261210_134044_full.png` | **PICKUP** | **`OPEN_WORLD`** | 0 (0/0/0/6) | 0 | 1 | 3045 |
| `scene_20261210_134116_full.png` | **PICKUP** | **`OPEN_WORLD`** | 0 (0/0/0/4) | 0 | 2 | 3036 |
| `scene_20261210_134247_full.png` | **NON_DIALOG** | **`OPEN_WORLD`** | 0 (0/0/0/5) | 0 | 0 | 2987 |
| `scene_20261210_134308_full.png` | **NON_DIALOG** | **`OPEN_WORLD`** | 0 (0/0/0/4) | 0 | 0 | 3005 |
| `scene_20261210_134405_full.png` | **NON_DIALOG** | **`OPEN_WORLD`** | 0 (0/0/0/6) | 0 | 0 | 3042 |
| `scene_20261210_134451_full.png` | **NON_DIALOG** | **`OPEN_WORLD`** | 0 (0/0/0/7) | 0 | 0 | 3033 |
| `scene_20261210_134516_full.png` | **NON_DIALOG** | **`OPEN_WORLD`** | 0 (0/0/0/6) | 0 | 0 | 3032 |
| `scene_remote_menu_achievement.png` | **NON_DIALOG** | **`OPEN_WORLD`** | 0 (0/0/0/2) | 0 | 0 | 0 |
| `scene_remote_menu_battlepass.png` | **NON_DIALOG** | **`OPEN_WORLD`** | 0 (0/0/0/6) | 0 | 0 | 0 |
| `scene_remote_menu_character.png` | **NON_DIALOG** | **`OPEN_WORLD`** | 0 (0/0/0/4) | 0 | 0 | 0 |
| `scene_remote_menu_events.png` | **NON_DIALOG** | **`OPEN_WORLD`** | 0 (0/0/0/4) | 0 | 0 | 0 |
| `scene_remote_menu_handbook.png` | **NON_DIALOG** | **`OPEN_WORLD`** | 0 (0/0/0/1) | 0 | 0 | 0 |
| `scene_remote_menu_inventory.png` | **NON_DIALOG** | **`OPEN_WORLD`** | 0 (0/0/0/2) | 0 | 0 | 0 |
| `scene_remote_menu_mail.png` | **NON_DIALOG** | **`OPEN_WORLD`** | 0 (0/0/0/3) | 0 | 0 | 0 |
| `scene_remote_menu_map.png` | **NON_DIALOG** | **`OPEN_WORLD`** | 0 (0/0/0/4) | 0 | 0 | 0 |
| `scene_remote_menu_paimon.png` | **NON_DIALOG** | **`OPEN_WORLD`** | 1 (0/0/1/5) | 0 | 0 | 0 |
| `scene_remote_menu_quest.png` | **NON_DIALOG** | **`OPEN_WORLD`** | 0 (0/0/0/1) | 0 | 0 | 0 |
| `scene_remote_menu_settings.png` | **NON_DIALOG** | **`OPEN_WORLD`** | 0 (0/0/0/2) | 0 | 0 | 0 |
| `scene_remote_menu_shop.png` | **NON_DIALOG** | **`OPEN_WORLD`** | 0 (0/0/0/2) | 0 | 0 | 0 |
| `scene_remote_menu_wish.png` | **NON_DIALOG** | **`OPEN_WORLD`** | 0 (0/0/0/5) | 0 | 0 | 0 |
