# Handoff: current state and next steps

Read this, then [CLAUDE.md](CLAUDE.md) (rules) and the relevant phase in [PLAN.md](PLAN.md) (full record). The `HANDOFF-phase*.md` files are older background only.

Last updated: 2026-12-13, 18:50.

## Where things stand

Phases 0–2 and background sync (PR #17) are merged into `master`. Five finished branches are stacked on each other, **not merged, waiting for device tests**:

| Merge order | Branch | What | Tests |
| --- | --- | --- | --- |
| 1 | `feat/background-sync-setting` (`1db2fce`) | *Automatic sync* setting; notification only if nothing synced for 24 h | 91 |
| 2 | `feat/step-csv` (`0c5bfe5`) | Step history export/import, storage fixes, fix for step reads failing from 1 Jan 2027 | 110 |
| 3 | `feat/clear-messages` (`11308a6`) | Plain errors on every tab, "Last synced", sync history | 115 |
| 4 | `feat/step-stats` (`b0e698f`) | Goal ring, step stats card (Phase 6) | 129 |
| 5 | `fix/save-before-confirm` (`09eb4ef` + the export fix) | Steps saved before the watch is told "received"; export/import survive turning the phone | 134 |

Branches 2–4 were checked on an emulator with made-up data, and so was the export/import fix in branch 5. No INTERNET and no new permissions.

**The phone has the 16:48 build from 13 Dec = branch 1 only.** Its check is done, so the user can now install branch 5, which contains everything.

## Next: device tests

**A. Branch 1:**
- [x] Still switched on after the update; the 18:20 alarm survived it (came 0.1 s late).
- [x] 18:30 on 13 Dec: `reason: automatic sync`, steps read after 1.4 s (9,679), kept on the watch.
- [ ] Settings shows "Last automatic sync: today 18:30, steps read (9,679 that day so far)" (the user looks).
- [ ] Optional: Bluetooth off for a day → one notification with the likely reason.

**B. Install branch 5, then:**
- [ ] *Step history* still goes back to at least 10 Nov 2026. If not, stop and look at `files/` for `steps-damaged-*.json`.
- [ ] Export, and the file opens. Export again, turning the phone before Save → "Exported … days."
- [ ] Connect → the sync finishes, today's steps show, and the ring has the same goal as *Settings → Profile & goal*.
- [ ] *Download* → no error, the count doesn't drop.
- [ ] Save an alarm → "Alarms saved." at the bottom of the Alarms tab.
- [ ] Change the goal in Settings → the ring and streak follow.
- [ ] Disconnect → the status says "Disconnected.", and the ring and goal stay.
- [ ] Connect, walk out of range, save an alarm → a clear error, up to about 10 s later.
- [ ] Next automatic syncs in the log: time at 00:30, steps at 06:30.

Then the user merges in the order above, and PLAN's `[~]` items for these become `[x]`.

A missed window isn't a fault by itself: the user sometimes carries the watch without the phone, or the reverse. Ask before investigating.

## After that

1. **Pairing test without the bond**, then maybe remove `PairTest` (PLAN Phase 3).
2. Phases 7 (widget) and 8 (time zone).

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
