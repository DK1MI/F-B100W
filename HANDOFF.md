# Handoff: current state and next steps

Read this, then [CLAUDE.md](CLAUDE.md) (rules) and the relevant phase in [PLAN.md](PLAN.md) (full record). The `HANDOFF-phase*.md` files are older background only.

Last updated: 2026-12-13, 19:15.

## Where things stand

Phases 0–2 and background sync (PR #17) are merged into `master`. Five finished branches are stacked on each other, **not merged, waiting for the last device tests** (PRs #18–#22; merge with a merge commit, in order):

| Merge order | Branch | What | Tests |
| --- | --- | --- | --- |
| 1 | `feat/background-sync-setting` (`1db2fce`) | *Automatic sync* setting; notification only if nothing synced for 24 h | 91 |
| 2 | `feat/step-csv` (`0c5bfe5`) | Step history export/import, storage fixes, fix for step reads failing from 1 Jan 2027 | 110 |
| 3 | `feat/clear-messages` (`11308a6`) | Plain errors on every tab, "Last synced", sync history | 115 |
| 4 | `feat/step-stats` (`b0e698f`) | Goal ring, step stats card (Phase 6) | 129 |
| 5 | `fix/save-before-confirm` (`789b73f`) | Steps saved before the watch is told "received"; export/import survive turning the phone | 134 |

Branches 2–4 were checked on an emulator with made-up data, and so was the export/import fix in branch 5. No INTERNET and no new permissions.

**The phone has branch 5 (everything).** The 16:48 build (branch 1 only) passed its 18:30 check, and branch 5 replaced it at 18:52.

## Next: device tests

**A. Branch 1:**
- [x] Still switched on after the update; the 18:20 alarm survived it (came 0.1 s late).
- [x] 18:30 on 13 Dec: `reason: automatic sync`, steps read after 1.4 s (9,679), kept on the watch.
- [ ] Settings shows "Last automatic sync: today 18:30, steps read (9,679 that day so far)" (the user looks).
- [ ] Optional: Bluetooth off for a day → one notification with the likely reason.

**B. Branch 5, installed 13 Dec 18:52** (ticked = the user said it looks good, or seen in the phone's data):
- [x] *Step history* still goes back to 10 Nov 2026 (34 days, no gaps). If not, stop and look at `files/` for `steps-damaged-*.json`.
- [x] Export, and the file opens. Export again, turning the phone before Save → "Exported … days."
- [x] Connect → the sync finishes, today's steps show, and the ring has the same goal as *Settings → Profile & goal*.
- [x] *Download* → no error, the count doesn't drop.
- [x] Save an alarm → "Alarms saved." at the bottom of the Alarms tab.
- [x] Change the goal in Settings → the ring and streak follow.
- [x] Disconnect → the status says "Disconnected.", and the ring and goal stay.
- [ ] Connect, walk out of range, save an alarm → a clear error, up to about 10 s later.
- [ ] Next automatic syncs in the log: time at 00:30, steps at 06:30.

Then the user merges in the order above, and PLAN's `[~]` items for these become `[x]`.

A missed window isn't a fault by itself: the user sometimes carries the watch without the phone, or the reverse. Ask before investigating.

## Being worked on: Phase 8, automatic time zone

Chosen by the user on 2026-12-13, before the widget. Branch `feat/auto-time-zone` (on top of branch 5). The plan is in PLAN Phase 8 and **needs the user's approval before building**. Part 1 also fixes a likely bug: automatic sync waits at the wrong times after a time-zone or summer-time change.

The phone stays on branch 5 until its overnight check is done (00:30 and 06:30 on 14 Dec).

## After that

1. **Pairing test without the bond**, then maybe remove `PairTest` (PLAN Phase 3).
2. Phase 7 (widget), after Phase 8.

## Working with the user

- They install builds (Android Studio ▶ Run), commit, push and merge themselves. Give a commit message and exact test steps.
- New work: short plan in plain English, wait for approval, then build on its own branch. A small bug fix may go on the current branch (user, 2026-12-13).
- Not an Android developer: plain English, short summaries, what to press and what they should see.
- Mi 8: read-only adb, only `dev.trrrst.watch`, always `-s 52b2b2ca`. If it says `unauthorized`, ask them to unlock the phone and accept "Allow USB debugging".

## Testing screens on an emulator

The emulator has no watch, but screens, notifications and file pickers can be checked:

```sh
"$LOCALAPPDATA/Android/Sdk/emulator/emulator.exe" -avd Medium_Phone_API_36.0 -port 5584 -read-only -no-snapshot -no-window -no-audio -no-boot-anim   # in the background
```

- `-read-only` saves nothing. Use `adb -s emulator-5584`, and `emu kill` when done.
- In Git Bash, `export MSYS_NO_PATHCONV=1` for adb commands with device paths, but unset it for `./gradlew`.
- No root. Put made-up data in with `cat file | run-as dev.trrrst.watch sh -c 'cat > shared_prefs/watch.xml'` (or `files/steps.json`) while the app is stopped.
- Run a planned window: `run-as dev.trrrst.watch am start-foreground-service --user 0 -n dev.trrrst.watch/.listen.ListenService` with `--el start/syncAt/end <ms> --es label x --ez scheduled true`.
- `sed -i` in Git Bash changes line endings (the files are CRLF). Use Edit or Python.
