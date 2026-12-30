# Test plan: everything since rc1

Scope: all commits on `arena/71f4108f-beam` since the base `fd7f954`, which is the rc1 starting
point. The branch was never built or run in the sandbox, so step 0 is a real build.

## 0. Build gates (run first)

- [ ] `./gradlew test` passes (all modules, debug unit tests)
- [ ] `./gradlew checkTransportBoundary` passes (now forbids all `com.google.android.gms` outside `:transport:nearby`)
- [ ] `./gradlew compileReleaseKotlin` passes (release variant; debug-only stubs must not leak)
- [ ] `./gradlew lint` has no new errors
- [ ] `./gradlew assembleRelease` produces a signed-or-unsigned APK; `versionName` is `1.0.0-rc8`, `versionCode` 7

## 1. New automated tests to write

These behaviours changed or were added and have no test today.

### Settings and trust (`data/settings`, `BeamTransferService`)
- [ ] `setTrusted(id, true)` adds the id to `trustedDevices`; `setTrusted(id, false)` removes it
- [ ] `clearTrustedDevices()` empties the set
- [ ] Clearing history also clears trust (`BeamContainer` / history-clear path)
- [ ] Default `trustedDevices` is empty (opt-in: nothing auto-accepts on a fresh install)
- [ ] `screenOffReceiving` defaults to `true`
- [ ] Last enabled radio cannot be switched off (`BeamSettings` lock)

### Auto-accept rule (`BeamTransferService.beginReceiving`)
- [ ] Trusted AND has a completed beam → accepted without a prompt
- [ ] Trusted but never beamed → prompts
- [ ] Beamed before but not trusted → prompts
- [ ] A failed beam does not make a device "known" (`isKnownPeer` ignores failures)

### Sender timeouts (`TransferCoordinator.watchSenderStages`)
- [ ] A sender stuck in discovery times out and falls back to the next radio
- [ ] A sender stuck in authentication times out, reported as `AuthenticationFailed`
- [ ] A stage that has not committed a manifest is retried on the next transport
- [ ] A transfer that has already committed (`ManifestOffered` or `Started`) is NOT retried after a timeout
- [ ] Acceptance (`AwaitingAcceptance`) is not timed out by the sender
- [ ] Timers restart when the stage changes
- [ ] `HandshakeTimeouts.discovery` (30 s) is at least the Wi-Fi Direct connect timeout (20 s). Regression test for the mismatch fixed in rc8

### Tap policy (`TapPolicy`)
- [x] Covered: screen on/off × setting, locked × setting, unlocked screen-on always accepted
- [ ] Add: receiving switched off refuses both taps and codes (`mintSession` path in `BeamContainer`)

### QR (`QrPolicy`, `SessionTokenText`, code screen)
- [x] Covered: no NFC → QR-only; NFC + user choice → QR-only
- [ ] Code countdown value: `(mintedAt + 25 s − now) / 1 s`, clamped at zero. Extract to a pure function, then test
- [ ] Code refresh waits while a transfer is active (`hasActiveTransfer`). Extract the decision, then test

### History (`HistoryFilter`, `TransferDao`, `HistoryCsv`, `KnownPeers`)
- [x] Covered: all / sent / received / failed filter; `delete` removes one row; CSV header, quoting, formula neutralising; known peers
- [ ] Legacy rows with transport `NEARBY` still decode (`Converters.toTransport`)
- [ ] `recent()` ordering is unchanged after `delete`

### Speed and time left (`SpeedMeter`, `TransferDetails`)
- [x] Covered: no speed before two samples; bytes/s; window expiry; backwards counter gives null
- [ ] Time left: `remaining / speed`; shows "minutes and seconds" at 60 s or more (extract the formatter, then test)

### Notifications (`BeamTransferService`)
- [ ] `ACTION_CANCEL` cancels the coordinator and stops the service when nothing is busy (Robolectric service test)
- [ ] `ACTION_DECLINE` declines the pending decision (`pendingDecision` answers `false`)
- [ ] `ACTION_DECLINE` with no pending decision is a no-op and does not crash

### Send again and copy (`SendActivity`, `MainActivity`)
- [ ] `container.lastSent` is set when a beam starts, not when the screen opens
- [ ] `SEND_AGAIN_EXTRA` with no last payload shows the "nothing to send" state
- [ ] `copyReceivedText` with a missing or blank file shows the failure toast and copies nothing

