# RemoteAudioSync Technical Architecture PRD (v2)

**Document Version:** 2.2
**Companion to:** Product Requirements Document v2.0
**Purpose:** Defines the complete technical architecture, communication protocol, project structure, module boundaries, APIs, state machines, and implementation roadmap for AI-assisted development.
**Change in v2.2:** Audio-Control Separation model. The system no longer assumes Bluetooth Multipoint or simultaneous dual-device Bluetooth connections. Only the ACTIVE_AUDIO_OWNER holds the Bluetooth audio device. The REMOTE_CONTROLLER sends commands over a CONTROL_CHANNEL (Wi-Fi primary / BLE fallback). Source switching is a hard Bluetooth disconnect + reconnect, not a stream handoff.

---

# 1. Architecture Goals

The architecture must satisfy the following principles.

* Modular
* Cross-platform
* Local-first
* Secure-by-default
* Low latency (<100ms)
* Easily extensible
* Event-driven
* Independent UI and business logic
* Minimal battery consumption
* Background operation
* Compatible with single-connection Bluetooth devices (no Multipoint required)

---

# 2. High-Level System Architecture

```
 ┌──────────────────────────────────────────────────┐
 │             CONTROL_CHANNEL                      │
 │   Encrypted WebSocket (Wi-Fi primary / BLE fall) │
 └───────────────┬──────────────────┬───────────────┘
                 │                  │
 ┌───────────────┴──────┐  ┌────────┴──────────────┐
 │   Desktop Companion  │  │   Android Companion   │
 │                      │  │                       │
 │   UI Layer           │  │   Compose UI          │
 │   ViewModel          │  │   ViewModel           │
 │   Service Layer      │  │   Service Layer       │
 │   Communication      │  │   Android System APIs │
 │   Encryption         │  │   Communication       │
 │   Transport          │  │   Encryption          │
 └──────────────────────┘  │   Transport           │
                           └───────────┬───────────┘
                                       │
                                  Bluetooth A2DP
                                       │
                           ┌───────────┴───────────┐
                           │  BLUETOOTH_AUDIO_DEVICE│
                           │  (speaker / headset /  │
                           │   neckband — any       │
                           │   single-connection    │
                           │   Bluetooth device)    │
                           └───────────────────────┘
```

**Audio path:** ACTIVE_AUDIO_OWNER ←→ BLUETOOTH_AUDIO_DEVICE (Bluetooth A2DP only)

**Control path:** ACTIVE_AUDIO_OWNER ←→ REMOTE_CONTROLLER (CONTROL_CHANNEL only)

The REMOTE_CONTROLLER never connects to the BLUETOOTH_AUDIO_DEVICE directly. It sends commands to the ACTIVE_AUDIO_OWNER, which executes them locally.

---

## 2.1 Audio-Control Separation Model (MVP — Locked)

### Roles

**ACTIVE_AUDIO_OWNER**

* Holds the Bluetooth A2DP connection to the BLUETOOTH_AUDIO_DEVICE.
* Executes all media playback commands locally (MediaSession / OS audio APIs).
* Sends MEDIA_STATE updates to the REMOTE_CONTROLLER via CONTROL_CHANNEL.
* Handles call audio directly (always via its own Bluetooth or speaker).

**REMOTE_CONTROLLER**

* Has no connection to the BLUETOOTH_AUDIO_DEVICE.
* Sends MEDIA_COMMAND, CALL_COMMAND, and ROLE_CHANGE_REQUEST packets via CONTROL_CHANNEL.
* Receives MEDIA_STATE and CALL_STATE updates from the ACTIVE_AUDIO_OWNER.
* Displays current playback state and acts as the UI for the owning device.

**BLUETOOTH_AUDIO_DEVICE**

* Any Bluetooth speaker, headset, neckband, or earbuds.
* Supports only one A2DP connection at a time. Multipoint is NOT required.
* Connected exclusively to the ACTIVE_AUDIO_OWNER.

**CONTROL_CHANNEL**

* The encrypted communication path between the two companion devices.
* Carries only small control messages and state packets — never audio.
* Priority: Local Wi-Fi → Phone hotspot → BLE → USB (future).

