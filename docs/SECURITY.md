# Security

Kanz is a concept app with simulated money. This page lists what was done, checked against OWASP MASVS (app) and OWASP ASVS Level 2 (server). It is a self-review, not an outside audit, and no system is completely secure.

Status: **done**, **partly**, **not done**, or **n/a** with the reason.

## App (MASVS)

| Area | Status | How |
|---|---|---|
| STORAGE: tokens and keys | done | Android Keystore and iOS Keychain (this device only). Never in plain preferences |
| STORAGE: cached bank data | done | Encrypted with a key from the same place. Deleted on sign out |
| STORAGE: backups | done | Backup is off on Android, and the data folder is excluded on iOS |
| CRYPTO | done | Only system cryptography: AES, HMAC, PBKDF2 for the PIN check, ECDSA P-256 for picture signatures |
| AUTH: PIN | done | Checked on the phone and again by the server for every payment. Both count wrong tries |
| AUTH: biometrics | done on Android, iOS not tried yet | The fingerprint or face unlocks a secret the server accepts. iOS has only been compiled so far |
| AUTH: lock | done | Locks after 2 minutes in the background |
| NETWORK | done | HTTPS only in release builds. A release build without an `https://` address fails. The certificate is not pinned because it renews by itself |
| PLATFORM: screenshots and app switcher | done | Card screens block screenshots on Android, with a switch. iOS has no such feature. Both hide the app in the switcher |
| PLATFORM: permissions | done | Camera and notifications, asked when needed. The picture chooser needs none |
| CODE | done | Release builds are shrunk, not debuggable, and never log requests |
| RESILIENCE: root and tamper detection | not done | Little value for simulated money, and it blocks honest people |

## Server (ASVS Level 2)

| Area | Status | How |
|---|---|---|
| Passwords | done | Argon2id, at least 10 characters, common passwords refused |
| Email codes | done | 6 random digits, 10 minutes, one use, 5 tries, stored hashed |
| Hiding who has an account | done | Same answers for known and unknown emails. People are found by Kanz ID only |
| Sessions | done | 15-minute access tokens. Refresh tokens work once, and reusing an old one ends the session |
| Guessing | done | Limits per address. The growing delay follows the guesser, so a stranger cannot lock somebody out |
| Second factor at sign in | not done | New phones are announced by email and in the app. Payments need the PIN |
| Access control | done | Every request checks ownership. One test calls every endpoint that takes an id as another customer |
| Input | done | Checked on the server, sizes limited, only parameterised queries |
| Money | done | Whole halalas, two-sided entries in one transaction, idempotency keys, row locks |
| Ledger | done | The server's database user cannot change or delete entries, transactions or the audit log |
| Pictures | done | JPEG under 1 MB. Decoded and written again, which removes location and other hidden data. Signed, see below |
| Errors and logs | done | No stack traces in answers. Logs hold method, path and status only |
| Secrets | done | Random, made by `infra/scripts/setup.sh`, not in Git. CI scans for secrets |
| Dependencies | done | Dependabot, and an image scan in CI that fails on fixable high findings |
| Encryption at rest | partly | Depends on the disk encryption of the computer |
| Monitoring and alerts | not done | There is an audit log, but nobody is paged |

## Signed profile pictures

The server signs each picture with ECDSA (P-256, SHA-256). The signature covers the owner's id and the picture, and the private key never leaves the server.
The app gets the public key once after signing in, keeps it in the vault, and checks the signature before showing a picture.
A picture that was changed in the database, in the phone's cache or on the way is not shown, and neither is somebody else's.
It proves that the picture is the one Kanz stored. It does not prove who is in it.

## Hosting

- Tailscale Funnel exposes Ktor only. The database has no port, and Mailpit listens on this computer only.
- Containers run without root, without extra permissions, on a read-only filesystem, with limits, no Docker socket and no personal folders.
- Turn Funnel off when nobody needs it.

## Review of 30 December 2026

Tried against the running server: negative, zero, huge and fractional amounts, more than the balance, a repeated key with the same and with a changed payment, missing and wrong PIN, forged and edited tokens, SQL in search text, broken and oversized bodies, path tricks, forged address headers, junk files as pictures, and password guessing. All were refused.

Found and fixed:
- The sign-in delay was tied to the email, so anybody could lock an account. It now follows the guesser.
- After signing out, the next person on the same phone found the old PIN screen state. Every sign-in now starts with clean screens.
- The base image had known OpenSSL and BusyBox problems. The build now installs their fixes.
