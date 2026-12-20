# Design System — MyBandLock

> Native Android Jetpack Compose + Material 3 visual language inspired by **Refero Styles — Apple (Light)** & **Apple Watch Ultra (Dark)**, engineered for `Operate` mode.

## 1. Visual Philosophy
- **Calm RF Instrument:** High-contrast neutral canvases separated purely by tonal steps and crisp `0.5–0.8 dp` hairlines — **zero drop shadows**.
- **One Action Color, One Job:** **Apple Blue (`#0071E3`)** is reserved strictly for primary interactive pills, active tabs, and selections.
- **Instrument-Only Telemetry Accent:** **Battery Green (`#00D959` dark / `#0F8A43` light)** appears exclusively on live RF status indicators, locked pills, and 4-bar RSSI signal meters — never as generic card fills or primary CTA buttons.
- **Native Android Craft:** Full Material 3 interaction guarantees (edge-to-edge insets, adaptive `NavigationBar` on phones / `NavigationRail` on tablets ≥ 680 dp, 48 dp touch targets, predictive Back, `sp` font scaling).

## 2. Color Tokens (`Theme.kt`)

| Role | Light Mode (Frost) | Dark Mode (Absolute OLED) | Usage |
|---|---|---|---|
| Canvas (`background`) | `#F5F5F7` | `#000000` | App canvas and navigation ground |
| Surface (`surface`) | `#FFFFFF` | `#161618` | Grouped 24 dp tiles & dialogs |
| Telemetry Hero (`heroBackground`) | `#FFFFFF` | `#121214` | 28 dp live connection instrument |
| Subtle Track (`segmentedTrack`) | `#EBEBF0` | `#1E1E22` | Telemetry cells & segmented tracks |
| Hairline (`hairline`) | `#E5E5EA` | `#26262A` | 0.5–0.8 dp dividers & tile edges |
| Primary Ink (`onSurface`) | `#1D1D1F` | `#F5F5F7` | Titles, values, primary copy |
| Secondary Ink (`onSurfaceVariant`) | `#6E6E73` | `#8E8E93` | Metadata, helper descriptions |
| Primary Action (`primary`) | `#0071E3` | `#0071E3` | Filled primary pills & active nav |
| Secondary Link (`linkBlue`) | `#0066CC` | `#3AA0FF` | Outlined secondary pills & utility links |
| RF Locked Signal (`signalGreen`) | `#0F8A43` | `#00D959` | Live RF bars, locked dot, 5/6 GHz pill |
| Warning / Fallback (`warningOrange`) | `#C85400` | `#FF8A2B` | Recovering, fallback, blocking profile |
| Destructive (`error`) | `#D7261E` | `#FF453A` | Auth failure & Unlock/Remove actions |

## 3. Typography & Shape Grammar
- **Weights:** `SemiBold` (600) maximum for headlines and active labels; `Medium` (500) for controls; `Normal` (400) for body copy. No heavy `Bold` (700+) display shouts.
- **Tracking:** Tight negative tracking (`-0.7 sp` at 32 sp, `-0.45 sp` at 24 sp, `-0.25 sp` at 17 sp) for crisp composure.
- **Monospace (`tnum`):** Strictly reserved for real RF data (`MHz`, `dBm`, `Mbps`, `BSSID`).
- **Radii:**
  - Telemetry Hero & Dialogs: `28 dp`
  - Content Surfaces: `24 dp`
  - Telemetry Metric Cells & Inputs: `14–16 dp`
  - Buttons, Segmented Controls, Status & Band Pills: Full Pill (`CircleShape`)
- **Zero Unicode Icons:** All glyphs (`SignalBars`, `LockGlyph`, `WifiGlyph`, `CheckGlyph`, `ChevronDownGlyph`, `AlertGlyph`, `SettingsGlyph`, `RefreshGlyph`) are drawn consistently in `BandIcons.kt`.

## 4. Layout & Topology
- **2-Destination Navigation (`Status` & `Jaringan`):** Separates daily glance-and-control (`Status`) from discovery and AP selection (`Jaringan`), preventing endless single-column clutter.
- **No Eyebrows/Kickers:** Section headings carry their own weight without repetitive uppercase kickers.
- **Single-Row Pill Controls:** Segmented capsule selectors replace multi-row chip clutter for band targets and fallback policy.
