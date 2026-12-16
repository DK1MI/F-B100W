# Handoff: current state and next steps

Read this, then [CLAUDE.md](CLAUDE.md) (rules) and the relevant phase in [PLAN.md](PLAN.md) (full record). The `HANDOFF-phase*.md` files are older background only.

Last updated: 2026-12-15, afternoon (Phase 8 installed; test C passed except the 18:30 check).

## Where things stand

Phases 0–2 and background sync (PR #17) are merged into `master`. Seven finished branches are stacked on each other, **not merged, waiting for the last device tests** (PRs #18–#22, none yet for branches 6 and 7; merge with a merge commit, in order):

| Merge order | Branch | What | Tests |
| --- | --- | --- | --- |
| 1 | `feat/background-sync-setting` (`1db2fce`) | *Automatic sync* setting; notification only if nothing synced for 24 h | 91 |
| 2 | `feat/step-csv` (`0c5bfe5`) | Step history export/import, storage fixes, fix for step reads failing from 1 Jan 2027 | 110 |
| 3 | `feat/clear-messages` (`11308a6`) | Plain errors on every tab, "Last synced", sync history | 115 |
| 4 | `feat/step-stats` (`b0e698f`) | Goal ring, step stats card (Phase 6) | 129 |
| 5 | `fix/save-before-confirm` (`789b73f`) | Steps saved before the watch is told "received"; export/import survive turning the phone | 134 |
| 6 | `feat/auto-time-zone` (`12f0b38`) | Automatic sync survives time-zone and summer-time changes; *Automatic time zone* setting (Phase 8) | 154 |
| 7 | `feat/widget` (`aedd09f`) | Home-screen widget (Phase 7): 7-day average, goal ring, streak | 172 |

Branches 2–4 were checked on an emulator with made-up data, and so was the export/import fix in branch 5. No INTERNET and no new permissions.

**The phone has branch 6 (everything except Phase 7), installed 15 Dec 12:02.** Before that, branch 5 from 13 Dec 18:52.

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
- [x] Next automatic syncs in the log: time at 00:30, steps at 06:30. On 14 Dec: 00:30 time (1.7 s), 06:30 steps (152, kept on the watch), 12:30 time (2.8 s). 18:30 missed: the watch didn't call, Bluetooth was on and the standing request was set the whole window (probably out of range; not investigated). 15 Dec: 00:30 time (2.9 s); 06:30 missed because Bluetooth was off on the phone (recorded as `syncMisses = BLUETOOTH_OFF`; no notification, since the 24 h hadn't passed).

Then the user merges in the order above, and PLAN's `[~]` items for these become `[x]`.

A missed window isn't a fault by itself: the user sometimes carries the watch without the phone, or the reverse. Ask before investigating.

## Then: Phase 8 device test

Built on 2026-12-13, installed 15 Dec 12:02. What was built and why is in PLAN Phase 8.

**C. Branch 6.** No travel needed; the phone's time zone is changed by hand (Android settings → Date & time → automatic time zone off):
- [x] Install, then Connect once. `listen.log` says "the watch's clock is now UTC (was not known)" (12:02:45). Settings → *Automatic time zone* is off.
- [x] Switch it on (12:21, logged). 12:30 automatic sync: time in 2.6 s, "home city sent: LONDON (automatic time zone is on)".
- [x] Set the phone to Paris time and open Settings: *Automatic sync* says the phone's clock has changed, and *Automatic time zone* says PARIS.
- [x] Connect → the watch shows Paris time, its home city is Paris and world time is right ("the watch's clock is now UTC+01:00 (was UTC)", "home city sent: PARIS"). Saved home city stays London.
- [x] Set the phone back to London and **don't** connect. Done with **Azores** (UTC-1) instead of Paris, so the call came at 13:30 London rather than 17:30: Azores connect at 12:46 London ("now UTC-01:00 (was UTC+01:00)"), phone back to London, and the app planned 13:20–13:50. The watch called at 13:30:30 (12:30 on its clock); the app logged "setting the time, because the phone's clock has changed", wrote it in 2.7 s, "the watch's clock is now UTC (was UTC-01:00)", "home city sent: LONDON". The user saw London time on the watch. The next window went back to 18:20–18:50. Paris (watch ahead) and Azores (watch behind) both covered.
- [ ] The 18:30 call on 15 Dec comes at the normal time (steps job).
- [ ] Turn the phone's automatic time zone back on.

Seen in the log, for the cleanup: the window's first line names the sync in the watch's clock ("the watch's sync at 12:30" while listening 13:20–13:50 London), and log times follow whatever zone the phone was in when each line was written (Paris and Azores lines look out of order). Neither breaks anything.

**D. Branch 7 (widget).** Install it after C is done, so a problem can be traced to one change:
- [x] First version (today's count, 15 Dec): added and looked good, but the user found today's count not useful, since it's only read twice a day. Changed the same evening (below).
- [ ] Reinstall. The widget now shows the **7-day average** ("8,940 / daily average") with the ring against the goal, "8–14 Dec" and "3 day streak" (or the last finished day's count, e.g. "Mon 14 Dec: 152", when there's no streak). Compare with the step history in the app.
- [ ] Tap it → the app opens.
- [ ] Change the goal and the accent colour in Settings → the ring and streak follow.
- [ ] The next morning after 06:30 the period moves on a day ("9–15 Dec"). During the day nothing changes, not even after a Connect: today isn't finished.
- [ ] Restart the phone → the widget is still filled in.

## After that

1. **Pairing test without the bond**, then maybe remove `PairTest` (PLAN Phase 3).
2. **Cleanup, after all branches are merged** (the user says "do the cleanup"; ask about Android backup):
   - Find-phone sound settings aren't saved (`finderSoundEnabled`/`finderSoundType` in `WatchViewModel`).
   - Lint errors: byte-order mark in `StepCsv.kt`, permission checks in `PairTest.kt`.
   - Unused: `saveDstMode`, `fetchSteps(peek)`, a few `Protocol` constants. Old "listening test" wording in comments and logs (keep the pref name `listenTest`).
   - Old `HANDOFF-phase*.md` (PLAN links to some) and merged branches.
   - `listen.log`: write times with their UTC offset (or in UTC) so lines don't look out of order after a time-zone change, and name the window's sync time in the phone's clock as well as the watch's.
   - Ask the user: `allowBackup` off? Android's own backup may copy the step history to their Google account.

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
