# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project

RemoteAudioSync — an Android + Desktop companion app that syncs audio *control* (media, calls, battery, notifications) over local Wi-Fi via an encrypted WebSocket, with a BLE fallback. Local-first, no cloud. Target end-to-end control latency < 100 ms.

The authoritative spec is `ARCHITECTURE.md` (v2.2, "PRD"). It is the source of truth for the protocol, state machines, and locked MVP decisions — read it before changing protocol, transport, crypto, or role logic. The locked decisions there and in project memory are **not open for redesign** unless the user explicitly reopens them.

## Build & Test

Multi-module Gradle build (Kotlin DSL). Uses the version catalog at `gradle/libs.versions.toml`; Java/JVM target 17; `minSdk` 26 / `compile`&`targetSdk` 34.

> Note: `gradle/wrapper/gradle-wrapper.properties` pins Gradle 8.7, but the `gradlew`/`gradlew.bat` scripts and `gradle-wrapper.jar` are not committed. Either generate the wrapper (`gradle wrapper`) or invoke a locally installed `gradle`. Commands below use `./gradlew`; substitute `gradle` if the wrapper is absent.

```bash
# Build everything
./gradlew build

# Build/test a single module (path = Gradle project path, ':' separated)
./gradlew :protocol:build
./gradlew :shared:crypto:test

# Run all unit tests
./gradlew test

# Run one test class / one test method (JVM modules use JUnit4 + MockK + Turbine)
./gradlew :shared:crypto:test --tests "com.remoteaudiosync.shared.crypto.*"
./gradlew :protocol:test  --tests "*PacketTest.someMethod"

# Assemble the Android app
./gradlew :android:app:assembleDebug

# Run the desktop app (JVM `application` plugin; main = com.remoteaudiosync.desktop.MainKt)
./gradlew :desktop:app:run
```

`install.ps1` is **unrelated to the app** — it installs the `codebase-memory-mcp` tooling binary. Do not treat it as a build/run script.

## Module Architecture

Three source roots, one shared protocol. Package root is `com.remoteaudiosync.*`. All modules are declared in `settings.gradle.kts`.

- **`:protocol`** — pure Kotlin, the wire contract. `PacketType` enum (24 types), one `@Serializable` payload data class per message under `message_definitions/`, supporting `enums/`, and `schemas/Packet.kt`. `Packet` carries a `JsonObject` payload (not a typed union) plus `version`, `id`, `timestamp`, `type`, `sender`, `receiver`, `signature`. **This module has no dependencies and everything depends on it — changing it ripples everywhere.**
- **`:shared:*`** — cross-platform JVM logic:
  - `constants` (`ProtocolConstants`: heartbeat 5s, reconnect 3s, ACK 800ms, retry 2×, artwork 256KB, port 8765),
  - `models` (`AppError` sealed hierarchy, `DeviceRole`, `TrustedDevice`, `PairingInfo`),
  - `protocol` (the platform-agnostic **service interfaces**: `CommunicationService`, `MediaService`, `CallService`, `BatteryService`, `SourceService`, `RoleService`, `ArtworkCacheService`, `BluetoothAudioDeviceService`),
  - `crypto` (`CryptoProvider` interface + `BouncyCastleCryptoProvider`; X25519 / AES-256-GCM / Ed25519 / HKDF-SHA256),
  - `transport` (transport-neutral abstraction: `Transport`, `ControlChannel`, `TransportManager`, `PacketCodec`, `TransportType`/`Role`/`State`).
- **`:android:*`** — Hilt-based. `app` (Compose UI, `@HiltAndroidApp`), `core` (DI modules: `DispatcherModule`, `LoggerModule`, `CryptoModule`, `StorageModule`), `communication` (`WiFiTransport`/`BleTransport`/`UsbTransport` — the *only* place aware of a concrete transport mechanism), plus `media`, `calls`, `notifications`, `battery`, `pairing`, `encryption`, `storage`, `ui`, `services`, `utils`.
- **`:desktop:*`** — plain JVM (no Hilt; uses the `application` plugin for `app`). Mirrors the Android feature modules: `tray`, `communication`, `media`, `notifications`, `pairing`, `encryption`, `storage`, `ui`, `services`, `utils`.

### Layering rule (enforced conceptually — do not bypass)

`Presentation → ViewModels → Domain → Services → Communication → Transport → OS APIs`. No layer may reach past its neighbor. Concrete transports live only in `*/communication`; the rest of the app talks to `ControlChannel` / `TransportManager` over the transport-neutral `Transport` interface. Platform code implements the `:shared:protocol` service interfaces rather than depending on other platform modules.

## Protocol & Security Invariants (locked — enforce in code review)

- **Plaintext window:** only `PAIR_REQUEST`, `PAIR_RESPONSE`, `AUTH_REQUEST` may be sent unencrypted. Any plaintext after `AUTH_SUCCESS` must be rejected (`PlaintextAfterAuthError`).
- **Crypto:** X25519 key exchange, AES-256-GCM session encryption, Ed25519 signatures, 96-bit random nonce per packet, HKDF-SHA256 derivation. Session keys rotate on every app restart / reconnect after 30 min idle.
- **Artwork transport:** never embed art in `MEDIA_STATE`; it carries `artworkId` (SHA-256) + `artworkAvailable`. Receiver pulls via `ARTWORK_REQUEST`; sender replies `ARTWORK_RESPONSE` (base64, ≤ 256 KB, JPEG/WebP). Never resend unless requested.
- **ACK-required types** (retry ≤ 2×, 800 ms timeout): `MEDIA_COMMAND`, `CALL_COMMAND`, `SOURCE_CHANGE`, `ROLE_CHANGE_REQUEST`, `AUTH_REQUEST`, `PAIR_REQUEST`, `ARTWORK_REQUEST`. `MEDIA_STATE` is never auto-retried.
- **Audio-control separation:** Wi-Fi carries **control only, never audio**. Only the `ACTIVE_AUDIO_OWNER` holds the Bluetooth A2DP link; the `REMOTE_CONTROLLER` sends commands over the `CONTROL_CHANNEL` (Wi-Fi primary, BLE fallback). Source switching is a *hard* Bluetooth disconnect+reconnect (5–15 s), labeled "Switch Source" — never "Transfer Audio".
- **BLE scope:** discovery, pairing bootstrap, `WAKE_REQUEST`, `ROLE_STATE`, and five media commands (PLAY, PAUSE, NEXT, PREVIOUS, SET_VOLUME) only. `ROLE_CHANGE_REQUEST` is **not** allowed over BLE. Wi-Fi loss → `LIMITED_CONTROL_MODE`.
- **Source-switch conflict resolution:** higher `sourceEpoch` wins → higher `requestTimestamp` → lexicographically smaller device-id. Both peers store the new epoch and broadcast `ROLE_STATE`; stale packets are rejected.

## Milestones

Build order is locked (see `ARCHITECTURE.md` §27 and project memory). **Current status: Milestone 2 complete (2026-07-01); Milestone 3 — Encryption layer — requires explicit user approval before starting.** Do not jump ahead to later milestones (transport impls, media service, UI) without approval. This project has dedicated skills (`milestone-executor`, `protocol-design`, `crypto-review`, `networking-websocket`, `architecture-guardian`, etc.) — prefer them for milestone/protocol/crypto work.