### Modes

**Mode 1 — Phone is ACTIVE_AUDIO_OWNER**

```
Phone ──Bluetooth A2DP──► Speaker/Headset
  ↑
  │ CONTROL_CHANNEL (Wi-Fi / BLE)
  │
Laptop (REMOTE_CONTROLLER)
```

Laptop controls: Play · Pause · Next · Previous · Volume · Mute · Accept/Decline call

**Mode 2 — Laptop is ACTIVE_AUDIO_OWNER**

```
Laptop ──Bluetooth A2DP──► Speaker/Headset
  ↑
  │ CONTROL_CHANNEL (Wi-Fi / BLE)
  │
Phone (REMOTE_CONTROLLER)
```

Phone controls: Play · Pause · Next · Previous · Volume · Mute

Call audio remains on phone. If a call arrives while Laptop owns Bluetooth:
* Phone sends CALL_STATE (RINGING) to Laptop via CONTROL_CHANNEL.
* Laptop media pauses or ducks automatically.
* User may accept/decline from Laptop (CALL_COMMAND → Phone).
* Call audio stays on phone's earpiece/speakerphone — not through the Bluetooth device — unless the user initiates a source switch first.

### Source Switching (Hard Switch — Not Stream Handoff)

Source switching is a **hard disconnect + reconnect**, not a seamless transfer.

Steps:
1. REMOTE_CONTROLLER sends ROLE_CHANGE_REQUEST.
2. Conflict resolution runs (see §14).
3. Current ACTIVE_AUDIO_OWNER disconnects Bluetooth from BLUETOOTH_AUDIO_DEVICE.
4. New ACTIVE_AUDIO_OWNER connects Bluetooth to BLUETOOTH_AUDIO_DEVICE.
5. Roles update. ROLE_STATE broadcast is sent.

Expected switch time: 5–15 seconds (Bluetooth reconnection delay).

UI must label this action **"Switch Source"**, never "Transfer Audio" or "Handoff".

---

# 3. Layered Architecture

Every platform follows the same architecture.

```
Presentation

↓

ViewModels

↓

Domain

↓

Services

↓

Communication

↓

Transport

↓

Operating System APIs
```

No layer may directly bypass another.

---

# 4. Repository Structure

```
RemoteAudioSync/

    android/

        app/

        core/

        communication/

        media/

        calls/

        notifications/

        battery/

        pairing/

        encryption/

        storage/

        ui/

        services/

        utils/

    desktop/

        app/

        tray/

        communication/

        media/

        notifications/

        pairing/

        encryption/

        storage/

        ui/

        services/

        utils/

    protocol/

        message_definitions/

        schemas/

        enums/

        version/

    docs/

    tests/

    shared/

        constants/

        protocol/

        models/

        crypto/

        utilities/
```

---

# 5. Core Modules

## Pairing Module

Responsibilities

* QR generation
* QR scanning
* BLE discovery
* Device authentication
* Session creation

Outputs

Secure Session Token

---

## Communication Module

Responsible for

* socket creation
* reconnect
* packet routing
* acknowledgements
* heartbeat
* retries

Never contains UI code.

---

## Encryption Module

Responsible for

* key exchange
* session keys
* packet encryption
* packet signing

All communication passes through this module.

---

## Media Module

Responsible for

MediaSession interaction

Supported actions

Play

Pause

Seek

Skip

Volume

Metadata

Album art

Playback state

---

## Call Module

Responsible for

Incoming call detection

Caller information

Call answering

Call rejection

Mute

Speaker mode

Call end

---

## Notification Module

Responsible for

Desktop overlays

Android notifications

System tray notifications

---

## Battery Module

Responsible for

Battery %

Charging

Health

Low battery alerts

---

## Settings Module

Responsible for

Preferences

Trusted devices

Auto reconnect

Theme

Permissions

---

# 6. Transport Layer

### Audio Path (always Bluetooth — not carried over Wi-Fi)

```
ACTIVE_AUDIO_OWNER ──Bluetooth A2DP──► BLUETOOTH_AUDIO_DEVICE
```

