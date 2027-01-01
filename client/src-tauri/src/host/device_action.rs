//! 控制端的单次设备操作。只调用固定的系统功能，不运行控制端提供的文本，不强制关闭应用。

use std::process::Stdio;
use std::sync::{Arc, Mutex};
use std::time::Duration;

use super::gate::DesktopGate;
use airhand_link::host::Gate;
use airhand_proto::handshake::{DeviceAction, PublicKey};
use airhand_proto::session::DeviceActionStatus;
use tokio::process::Command;
use tracing::warn;

/// 倒计时属于被控服务，手机断开不会中止。每台电脑只保留最后一次设置。
#[derive(Default)]
pub(super) struct ShutdownTimer(Mutex<Option<tokio::task::AbortHandle>>);

impl Drop for ShutdownTimer {
    fn drop(&mut self) {
        self.cancel();
    }
}

impl ShutdownTimer {
    fn schedule(
        self: &Arc<Self>,
        delay: Duration,
        fire: impl Future<Output = ()> + Send + 'static,
    ) {
        let timer = Arc::downgrade(self);
        let deadline = tokio::time::Instant::now() + delay;
        let mut pending = self.0.lock().unwrap();
        let task = tokio::spawn(async move {
            tokio::time::sleep_until(deadline).await;
            // 到期和取消/改期可能同时发生。只有仍持有当前计时器的任务可以提交关机。
            {
                let Some(timer) = timer.upgrade() else { return };
                let mut pending = timer.0.lock().unwrap();
                if pending.as_ref().map(|h| h.id()) != Some(tokio::task::id()) {
                    return;
                }
                pending.take();
            }
            fire.await;
        });
        if let Some(old) = pending.replace(task.abort_handle()) {
            old.abort();
        }
    }

    pub(super) fn cancel(&self) -> bool {
        if let Some(task) = self.0.lock().unwrap().take() {
            task.abort();
            true
        } else {
            false
        }
    }
}

fn timer_minutes(action: DeviceAction) -> Option<u16> {
    match action {
        DeviceAction::ScheduleShutdown(minutes) => Some(minutes.get()),
        DeviceAction::CancelShutdown => Some(0),
        _ => None,
    }
}

// 只核销当前握手对应的单次请求，不信任控制端自行填写的账户 ID。
fn consume_device_request(
    account: &str,
    host: &PublicKey,
    controller: &PublicKey,
    action: DeviceAction,
) -> bool {
    use airhand_link::secure::hex;
    let base = env!("AIRHAND_ACCOUNT_URL").trim_end_matches('/');
    if cfg!(test) || !base.starts_with("https://") {
        return false;
    }
    let scope = match action {
        DeviceAction::LockScreen => Some("lockScreen"),
        DeviceAction::Shutdown => Some("shutdown"),
        DeviceAction::Restart => Some("restart"),
        _ => None,
    };
    if let Some(scope) = scope {
        return airhand_link::secure::consume_access(base, account, host, controller, scope, false);
    }
    let mut payload = serde_json::json!({
        "accountId": account,
        "hostKey": hex(host),
        "controllerKey": hex(controller),
    });
    let route = if let Some(minutes) = timer_minutes(action) {
        payload["minutes"] = minutes.into();
        "timer"
    } else {
        let name = match action {
            DeviceAction::PrivacyOn => "privacyOn",
            DeviceAction::PrivacyOff => "privacyOff",
            DeviceAction::PrivacyStatus => "privacyStatus",
            _ => return false,
        };
        payload["action"] = name.into();
        "privacy"
    };
    let agent = ureq::Agent::config_builder()
        .https_only(true)
        .max_redirects(0)
        .timeout_global(Some(Duration::from_secs(5)))
        .build()
        .new_agent();
    let Ok(mut reply) = agent
        .post(format!("{base}/api/{route}/consume"))
        .header("Content-Type", "application/json")
        .send(payload.to_string().as_bytes())
    else {
        return false;
    };
    reply.status() == 200
        && reply.body_mut().with_config().limit(1024).read_to_string().ok()
            .and_then(|s| serde_json::from_str::<serde_json::Value>(&s).ok())
            .is_some_and(|v| v["accepted"] == true)
}

pub(super) async fn run(
    gate: Arc<DesktopGate>,
    key: PublicKey,
    action: DeviceAction,
) -> DeviceActionStatus {
    run_with_account(gate, key, action, &super::HOST_ACCOUNT_ID, consume_device_request).await
}

