# SamVault privacy and data use policy

**App:** SamVault 3.0.0  
**Developer:** Sandeep Kumar  
**Policy date:** 1 January 2027  
**Privacy contact:** GitHub profile: https://github.com/Creatorworld916

## Summary

SamVault is designed as an offline Android application. The current source manifest does not request the Android INTERNET permission and the project does not include an app server account, advertising SDK or analytics SDK. The developer does not receive the contents of a user's vault through the app.

This policy describes the current source version. Re-check the policy whenever the app's behavior, permissions, dependencies or distribution method changes.

## Information stored on your device

SamVault stores the account names, usernames or email addresses, passwords, websites, notes and optional logos you add. It also saves folders, favorites and the date a password was recorded in the app. Password-health checks run locally. The app stores a protected vault key and information used to delay repeated unlock attempts. Theme, auto-lock and password-reveal preferences are stored locally.

If fingerprint unlock is enabled, Android verifies a strong biometric and authorizes a cryptographic operation. SamVault does not receive or store fingerprint images or biometric templates.

Built-in service logos are matched on the device. When you choose a custom image, the app uses the Android file picker and stores a resized copy inside the encrypted vault.

## Backups and sharing

SamVault can create an encrypted backup when you explicitly request one. A separate backup passphrase protects that file. The app uses Android's document picker to write to a location you choose. If you choose a cloud provider or share the exported file, that provider or recipient receives the encrypted file; their own terms and policies apply.

## Security, retention and deletion

SamVault encrypts vault files on the device and uses Android Keystore. The app locks when you leave it or after inactivity. Entries stay on the device until you delete them, clear app data or uninstall SamVault. Each exported backup is a separate snapshot. Delete old backup files through the storage provider where you saved them.

The developer cannot reset your PIN, recover a missing backup passphrase or delete files on your behalf. Losing the device, app data, PIN or backup passphrase may make the vault unrecoverable.

## Contact and privacy requests

For general privacy questions about this source project, use the maintainer's GitHub profile: https://github.com/Creatorworld916. Do not include passwords, vault exports, personal credentials or other sensitive information in public issues.

## Important status notice

SamVault 3.0.0 is a personal test release and has not undergone an independent security audit or broad device compatibility review. Do not use it to store real, critical credentials. This policy is not a security certification or a guarantee against data loss.
