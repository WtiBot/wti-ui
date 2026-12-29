# WTI-lang Standalone Demo (Milestone 1)

Standalone LibGDX desktop shell that displays built-in WTI-lang examples side by side:
the **exact verbatim source** on the left and the **rendered `WtiDocPage`** on a light paper
card on the right, using the pinned legacy parser and renderer in this repository.

## Launch

```bash
./gradlew :wti-lang-demo-jre:runWtiLangDemo
```

- Uses the Gradle JVM by default (override with `-PwtiDemoJavaVersion=8` or `-PwtiDemoJavaVersion=17`); `--add-opens=java.base/java.lang.invoke=ALL-UNNAMED` is added conditionally only when launching on Java 9+.
- UI scale auto-detects display density (avoiding double-scaling when `backBufferScale > 1`); override with `-PwtiDemoUiScale=1.5` (or `-Dwti.demo.uiScale=1.5`).
- To opt into dark editor and reader surfaces, launch with `-PwtiDemoAppearance=dark` (or `-Dwti.demo.appearance=dark`). Light is the default. Save any unsaved edits before restarting to change appearance.
- Override the M2 saved-edits directory with `-PwtiDemoStoreDir=/path/to/dir` (or `-Dwti.demo.storeDir=/path/to/dir`).
- Optional headless smoke-exit check (under `xvfb-run` with software GL): `-PwtiDemoExitAfterFrames=5`
- Preflight check: `com.badlogicgames.gdx:gdx-platform:2.13.2-SNAPSHOT:natives-desktop` must resolve to a populated jar containing OS native libraries (`.so` / `.dll` / `.dylib`). Empty stub jars fail fast with the resolved path and byte size.

Window defaults: `1280x820`, resizable, audio disabled, vsync enabled.

## Focused Spock Tests

```bash
./gradlew :wti-lang-demo-main:test
```

## Pinned Dialect & Revisions

| Component | Pin |
| --- | --- |
| `wti-ui` checkout | `e537ad0e2a65a6a6d18ad55fddc3f8572c5f8ddc` (`e537ad0e`) |
| Vendored legacy parser | `WtiBot/wti@e80dc43f` |
| Grammar commit | `WtiBot/wti@a28cd19` |
| Grammar SHA-256 | `ab13f0184f4c7dbf8228ac5d9b7d5bd8df50acae3c3a447f02f370e985154191` |
| Dialect source | `wti-legacy (Wti.jjt a28cd19 via WtiLegacyDocSource)` |
| Renderer | `WtiDocPage (wti-ui components-ui)` |

## Keyboard Shortcuts

- `[` or `Alt+Left`: previous example (wraps around)
- `]` or `Alt+Right`: next example (wraps around)
- `Up` / `Down` (when the example dropdown is focused after selecting an item): select the previous / next example (clamps at ends)
- `Ctrl+=` / `Ctrl+-` / `Ctrl+0` (or top-bar `A+` / `A-` / `100%` buttons): zoom UI scale in, out, or reset (works while browsing and while editing)
- `Esc`: close an active separate-embed (`[x]`) peek/page overlay
- Mouse wheel: scrolls whichever pane is under the pointer (defaults to Rendered Output; switches to overlay while open)

## Honest Dialect & Rendering Notes

- This demo exercises **today's legacy dialect parser** (`WtiLegacyDocSource`), not a future parser rewrite.
- Source text shown in the left pane is never trimmed, normalized, or rewritten. Because LibGDX's `BitmapFont` layout may hide bare `\r` characters visually, the source pane header always shows the UTF-8 byte count and detected line-ending style (`LF`, `CRLF`, `CR`, `Mixed`, or `None`).
- When an example fails to parse or contains unsupported / marker-only AST nodes, the right pane displays an explicit warning banner alongside the inline faint markers or raw fallback text.
- Separate `[x]<-{}` (peek) and `[x]->{}` (page) embeds open inside the modal overlay using a real `WtiDocPage`.

## Milestone Scope

- **Milestone 1 (current):** read-only split-pane showcase, built-in example picker, honest status/warning banners, inline embed collapse-all, separate-embed overlay.
- **Milestone 2 (deferred):** interactive live editing, scratchpad editing, and file I/O are intentionally deferred.
