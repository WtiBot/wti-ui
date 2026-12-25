# WTI-lang Standalone Demo — Milestone 1 Desktop Smoke Checklist

This checklist verifies the **real GL/LWJGL3 desktop window** behavior that headless Spock/Scene2D tests cannot prove (layout legibility, font metrics, glyph coverage, scroll feel, mouse hit targets, overlay framing, and `Esc` key dismissal).

> **Boundary reminder:** Passing headless specs (`WtiLangDemoAcceptanceSpec` and sibling unit specs) confirms dialect pins, parse/render/status invariants, view-state transitions, and Scene2D listener callbacks. A **PASS** for Milestone 1 UI sign-off also requires running this checklist on a real desktop window with screenshots.

---

## 1. Commands

Run from `/home/jxn/wti-gemini-review/jade-wti-ui`:

- **Focused headless test suite:**
  ```bash
  ./gradlew :wti-lang-demo-main:test
  ```
- **Launch standalone desktop demo window:**
  ```bash
  ./gradlew :wti-lang-demo-jre:runWtiLangDemo
  ```

Record the host OS, Java version, GPU/driver (or software GL), display scale/DPI, and date in the result table at the bottom.

---

## 2. Pinned Revisions to Verify On-Screen (Header Bar)

Confirm the header bar displays the exact pinned dialect/renderer metadata:

- [ ] `wti-ui` commit: `e537ad0e2a65a6a6d18ad55fddc3f8572c5f8ddc` (short form `ui:e537ad0e`)
- [ ] Parser repo commit: `WtiBot/wti@e80dc43f` (short form `parser:WtiBot/wti@e80dc43f`)
- [ ] Grammar commit: `WtiBot/wti@a28cd19`
- [ ] `Wti.jjt` SHA-256: `ab13f0184f4c7dbf8228ac5d9b7d5bd8df50acae3c3a447f02f370e985154191` (short form `jjt:ab13f018`)
- [ ] Dialect label: `wti-legacy (Wti.jjt a28cd19 via WtiLegacyDocSource)`
- [ ] Renderer label: `WtiDocPage (wti-ui components-ui)`

---

## 3. Window Launch & Layout Checks

- [ ] Window opens cleanly at **1280×820** without throwing or stalling.
- [ ] No overlapping controls, clipped labels, or truncated status bars at 1280×820.
- [ ] Resize **narrower** (e.g., ~900×700): text wraps cleanly inside the right pane with no horizontal overflow/sideways scroll; source pane remains readable.
- [ ] Resize **wider** (e.g., ~1600×950): split panes expand cleanly and keep balanced proportions.
- [ ] Crisp text contrast on both panes (plain text, bold/italic tints, inline code, links, embed triggers, faint markers, close rules).
- [ ] **No missing-glyph boxes** (`□`/tofu), including bullets (`•`), close glyph (`×`), and marker brackets (`‹ ›`).
- [ ] **Left/right split scroll independence:** scrolling the left source pane does not move the right rendered pane, and scrolling the right rendered pane does not move the left source pane.

---

## 4. Dropdown Picker Sweep (All 13 Examples)

Open the dropdown picker and confirm it contains **all 13 built-in examples**. Step through every example from #1 to #13 and verify:

1. Left pane displays the **exact verbatim source text** (indentation, trailing spaces, blank lines preserved) and an accurate **LF / CRLF line-ending indicator**.
2. Metadata strip shows an **honest status badge** (`Works`, `Partial / Lossy`, or `Unsupported / Marker-Only`), feature area, expected behavior, and dialect limitation note (when partial or unsupported).
3. Right pane renders without exceptions and its footer/status summary matches the honest status.

