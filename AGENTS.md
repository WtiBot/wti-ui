# Agent Guide

Use this file as a quick operating guide for LLM agents working in this repository. Read `README.md`, `REQUIREMENTS.md`, `STYLE-GUIDE.md`, `ROADMAP.md`, and the architecture notes before changing code.

## Repository topology lookup order

1. Start with `.xapi` files for authoritative module and platform declarations.
2. Use generated Gradle files when you need the concrete Gradle project name, source directories, or expanded dependency output.
3. Use `build/xindex` as a targeted machine index when it exists locally after generation.

## Targeted `build/xindex` lookup patterns

Do not broad-search the whole `build/xindex` tree when a project/module is known. Inspect the specific path first.

Path-side entries use:

```text
build/xindex/path/_<project>/<module-or-platform-module>/...
```

Concrete inspected example:

```text
build/xindex/path/_components/inventory/sources
```

In this checkout, that `sources` file contained one source root:

```text
/opt/wti-ui/components/src/inventory
```

The neighboring directory `build/xindex/path/_components/inventory` was listable through workspace tools, but no sibling files/directories were visible through that listing. Direct checks for common neighbor names such as dependency, output, resource, coordinate, project, and module files did not find additional files.

Coordinate-side entries may use:

```text
build/xindex/coord/<group>/<project-module>/...
```

The coordinate neighbor `build/xindex/coord/net.wti/components-inventory` was discoverable as a directory through workspace tools in this checkout, but no child files were visible and no `sources` file was found there.

## When to use each topology source

- Use `.xapi` files to understand or modify the intended project/module topology. They are the source of truth.
- Use generated Gradle files to diagnose the generated Gradle project path, generated source-set layout, or dependency expansion.
- Use `build/xindex` for fast targeted lookup from a known project/module coordinate to generated source roots or related machine-index entries. Treat it as generated diagnostic data, not as authoritative configuration.

If workspace tools cannot list/read the needed xindex directories, ask the user for targeted output instead of broad-searching, for example:

```bash
find build/xindex/path/_components/inventory -maxdepth 2 -type f -print
for f in build/xindex/path/_components/inventory/*; do echo "### $f"; sed -n '1,80p' "$f"; done
```

## Playtest checks travel with their features

James's rule: **"if you want your feature to merge, you better pony up a playtest, or get a verbal sign off from james in the app"**. The only exception is his own sign-off in the app, recorded with a link. No agent can waive it.

James, Dec 23: playtests were "~useless every time; I have to go re-read prompts and guess as what changed." The full rules are in the history repo's [`.lq/quests/playtest/PLAYTEST-RULES.md`](https://github.com/WtiBot/life-quest-history-fork/blob/jxn/main/.lq/quests/playtest/PLAYTEST-RULES.md). In short:

- **The feature PR carries its check.** A PR with a user-visible change adds its playtest check in the same PR, in `.lq/playtest/<feature-id>.xapi`. Without one, the PR isn't ready for jxn/main.
- **Each check states:**
  - **Change:** what the user will notice;
  - **Why:** what we learn from it;
  - **Before:** what James saw on his previous build;
  - **Now:** what he should see.
  Also link the PR and the request it answers, and tag it `regression:yes`, `:no` or `:maybe` with a one-line reason (`yes` for a core flow or something that broke before). Nothing that didn't change gets a check.
- **Every playtest opens with what changed.** The Buildmaster lists the changes since the last build he ran, losses included, and assembles the pending checks.
- **After a result:**
  - **Pass:** a PR deletes the check, and the result is committed to the feature's quest or posted on the feature PR. A `regression:yes` check is copied into `.lq/playtest/regressions/`.
  - **More to do:** a follow-up quest.
  - **Fail:** the check leaves the playtest set and a new `[unfail] <check title>` quest links the check, the build and the PR.
  - **Skip:** the check stays.
- **Folders:** `.lq/playtest/` holds pending checks; `.lq/playtest/release/rc-NNN/` holds a frozen release (only fixes go in); `.lq/playtest/regressions/` holds permanent checks for anything that unfixed itself, which run in every release playtest.

## UI words

James: "no words, please. an app should be language agnostic - as few words as possible." And: "the best UI leaves room for the _relevant_ words to shine - by hiding all their words behind pictures." The app's own controls are icons. Words are kept for the user's own content.

## One quest, one worktree

James, Dec 23: "we definitely need a process where an agent takes one quest, opens one worktree, does the work, commits the history, deletes the worktree."

- One agent takes one quest at a time, and opens one fresh worktree (or clone) for it, on its own branch.
- Commit as WtiBot and push the branch. Commit the quest's history too: the quest update, PR and receipt.
- When the work is pushed, delete the worktree. Nothing stays local-only: never leave a worktree with uncommitted changes or unpushed commits.
- Stopping mid-quest: commit and push the work in progress first, then delete the worktree. The handoff names the branch and exact head.
- Cleanup scripts are a safety net, not the plan. Full landing rules: history `.lq/engineering/landing-rules.md` ([history #53](https://github.com/WtiBot/life-quest-history-fork/pull/53)).
