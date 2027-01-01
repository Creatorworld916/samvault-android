# Contributing to SamVault

Thanks for considering a contribution. SamVault is currently a personal test release; the first priority is correctness, privacy and security rather than adding features quickly.

## Before contributing

- Read [README.md](README.md), [PRIVACY.md](PRIVACY.md) and [SECURITY.md](SECURITY.md).
- Use dummy accounts and disposable test backups only.
- Never include real credentials, vault files, backup passphrases, signing keys, tokens or personal data in issues, commits or pull requests.
- For significant changes, open an issue first to discuss the approach.

## Pull requests

1. Keep changes focused and explain the problem they solve.
2. Include tests or reproducible manual test steps.
3. Update documentation when behavior, permissions, data handling or security assumptions change.
4. Do not add analytics, advertising, network access or third-party SDKs without a documented discussion and explicit maintainer review.
5. Do not claim a security improvement without explaining the threat model and evidence.
6. Do not change vault formats or key derivation behavior without migration tests and backward-compatibility analysis.

## Development checks

Open the project root in Android Studio and run:

```powershell
.\gradlew.bat :app:assembleDebug :app:lintDebug
```

The files in `checks/` are standalone host-side checks and are not yet wired into a Gradle test task. Explain which checks you ran and which devices / Android versions you tested.

## Review

All contributions require maintainer review. A pull request may be declined if it increases risk, lacks tests, changes security-sensitive behavior without sufficient evidence, or is outside the project's current scope.