async fn run_with_account(
    gate: Arc<DesktopGate>,
    key: PublicKey,
    action: DeviceAction,
    account_id: &tokio::sync::watch::Sender<Option<String>>,
    consume: impl FnOnce(&str, &PublicKey, &PublicKey, DeviceAction) -> bool + Send + 'static,
) -> DeviceActionStatus {
    let mut account_grant = None;
    if !gate.locally_paired(&key) {
        let login = account_id.subscribe();
        let Some(account) = login.borrow().clone().filter(|id| !id.is_empty()) else {
            return DeviceActionStatus::PairingRequired;
        };
        let host = *gate.identity().public();
        let accepted = tokio::task::spawn_blocking(move || {
            consume(&account, &host, &key, action)
        })
        .await
        .unwrap_or(false);
        if !accepted || login.has_changed().unwrap_or(true) {
            return DeviceActionStatus::PairingRequired;
        }
        account_grant = Some(login);
    }
    if *gate.view_only().borrow() {
        return DeviceActionStatus::Unavailable;
    }
    let accepted = match action {
        DeviceAction::LockScreen if !cfg!(test) => {
            tokio::task::spawn_blocking(super::ending::lock_now)
                .await
                .unwrap_or(false)
        }
        DeviceAction::LockScreen | DeviceAction::PowerMenu => {
            return DeviceActionStatus::Unavailable;
        }
        DeviceAction::Restart | DeviceAction::Shutdown => {
            let ok = request_power(action == DeviceAction::Restart).await;
            if ok {
                gate.shutdown_timer.cancel();
            }
            ok
        }
        DeviceAction::ScheduleShutdown(minutes) => {
            let host = Arc::downgrade(&gate);
            let delay = Duration::from_secs(u64::from(minutes.get()) * 60);
            gate.shutdown_timer.schedule(delay, async move {
                let Some(host) = host.upgrade() else { return };
                let authorized = match account_grant {
                    Some(login) => !login.has_changed().unwrap_or(true),
                    None => host.locally_paired(&key),
                };
                if !authorized || *host.view_only().borrow() {
                    return;
                }
                if !request_power(false).await {
                    warn!("the system did not accept the scheduled shutdown");
                }
            });
            true
        }
        DeviceAction::CancelShutdown => {
            if !gate.shutdown_timer.cancel() {
                return DeviceActionStatus::NoTimer;
            }
            true
        }
        DeviceAction::PrivacyChannel => return DeviceActionStatus::Unavailable,
        DeviceAction::PrivacyStatus => return super::virtual_display::privacy_feedback(),
        DeviceAction::PrivacyOn | DeviceAction::PrivacyOff => {
            if cfg!(test) {
                return DeviceActionStatus::Accepted;
            }
            let status = tokio::task::spawn_blocking(move || {
                let owner = account_grant.as_ref().and_then(|login| login.borrow().clone());
                super::virtual_display::set_persistent_privacy(
                    action == DeviceAction::PrivacyOn, &key, owner.as_deref(),
                    || !*gate.view_only().borrow() && match &account_grant {
                        Some(login) => !login.has_changed().unwrap_or(true),
                        None => gate.locally_paired(&key),
                    },
                )
            }).await.unwrap_or(DeviceActionStatus::Failed);
            return status;
        }
    };
    if accepted {
        DeviceActionStatus::Accepted
    } else {
        warn!(?action, "the system did not accept the device action");
        DeviceActionStatus::Failed
    }
}

async fn request_power(restart: bool) -> bool {
    // 测试机上禁止实际执行，包括定时回调。
    if cfg!(test) {
        return false;
    }
    let Some(mut cmd) = power_command(restart) else {
        return false;
    };
    cmd.stdin(Stdio::null())
        .stdout(Stdio::null())
        .stderr(Stdio::null())
        .kill_on_drop(true);
    let result = tokio::time::timeout(Duration::from_secs(8), cmd.status()).await;
    matches!(result, Ok(Ok(status)) if status.success())
}