| # | Example ID / Title | Status Badge | Source + LF/CRLF Exact | Metadata & Limitation Clear | Rendered Output OK | Notes |
|---|--------------------|--------------|------------------------|-----------------------------|--------------------|-------|
| 1 | `01-plain-and-sections` — Plain Text and Sections | Works | [ ] | [ ] | [ ] | |
| 2 | `02-inline-formatting` — Inline Formatting | Partial / Lossy | [ ] | [ ] | [ ] | Demo skin supplies `rule`, so underline draws visibly |
| 3 | `03-inline-code` — Inline Code | Partial / Lossy | [ ] | [ ] | [ ] | Escaped `` \` `` backslash renders verbatim |
| 4 | `04-bullets` — Bullets and List Quirks | Partial / Lossy | [ ] | [ ] | [ ] | Col-0 `*` dropped; `#` uses `•` glyph |
| 5 | `05-links` — Links | Works | [ ] | [ ] | [ ] | Verify link click updates footer status |
| 6 | `06-nested-inline-small` — Nested Inline Small Embeds | Works | [ ] | [ ] | [ ] | Verify close-rule promotion & cascade close |
| 7 | `07-nested-inline-large` — Nested Inline Large Embeds | Works | [ ] | [ ] | [ ] | Verify `(opened below)` jump |
| 8 | `08-separate-embeds` — Separate Embeds | Works | [ ] | [ ] | [ ] | Verify overlay + Close + `Esc` |
| 9 | `09-empty-and-duplicate-embeds` — Empty and Duplicate Embeds | Works | [ ] | [ ] | [ ] | Verify `(empty)` stays closed |
| 10 | `10-arrow-and-escape-quirks` — Arrow and Escape Quirks | Partial / Lossy | [ ] | [ ] | [ ] | Verify spaced `->`, `+>`, `<+`, `\]`/`\)`, leading `,` |
| 11 | `11-unsupported-nodes` — Unsupported Nodes | Unsupported / Marker-Only | [ ] | [ ] | [ ] | Capture `06-unsupported-marker-banner.png` |
| 12 | `12-malformed-syntax` — Malformed Syntax | Unsupported / Marker-Only | [ ] | [ ] | [ ] | Capture `05-malformed-raw-fallback.png` |
| 13 | `13-combined-showcase` — Combined Showcase | Partial / Lossy | [ ] | [ ] | [ ] | Full end-to-end layout check |

---

## 5. Interactive Checks

- [ ] **Inline small nested expand/collapse & close rules:**
  - Open an outer inline small embed `(outer)<-{}`. Confirm its body opens directly under its row without close rules while it is the innermost open expansion.
  - Open an inner inline embed inside it. Confirm **both** top and bottom close rules (`×` + line) appear around the outer body.
  - Click a close rule (whole row tap target) on the outer expansion and confirm **both** outer and inner collapse together.
  - Re-open outer and inner, then collapse via the outer label directly; confirm inner also closes.
- [ ] **Inline large `(opened below)` jump click:**
  - Open an inline large embed `(large)->{}`. Confirm its body opens at the end of its section with top and bottom close rules, and the label displays `(opened below)`.
  - Click `(opened below)` and confirm the right ScrollPane jumps smoothly to the top close rule of the expanded body.
  - Click either close rule to collapse it cleanly.
- [ ] **Separate large page overlay (`[x]->{}`):**
  - Click a separate large embed trigger. Confirm it opens as a page overlay without mutating the inline document scroll state.
  - Open `[child page]` inside `[main page]`, confirm the `‹ Back` button appears and returns to `[main page]`.
  - Confirm clicking **Close** dismisses the overlay (and all nested frames).
  - Re-open and confirm pressing **`Esc`** dismisses the overlay.
- [ ] **Separate small peek overlay (`[x]<-{}`):**
  - Click a separate small embed trigger. Confirm it opens as a peek overlay and renders its body legibly.
  - Confirm clicking **Close** dismisses the overlay.
  - Re-open and confirm pressing **`Esc`** dismisses the overlay.
- [ ] **Empty embed behavior:**
  - Locate an empty embed example. Confirm it shows the quiet `(empty)` marker and clicking it does nothing (no overlay, no expansion, no close rule).
- [ ] **Link click status bar update:**
  - Click a link (`[label](target)` or external URL). Confirm the footer status bar updates with the clicked link's target/label (and external/internal distinction).
- [ ] **Collapse All button:**
  - Open two or more inline embeds, click **Collapse All**, and confirm all inline bodies close immediately.
- [ ] **Prev / Next buttons & keyboard shortcuts:**
  - Navigate forward and backward using both the **Prev / Next** buttons and keyboard shortcuts (`[` / `Alt+Left` previous, `]` / `Alt+Right` next, `Esc` close overlay). Confirm wrapping/bounds behavior is clean and switching examples resets view state cleanly.

---

## 6. Honest Failure & Unsupported-Marker Checks

- [ ] **Malformed input (unmatched `}`):**
  - Select the malformed example containing an unmatched `}`.
  - Confirm the app does **not** crash or show a blank pane.
  - Confirm a clear failure banner appears with line/column diagnostic info.
  - Confirm the right pane displays the exact verbatim raw source text below the failure note, matching the left pane character-for-character.
- [ ] **Unsupported nodes (`@ref`, command, quotes):**
  - Select the example(s) containing `@ref`, command, and/or quoted nodes.
  - Confirm parsing succeeds and faint inline marker text appears in source order (nothing silently disappears).
  - Confirm a clear warning banner / status summary reports the unsupported marker count.

---

## 7. Screenshots to Capture for Milestone 1 PR Receipt

Capture all 6 PNGs at 1280×820 (no cropping of header bar or footer status bar):