Audio is never streamed over Wi-Fi or the CONTROL_CHANNEL.

### Control Path (CONTROL_CHANNEL priority order)

```
1. Local Wi-Fi — WebSocket, encrypted
2. Phone hotspot — WebSocket, encrypted (same protocol)
3. BLE — limited control channel (fallback)
4. USB cable — future fallback
```

The CONTROL_CHANNEL carries only small control packets (MEDIA_COMMAND, CALL_COMMAND, MEDIA_STATE, ROLE_CHANGE_REQUEST, etc.). Maximum packet size targets <4 KB. Artwork transfers are the only exception and are bounded at 256 KB.

---

## 6.1 BLE Fallback Scope (MVP — Locked)

BLE serves two roles in MVP:

1. **Pairing and discovery** — before a CONTROL_CHANNEL exists.
2. **CONTROL_CHANNEL fallback** — when Wi-Fi is unavailable; LIMITED_CONTROL_MODE is entered.

BLE is allowed only for:

* Device discovery
* Pairing bootstrap
* Wake/reconnect hint
* Basic emergency media commands (when Wi-Fi CONTROL_CHANNEL is down)
* ROLE_STATE announcements (so both devices know current roles)

Allowed BLE packet types:

* PAIR_REQUEST
* PAIR_RESPONSE
* DEVICE_INFO
* PING
* PONG
* WAKE_REQUEST
* ROLE_STATE
* MEDIA_COMMAND — limited to: PLAY, PAUSE, NEXT, PREVIOUS, SET_VOLUME only

Not allowed over BLE in MVP:

* MEDIA_STATE (high-frequency; use Wi-Fi CONTROL_CHANNEL)
* CALL_STATE
* CALL_COMMAND
* ARTWORK_REQUEST
* ARTWORK_RESPONSE
* ROLE_CHANGE_REQUEST (too risky without ACK retry reliability of Wi-Fi)
* Large payloads
* Continuous sync

If Wi-Fi is unavailable but BLE remains connected, enter LIMITED_CONTROL_MODE. Unsupported actions must be disabled in UI.

---

## 6.2 Transport Abstraction (MVP — Locked)

Protocol, encryption, pairing, media, and call logic MUST be transport-agnostic. No module outside the transport layer may know whether communication happens over Wi-Fi, BLE, or USB, and none may reference a concrete transport class (`WiFiTransport`, `BleTransport`, `UsbTransport`) directly.

### Components

```
Transport (interface)              — the contract every mechanism implements
    ├── WiFiTransport              — WebSocket (client on Android, server on Desktop)
    ├── BleTransport               — skeleton, same interface (stub until later milestone)
    └── UsbTransport               — skeleton, same interface (future)

TransportManager                   — owns the transports, selects the active one by
                                     priority (WIFI > BLE > USB); seam for failover

ControlChannel                     — the SINGLE facade the whole app talks to
```

### Transport interface (transport-neutral)

```
type: TransportType                // WIFI | BLE | USB
state: StateFlow<TransportState>   // Idle | Opening | Ready | PeerConnected | Failed | Closed
incoming: Flow<Packet>
isSupported(): Boolean
open(role: TransportRole, endpoint: String?)   // role = INITIATOR | LISTENER
send(packet: Packet): Boolean
close()
```

- `TransportRole` hides the client/server (central/peripheral) distinction.
- `endpoint` is an opaque, transport-neutral address supplied by discovery.
- A transport that cannot run reports `isSupported() == false`; the manager skips it.

### Rules (Locked)

1. Only the transport layer imports transport implementations or transport libraries (OkHttp, Java-WebSocket, BLE/USB APIs).
2. Every other layer depends only on `ControlChannel`.
3. New transports are added by implementing `Transport` and registering with `TransportManager` — no changes required elsewhere.
4. `BleTransport` and `UsbTransport` expose the full interface even while stubbed.

### Packet framing vs. encryption

`PacketCodec` (JSON framing) lives in the transport layer and is identical for all transports. Payload **encryption** (Milestone 3) is layered on top of the packet independently and does not belong to the transport layer.

