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
| `../wtiLegacyTest/groovy/...` | Spock spec for the adapter, on the WTI-UI-01 fixtures (in `../wtiLegacyTest/resources/wti-fixtures`) |
| `../uiTest/groovy/...` | Spock spec for the contract and the view state (no parser, no libGDX) |
| `probe/` | Headless render probe: lays the page out at a width, counts words past the edge, writes a PNG |

**Gradle:** the `wtiLegacy` module of `components` (project `:components-wtiLegacy`) builds
the adapter, today's parser and the adapter's specs. The parser is built from source in
`parser/` (copied from WtiBot/wti `e80dc43f`, see `parser/PROVENANCE.md`): `parser/wti-parser.gradle`
runs JJTree and JavaCC 7.0.4 at build time, and the AST's XApi imports come from the real
`xapi-fu`, `xapi-util`, `xapi-base`, `xapi-collect` and `xapi-log-api` libraries. No published
wti-shared jar is needed. The generator-owned `gradle/body.end` applies the parser build
and adds the JRE collection provider required at runtime. The module schema declares Spock.
The desktop launcher in `playtest/` stays outside Gradle; `playtest/build-jar.sh` builds it.

Outside Gradle, the specs and the probe also run against the parser compiled by
WtiBot/wti `spike/parser-isolation/build.sh` (branch `claude/project-thread-gnna5o`) and
libGDX 1.13.1:

```bash
components/src/wtiLegacy/probe/build.sh <parser classes> <libGDX jar dir> fixture.wti 360 out.png open
```

Known differences that come from today's parser and stay until the new one: a space before
the arrow makes a large embed small; an escaped `]` or `)` ends a label early; a `*` at the
start of a line is dropped; a comma after `}` becomes its own row.
