<p align="center"><img src="assets/icon.svg" width="84" alt="Airhandup"></p>

<h1 align="center">Airhandup</h1>

<p align="center">Access a remote desktop from a phone or computer. Host your own relay and account service.</p>

<p align="center">
  <a href="https://github.com/leigedi1/airhandup/releases"><b>Downloads</b></a> ·
  <a href="docs/self-host.md"><b>Self-hosting</b></a> ·
  <a href="docs/building.md">Build from source</a> ·
  <a href="README.md">简体中文</a>
</p>

## Connect to a computer

1. Install Airhandup on the Windows host and check that it appears online.
2. Sign in on both devices with the same account and select the computer. When connecting across accounts for the first time, enter the host's control code and confirm with its pairing code.
3. Choose remote desktop or view-only mode. Disconnect temporary sessions on the host when done.

| Platform | File to look for in [Releases](https://github.com/leigedi1/airhandup/releases) |
| --- | --- |
| Windows 10 / 11 x64 | `_windows-x64-setup.exe` |
| Android phones and tablets | `_android.apk` |

Windows and Android ship independently. A release tag can differ from the version shown in the app. Look for the newest stable release containing your platform's file.

## Features

- Sync device names, online status and desktop previews. Switch between tabs in a separate remote window or connect in the main Windows window.
- Use touch or mouse control on Android. Customize floating mouse buttons and keyboard shortcuts, or start a pinned app from the device page.
- Access the terminal, privacy mode, scheduled shutdown and extended displays on supported hosts. Some features require a system service or display driver.
- Connect over QUIC with P2P and relay support. Hardware codec availability varies by device.
- Use the remote clipboard, or install a compatible [localsendup companion](docs/localsendup.zh-CN.md) for direct Windows file transfers.

## Run your own services

The [deployment guide](docs/self-host.md) covers the relay, account API, HTTPS, client settings, verification and backups. For manual connections using control and pairing codes, start with the relay alone.

| Component | Endpoint | Purpose |
| --- | --- | --- |
| [Rust relay](server/) | UDP 4433 | Connections, peer discovery and relayed desktop traffic |
| [Python account API](account-server/) | Loopback TCP 8795 behind HTTPS 443 | Accounts, device sync and same-account authorization |
| [Web console](web/) | Optional | [Browser access](docs/deploy.md) |

From the repository root on a Linux host with Docker Compose, build and start the relay from this source tree.

```sh
docker compose -f docker-compose.yml -f deploy/compose.source.yaml build airhand
docker compose -f docker-compose.yml -f deploy/compose.source.yaml up -d --no-build airhand
docker compose -f docker-compose.yml -f deploy/compose.source.yaml logs airhand | grep fingerprint
```

Keep `data/` and verify the certificate fingerprint on both clients. Set `AIRHAND_ACCOUNT_URL` when building clients for a private account service. See the [client template](.env.example) and [account template](deploy/account.env.example).

## Source and documentation

[Desktop](client/) · [Android](android/) · [Rust libraries](crates/) · [iOS](ios/) · [Web](web/) · [Deployment templates](deploy/)

[Build](docs/building.md) · [Architecture](docs/architecture.md) · [Usage](docs/usage.md) · [Android guide](docs/android.md) · [Security](docs/security.md) · [Limitations](docs/limitations.md)

Redact control and pairing codes, email addresses, tokens and private endpoints from reports. Keep local settings, databases, private keys and signing files out of Git.

Based on [sqlpxc/airhand](https://github.com/sqlpxc/airhand). Thanks to its authors and contributors. Released under the [MIT License](LICENSE). Third-party components retain their own licenses.
