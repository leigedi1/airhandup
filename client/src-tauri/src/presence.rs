//! Publish readiness from the tray, including when the main WebView has been destroyed.
//! The ticket can only set a status. The account token and signing key never leave account storage.
use std::{sync::LazyLock, time::Duration};

use airhand_link::ServerState;
use serde::Deserialize;
use tokio::sync::watch;

use crate::status::{AppStatus, StatusHub};

#[derive(Deserialize, Clone, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
struct Publication {
    server: String,
    code: String,
    host_key: String,
    ticket: String,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Saved {
    service: String,
    host_presence: Publication,
}

#[derive(PartialEq, Eq)]
enum Account {
    Loading,
    Ready(Option<Publication>),
}

static ACCOUNT: LazyLock<watch::Sender<Account>> =
    LazyLock::new(|| watch::channel(Account::Loading).0);

fn parse(data: &str, base: &str) -> Option<Publication> {
    let saved: Saved = serde_json::from_str(data).ok()?;
    let p = saved.host_presence;
    (saved.service == base && p.ticket.len() == 36 && p.host_key.len() == 64).then_some(p)
}

fn base() -> &'static str {
    env!("AIRHAND_ACCOUNT_URL").trim_end_matches('/')
}

pub(crate) fn account_changed(data: &str) {
    let new = Account::Ready(parse(data, base()));
    ACCOUNT.send_if_modified(|current| {
        let changed = *current != new;
        *current = new;
        changed
    });
}

fn ready(p: &Publication, st: &AppStatus, server: &str) -> bool {
    st.service.is_none_or(|service| service.connected)
        && st.host.server == ServerState::Connected
        && st.host.host_key.as_ref() == Some(&p.host_key)
        && st.host.code.is_some_and(|c| format!("{c:06}") == p.code)
        && p.server == server
}

pub(crate) fn start(app: &tauri::AppHandle, hub: &StatusHub) {
    if cfg!(test) || !base().starts_with("https://") {
        return;
    }
    let Ok(path) = crate::user_file(app, "account.json") else {
        return;
    };
    let mut account = ACCOUNT.subscribe();
    let mut status = hub.subscribe();
    let mut link = crate::config::watch_link();
    tauri::async_runtime::spawn(async move {
        // Do not overwrite a login/logout that happened while reading the encrypted file.
        let disk = tokio::task::spawn_blocking(move || crate::wallpaper::read_account(&path))
            .await
            .ok()
            .and_then(Result::ok);
        let initial = disk.and_then(|data| parse(&data, base()));
        ACCOUNT.send_if_modified(|value| {
            if *value != Account::Loading {
                return false;
            }
            *value = Account::Ready(initial);
            true
        });
        let agent = ureq::Agent::config_builder()
            .https_only(true)
            .max_redirects(0)
            .timeout_global(Some(Duration::from_secs(5)))
            .build()
            .new_agent();
        let mut active: Option<String> = None;
        let mut heartbeat = false;
        let mut deadline = tokio::time::Instant::now();
        loop {
            let current = match &*account.borrow_and_update() {
                Account::Loading => None,
                Account::Ready(value) => value.clone(),
            };
            let next = {
                let st = status.borrow_and_update();
                let config = link.borrow_and_update();
                current
                    .filter(|p| ready(p, &st, &config.server))
                    .map(|p| p.ticket)
            };
            if next != active || heartbeat {
                let mut messages = Vec::new();
                if next != active {
                    if let Some(old) = active.take() {
                        messages.push((old, false));
                    }
                }
                if let Some(ticket) = &next {
                    messages.push((ticket.clone(), true));
                }
                active = next;
                deadline = tokio::time::Instant::now() + Duration::from_secs(12);
                let http = agent.clone();
                let _ = tokio::task::spawn_blocking(move || {
                    for (ticket, online) in messages {
                        let body = serde_json::json!({ "ticket": ticket, "online": online });
                        let _ = http
                            .post(format!("{}/api/devices/heartbeat", base()))
                            .header("Content-Type", "application/json")
                            .send(body.to_string().as_bytes());
                    }
                })
                .await;
            }
            heartbeat = tokio::select! {
                Ok(()) = account.changed() => false,
                Ok(()) = status.changed() => false,
                Ok(()) = link.changed() => false,
                () = tokio::time::sleep_until(deadline), if active.is_some() => true,
                else => return,
            };
        }
    });
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn publish_only_for_bound_service_and_connected_host() {
        let data = serde_json::json!({"service":"https://accounts", "hostPresence":{
            "server":"relay", "code":"123456", "hostKey":"a".repeat(64), "ticket":"a".repeat(36)
        }})
        .to_string();
        assert!(parse(&data, "https://other").is_none());
        assert!(parse("", "https://accounts").is_none());
        let p = parse(&data, "https://accounts").unwrap();
        let mut st = AppStatus::default();
        st.host.host_key = Some(p.host_key.clone());
        st.host.code = Some(123456);
        assert!(!ready(&p, &st, "relay"));
        st.host.server = ServerState::Connected;
        assert!(ready(&p, &st, "relay"));
        assert!(!ready(&p, &st, "other"));
        st.host.code = Some(123457);
        assert!(!ready(&p, &st, "relay"));
        st.host.code = Some(123456);
        st.host.host_key = None;
        assert!(!ready(&p, &st, "relay"));
    }
}
