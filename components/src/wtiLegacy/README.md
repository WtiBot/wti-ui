# wti-lang viewer: today's parser adapter (WTI-UI-01.1 step 3a)

The wti-lang viewer reads documents only through the contract in
`components/src/ui/java/net/wti/ui/components/wti/doc` (`WtiDocSource` → `WtiDoc`).
This folder fills that contract from today's parser, `Wti.jjt` in WtiBot/wti `shared`, so the
viewer can ship now while the new parser (WTI-PARSER-01, discussed on
WtiBot/life-quest-history-fork #13) is reviewed. The new parser plugs into the same
`WtiDocSource` later; nothing in the viewer changes.

| Path | What |
|---|---|
| `java/.../legacy/WtiLegacyDocSource.java` | The adapter: a clean visitor over the old AST, no rendering classes |
| `../wtiLegacyTest/groovy/...` | Spock spec for the adapter, on the WTI-UI-01 fixtures |
| `../uiTest/groovy/...` | Spock spec for the contract and the view state (no parser, no libGDX) |
| `probe/` | Headless render probe: lays the page out at a width, counts words past the edge, writes a PNG |

**Not wired into Gradle yet.** This folder and the two test folders aren't in
`components.xapi`, because the adapter needs the WtiBot/wti `shared` artifact on the
classpath; how wti-ui depends on it is Sys's call (default: a `components` module
`wtiLegacy` that requires it, kept out of the viewer's own `ui` module). The viewer itself
(`ui`) builds as it is: it only uses Scene2D.

Until then, the specs and the probe run outside Gradle against the parser compiled by
WtiBot/wti `spike/parser-isolation/build.sh` (branch `claude/project-thread-gnna5o`) and
libGDX 1.13.1:

```bash
components/src/wtiLegacy/probe/build.sh <parser classes> <libGDX jar dir> fixture.wti 360 out.png open
```

Known differences that come from today's parser and stay until the new one: a space before
the arrow makes a large embed small; an escaped `]` or `)` ends a label early; a `*` at the
start of a line is dropped; a comma after `}` becomes its own row.
