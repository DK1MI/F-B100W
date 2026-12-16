# Handoff: current state and next steps

Read this, then [CLAUDE.md](CLAUDE.md) (rules) and the relevant phase in [PLAN.md](PLAN.md) (full record). Older phase handoffs were removed on 2026-12-16 (they're in git history).

Last updated: 2026-12-16 (everything merged; cleanup built on `chore/cleanup`).

## Where things stand

**Everything built so far is merged into `master`:** Phases 0–8 (PRs #17–#24, the last on 16 Dec), 172 tests, no INTERNET and no new permissions. The phone has the time-zone build (PR #23, installed 15 Dec 12:02) plus the widget, installed by the user on 15–16 Dec from `feat/widget` (the same code as `master`).

What was tested on the Mi 8 and the watch (details in PLAN, and in git history of this file):
- **Automatic sync** (PR #17/#18): the watch calls at about 00:30/06:30/12:30/18:30; time at 00:30/12:30, steps read without clearing at 06:30/18:30. 13–15 Dec: every window worked when the watch was near the phone and Bluetooth was on. The *Automatic sync* setting and "Last automatic sync" in Settings checked.
- **Step history, export/import, clear messages, step stats, save before "received"** (PRs #19–#22): checked by the user on 13–15 Dec, including an alarm save out of range (clear error).
- **Automatic time zone** (PR #23), 15 Dec: Paris (watch ahead of the phone) and Azores (watch behind). With the phone back on London and no connect, the app caught the watch's call at its old clock's 12:30 (13:30 London), set London time and city, and the 18:30 call came at the normal time.
- **Widget** (PR #24): after the first look it was changed from today's count (only read twice a day) to finished days: "3,288 / daily average", the goal ring against that average, "8–14 Dec", and "3 day streak" or, without a streak, the last finished day ("Mon 14 Dec: 152"). The user saw it on the phone and approved the wording.

A missed window isn't a fault by itself: the user sometimes carries the watch without the phone, or the reverse. Ask before investigating.

## Still to watch (no action needed unless something looks wrong)

- [ ] Widget: after 06:30 the dates move on a day ("9–15 Dec"); during the day nothing changes, not even after a Connect. After a phone restart it's still filled in. Changing the goal or accent colour updates it.
- [ ] The phone's own automatic time zone is back on after test C (Android settings → Date & time). The user hasn't said.
- [ ] Optional: Bluetooth off for a day → one notification with the likely reason.
- [ ] First real summer-time change on 28 March 2027: the watch's calls and the app's windows still line up (PLAN Phase 8, open question in 1.2).

## Cleanup (branch `chore/cleanup`, built 2026-12-16, waiting for install)

Done: find-phone sound settings are remembered (prefs `ui`: `finderSoundEnabled`, `finderSoundType`); lint errors fixed (BOM in `StepCsv.kt` written as `\uFEFF`, `PairTest` pairing-state reads handle a refused permission); unused `saveDstMode`, `fetchSteps(peek)`, the summer-time message and the duplicate `REASON_*` codes removed (unused opcodes kept as protocol reference); old "listening test" wording in comments and logs (pref `listenTest` kept); `listen.log` times carry their UTC offset ("13:30:31.459 +00:00") and each window names the call in the phone's clock at the time it starts; **Android backup off** (user, 2026-12-16): `allowBackup="false"` plus `data_extraction_rules.xml` (nothing to Google, nothing copied to a new phone; Export/Import moves the step history); old `HANDOFF-phase*.md` removed; 24 merged local branches deleted (GitHub's kept, user's choice); number-specific Compose state holders and `NumField(modifier)` (lint); **version 0.5** (`versionCode` 5, `changelogs/5.txt`). 172 tests, lint has no errors. README rewritten as the user's own continuation (crediting the original). **Renamed to Blunt Watch** (user, 2026-12-16): app name, top bar, widget ("Blunt Watch steps"), setup texts, CSV file name (`blunt-watch-steps-<date>.csv`), store title/description, workflow APK names, Gradle project name; app ID `dev.trrrst.watch` kept.

Device test after install:
- [ ] Settings → Find phone: switch the sound off, or pick "Ringtone", close the app (swipe it away), open it again → still the same.
- [ ] Next automatic window in `listen.log`: lines end in `+00:00`, and it starts with "=== listening: the watch's sync at HH:MM, until …" and ends with "=== listening over".
- [ ] Note: an update doesn't remove an existing Android backup of the old version from Google; the user can delete it in the phone's Google backup settings if they want.

## Next

1. **Pairing test without the bond**, then maybe remove `PairTest` (PLAN Phase 3).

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
