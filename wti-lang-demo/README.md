# WTI-lang standalone demo

The left pane shows the exact WTI-lang source. The right pane shows the same
document using the pinned r2 parser and `WtiDocPage`. The dropdown includes a
guided example first, followed by the original legacy fixture catalog.

## Run it

From this stack's checkout, with the project's local Maven dependencies
available:

```bash
./gradlew :wti-lang-demo-jre:runWtiLangDemo
./gradlew :wti-lang-demo-main:test
```

The window is resizable (1280×820 by default). The launcher uses the Gradle JVM
by default; select Java 8 or 17 with `-PwtiDemoJavaVersion=8` or
`-PwtiDemoJavaVersion=17`. Desktop launch also requires the populated
`gdx-platform:2.13.2-SNAPSHOT:natives-desktop` artifact, not its empty stub.

## Two-minute playtest

1. Open **00. R2 Structured Document (MVP)**. Verify the citation's quoted words,
   the comma after the first expandable note, and the indented Java snippet.
2. Expand **review note**, then **inner detail**. Collapse the inner detail if
   needed so the outer note is the selected open region. Click **Edit Open Embed**.
3. Change “nine” to “ten,” then click **Save**. The source and rendered page
   should agree; the nested detail and surrounding sentence should not change.
4. Open the same region again, add an unclosed double quote, and try to save.
   The editor should show a diagnostic and keep the last valid source intact.
5. To check persistence, use the same disposable directory on two launches:
   pass `-PwtiDemoStoreDir=/absolute/path/to/the/test-directory`, save a valid
   edit, quit, relaunch and confirm that the edit reopens.

Use `[` / `]` or `Alt+Left` / `Alt+Right` to cycle examples when not editing.
The focused dropdown responds to Up/Down. `Ctrl+=`, `Ctrl+-`, and `Ctrl+0`
adjust zoom. `Esc` dismisses a page/peek overlay. The wheel scrolls the pane
under the pointer.

## What this build does and doesn't do

- Default parser: vendored r2 at `WtiBot/wti@d2dd13e4`; see
  [provenance](src/wtiR2/PROVENANCE.md). The legacy parser remains available
  to regression tests, not as a dropdown mode.
- The demo edits one existing expanded embed at a time in a scoped text field.
  Save reparses the document, rejects malformed drafts and only replaces the
  selected body. It does not edit directly in the rendered flow, create embeds
  as you type or provide inline link editing.
- Display is forgiving. A construct the renderer cannot display may appear as
  a marker or warning instead of interactive content. The original legacy
  entries keep their legacy metadata; those badges are not r2 parity claims.
- This is a standalone demo, not the production ModelWtiDoc or LifeQuest
  editor. The original [coverage map](docs/coverage-map.md) and
  [desktop checklist](docs/desktop-smoke-checklist.md) describe the legacy
  milestone, not this r2 default.
