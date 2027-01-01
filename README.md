# Beam

Touch two phones together and the thing on one of them lands on the other.

Version 1.0.0 (versionCode 12).

Samsung S Beam and Android Beam are gone — NDEF push was deprecated in Android 10 and removed
in 14 — so Beam rebuilds that interaction out of the primitives that still exist: **NFC Host
Card Emulation** for the tap, **Wi-Fi Direct** for the bytes. No internet, no account, no cloud,
no analytics. The Wi-Fi Direct path shows no pairing dialog and uses no Bluetooth.

Nearby Connections is kept as a fallback for phones where Wi-Fi Direct cannot run. It is a deliberate
exception to the project rule against Google Play Services: it needs Play Services, and it can show a
Bluetooth pairing prompt, which Wi-Fi Direct never does. The app requests Nearby's Bluetooth
permissions on every phone, so the fallback can run whichever radio is used.

Phones without NFC, or with NFC switched off, use the QR fallback: the receiver shows a code and
the sender scans it. The code carries the same session as a tap.

## How a beam works

```
  sender                              receiver
    |                                    |   HCE service registered in the manifest;
    |                                    |   no app open, no background service
    |  --- SELECT Beam AID ------------> |
    |  --- GET_SESSION ---------------->  |   mint single-use token, start advertising
    |  <-- token (nonce, secret, …) ----  |
    |                                    |
    |  ...discover the receiver: a Nearby endpoint or a Wi-Fi Direct group...
    |  --- AUTH(proof ‖ id) ----------->  |   proof = HMAC(secret, nonce ‖ auth context)
    |  <-- AUTH_OK --------------------   |
    |  --- MANIFEST ------------------>   |   "photo.jpg, 2.4 MB"
    |  <-- ACCEPT ---------------------   |   the user's answer
    |  --- FILE_HEADER + stream ------>   |
    |  --- DONE ---------------------->   |
```

The receiver is the one that publishes the connection details, and the sender never advertises.
The tap is what starts advertising, and it stops 30 seconds later — nothing is broadcast while
Beam sits idle.

The secret only crosses the ~1 cm NFC gap. Both backends use it to make the proof, so a device that
merely saw the advertisement cannot connect. On Nearby the proof is also bound to that connection's
authentication digits. On Wi-Fi Direct it is bound to the advertised name, and the bytes travel inside
a WPA2 group whose key is derived from the secret, so the proof is protected by that link.

## Modules

| Module | What it is |
| --- | --- |
| `:core:model` | Payloads, transfer events, errors, the payload manifest. Pure Kotlin. |
| `:core:session` | Token codec, proof-of-tap, handshake state machine. Pure Kotlin — this is the protocol spec, and its tests are the contract. |
| `:core:transport` | The `Transport` interface, the frame protocol and the registry. |
| `:transport:nearby` | Nearby Connections fallback. **The only module allowed to use Google Play Services.** |
| `:transport:wifidirect` | The preferred radio. Creates the group from the tap and moves the bytes. |
| `:transport:fake` | In-process loopback with latency, throughput and failure injection. Debug and tests only. |
| `:feature:nfc` | HCE service, APDU dialect, reader-mode controller. |
| `:data:history` | Room. `:data:settings` | DataStore. |
| `:app` | Compose UI, foreground service, DI container. |

### The transport seam

`:app` and `:feature:nfc` never see a Nearby type. Two things enforce it: no other module
declares the dependency, and `./gradlew checkTransportBoundary` (wired into `check`) fails the
build on any `com.google.android.gms` reference outside `:transport:nearby`. Adding or removing a radio means implementing the `Transport` interface and
changing the list in `BeamContainer`.

## Settings

Settings → **Connections** holds the radios and the QR options:

- **Wi-Fi Direct** and **Nearby** can each be switched off. The last radio on cannot be switched
  off, so a beam always has somewhere to go.
- **QR-only mode** turns on by itself when the phone has no NFC. It can also be switched on by
  hand, for phones where NFC is present but unused. In QR-only mode, taps are refused and the
  send screen offers the scanner.
- **Show code on home** and the **code shortcut** make the receiver's code easy to reach.
- The camera status shows whether scanning can work.

Settings → **Receiving** holds:

- **Receiving** on or off. Off refuses every tap and every code.
- **Receive with the screen off.** On by default. When it is off, a tap is refused while the
  screen is off or the phone is locked. The setting covers locked phones too, because the NFC
  service must answer on a locked phone for the setting to decide.
- **Trusted devices**: a table of the devices you have beamed with, each with an auto-accept
  switch. Auto-accept is off for every device until you turn it on. A trusted device is accepted
  without a prompt only if it has also completed a beam before. Clearing history clears trust. Trust
  rests on the device ID the sender reports: the tap proves the sender tapped this phone, not which
  phone it is, so a tapper who claims a trusted ID is accepted without a prompt. This is a known
  limitation of 1.0.0.

Settings → **Device** holds the name, permission and battery status, and notifications.
Settings also exports history as CSV and clears it, and **About** shows the version and licence.

## QR fallback

- The receiver's code is the same session token that a tap would send, written as text with a
  `beam:` prefix. The sender scans it from **Send → Scan a code**.