---

# 7. Connection Lifecycle

```
Disconnected

↓

Discovering

↓

Pairing

↓

Authenticating

↓

Connected

↓

Heartbeat Running

↓

Disconnected

↓

Auto Reconnect
```

Heartbeat interval

5 seconds

Reconnect timeout

3 seconds

---

# 8. Communication Protocol

Transport

Encrypted WebSocket

Encoding

JSON

Compression

Optional

Every packet follows one schema.

```json
{
  "version": 2,
  "id": "uuid",
  "timestamp": 0,
  "type": "",
  "sender": "",
  "receiver": "",
  "payload": {},
  "signature": ""
}
```

---

# 9. Packet Types

PAIR_REQUEST

PAIR_RESPONSE

AUTH_REQUEST

AUTH_SUCCESS

HEARTBEAT

MEDIA_COMMAND

MEDIA_STATE

CALL_STATE

CALL_COMMAND

BATTERY_STATE

NOTIFICATION

SOURCE_CHANGE

DEVICE_INFO

ERROR

ACK

PING

PONG

ARTWORK_REQUEST

ARTWORK_RESPONSE

WAKE_REQUEST

PERMISSION_STATE

LIMITED_MODE_STATE

ROLE_STATE

ROLE_CHANGE_REQUEST

---

## 9.1 Plaintext vs. Encrypted Packets (MVP — Locked)

Plaintext packets are allowed only during the initial handshake:

* PAIR_REQUEST
* PAIR_RESPONSE
* AUTH_REQUEST

After AUTH_SUCCESS, all packets must be encrypted and authenticated. Any plaintext packet received after AUTH_SUCCESS must be rejected immediately.

---

# 10. Encryption Specification (MVP — Locked)

All decisions in this section are locked for MVP.

| Concern | Algorithm |
|---|---|
| Key exchange | X25519 |
| Session encryption | AES-256-GCM |
| Packet signing | Ed25519 |
| Nonce | 96-bit random per encrypted packet |
| Key derivation | HKDF-SHA256 |
| Long-term device identity | Ed25519 key pair |

Session key rotation:

* On every app restart
* On reconnect after 30 minutes of disconnection

Pairing trust model:

* QR code exchanges the public identity key and a one-time pairing secret
* Both devices derive session keys via HKDF-SHA256 from the exchanged material

---

# 11. Media Command Payload

```json
{ "command": "PLAY" }
```

```json
{ "command": "PAUSE" }
```

```json
{ "command": "NEXT" }
```

```json
{ "command": "PREVIOUS" }
```

```json
{ "command": "SEEK", "position": 120000 }
```

```json
{ "command": "SET_VOLUME", "value": 75 }
```

---

# 12. Media State Payload

Album art is not included inline. See Section 12.1.

```json
{
  "title": "",
  "artist": "",
  "album": "",
  "duration": 0,
  "position": 0,
  "playing": true,
  "artworkId": "sha256-hash",
  "artworkAvailable": true,
  "volume": 60
}
```

---

## 12.1 Artwork Transport (MVP — Locked)

Album art is never embedded in MEDIA_STATE packets.

Cache model:

* Receiver caches artwork keyed by `artworkId` (SHA-256 hash of the image bytes).
* On receiving MEDIA_STATE, the receiver checks its local cache.
* If the artwork is not cached, the receiver sends an ARTWORK_REQUEST.
* The sender replies with ARTWORK_RESPONSE.
* Artwork is never resent unless explicitly requested.

ARTWORK_REQUEST payload:

```json
{
  "artworkId": "sha256-hash"
}
```

ARTWORK_RESPONSE payload:

```json
{
  "artworkId": "sha256-hash",
  "mimeType": "image/jpeg",
  "data": "base64-encoded-compressed-image"
}
```

Constraints:

* Resize artwork before sending. Maximum payload size: 256 KB.
* Preferred formats: JPEG or WebP.

---

# 13. Call State Payload

```json
{
  "state": "RINGING",
  "callerName": "",
  "callerNumber": "",
  "photo": ""
}
```

States

IDLE

RINGING