#[cfg(windows)]
fn power_command(restart: bool) -> Option<Command> {
    use std::ffi::OsString;
    use std::os::windows::ffi::OsStringExt;
    use std::path::PathBuf;
    use windows::Win32::System::SystemInformation::GetSystemDirectoryW;
    use windows::Win32::System::Threading::CREATE_NO_WINDOW;

    // 服务进程不能从工作目录或 PATH 查找程序。倒计时大于 0 会隐含 /f，所以明确指定 0。
    let mut dir = [0u16; 260];
    let n = unsafe { GetSystemDirectoryW(Some(&mut dir)) } as usize;
    if n == 0 || n >= dir.len() {
        return None;
    }
    let system = PathBuf::from(OsString::from_wide(&dir[..n]));
    let mut cmd = Command::new(system.join("shutdown.exe"));
    cmd.creation_flags(CREATE_NO_WINDOW.0)
        .args([if restart { "/r" } else { "/s" }, "/t", "0"]);
    Some(cmd)
}

#[cfg(target_os = "macos")]
fn power_command(restart: bool) -> Option<Command> {
    let mut cmd = Command::new("/usr/bin/osascript");
    cmd.arg("-e").arg(if restart {
        r#"tell application id "com.apple.systemevents" to restart"#
    } else {
        r#"tell application id "com.apple.systemevents" to shut down"#
    });
    Some(cmd)
}

#[cfg(target_os = "linux")]
fn power_command(restart: bool) -> Option<Command> {
    let mut cmd = Command::new("/usr/bin/systemctl");
    cmd.args([
        "--no-ask-password",
        if restart { "reboot" } else { "poweroff" },
    ]);
    Some(cmd)
}

#[cfg(test)]
mod tests {
    use super::*;

    // DesktopGate 的仅观看策略属于整个进程，测试不能在另一个用例提交指令时改动它。
    static ACCESS: tokio::sync::Mutex<()> = tokio::sync::Mutex::const_new(());

    #[tokio::test]
    async fn account_grants_are_scoped_and_never_pair_the_device() {
        let _guard = ACCESS.lock().await;
        let gate = DesktopGate::load(crate::status::new_hub());
        let (login, _) = tokio::sync::watch::channel(Some("42".to_owned()));
        let key = *airhand_link::secure::Identity::generate().public();
        let host_key = *gate.identity().public();
        let schedule = DeviceAction::ScheduleShutdown(30.try_into().unwrap());
        for (action, expected) in [(schedule, 30), (DeviceAction::CancelShutdown, 0)] {
            let status = run_with_account(
                gate.clone(), key, action, &login,
                move |account, host, phone, minutes| {
                    account == "42" && *host == host_key && *phone == key && timer_minutes(minutes) == Some(expected)
                },
            ).await;
            assert_eq!(status, DeviceActionStatus::Accepted);
            assert!(!gate.locally_paired(&key));
        }
        for action in [DeviceAction::PrivacyOn, DeviceAction::PrivacyOff] {
            assert_eq!(run_with_account(gate.clone(), key, action, &login,
                move |account, host, phone, requested| account == "42" && *host == host_key
                    && *phone == key && requested == action).await, DeviceActionStatus::Accepted);
            assert_eq!(run_with_account(gate.clone(), key, action, &login, |_,_,_,_| false).await,
                DeviceActionStatus::PairingRequired);
            assert!(!gate.locally_paired(&key));
        }
        for action in [DeviceAction::Shutdown, DeviceAction::Restart, DeviceAction::LockScreen] {
            let status = run_with_account(gate.clone(), key, action, &login, |_, _, _, _| false).await;
            assert_eq!(status, DeviceActionStatus::PairingRequired);
            // The test build never runs a system power command.
            let allowed = run_with_account(gate.clone(), key, action, &login,
                move |id, host, peer, op| id == "42" && *host == host_key && *peer == key && op == action).await;
            assert!(matches!(allowed, DeviceActionStatus::Failed | DeviceActionStatus::Unavailable));
            assert!(!gate.is_known(&key));
        }
        let other = login.clone();
        let status = run_with_account(gate, key, schedule, &login, move |_, _, _, _| {
            other.send_replace(None);
            true
        }).await;
        assert_eq!(status, DeviceActionStatus::PairingRequired);
    }