- The code screen refreshes itself every 25 seconds, inside the 30-second receive window. If a
  transfer is in progress at that moment, the refresh waits until it has finished.
- Scanning needs the camera. Nothing else is needed, and no network is used.

## Using the app

- **Send again** on the home screen re-offers the last thing you sent, from memory. It is not
  kept after the app restarts, and a file that is no longer readable will fail to send.
- A tap while a beam is already in progress shows a message instead of being ignored.
- Received notes and links can be copied from the history row, and the received screen can show
  the code.
- The history list can be filtered to sent, received, or failed beams.
- Long-press a history row to remove it from history. The file itself is kept.
- The progress notification has a Cancel button, and the offer notification has a Decline button.
- The send and receive screens have a Details drop-down with speed and time left.
- The code screen shows how long until the code refreshes.

## Building

```bash
./gradlew check          # unit tests, lint, transport-boundary guard
./gradlew assembleDebug  # app/build/outputs/apk/debug/app-debug.apk
```

Requires JDK 21 (set `JAVA_HOME` to it; `gradle.properties` no longer pins a machine path) and an Android SDK with platform 37 (Android 17, API 37, which is both `compileSdk` and `targetSdk`).

## Developer simulation

Debug builds only, under Settings → Developer:

- **Simulate an incoming tap** — mints a real session and runs the real receive flow, so the
  foreground service, notification and confirmation screen can be exercised on one phone.
- **Scenarios** — a healthy 4 MB photo, a 1 MB/s link, a text beam, a declined transfer, a
  forged proof of tap, a link that dies at 50%, and a receiver that never appears. Each runs the
  real session protocol over `FakeTransport` with both ends in-process.

The release variant of `BeamDebug` is a stub that depends on none of it. `:transport:fake` is a
debug-only dependency, so a release build contains no simulator.

## Status

Working on hardware, between a Nothing A069 and a Pixel 6, both Android 17. The results below
were measured on earlier builds. The QR fallback, the trusted-devices table, the screen-off and
locked-phone setting, and the features added after those builds have not been tested on hardware yet.

Verified end to end:

- **A closed phone receives.** Beam swiped away from recents still answers a tap: the platform
  binds its HCE service, which mints a session and starts the transfer. No app open, no
  account, no internet.
- **No pairing dialog on the Wi-Fi Direct path.** Wi-Fi Direct wins the transport race when it
  works; both phones derive the same group credentials from the tap.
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

- **`ACCESS_LOCAL_NETWORK`** (Android 16+) is required by Nearby Connections, and Play Services
  has no status code for it — a missing grant surfaces as a bare `INTERNAL_ERROR`, status 8,
  with the real reason only in GMS's own logcat.
- **`INTERNET` is required for Wi-Fi Direct.** Android gates the `socket()` syscall behind it,
  so a link-local socket on a group with no route off the device still needs it. Without it:
  `EPERM`.
- **Nearby Connections used Bluetooth for its control channel in every strategy we tried**, so a
  pairing dialog could not be avoided while Nearby carried the beam. This is what motivated
  finishing Wi-Fi Direct.
- **A socket write is not a delivery.** The sender initially reported success after 222 ms,
  having only filled its local send buffer, then closed the connection and truncated the
  receiver at 696 KB of 2.7 MB. The receiver now sends a `RECEIVED` frame once every file is
  committed, and the sender waits for it.

### Both backends honour protocol 2

Nearby and Wi-Fi Direct share one frame vocabulary and one sequence, so a transfer gets the
same guarantees — relative paths, a per-file SHA-256, resume from an interrupted attempt —
whichever radio wins the race. They differ only where the medium forces it: a socket has no
message boundaries, so Wi-Fi Direct length-prefixes its frames and hashes each file on the
way past; Nearby's payloads are already messages, but it hands frames and streams to separate
callbacks with no ordering between them, so it sends each digest ahead of its file and the
receiver waits for the one that names the file it just finished.

That costs Nearby an extra local read per file, since Play Services reads the stream rather
than us. On the fallback path that is a fair price for being able to detect a damaged file.

### Transport fallback

A transport can report itself available and still fail when it runs. The sender tries each
shared transport in order, falling back only while nothing is committed — once a manifest has
been offered the user has seen a prompt and bytes may have moved, so a failure after that is
final. The receiver meanwhile listens on *every* shared transport at once, because nothing
coordinates which one the two phones would otherwise pick; whichever the sender reaches first
wins and the rest are cancelled. If no sender claims the beam within 30 seconds, the receiver
stops advertising and reports that nobody came.

### Known gaps

- Locked-phone receive has not been verified on hardware. The service answers on a locked phone
  (`requireDeviceUnlock="false"`), and the screen-off setting decides whether a tap is accepted.
  The accept prompt still needs an answer before anything is written.
- The QR fallback, and send again, copy, history filter and the code refresh, have not been tested
  on a device.
- Received notes and links are saved as `.txt` files in `Downloads/Beam`, which the history
  opens. A web link opens in the browser only when tapped in history.
- Trust is based on a device ID the sender reports. See Settings.
- Group formation dominates the latency and has not been optimised.
- The Nearby backend's connection handling has no automated coverage; only the frame protocol,
  identity encoding and error mapping do.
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