ACTIVE

HOLD

ENDED

---

# 14. Role Change Payload (MVP — Locked)

**Important:** SOURCE_CHANGE (now called "role change") triggers a **hard Bluetooth disconnect + reconnect**. This is NOT a seamless audio stream handoff. Expected completion time: 5–15 seconds. UI must show "Switch Source", not "Transfer Audio".

ROLE_CHANGE_REQUEST payload (sent by the device requesting to become ACTIVE_AUDIO_OWNER):

```json
{
  "requestedOwner": "PHONE",
  "requestedBy": "device-id",
  "requestTimestamp": 0,
  "sourceEpoch": 12
}
```

`requestedOwner` replaces the old `source` field. Values: `PHONE` or `DESKTOP`.

SOURCE_CHANGE remains as the committed acknowledgement packet sent after conflict resolution, using the same payload schema.

Only one ACTIVE_AUDIO_OWNER may exist at any time.

Conflict resolution rules (deterministic, locked):

1. Higher `sourceEpoch` wins.
2. If epochs are equal, higher `requestTimestamp` wins.
3. If timestamps are equal, lexicographically smaller `device-id` wins.

After conflict resolution, the winning device becomes ACTIVE_AUDIO_OWNER. Both devices store the new epoch and broadcast ROLE_STATE. Stale SOURCE_CHANGE packets (lower epoch than stored) must be rejected.

---

## 14.1 Role State Payload

Sent after every role change and periodically on reconnect to synchronize state.

```json
{
  "activeAudioOwner": "PHONE",
  "activeAudioOwnerDeviceId": "device-id",
  "remoteController": "DESKTOP",
  "remoteControllerDeviceId": "device-id",
  "bluetoothDeviceName": "Sony WH-1000XM5",
  "bluetoothDeviceMac": "AA:BB:CC:DD:EE:FF",
  "roleEpoch": 12
}
```

`bluetoothDeviceName` and `bluetoothDeviceMac` identify the BLUETOOTH_AUDIO_DEVICE so both devices know which device to connect/disconnect during a source switch.

---

# 15. Permission State Payload

Android reports permission status via PERMISSION_STATE packets. Desktop must surface missing permissions clearly.

```json
{
  "notificationAccess": true,
  "phoneState": true,
  "callManagement": true,
  "mediaSession": true,
  "nearbyDevices": true,
  "batteryOptimizationIgnored": false
}
```

---

# 16. ACK Semantics (MVP — Locked)

Not every packet type requires an ACK.

ACK required:

* MEDIA_COMMAND
* CALL_COMMAND
* SOURCE_CHANGE
* ROLE_CHANGE_REQUEST
* AUTH_REQUEST
* PAIR_REQUEST
* ARTWORK_REQUEST

ACK not required (high-frequency state updates):

* MEDIA_STATE
* BATTERY_STATE
* HEARTBEAT
* PING
* PONG
* DEVICE_INFO

Success ACK payload:

```json
{
  "ackId": "original-packet-id",
  "status": "OK",
  "message": ""
}
```

Error ACK payload:

```json
{
  "ackId": "original-packet-id",
  "status": "ERROR",
  "code": "PERMISSION_DENIED",
  "message": "Notification access not granted"
}
```

Retry rules:

* Retry ACK-required packets up to 2 times.
* Retry timeout: 800 ms per attempt.
* After 2 failed retries, surface the error to the UI.
* Never retry MEDIA_STATE automatically.

---

# 17. Device State Machine

```
Disconnected

↓

Discovering

↓

Pairing

↓

Authenticating

↓

Role Negotiation
(exchange ROLE_STATE, assign ACTIVE_AUDIO_OWNER / REMOTE_CONTROLLER)

↓                              ↓

ACTIVE_AUDIO_OWNER        REMOTE_CONTROLLER
(owns Bluetooth device)   (sends commands via CONTROL_CHANNEL)

↓                              ↓

         Source Switch Requested
         (ROLE_CHANGE_REQUEST → conflict resolution)

↓

Bluetooth Disconnect (old ACTIVE_AUDIO_OWNER)
Bluetooth Reconnect (new ACTIVE_AUDIO_OWNER)
ROLE_STATE broadcast

↓

Roles Swapped

↓

Disconnected → Auto Reconnect
```

