//! Dedicated, opt-in file sessions. Never expose the account token or
//! a remote desktop pairing credential to the other application.
mod companion;
use airhand_link::direct::localsendup::{Hub, Offer, forward};
use anyhow::{Context, Result, ensure};
pub use companion::{launch, start};
use serde_json::{Value, json};
use std::{
    collections::HashMap,
    sync::{Arc, LazyLock, Mutex},
    time::{Duration, Instant},
};
use tokio::{
    net::TcpListener,
    task::JoinSet,
    time::{sleep, timeout},
};

#[derive(Clone, PartialEq)]
struct Local {
    name: String,
    fingerprint: String,
    port: u16,
    pid: u32,
}

#[derive(Default)]
struct State {
    last: Option<Instant>,
    account: u64,
    username: String,
    intent: Option<String>,
    local: Option<Local>,
    generation: u64,
    offer: Option<Offer>,
    peers: Vec<Offer>,
    rows: Vec<Value>,
    failed: bool,
    relay_failed: bool,
    verified: Option<Instant>,
}
impl State {
    fn stop(&mut self) {
        self.generation += 1;
        self.local = None;
        self.offer = None;
        self.peers.clear();
        self.rows.clear();
        self.failed = false;
        self.relay_failed = false;
    }
    fn logout(&mut self) {
        self.stop();
        self.verified = None;
        self.account = 0;
        self.username.clear();
    }
    fn summary(&self) -> Option<&'static str> {
        self.local.as_ref()?;
        Some(if self.failed || self.relay_failed {
            "retrying"
        } else if self.rows.iter().any(|r| r["state"] == "direct") {
            "direct"
        } else if self.rows.iter().any(|r| r["state"] == "punching") {
            "punching"
        } else if !self.rows.is_empty() {
            "failed"
        } else if self.offer.is_none() {
            "connecting"
        } else {
            "online"
        })
    }
    fn live(&self) -> bool {
        self.last
            .is_some_and(|t| t.elapsed() < Duration::from_secs(9))
    }
}
static WAKE: tokio::sync::Notify = tokio::sync::Notify::const_new();
static STATE: LazyLock<Mutex<State>> = LazyLock::new(Default::default);

// Called only from the main webview, which already owns the signed account API.
pub fn poll(report: Value) -> Value {
    let mut s = STATE.lock().unwrap();
    if !s.live() {
        if s.local.is_some() || s.account != 0 {
            s.logout();
        }
        s.intent = None;
        return Value::Null;
    }
    if report["logout"] == true {
        if s.account != 0 || s.local.is_some() {
            s.logout();
        }
        return Value::Null;
    }
    if report["generation"].as_u64() == Some(s.generation) {
        if report["error"] == true {
            // A single lost heartbeat must not tear down an active stream.
            s.failed = true;
        } else if let (Some(id), Some(name)) =
            (report["account"].as_u64(), report["username"].as_str())
        {
            if s.account != 0 && id != s.account {
                s.logout();
                return Value::Null;
            }
            if id == 0 || name.is_empty() || name.len() > 128 {
                return Value::Null;
            }
            s.account = id;
            s.username = name.into();
            s.verified = Some(Instant::now());
            s.failed = false;
            let mut seen = std::collections::HashSet::new();
            s.peers = serde_json::from_value::<Vec<Offer>>(report["peers"].clone())
                .unwrap_or_default()
                .into_iter()
                .filter(|peer| {
                    peer.valid()
                        && seen.insert(peer.cert)
                        && s.local
                            .as_ref()
                            .is_some_and(|l| l.fingerprint != peer.fingerprint)
                })
                .take(16)
                .collect();
        }
    }
    if !report.as_object().is_some_and(|o| o.is_empty()) {
        return Value::Null;
    }
    json!({"generation":s.generation,"intent":s.intent.take(),"offer":s.offer,
        "active":s.local.is_some(), "status":s.summary()})
}

pub fn active() -> bool {
    let s = STATE.lock().unwrap();
    s.live() && s.local.is_some()
}

