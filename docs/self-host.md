# Host Airhandup yourself

[Home](../README.en.md) · [简体中文](self-host.zh-CN.md) · [Build prerequisites](building.md)

Use the same relay on both clients. Manual connections with control and pairing codes only require a relay. Sign-in, synchronized devices and same-account access also require an account API shared by both clients.

These instructions target a fresh Debian 12 server. Run the server commands as root from the repository root after cloning. For existing deployments, read the backup section first.

- Install Git, Docker Engine and Compose v2. Point `relay.example.com` at the server and allow inbound **UDP 4433** in both host and cloud firewalls.
- For accounts, point `account.example.com` at the host and allow inbound **TCP 80 and 443**. Keep TCP 8795 private. Use systemd, Caddy and Python 3.11. Keep clocks synchronized.
- Substitute your own names throughout. Both records can point to one IP.

## 1. Build the relay

```sh
git clone https://github.com/leigedi1/airhandup.git
cd airhandup
git rev-parse HEAD
docker compose version
install -d -m 700 data
docker compose -f docker-compose.yml -f deploy/compose.source.yaml config --quiet
docker compose -f docker-compose.yml -f deploy/compose.source.yaml build airhand
docker compose -f docker-compose.yml -f deploy/compose.source.yaml up -d --no-build airhand
docker compose -f docker-compose.yml -f deploy/compose.source.yaml ps
docker compose -f docker-compose.yml -f deploy/compose.source.yaml logs airhand | grep 'Certificate SHA-256 fingerprint'
```

Record the commit and SHA-256 fingerprint. The second Compose file selects a local image built from this checkout. Use both `-f` arguments for subsequent commands. Preserve the entire `data/` directory, including `cert.pem`, `key.pem` and `airhand.db`. Replacing the certificate changes its fingerprint. Losing the database can invalidate saved control codes. See [relay parameters and optional browser console](deploy.md).

## 2. Install the account service

```sh
apt-get update
apt-get install -y python3 python3-venv caddy curl
install -d -m 755 /opt/airhandup/account
install -m 644 account-server/server.py account-server/security.py account-server/requirements.txt /opt/airhandup/account/
python3 -m venv /opt/airhandup/account/.venv
/opt/airhandup/account/.venv/bin/python -m pip install -r /opt/airhandup/account/requirements.txt
install -d -m 700 /etc/airhandup
test -e /etc/airhandup/account.env || install -m 600 deploy/account.env.example /etc/airhandup/account.env
install -m 644 deploy/airhandup-account.service /etc/systemd/system/
systemctl daemon-reload
systemctl enable --now airhandup-account
curl -fsS http://127.0.0.1:8795/health
```

Check for `"ok": true`. The service uses a dynamic systemd user and stores SQLite state at `/var/lib/airhandup-account/account.db`. For startup errors, run `journalctl -u airhandup-account -n 50 --no-pager`.

For optional email codes, edit `/etc/airhandup/account.env`. Set `SMTP_HOST`, `SMTP_PORT`, `SMTP_FROM`, `SMTP_USER` and `SMTP_PASS` using your mail provider's settings. Set `SMTP_SSL=1` for implicit TLS or `SMTP_SSL=0` for STARTTLS. Restart with `systemctl restart airhandup-account`. The health response reports configuration only. Verify delivery with a test mailbox.

Merge the following site into `/etc/caddy/Caddyfile`, replacing the example hostname. Preserve other sites, request paths and signature headers. Only the local proxy should reach the API.

```caddyfile
account.example.com {
    reverse_proxy 127.0.0.1:8795
}
```

```sh
caddy validate --config /etc/caddy/Caddyfile
systemctl enable --now caddy
systemctl reload caddy
curl -fsS https://account.example.com/health
```

If local health succeeds but HTTPS fails, check DNS, certificates, firewall rules and proxy logs.

## 3. Build clients

Set up the [toolchain](building.md) on your build machine. Android also accepts a root `.env` based on [.env.example](../.env.example). For Windows, set these process variables in the same PowerShell session as the build.

```powershell
$env:AIRHAND_SERVER = "relay.example.com:4433"
$env:AIRHAND_SERVER_FP = "<64 hex digits from the relay log>"
$env:AIRHAND_ACCOUNT_URL = "https://account.example.com"
$env:AIRHAND_UPDATE_REPO = "your-org/your-repo"
```

Use the HTTPS origin without `/api`. For relay-only operation omit the account URL and remove stale overrides. Replace `your-org/your-repo` with your own GitHub update repository for independent distributions. Windows and Android otherwise check Airhandup releases, which may replace your custom defaults.

Run the commands for your platform from the repository root.

```powershell
# Windows
Push-Location client
npm ci
npm run tauri build
Pop-Location

# Android debug build
Push-Location android
.\gradlew.bat assembleDebug
Pop-Location
```

Use your own release signing keys. Client builds expose their configured endpoints and public fingerprints. Keep credentials, databases and private keys out of Git and client configuration.

## 4. Verify and maintain

- Verify fingerprints on both clients. Test first-time pairing across accounts. If it times out, check UDP 4433. A TCP probe cannot test QUIC.
- Sign in with a test account on both devices. Check presence and remote access. If authorization fails, compare relay and API settings, clocks and forwarded headers.
- Test restarts before going live. Verify the fingerprint, saved codes and device list.
- Before upgrading, schedule downtime and record the source revision and image ID. Stop affected services and back up `data/`, the actual contents of `/var/lib/airhandup-account/`, `/etc/airhandup/` and the Caddy configuration outside the repository. The dynamic user's state directory may be a symlink. Verify the backup includes SQLite files and private keys.
- Rebuild the relay with the two Compose files. Update both Python modules and dependencies while preserving state and configuration. Reload systemd if the unit changed, restart the service and repeat verification. For rollback, stop services, save current data separately, restore matching code, image, state and permissions, then restart and verify. Restoring an older database loses subsequent changes.
