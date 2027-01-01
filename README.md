# SamVault 3.0.0

**SamVault** is an offline-first Android password manager prototype built in Java. This repository contains the Android Studio source project.

> [!WARNING]
> **Personal test release — not production-ready.** SamVault has not undergone an independent security audit or broad device compatibility review. Do not use it to store real, critical credentials. Test only with dummy accounts and disposable backup files until the project has been independently reviewed.

## Project status

- Version: 3.0.0
- Platform: Android 11 (API 30) and newer
- Language: Java
- Minimum SDK: 30
- Compile / target SDK: 36
- Application ID: `in.samvault.personal.next`
- Developer / maintainer: Sandeep Kumar

This source archive is a personal test release. No production APK or release signing key is included.

## Features in this version

- Local vault protected by a six-digit PIN.
- Optional strong-biometric unlock through Android BiometricPrompt and Android Keystore.
- AES-256-GCM authenticated encryption for vault envelopes.
- PBKDF2-HMAC-SHA-256 key derivation (600,000 iterations in the current source).
- Android Keystore-backed device encryption.
- Encrypted backup export and restore with a separate backup passphrase.
- Password generator, favorites, folders, themes and local password-health checks.
- Auto-lock and timed password reveal settings.
- Optional custom account icons stored within the encrypted vault.

SamVault has no app server account, analytics SDK or advertising SDK, and its Android manifest does not request the INTERNET permission. When a user chooses a document provider for backup export or restore, that provider's own storage and privacy terms apply.

## Security notes and limitations

A six-digit PIN is convenient but has a small search space. PBKDF2 makes each guess more expensive, and local Android Keystore protections add another layer, but these mechanisms do not make a short PIN equivalent to a long, high-entropy passphrase. A compromised or rooted device can change the threat model.

Other important limitations:

- There is no PIN reset or developer-side vault recovery.
- Losing the device, app data, PIN or backup passphrase may make the vault unrecoverable.
- Exported backups are separate snapshots. Keep the backup passphrase separate from the backup file.
- The current source and checks are not a substitute for independent cryptographic review, penetration testing or real-device testing.
- Do not infer production security from the use of AES-GCM, PBKDF2 or Android Keystore alone.

**Use dummy data only.** Before any wider release, the maintainer must arrange independent review and test vault creation, unlock throttling, biometric enrolment and invalidation, interrupted writes, backup restore, upgrade paths and supported Android devices.

## Build on Windows

1. Install Android Studio and a JDK 17 or newer.
2. In Android Studio's SDK Manager, install Android SDK Platform 36 and compatible Build-Tools.
3. Open the repository root folder (the folder containing `settings.gradle`).
4. Allow Gradle sync to finish. The project uses Android Gradle Plugin 8.11.1 and the Gradle 8.13 wrapper.
5. In PowerShell, run:

```powershell
.\gradlew.bat :app:assembleDebug :app:lintDebug
```

The debug APK, if the build succeeds, is generated under:

```
app/build/outputs/apk/debug/
```

Alternatively, select the `app` run configuration in Android Studio and use an Android 11+ emulator or a spare test device.

The debug build is for development only. Do not distribute it as a production release. Create and protect your own release keystore if you later prepare a signed release; never commit that keystore or its passwords.

## Source layout

| Path | Purpose |
| --- | --- |
| `app/src/main/java/in/samvault/personal/` | Android application source |
| `app/src/main/res/` | Android resources, themes and service-mark illustrations |
| `checks/` | Standalone / host-side check source files |
| `PRIVACY.md` | Privacy and data-use policy |
| `SECURITY.md` | Security reporting guidance |
| `CONTRIBUTING.md` | Contribution guidance |
| `THIRD_PARTY_NOTICES.md` | Third-party artwork and trademark notes |

The check classes are not currently wired into a Gradle test task. The maintainer has independently run `VaultCryptoCheck` with a local JDK; this does not validate the complete Android application. See the checks directory and project issues for testing work.

## Privacy

Read [PRIVACY.md](PRIVACY.md). The app is designed to keep vault data on the device. The maintainer cannot access, reset or recover a user's local vault.

## Reporting issues

- For ordinary bugs and feature requests, use [GitHub Issues](https://github.com/Creatorworld916/samvault-android/issues).
- For security concerns, read [SECURITY.md](SECURITY.md) first. Do not publish exploit details or personal vault data in a public issue.

## License

Original SamVault source code is made available under the Apache License 2.0; see [LICENSE](LICENSE). The bundled third-party service-mark illustrations are excluded from that grant and are subject to the notes in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). No trademark rights are granted.

## Acknowledgements

Some service-mark artwork is based on Simple Icons. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) and the upstream project's disclaimer for the important distinction between the Simple Icons project's license and the rights applicable to individual marks.
