# Handoff: current state and next steps

Read this, then [CLAUDE.md](CLAUDE.md) (rules) and the relevant phase in [PLAN.md](PLAN.md) (full record). The `HANDOFF-phase*.md` files are older background only.

Last updated: 2026-12-15 (logs checked up to 15 Dec 06:50; Phase 8 ready to install).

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
| 7 | `feat/widget` (`aedd09f`) | Home-screen widget (Phase 7) | 165 |

Branches 2–4 were checked on an emulator with made-up data, and so was the export/import fix in branch 5. No INTERNET and no new permissions.

**The phone has branch 5 (everything except Phases 8 and 7).** The 16:48 build (branch 1 only) passed its 18:30 check, and branch 5 replaced it at 18:52.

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

Built on 2026-12-13, not installed yet. The 14 Dec 00:30 and 06:30 syncs it was waiting for passed, so it's **ready to install**. What was built and why is in PLAN Phase 8.

**C. Branch 6.** No travel needed; the phone's time zone is changed by hand (Android settings → Date & time → automatic time zone off):
- [ ] Install, then Connect once. `listen.log` says "the watch's clock is now UTC (was not known)". Settings → *Automatic time zone* is off.
- [ ] Switch it on. It says "The next time sync sends LONDON."
- [ ] Set the phone to Paris time and open Settings: *Automatic sync* says the phone's clock has changed, and *Automatic time zone* says PARIS.
- [ ] Connect → the watch shows Paris time, its home city is Paris and world time is right. The World tab says PARIS is sent, but the home city field still shows London. The "clock has changed" text is gone.
- [ ] Set the phone back to London and **don't** connect. The watch's next automatic call comes one hour before the phone's usual time (11:30, 17:30, 23:30 or 05:30). The app waits for it and sets the time, also at 17:30/05:30. Afterwards the watch shows London time and calls at the normal times again.
- [ ] Turn the phone's automatic time zone back on.

**D. Branch 7 (widget).** Install it after C is done, so a problem can be traced to one change:
- [ ] Hold an empty spot on the home screen → Widgets → *TRRRST steps* (2 x 2). It shows the same steps and goal as the app.
- [ ] Tap it → the app opens. Connect → the widget changes after the sync.
- [ ] Change the goal and the accent colour in Settings → the widget follows.
- [ ] With the app closed: after 12:30 it shows "Synced 12:30", after 18:30 a new count and "Steps at 18:30".
- [ ] Next morning before 06:30 it still shows yesterday's date with yesterday's count.
- [ ] Restart the phone → the widget is still filled in.

## After that

1. **Pairing test without the bond**, then maybe remove `PairTest` (PLAN Phase 3).
2. **Cleanup, after all branches are merged** (the user says "do the cleanup"; ask about Android backup):
   - Find-phone sound settings aren't saved (`finderSoundEnabled`/`finderSoundType` in `WatchViewModel`).
   - Lint errors: byte-order mark in `StepCsv.kt`, permission checks in `PairTest.kt`.
   - Unused: `saveDstMode`, `fetchSteps(peek)`, a few `Protocol` constants. Old "listening test" wording in comments and logs (keep the pref name `listenTest`).
   - Old `HANDOFF-phase*.md` (PLAN links to some) and merged branches.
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