Only one ACTIVE_AUDIO_OWNER at any time. Roles may swap via ROLE_CHANGE_REQUEST. Both roles persist across reconnects (stored in trusted device record).

---

# 18. Media State Machine

```
Stopped

↓

Loading

↓

Playing

↓

Paused

↓

Playing

↓

Stopped
```

---

# 19. Call State Machine

```
Idle

↓

Incoming

↓

Answered

↓

Active

↓

Ended

↓

Idle
```

Alternative

```
Incoming

↓

Rejected

↓

Idle
```

---

# 20. Error State Machine

```
Connected

↓

Packet Failure

↓

Retry

↓

Recovered

or

Reconnect
```

---

# 21. Limited Control Mode State Machine

LIMITED_CONTROL_MODE is entered when the Wi-Fi CONTROL_CHANNEL is lost but BLE remains available. BLE becomes the fallback CONTROL_CHANNEL with restricted capabilities.

```
CONTROL_CHANNEL Active (Wi-Fi)

↓

Wi-Fi Lost

↓

BLE Available → LIMITED_CONTROL_MODE

↓

Wi-Fi Restored → Full CONTROL_CHANNEL

or

BLE Lost → Fully Disconnected (no control path)
```

In LIMITED_CONTROL_MODE:

* The BLE CONTROL_CHANNEL is active. Roles (ACTIVE_AUDIO_OWNER / REMOTE_CONTROLLER) are preserved.
* REMOTE_CONTROLLER may send: PLAY, PAUSE, NEXT, PREVIOUS, SET_VOLUME, WAKE_REQUEST, reconnect attempt.
* ROLE_CHANGE_REQUEST is NOT allowed over BLE (too risky without full ACK/retry).
* MEDIA_STATE sync is suspended (BLE bandwidth too low for continuous updates).
* All other actions are disabled in the UI.
* Device sends LIMITED_MODE_STATE packet to notify the peer.
* Bluetooth audio connection is unaffected — ACTIVE_AUDIO_OWNER continues playing normally.

---

# 22. Public Service Interfaces

Communication Service

```
connect()
disconnect()
send(packet)
receive()
reconnect()
```

Media Service

```
play()
pause()
next()
previous()
seek()
setVolume()
currentState()
```

Call Service

```
answer()
reject()
mute()
speaker()
endCall()
```

Battery Service

```
battery()
charging()
health()
```

Role Service

```
getMyRole()
getPartnerRole()
observeRoles()
requestRoleChange()
getActiveAudioOwner()
```

Bluetooth Audio Device Service

```
getConnectedDevice()
connectDevice(mac)
disconnectDevice()
observeConnectionState()
```

Artwork Cache Service

```
get(artworkId)
put(artworkId, data)
has(artworkId)
evict(artworkId)
```

---

# 23. Thread Model

UI Thread

↓

ViewModel

↓

Worker Thread

↓

Communication Thread

↓

Encryption Thread

↓

Socket Thread

No blocking work on the UI thread.

---

# 24. Persistent Storage

Store

Trusted devices (device-id, public key, device name, platform)

Session keys (rotated per session)

Preferences

Last connected device

Current roles (ACTIVE_AUDIO_OWNER / REMOTE_CONTROLLER — persisted across restarts)

Known BLUETOOTH_AUDIO_DEVICE (MAC address, name — for source switch reconnection)

Role epoch (to reject stale ROLE_CHANGE_REQUEST packets)

Settings

Logs (limited)

Never store

Media

Audio

Calls

Personal information

---

# 25. Logging

Levels

DEBUG

INFO

WARN

ERROR

Logs automatically rotate.

Maximum log size

20 MB

---

# 26. Testing Strategy

Unit Tests

Protocol Tests

Encryption Tests

Media Tests

Call Tests

Battery Tests

Connection Tests

Integration Tests

UI Tests

Latency Tests

---

# 27. Development Milestones (MVP — Locked Order)

