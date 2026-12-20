# Built-in Vault X

New: `vaultx/` (module), `app/src/main/kotlin/com/srizwan/win11/VaultXLauncher.kt`, `LICENSE-VaultX`, `NOTICE-VaultX.md`.
Changed: `settings.gradle.kts`, `app/build.gradle.kts`, `.gitignore`, `.github/workflows/UltimateBuild.yml`, `.github/workflows/Build_withoutme.yml`,
`StartApps.kt`, `MainActivity.kt`, `TerminalShare.kt`, `Win11Shell.kt`. `App.kt` is not changed (Vault X starts lazily on first use).
Source of Vault X is fetched at build time from https://github.com/paradox1905006/Vault-X at the commit in `vaultx/UPSTREAM_VERSION` (same mechanism as OpenManager).
Details and open points: `vaultx/README.md`.
