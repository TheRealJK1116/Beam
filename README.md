# Beam

Touch two phones together and the thing on one of them lands on the other.

Samsung S Beam and Android Beam are gone — NDEF push was deprecated in Android 10 and removed
in 14 — so Beam rebuilds that interaction out of the primitives that still exist: **NFC Host
Card Emulation** for the tap, **Wi-Fi Direct** for the bytes. No internet, no account, no
cloud, no analytics, no Google Play Services, no Bluetooth.

## How a beam works

```
  sender                              receiver
    |                                    |   HCE service registered in the manifest;
    |                                    |   no app open, no background service
    |  --- SELECT Beam AID ------------> |
    |  --- GET_SESSION ---------------->  |   mint single-use token, start advertising
    |  <-- token (nonce, secret, …) ----  |
    |                                    |
    |  ...join the Wi-Fi Direct group named by the nonce...
    |  --- AUTH(proof ‖ id) ----------->  |   proof = HMAC(secret, nonce)
    |  <-- AUTH_OK --------------------   |
    |  --- MANIFEST ------------------>   |   "photo.jpg, 2.4 MB"
    |  <-- ACCEPT ---------------------   |   the user's answer
    |  --- FILE_HEADER + stream ------>   |
    |  --- DONE ---------------------->   |
```

The receiver is the one that creates the Wi-Fi Direct group, and the sender never advertises.
The tap is what starts the group, and it stops 30 seconds later — nothing is broadcast while
Beam sits idle.

The secret only ever crosses the ~1 cm NFC gap. Both phones derive the group's network name and
WPA2 passphrase from it, so a device that merely saw the group cannot join it, and the proof
is bound to the session nonce, so a captured proof cannot be replayed into another session.

## Modules

| Module | What it is |
| --- | --- |
| `:core:model` | Payloads, transfer events, errors, the payload manifest. Pure Kotlin. |
| `:core:session` | Token codec, proof-of-tap, handshake state machine. Pure Kotlin — this is the protocol spec, and its tests are the contract. |
| `:core:transport` | The `Transport` interface, the frame protocol, and the registry. |
| `:transport:wifidirect` | The radio backend: group creation, join, and the byte pipe. |
| `:transport:fake` | In-process loopback with latency, throughput and failure injection. Debug and tests only. |
| `:feature:nfc` | HCE service, APDU dialect, reader-mode controller. |
| `:data:history` | Room. `:data:settings` | DataStore. |
| `:app` | Compose UI, foreground service, DI container. |

### The transport seam

Beam has one radio. The `Transport` interface keeps the protocol and the app independent of
it, so a second backend would mean implementing that interface and adding it to the list in
`BeamContainer`. `./gradlew checkTransportBoundary` (wired into `check`) fails the build if any
module names Google Play Services or Bluetooth, which the project rules forbid outright.

## Building

```bash
./gradlew check          # unit tests, lint, transport-boundary guard
./gradlew assembleDebug  # app/build/outputs/apk/debug/app-debug.apk
```

Requires JDK 21 (pinned in `gradle.properties`) and an Android SDK with platform 37.

## Developer simulation

Debug builds only (if you want one my dc is [here](https://discord.com/users/1217159751440269364)), under Settings → Developer:

- **Simulate an incoming tap** — mints a real session and runs the real receive flow, so the
  foreground service, notification and confirmation screen can be exercised on one phone.
- **Scenarios** — a healthy 4 MB photo, a 1 MB/s link, a text beam, a declined transfer, a
  forged proof of tap, a link that dies at 50%, and a receiver that never appears. Each runs the
  real session protocol over `FakeTransport` with both ends in-process.

The release variant of `BeamDebug` depends on none of it, so a shipping APK contains no
simulator (verified: no `FakeTransport` in the release dex).

## Status

Working on hardware, between a Nothing A069 and a Pixel 6, both Android 17.

Verified end to end:

- **A closed phone receives.** Beam swiped away from recents still answers a tap: the platform
  binds its HCE service, which mints a session and starts the transfer. No app open, no
  account, no internet.
- **No pairing dialog, no Play Services, no Bluetooth.** Both phones derive the same Wi-Fi
  Direct group credentials from the tap, so the sender joins without discovery.
- **Tap to done in about 5 seconds** for a small payload, of which roughly 2 are the human
  reading the confirmation. A 2.7 MB photo moved in 0.4 s once connected.
- **Byte-exact delivery**, checked on disk rather than trusted from the sender's report.
- **Permissions ask for themselves** from a clean install, including the permanently-denied
  case where the platform silently stops showing prompts.
- **Resume survives a real interruption.** An 8 MB transfer cut at 524,288 bytes was picked up
  by the next tap (`Resuming 1 file(s): {0=524288}`) and the stitched file hashed identical to
  the original — which is the only check that catches a plausible-looking but wrongly joined
  file.

### Things learned the hard way

- **`ACCESS_LOCAL_NETWORK`** (Android 16+) is required to move files over the direct link
  between the two phones. It is a runtime permission, and Beam asks for it up front.
- **`INTERNET` is required for Wi-Fi Direct.** Android gates the `socket()` syscall behind it,
  so a link-local socket on a group with no route off the device still needs it. Without it:
  `EPERM`.
- **Bluetooth-based transports pop a pairing dialog.** Nearby Connections always raises its
  control channel over Bluetooth, which is why Beam does not use it and has no Bluetooth
  dependency at all.
- **A socket write is not a delivery.** The sender initially reported success after 222 ms,
  having only filled its local send buffer, then closed the connection and truncated the
  receiver at 696 KB of 2.7 MB. The receiver now sends a `RECEIVED` frame once every file is
  committed, and the sender waits for it.

### Protocol 2

The frame protocol lives in `:core:transport` and is independent of the radio. Wi-Fi Direct
length-prefixes its frames and hashes each file on the way past, so every file is verified with
a SHA-256 before it is committed, and a resume from an interrupted attempt picks up at the last
verified offset.

### Transport fallback

The sender tries each transport the receiver offered in order, falling back only while nothing
is committed — once a manifest has been offered the user has seen a prompt and bytes may have
moved, so a failure after that is final. The receiver listens on every transport it shares with
the sender at once, so whichever the sender reaches first wins and the rest are cancelled. Wi-Fi
Direct is the only radio in the production build, so in practice there is one path.

### Known gaps

- Group formation dominates the latency and has not been optimised.
- The Wi-Fi Direct connection handling has no automated coverage beyond the group credentials
  and the frame protocol.
- Resume is verified against an injected interruption, but not against a genuinely flaky
  radio: the fault is clean and instantaneous, where a real one is noisy and gradual.
- Seen once and not explained: a sender finished a 12-byte text transfer without noticing it
  had ended, while the receiver completed normally in 241 ms. It has not reproduced since, and
  the sender's log was gone before it could be read, so there is no root cause here — only a
  sighting. A text payload rides inside the manifest, so the sender emits `Started` and then
  nothing until `Completed`, with no progress event in between; that is the first place to
  look if it recurs.

### Not doing

Cloud sync, accounts, messaging, social features, analytics. No Shizuku — no dependency, no
permission, no stub.

## Licence

Apache 2.0. See [LICENSE](LICENSE).