Do not start UI before the protocol and transport layers are stable.

Build in this order (revised v2.2 — transport abstraction lands before its implementations, and the encryption layer is separated from transport reliability):

1. Shared protocol models
2. Pairing, control-channel bootstrap, role negotiation, **transport abstraction** (`Transport` / `ControlChannel` / `TransportManager`)
3. Encryption layer (session establishment, packet encryption, signatures, packet validator, secure session lifecycle)
4. Transport implementations + reliability (WiFiTransport, BLETransport skeleton, TransportManager routing, heartbeat, ACK, retry, connection recovery, transport failover)
5. Android media service
6. Desktop tray controller
7. Source switching (Bluetooth hard-switch of the audio device)
8. Artwork cache / request flow
9. Call notification and handling
10. BLE limited-control implementation
11. Final UI polish
12. Performance and battery optimization

---

## Milestone 1 — Foundation

Project initialization

Repository structure

Build system

Shared models

Protocol

Done when

Applications compile.

---

## Milestone 2 — Pairing & Role Negotiation

Device pairing (QR code + BLE discovery)
CONTROL_CHANNEL setup (Wi-Fi primary)
Trusted device storage
Auto-reconnect
Role negotiation (ACTIVE_AUDIO_OWNER / REMOTE_CONTROLLER assignment)
ROLE_STATE broadcast on connect

Done when:
Two devices pair, roles are negotiated, CONTROL_CHANNEL is established,
and both devices auto-reconnect with roles preserved.

NOT in Milestone 2:
- No Bluetooth audio-device switching
- No MediaSession implementation
- No media/call commands
- No WebSocket media state sync

---

## Milestone 3 — Encryption Layer (revised v2.2)

Scope (encryption only — no transport or reliability work):

* X25519 session key establishment (over the existing ControlChannel)
* HKDF-SHA256 session key derivation
* AES-256-GCM packet payload encryption (96-bit random nonce per packet)
* Ed25519 packet signatures
* Packet validator (version, type, signature, plaintext-after-AUTH_SUCCESS rejection)
* Secure session lifecycle (establish, rotate on restart / 30-min idle, tear down)

Explicitly NOT in Milestone 3:

* Heartbeat
* ACK / retry
* Any transport implementation change or transport improvement

Done when

An established session encrypts, signs, validates, and decrypts packets end-to-end over the ControlChannel, and rejects any plaintext received after AUTH_SUCCESS.

---

## Milestone 4 — Transports & Reliability (revised v2.2)

Scope:

* WiFiTransport full implementation (client + server, hardened)
* BLETransport skeleton (same `Transport` interface, stubbed internals)
* TransportManager selection + runtime routing
* Heartbeat
* ACK
* Retry (2× / 800 ms per ACK semantics)
* Connection recovery / auto-reconnect
* Transport failover (Wi-Fi → BLE → LIMITED_CONTROL_MODE)

Done when

Reliable packet exchange is demonstrated, connections recover automatically, and the system fails over from Wi-Fi to BLE without any layer above the transport being aware.

---

## Milestone 5 — Media Control

Media Control

MediaSession integration

Metadata

Volume

Source switching (Bluetooth hard-switch)

Done when

Desktop controls Android media with <100ms control-message latency.

---

## Milestone 6 — Call Integration

Call Integration

Incoming call overlay

Accept

Reject

Volume ducking

Done when

Calls can be managed remotely.

---

## Milestone 7 — Desktop Experience

Desktop Experience

System tray

Native notifications

Settings

Auto-start

Done when

Application runs unobtrusively in the background.

---

## Milestone 8 — Optimization

Optimization

Performance tuning

Memory optimization

Connection stability

Battery optimization

Crash recovery

Done when

Target performance metrics from the PRD are met.

---

# 28. Extension Rules

Every future feature must be implemented as an independent module.

No module may directly depend on another module's internal implementation.

Communication between modules must occur only through defined service interfaces and protocol messages.

This ensures features such as clipboard sync, file transfer, webcam mode, AI automation, Wear OS support, and additional desktop platforms can be added without refactoring the core architecture.