fn request(req: Value, pid: u32) -> Result<Value> {
    let mut s = STATE.lock().unwrap();
    if !s.live() {
        s.logout();
    }
    match req["action"].as_str().unwrap_or("") {
        "login" | "register" => {
            if s.local.is_some() {
                s.stop();
            }
            s.intent = req["action"].as_str().map(String::from);
        }
        "disconnect" => {
            s.intent = None;
            s.logout();
            s.last = None;
        }
        "stop" => {
            s.stop();
            s.intent = None;
        }
        "status" => {
            if s.local.is_some() {
                s.stop();
            }
        }
        "online" if s.account != 0 && req["account"].as_u64() == Some(s.account) => {
            let port = u16::try_from(req["port"].as_u64().context("port")?)?;
            let name = req["name"].as_str().context("alias")?.trim().to_owned();
            let fp = req["fingerprint"]
                .as_str()
                .context("identity")?
                .to_ascii_uppercase();
            ensure!(
                port >= 1024
                    && !name.is_empty()
                    && name.chars().count() <= 64
                    && !name.chars().any(char::is_control)
                    && fp.len() == 64
                    && fp.bytes().all(|x| x.is_ascii_hexdigit())
            );
            let local = Local {
                name,
                fingerprint: fp,
                port,
                pid,
            };
            if s.local.as_ref() != Some(&local) {
                s.stop();
                s.local = Some(local);
            }
        }
        "online" => s.stop(),
        _ => anyhow::bail!("unknown request"),
    }
    if req["action"] != "disconnect" {
        s.last = Some(Instant::now());
    }
    WAKE.notify_one();
    let status = if s.failed || s.relay_failed {
        "error"
    } else if s.account == 0 {
        "login"
    } else if s.local.is_some() {
        "online"
    } else {
        "ready"
    };
    Ok(json!({"v":1,"account":s.account,"username":s.username,"status":status,"peers":s.rows}))
}

struct Tunnel {
    connection: quinn::Connection,
    port: u16,
    task: tokio::task::JoinHandle<()>,
}
impl Drop for Tunnel {
    fn drop(&mut self) {
        self.connection.close(0u32.into(), b"offline");
        self.task.abort();
    }
}

async fn run(generation: u64, local: Local) -> Result<()> {
    let mut config = crate::config::watch_link();
    let cfg = config.borrow_and_update().clone();
    let hub = Arc::new(
        timeout(
            Duration::from_secs(12),
            Hub::open(&cfg, local.name, local.fingerprint, local.port),
        )
        .await??,
    );
    let (tx, mut rx) = tokio::sync::mpsc::channel(16);
    let mut jobs = JoinSet::new();
    let incoming = hub.clone();
    let sink = tx.clone();
    jobs.spawn(async move {
        loop {
            match incoming.accept().await {
                Ok(conn) => {
                    if sink.send(conn).await.is_err() {
                        break;
                    }
                }
                Err(_) => sleep(Duration::from_millis(100)).await,
            }
        }
    });
    let mut attempts = HashMap::<[u8; 32], Instant>::new();
    let mut links = HashMap::<[u8; 32], Tunnel>::new();
    let mut idle_since = Instant::now();
    loop {
        let peers = {
            let mut s = STATE.lock().unwrap();
            if s.generation != generation || !s.live() || config.has_changed().unwrap_or(true) {
                return Ok(());
            }
            if s.verified
                .is_none_or(|t| t.elapsed() > Duration::from_secs(23))
            {
                s.verified = None;
                s.failed = true;
                return Ok(());
            }
            s.relay_failed = false;
            s.offer.get_or_insert_with(|| hub.offer.clone());
            s.peers.clone()
        };
        if !links.is_empty() {
            idle_since = Instant::now();
        }
        if idle_since.elapsed() > Duration::from_secs(55) {
            return Ok(());
        }
        let valid = |key: &[u8; 32]| peers.iter().any(|p| p.cert == *key);
        attempts.retain(|k, _| valid(k));
        links.retain(|k, v| {
            valid(k) && v.connection.close_reason().is_none() && !v.task.is_finished()
        });
        while let Ok(conn) = rx.try_recv() {
            let Some(key) = Hub::identity(&conn) else {
                continue;
            };
            if !valid(&key) || links.contains_key(&key) || key == hub.offer.cert {
                conn.close(0u32.into(), b"not paired");
                continue;
            }
            let listener = TcpListener::bind("127.0.0.1:0").await?;
            let port = listener.local_addr()?.port();
            let c = conn.clone();
            let target = hub.port();
            let pid = local.pid;
            let task = tokio::spawn(async move {
                let _ = forward(c, listener, target, move |tcp| {
                    companion::owns_socket(tcp, pid)
                })
                .await;
            });
            links.insert(
                key,
                Tunnel {
                    connection: conn,
                    port,
                    task,
                },
            );
        }
        let mut rows = Vec::new();
        for p in peers {
            let mut port = 0;
            let state = if let Some(link) = links.get(&p.cert) {
                port = link.port;
                "direct"
            } else {
                let elapsed = attempts.get(&p.cert).map(Instant::elapsed);
                if elapsed.is_none_or(|d| d >= Duration::from_secs(8)) {
                    attempts.insert(p.cert, Instant::now());
                    let h = hub.clone();
                    let out = tx.clone();
                    let offer = p.clone();
                    jobs.spawn(async move {
                        if let Ok(conn) = h.punch(offer).await {
                            let _ = out.send(conn).await;
                        }
                    });
                    "punching"
                } else if elapsed.unwrap() >= Duration::from_secs(4) {
                    "failed"
                } else {
                    "punching"
                }
            };
            rows.push(json!({"name":p.name,"fingerprint":p.fingerprint,"port":port,"state":state}));
        }
        {
            let mut s = STATE.lock().unwrap();
            if s.generation != generation {
                return Ok(());
            }
            s.rows = rows;
        }
        while jobs.try_join_next().is_some() {}
        sleep(Duration::from_millis(250)).await;
    }
}

