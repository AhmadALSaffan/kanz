# Running the Kanz server

Needs Docker and a JDK. On Windows, run the scripts in Git Bash.

```sh
sh infra/scripts/up.sh                               # build and start
docker compose -f infra/docker-compose.yml logs -f server
docker compose -f infra/docker-compose.yml stop      # stop, keeps the data
```

- Server: `http://localhost:8080/health`. The Android emulator reaches it at `http://10.0.2.2:8080`.
  A real phone with USB or wireless debugging needs `adb reverse tcp:8080 tcp:8080` once per connection; then the debug app finds the server.
- Inbox with every email code: `http://localhost:8025`, only on this computer.
- New accounts: set `SIGN_UP_OPEN=true` in `infra/.env` and run `up.sh` again.

## Showing it to others

[Tailscale Funnel](https://tailscale.com/kb/1223/funnel) gives Ktor a public HTTPS address. Funnel allows ports 443, 8443 and 10000.
Port 8443 leaves anything already on 443 alone.

```sh
tailscale funnel --bg --https=8443 8080      # on
tailscale funnel --https=8443 off            # off, whenever nobody needs it
```

The address is `https://<computer>.<tailnet>.ts.net:8443`. Build the app with it: `./gradlew :app:androidApp:assembleRelease -Pkanz.url=https://...:8443`.

**Never send port 8025 (Mailpit) or the database through Funnel.** Mailpit shows every sign in code. The database has no port outside Docker at all.

## Backup

```sh
sh infra/scripts/backup.sh
sh infra/scripts/restore.sh backups/kanz-<date>.dump
```

## What protects this computer

Containers run without root, without extra permissions, on a read-only filesystem, with memory, CPU and process limits, no Docker socket and no personal folders.
The database and Mailpit's mail port sit on networks with no way out. The running server knows only the limited database user, which cannot change or delete ledger entries.