    #[tokio::test]
    async fn power_requires_explicit_pairing_and_revocation_cancels_the_timer() {
        let _guard = ACCESS.lock().await;
        let gate = DesktopGate::load(crate::status::new_hub());
        let key = [7; 32];
        let schedule = DeviceAction::ScheduleShutdown(30.try_into().unwrap());
        let cancel = DeviceAction::CancelShutdown;
        for action in [
            DeviceAction::Shutdown,
            DeviceAction::Restart,
            schedule,
            cancel,
        ] {
            assert_eq!(
                run(gate.clone(), key, action).await,
                DeviceActionStatus::PairingRequired
            );
        }
        assert!(gate.begin_pairing().unwrap().complete(key, "phone"));
        let submit = |action| run(gate.clone(), key, action);
        assert_eq!(submit(cancel).await, DeviceActionStatus::NoTimer);
        assert_eq!(submit(schedule).await, DeviceActionStatus::Accepted);
        assert_eq!(submit(cancel).await, DeviceActionStatus::Accepted);
        assert_eq!(submit(cancel).await, DeviceActionStatus::NoTimer);
        assert_eq!(submit(schedule).await, DeviceActionStatus::Accepted);
        gate.forget_paired();
        assert!(!gate.shutdown_timer.cancel());
        assert_eq!(submit(schedule).await, DeviceActionStatus::PairingRequired);
    }

    #[tokio::test]
    async fn privacy_actions_require_local_pairing_and_control_permission() {
        let _guard = ACCESS.lock().await;
        let gate = DesktopGate::load(crate::status::new_hub());
        let key = *airhand_link::secure::Identity::generate().public();
        for action in [DeviceAction::PrivacyOn, DeviceAction::PrivacyOff, DeviceAction::PrivacyStatus] {
            assert_eq!(run(gate.clone(), key, action).await, DeviceActionStatus::PairingRequired);
        }
        assert!(gate.begin_pairing().unwrap().complete(key, "mobile"));
        assert_eq!(
            run(gate.clone(), key, DeviceAction::PrivacyOn).await,
            DeviceActionStatus::Accepted
        );
        assert_eq!(
            run(gate.clone(), key, DeviceAction::PrivacyOff).await,
            DeviceActionStatus::Accepted
        );
        assert_eq!(
            run(gate.clone(), key, DeviceAction::PrivacyStatus).await,
            DeviceActionStatus::PrivacyOff
        );
        gate.set_view_only(true);
        assert_eq!(
            run(gate.clone(), key, DeviceAction::PrivacyStatus).await,
            DeviceActionStatus::Unavailable
        );
        assert_eq!(
            run(gate.clone(), key, DeviceAction::PrivacyOn).await,
            DeviceActionStatus::Unavailable
        );
        assert_eq!(
            run(gate.clone(), key, DeviceAction::PrivacyOff).await,
            DeviceActionStatus::Unavailable
        );
        gate.set_view_only(false);
        gate.forget_paired();
        assert_eq!(
            run(gate, key, DeviceAction::PrivacyStatus).await,
            DeviceActionStatus::PairingRequired
        );
    }

    #[tokio::test]
    async fn only_the_current_timer_can_fire() {
        let timer = Arc::new(ShutdownTimer::default());
        let (tx, mut rx) = tokio::sync::mpsc::unbounded_channel();
        for n in 1..=3 {
            let tx = tx.clone();
            timer.schedule(Duration::ZERO, async move {
                let _ = tx.send(n);
            });
            if n == 1 {
                assert!(timer.cancel());
                assert!(!timer.cancel());
            }
        }
        drop(tx);
        assert_eq!(rx.recv().await, Some(3));
        assert_eq!(rx.recv().await, None);
        assert!(!timer.cancel());
    }

    #[tokio::test]
    async fn dropping_the_host_invalidates_the_timer() {
        let timer = Arc::new(ShutdownTimer::default());
        let (tx, rx) = tokio::sync::oneshot::channel();
        timer.schedule(Duration::ZERO, async move {
            let _ = tx.send(());
        });
        drop(timer);
        assert!(rx.await.is_err());
    }

    /// 只检查程序和参数，不启动进程。
    #[test]
    fn power_requests_use_fixed_non_forcing_commands() {
        for restart in [false, true] {
            let command = power_command(restart).unwrap();
            let cmd = command.as_std();
            assert!(std::path::Path::new(cmd.get_program()).is_absolute());
            let args: Vec<_> = cmd.get_args().map(|s| s.to_str().unwrap()).collect();
            #[cfg(windows)]
            assert_eq!(args, [if restart { "/r" } else { "/s" }, "/t", "0"]);
            #[cfg(target_os = "linux")]
            assert_eq!(
                args,
                [
                    "--no-ask-password",
                    if restart { "reboot" } else { "poweroff" }
                ]
            );
            #[cfg(target_os = "macos")]
            assert!(args[1].ends_with(if restart {
                "to restart"
            } else {
                "to shut down"
            }));
        }
    }
}