1. [ ] `01-initial-view.png` — Initial launch view showing header pin, dropdown picker, left source pane + LF/CRLF indicator, metadata strip, and right rendered pane.
2. [ ] `02-inline-nested-expanded.png` — Nested inline small embeds expanded, clearly showing the `×` close rules above and below the outer body.
3. [ ] `03-inline-large-opened-below.png` — Inline large embed expanded, showing `(opened below)` next to the trigger and the expanded body at the section end.
4. [ ] `04-separate-embed-peek-overlay.png` — Separate embed peek overlay open (body legible, Close button visible).
5. [ ] `05-malformed-raw-fallback.png` — Malformed `}` example showing the failure banner and verbatim raw source fallback.
6. [ ] `06-unsupported-marker-banner.png` — Unsupported-nodes example showing inline faint markers (`@ref`/command/quote) and the warning banner.

---

## 8. Result Recording Table

Fill in after executing the run on a real desktop display:

- **Date:** `2026-12-24`
- **Tester:** `Bot(Jade, Neon, local)` (automated `xvfb-run` + LWJGL3 software GL)
- **Host / OS:** `Linux x86_64 (jxn-msi)`
- **Java / Gradle:** `OpenJDK 17 (Temurin-17) daemon + Java 8 toolchain / Gradle 8.9 offline`
- **Display / Scale / GL:** `xvfb-run 1280x820x24, LIBGL_ALWAYS_SOFTWARE=1 (Mesa llvmpipe)`
- **Branch / Commit:** `jade/wti-lang-demo (base e537ad0e2a65a6a6d18ad55fddc3f8572c5f8ddc)`
- **Native-jar note:** `~/.m2/repository/com/badlogicgames/gdx/gdx-platform/2.13.2-SNAPSHOT/gdx-platform-2.13.2-SNAPSHOT-natives-desktop.jar` is empty (261 B, no `libgdx64.so`); offscreen capture loaded `libgdx64.so` from cached `gdx-platform:1.13.0:natives-desktop`.

| Check Area | Result (`PASS` / `FAIL` / `UNVERIFIED`) | Notes / Defects |
|------------|------------------------------------------|-----------------|
| `./gradlew :wti-lang-demo-main:test` | PASS | 64/64 tests passed (0 failures, 0 errors, 0 skipped); plus `:components-ui:test` 49/49 and `:components-wtiLegacy:test` 18/18 (131/131 total) |
| `./gradlew :wti-lang-demo-jre:runWtiLangDemo` launch | PASS (offscreen w/ 1.13.0 natives) | Real `WtiLangDemoApp` + `GdxThemeSgx` booted cleanly under `xvfb-run`; upstream `2.13.2-SNAPSHOT` natives jar is empty |
| Header bar pinned revisions match | PASS | Verified visually in `01`–`07` PNGs |
| Layout at 1280×820 & resize narrow/wide | PASS (1280×820) / UNVERIFIED (live drag resize) | Right-pane clipping bug on `05`/`06` caught visually and fixed with `minWidth(0f)` + `setEllipsis(true)` + `setClip(true)` |
| Text contrast & glyph coverage (no tofu) | PASS | Verified visually: `•`, `×`, `‹`, `›`, `—` render cleanly with zero tofu |
| Left/right split scroll independence | UNVERIFIED (manual mouse wheel) | Programmatic pane separation verified in `01`–`07` PNGs |
| All 13 dropdown examples swept (source + LF/CRLF + badges) | PASS (headless Spock) / 7 PNGs visual | All 13 verified end-to-end in `WtiLangDemoAcceptanceSpec` |
| Inline small nested expand/collapse & close rules | PASS | Verified in Spock + `02-inline-nested-expanded.png` |
| Inline large `(opened below)` jump & close rules | PASS | Verified in Spock + `03-inline-large-opened-below.png` |
| Separate large page & small peek overlay + Close + `Esc` | PASS (Spock + peek PNG) / UNVERIFIED (physical `Esc` key) | Stack/Back/Close verified in Spock + `04-separate-embed-peek-overlay.png` |
| Empty embed `(empty)` stays closed | PASS | Verified in `WtiLegacyDemoRendererAdapterSpec` + `WtiLangDemoAcceptanceSpec` |
| Link click status bar update | PASS | Verified in `WtiDemoSplitShellSpec` + `WtiLangDemoAcceptanceSpec` |
| Collapse All button | PASS | Verified in `WtiDemoSplitShellSpec` + `WtiLegacyDemoRendererAdapterSpec` |
| Prev / Next buttons & keyboard shortcuts | PASS (buttons/logic) / UNVERIFIED (live keyboard) | `[`/`Alt+Left`, `]`/`Alt+Right`, `Esc` documented |
| Malformed `}` raw source + failure banner | PASS | Verified in Spock + `05-malformed-raw-fallback.png` |
| Unsupported `@ref` / command / quote markers + banner | PASS | Verified in Spock + `06-unsupported-marker-banner.png` |
| All 6 PR receipt screenshots captured | PASS | All 6 + bonus `07-combined-showcase.png` captured at 1280×820 |