async fn supervise(app: tauri::AppHandle) {
    use tauri::Emitter;
    loop {
        // No timer or network work at all before the first companion request.
        let waiting = STATE.lock().unwrap().last.is_none();
        if waiting {
            WAKE.notified().await;
        } else {
            let _ = timeout(Duration::from_secs(2), WAKE.notified()).await;
        }
        let (generation, local) = {
            let mut s = STATE.lock().unwrap();
            if !s.live() {
                s.last = None;
                s.intent = None;
                if s.local.is_some() || s.account != 0 {
                    s.logout();
                }
                drop(s);
                // A crashed companion cannot send a final stop message.
                let _ = app.emit_to(crate::CONSOLE, "localsendup-tick", ());
                continue;
            }
            if s.verified
                .is_some_and(|t| t.elapsed() > Duration::from_secs(23))
            {
                s.verified = None;
                s.failed = true;
                s.peers.clear();
                s.rows.clear();
            }
            (
                s.generation,
                s.local.clone().filter(|_| s.verified.is_some()),
            )
        };
        if let Some(local) = local {
            let failed = run(generation, local).await.is_err();
            {
                let mut s = STATE.lock().unwrap();
                if s.generation == generation {
                    s.rows.clear();
                    s.peers.clear();
                    s.offer = None;
                    s.generation += 1;
                    s.relay_failed = failed;
                }
            }
            if failed {
                sleep(Duration::from_secs(4)).await;
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn feedback_keeps_per_peer_failures_and_prefers_a_working_link() {
        let mut s = State::default();
        assert_eq!(s.summary(), None);
        s.local = Some(Local {
            name: "PC".into(),
            fingerprint: "A".repeat(64),
            port: 53317,
            pid: 1,
        });
        s.rows.push(json!({"state":"failed"}));
        assert_eq!(s.summary(), Some("failed"));
        s.rows.push(json!({"state":"punching"}));
        assert_eq!(s.summary(), Some("punching"));
        s.rows.push(json!({"state":"direct"}));
        assert_eq!(s.summary(), Some("direct"));
        s.stop();
        assert_eq!(s.summary(), None);
        assert!(s.rows.is_empty());
    }

    #[test]
    fn login_stop_replacement_and_late_replies() {
        let request = |v| super::request(v, 42);
        let start = request(json!({"action":"login"})).unwrap();
        assert_eq!(start["status"], "login");
        let work = poll(json!({}));
        assert_eq!(work["intent"], "login");
        let report =
            json!({"generation":work["generation"],"account":17,"username":"one","peers":[]});
        poll(report.clone());
        let online = json!({"action":"online","port":53317,"name":"PC","fingerprint":"A".repeat(64),"account":17});
        assert_eq!(request(online.clone()).unwrap()["status"], "online");
        assert_eq!(
            request(json!({"action":"status"})).unwrap()["status"],
            "ready"
        );
        assert_eq!(poll(json!({}))["active"], false);
        request(online.clone()).unwrap();
        let current = poll(json!({}));
        assert!(active());
        assert_eq!(current["status"], "connecting");
        assert!(request(json!({"action":"online","port":80,"name":"PC","fingerprint":"A".repeat(64),"account":17})).is_err());
        poll(json!({"generation":current["generation"],"error":true}));
        assert_eq!(request(online.clone()).unwrap()["status"], "error");
        assert!(active());
        poll(json!({"generation":current["generation"],"account":17,"username":"one","peers":[]}));
        assert_eq!(request(online.clone()).unwrap()["status"], "online");
        STATE.lock().unwrap().last = Some(Instant::now() - Duration::from_secs(10));
        assert!(!active());
        assert!(poll(json!({})).is_null());
        let start = request(json!({"action":"register"})).unwrap();
        assert_eq!(start["account"], 0);
        let after = poll(json!({}));
        assert_eq!(after["intent"], "register");
        poll(json!({"generation":current["generation"],"account":17,"username":"one","peers":[]}));
        assert_eq!(request(json!({"action":"status"})).unwrap()["account"], 0);
        poll(json!({"generation":after["generation"],"account":17,"username":"one","peers":[]}));
        request(online.clone()).unwrap();
        let current = poll(json!({}));
        poll(json!({"generation":current["generation"],"account":18,"username":"two","peers":[]}));
        assert_eq!(request(online).unwrap()["status"], "login");
        request(json!({"action":"disconnect"})).unwrap();
        assert!(poll(report).is_null());
    }
}