## 2. Existing tests that must still pass (re-run, not rewritten)

- `TransferCoordinatorFallbackTest`: the fallback and window cases. Sender timeouts can change timing, so check these first if they fail
- `HandshakeReducerTest`: discovery timeout, authentication timeout, terminal states, the tap-while-running case
- `SwitchableTransportTest`, `QrPolicyTest`, `TapPolicyTest`, `HistoryFilterTest`, `SpeedMeterTest`
- `TransferDaoTest`, `KnownPeersTest`, `HistoryCsvTest`, `TransferHistoryPeerTest`
- `SessionTokenTextTest`
- `BeamRadiosTest`, `BeamPermissionsVersionTest`, `BeamPermissionsDeviceTest`, `DeclinedTapsTest`, `ReceivedFileTest`

## 3. Manual device tests

Use two phones. Record the Android version and whether NFC is on for each run.

### Taps and QR
- [ ] NFC phone, NFC on: tap beams; QR-only off; "Scan a code" not shown on the send screen
- [ ] NFC phone, NFC off: QR-only turns on automatically; no NFC warning prompt; QR path works
- [ ] NFC phone, QR-only switched on by hand: taps refused; scanner shown
- [ ] Code screen: countdown ticks down from 25 s and refreshes at zero
- [ ] Code screen: a refresh during a transfer waits until the transfer finishes
- [ ] Code screen is not left open after the phone is locked (no refresh while backgrounded)

### Screen and lock
- [ ] "Receive with the screen off" ON: tap works with the screen off and with the phone locked
- [ ] "Receive with the screen off" OFF: tap refused with the screen off; refused on a locked phone; accepted with an unlocked, lit screen
- [ ] With QR-only on, the screen-off switch is disabled and shows its note
- [ ] Locked phone with the setting ON: the receive screen appears over the lock screen

### Trust
- [ ] Trust a device in the table; beam to it again; no prompt
- [ ] Turn trust off for the device; the next beam prompts
- [ ] Clear history; the device is no longer trusted and prompts
- [ ] A device trusted but never beamed still prompts

### Timeouts and fallback
- [ ] Sender with the receiver not present: fails after the discovery window, not before
- [ ] Wi-Fi Direct connect slower than 10 s but under 20 s: transfer succeeds (the 30 s stage must allow it)
- [ ] Sender stalled after the manifest: no fallback, failure reported
- [ ] Two beams in quick succession: the second tap shows the "already in progress" message

### Notifications
- [ ] Progress notification Cancel stops the transfer on both phones; both return to idle
- [ ] Offer notification Decline refuses the transfer; the sender sees it as rejected
- [ ] Cancel with no transfer running does not leave the service running

### History and received
- [ ] Long-press a history row: confirm dialog shows; Remove deletes the row; the file stays
- [ ] Cancel in the dialog keeps the row
- [ ] Copy a received note: clipboard holds the text; a link copies the URL
- [ ] Open the Beam folder: the file manager opens `Downloads/Beam`; a missing folder shows the message
- [ ] History filter: All / Sent / Received / Failed each show the right rows; empty filter shows the message
- [ ] CSV export opens in a spreadsheet with the columns in order and formula cells neutralised
- [ ] Send again: appears after a beam; works in the same session; is gone after the app restarts

### Details and feedback
- [ ] Details drop-down on send and receive: speed and time left update during a large transfer
- [ ] Haptic on tap accepted; a stronger buzz on completion on both phones

### Settings and About
- [ ] Wi-Fi Direct and Nearby switches: turning the last one off is refused
- [ ] Nearby switched off: beams use Wi-Fi Direct only
- [ ] About shows 1.0.0-rc8 and the licence; the developer section is absent in release builds
- [ ] The README claims match the app (QR fallback, settings, features)

### Permissions and radios
- [ ] Clean install: permissions ask themselves; permanently denied is handled
- [ ] Location and Wi-Fi off: the radio banner explains it, and the sender does not hang
- [ ] Camera denied: scanning explains why it cannot scan

## 4. Known risks to watch

- The sender discovery window is 30 s. A real device might still take longer to join than the stage allows.
- Locked-phone receive was never verified on hardware. Treat section 3 as the first real check.
- Robolectric is pinned to SDK 34 while the app targets 37. Layout and framework behaviour on 37 is covered only by the device tests.
- Send again depends on file URIs that may stop being readable. That is expected, and the section 3 check should show a clear failure, not a crash.
