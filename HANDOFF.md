# Handoff: current state and next steps

Read this, then [CLAUDE.md](CLAUDE.md) (rules) and the relevant phase in [PLAN.md](PLAN.md) (full record). The `HANDOFF-phase*.md` files are older background only.

Last updated: 2026-12-13, 17:31.

## Where things stand

Phases 0–2 and background sync (PR #17) are merged into `master`. Three finished branches are stacked on each other, committed and pushed, **not merged, waiting for device tests**:

| Merge order | Branch | What | Tests |
| --- | --- | --- | --- |
| 1 | `feat/background-sync-setting` (`1db2fce`) | *Automatic sync* setting; notification only if nothing synced for 24 h | 91 |
| 2 | `feat/step-csv` (`0c5bfe5`) | Step history export/import, storage fixes, fix for step reads failing from 1 Jan 2027 | 110 |
| 3 | `feat/clear-messages` (`11308a6`) | Plain errors on every tab, "Last synced", sync history | 115 |

All were checked on an emulator with made-up data, and have no INTERNET and no new permissions.

**The phone has the 16:48 build from 13 Dec = branch 1 only.** The user was asked to leave it until after the 18:30 automatic sync that evening.

## Next: device tests

**A. Branch 1, after 18:31 on 13 Dec** (say "check the logs", read `files/listen.log` and prefs):
- [ ] The *Automatic sync* switch is still on after the update.
- [ ] Settings shows "Last automatic sync: today 18:30, steps read (…)". The log should show the alarm, `reason: automatic sync`, `steps read`. If the watch skipped the call (it skips about 1 in 5, cause unknown), check after 00:31 instead (time set).
- [ ] Optional: Bluetooth off for a day → one notification with the likely reason.

**B. Then the user installs branch 3** (contains all three):
- [ ] *Step history* still goes back to at least 10 Nov 2026. If not, stop and look at `files/` for `steps-damaged-*.json`.
- [ ] Export, and the file opens.
- [ ] Connect, save an alarm → "Alarms saved." at the bottom of the Alarms tab.
- [ ] Disconnect → the status says "Disconnected." (it used to keep saying "connected").
- [ ] Connect, walk out of range, save an alarm → a clear error, up to about 10 s later.

Then the user merges in the order above, and PLAN's `[~]` items for these become `[x]`.

## After that

1. **Phase 6: step stats** (weekly/monthly totals, streaks, best day/week, goal ring). Offered, **not planned in detail or approved yet**: give a short plan first.
2. **Save steps before confirming** (found 2026-12-13, not approved yet): a sync from the app sends `commit` ("received") in `BleManager.receive` before the data is decoded and saved, so an unreadable record could be lost. Safer: decode and save first, then commit. It changes when the app answers the watch, so it needs its own branch and a test on the real watch.
3. **Pairing test without the bond**, then maybe remove `PairTest` (PLAN Phase 3).
4. Phases 7 (widget) and 8 (time zone).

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
