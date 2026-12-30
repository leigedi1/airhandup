//! Windows-specific installation, local process and pipe checks.
use anyhow::{Result, ensure};
use std::{
    path::{Path, PathBuf},
    time::Duration,
};
use tauri::Emitter;
use tokio::{
    io::{AsyncReadExt, AsyncWriteExt},
    net::{
        TcpStream,
        windows::named_pipe::{NamedPipeServer, ServerOptions},
    },
    time::timeout,
};

const UNINSTALL: &str = r"Software\Microsoft\Windows\CurrentVersion\Uninstall\{39A84162-3D20-44F1-B1AF-204B9C95C73A}_is1";
// Reserved until a public installer is available. Never open a URL from IPC.
pub const DOWNLOAD_URL: Option<&str> = None;

fn executable() -> Option<PathBuf> {
    use winreg::{
        RegKey,
        enums::{HKEY_CURRENT_USER, KEY_READ, KEY_WOW64_32KEY, KEY_WOW64_64KEY},
    };
    let user = RegKey::predef(HKEY_CURRENT_USER);
    [KEY_WOW64_64KEY, KEY_WOW64_32KEY]
        .into_iter()
        .find_map(|view| {
            let key = user
                .open_subkey_with_flags(UNINSTALL, KEY_READ | view)
                .ok()?;
            let location: String = key.get_value("InstallLocation").ok()?;
            let root = Path::new(location.trim().trim_matches('"'));
            let std::path::Component::Prefix(prefix) = root.components().next()? else {
                return None;
            };
            if !root.is_absolute() || !matches!(prefix.kind(), std::path::Prefix::Disk(_)) {
                return None;
            }
            let target = root.canonicalize().ok()?.join("localsendup.exe");
            (target.is_file() && !target.is_symlink()).then_some(target)
        })
}

pub fn launch() -> &'static str {
    let Some(exe) = executable() else {
        if let Some(url) = DOWNLOAD_URL {
            crate::update::open_url(url);
        }
        return "missing";
    };
    match std::process::Command::new(&exe)
        .current_dir(exe.parent().unwrap())
        .spawn()
    {
        Ok(_) => "started",
        Err(_) => "failed",
    }
}

// Check the other end of each connected IPv4 loopback socket before moving any
// bytes. A process that reuses a closed receive port must not inherit the tunnel.
pub fn owns_socket(stream: &TcpStream, pid: u32) -> bool {
    let (Ok(ours), Ok(theirs)) = (stream.local_addr(), stream.peer_addr()) else {
        return false;
    };
    if !ours.ip().is_loopback() || !theirs.ip().is_loopback() {
        return false;
    }
    tcp_owner(ours.port(), theirs.port(), pid)
}

fn tcp_owner(ours: u16, theirs: u16, pid: u32) -> bool {
    use windows::Win32::{
        Foundation::ERROR_INSUFFICIENT_BUFFER,
        NetworkManagement::IpHelper::{
            GetExtendedTcpTable, MIB_TCPROW_OWNER_PID, TCP_TABLE_OWNER_PID_CONNECTIONS,
        },
        Networking::WinSock::AF_INET,
    };
    let mut buffer = vec![0u32; 4096];
    for _ in 0..3 {
        let mut bytes = (buffer.len() * 4) as u32;
        // The table consists of a DWORD count and DWORD-aligned rows.
        let result = unsafe {
            GetExtendedTcpTable(
                Some(buffer.as_mut_ptr().cast()),
                &mut bytes,
                false,
                AF_INET.0 as u32,
                TCP_TABLE_OWNER_PID_CONNECTIONS,
                0,
            )
        };
        if result == ERROR_INSUFFICIENT_BUFFER.0 && bytes <= 8 * 1024 * 1024 {
            buffer.resize((bytes as usize).div_ceil(4) + 256, 0);
            continue;
        }
        let count = buffer[0] as usize;
        if result != 0 || count > (buffer.len() - 1) * 4 / size_of::<MIB_TCPROW_OWNER_PID>() {
            return false;
        }
        // SAFETY: DWORD buffer is aligned and bounds checked, row contains only u32 values.
        let rows = unsafe {
            std::slice::from_raw_parts(buffer[1..].as_ptr().cast::<MIB_TCPROW_OWNER_PID>(), count)
        };
        return rows.iter().any(|r| {
            r.dwOwningPid == pid
                && r.dwLocalAddr.to_ne_bytes() == [127, 0, 0, 1]
                && r.dwRemoteAddr == r.dwLocalAddr
                && u16::from_be(r.dwLocalPort as u16) == theirs
                && u16::from_be(r.dwRemotePort as u16) == ours
        });
    }
    false
}

// Use the installed application path, not a process name provided by the client.
fn verify_client(pipe: &NamedPipeServer, session: u32, expected: &Path) -> Result<u32> {
    use std::os::windows::{ffi::OsStringExt, io::AsRawHandle};
    use windows::Win32::{
        Foundation::{CloseHandle, HANDLE},
        System::{
            Pipes::GetNamedPipeClientProcessId,
            Threading::{
                OpenProcess, PROCESS_NAME_WIN32, PROCESS_QUERY_LIMITED_INFORMATION,
                QueryFullProcessImageNameW,
            },
        },
    };
    use windows::core::PWSTR;
    let mut pid = 0u32;
    let mut path = vec![0u16; 32768];
    let mut len = path.len() as u32;
    unsafe {
        GetNamedPipeClientProcessId(HANDLE(pipe.as_raw_handle()), &mut pid)?;
        let handle = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, false, pid)?;
        let result = QueryFullProcessImageNameW(
            handle,
            PROCESS_NAME_WIN32,
            PWSTR(path.as_mut_ptr()),
            &mut len,
        );
        let _ = CloseHandle(handle);
        result?;
    }
    let actual =
        PathBuf::from(std::ffi::OsString::from_wide(&path[..len as usize])).canonicalize()?;
    ensure!(actual == expected, "unexpected client");
    ensure!(session_id(pid)? == session);
    Ok(pid)
}
async fn serve(pipe: &mut NamedPipeServer, app: &tauri::AppHandle, session: u32) -> Result<()> {
    let expected = executable().ok_or_else(|| anyhow::anyhow!("not installed"))?;
    let pid = verify_client(pipe, session, &expected)?;
    let len = pipe.read_u32_le().await?;
    ensure!((1..=4096).contains(&len));
    let mut buf = vec![0; len as usize];
    pipe.read_exact(&mut buf).await?;
    let request: serde_json::Value = serde_json::from_slice(&buf)?;
    let wake = matches!(
        request["action"].as_str(),
        Some("login" | "register" | "status" | "online")
    );
    let res = serde_json::to_vec(&super::request(request, pid)?)?;
    pipe.write_u32_le(res.len() as u32).await?;
    pipe.write_all(&res).await?;
    // Never wait for WebView creation or a focus change before replying.
    if wake {
        crate::ensure_file_console(app);
    }
    let _ = app.emit_to(crate::CONSOLE, "localsendup-tick", ());
    // Let the client consume the reply before DisconnectNamedPipe.
    let _ = pipe.read_u8().await;
    Ok(())
}
fn session_id(pid: u32) -> Result<u32> {
    #[link(name = "kernel32")]
    unsafe extern "system" {
        fn ProcessIdToSessionId(pid: u32, session: *mut u32) -> i32;
    }
    let mut id = 0;
    ensure!(unsafe { ProcessIdToSessionId(pid, &mut id) } != 0);
    Ok(id)
}
fn listener(name: &str, first: bool) -> Result<NamedPipeServer> {
    Ok(ServerOptions::new()
        .first_pipe_instance(first)
        .reject_remote_clients(true)
        .create(name)?)
}

// Keep ownership of the name, but give every caller fresh I/O buffers. A
// disconnected client must not shut down the listener or affect the next frame.
async fn accept(name: &str, pipe: &mut NamedPipeServer) -> NamedPipeServer {
    loop {
        let connected = pipe.connect().await.is_ok();
        let next = loop {
            if let Ok(next) = listener(name, false) {
                break next;
            }
            tokio::time::sleep(Duration::from_millis(200)).await;
        };
        let current = std::mem::replace(pipe, next);
        if connected {
            return current;
        }
        tokio::time::sleep(Duration::from_millis(50)).await;
    }
}

pub async fn start(app: tauri::AppHandle) -> Result<()> {
    let id = session_id(std::process::id())?;
    let name = format!(r"\\.\pipe\Airhandup.LocalSendUp.1.{id}");
    let mut pipe = listener(&name, true)?;
    let mut tasks = tokio::task::JoinSet::new();
    tasks.spawn(super::supervise(app.clone()));
    loop {
        let mut current = accept(&name, &mut pipe).await;
        let _ = timeout(Duration::from_secs(3), serve(&mut current, &app, id)).await;
        let _ = current.disconnect();
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[tokio::test]
    async fn pipe_requires_matching_session_and_canonical_client_path() {
        use tokio::net::windows::named_pipe::ClientOptions;
        let pid = std::process::id();
        let name = format!(r"\\.\pipe\Airhandup.LocalSendUp.test.{pid}");
        let pipe = ServerOptions::new()
            .first_pipe_instance(true)
            .reject_remote_clients(true)
            .create(&name)
            .unwrap();
        let _client = ClientOptions::new().open(&name).unwrap();
        pipe.connect().await.unwrap();
        let session = session_id(pid).unwrap();
        let exe = std::env::current_exe().unwrap().canonicalize().unwrap();
        assert_eq!(verify_client(&pipe, session, &exe).unwrap(), pid);
        assert!(verify_client(&pipe, session, &exe.with_extension("other")).is_err());
        assert!(verify_client(&pipe, session.wrapping_add(1), &exe).is_err());
    }

    #[tokio::test]
    async fn reconnect_while_previous_request_is_draining() {
        use tokio::net::windows::named_pipe::ClientOptions;
        let name = format!(
            r"\\.\pipe\Airhandup.LocalSendUp.reconnect.{}",
            std::process::id()
        );
        let mut waiting = listener(&name, true).unwrap();
        let mut first = ClientOptions::new().open(&name).unwrap();
        let old = accept(&name, &mut waiting).await;
        first.write_all(b"partial").await.unwrap();
        drop(first);
        let mut second = ClientOptions::new().open(&name).unwrap();
        drop(old);
        let mut current = accept(&name, &mut waiting).await;
        second.write_u32_le(512).await.unwrap();
        assert_eq!(current.read_u32_le().await.unwrap(), 512);
        assert!(listener(&name, true).is_err());
    }

    #[test]
    #[ignore = "requires a local installation"]
    fn installed_path_matches_canonical_executable() {
        let path = executable().expect("missing installed companion");
        assert!(path.canonicalize().is_ok_and(|actual| actual == path));
    }

    #[tokio::test]
    async fn only_the_verified_process_can_use_loopback() {
        let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
        let client = TcpStream::connect(listener.local_addr().unwrap())
            .await
            .unwrap();
        let (server, _) = listener.accept().await.unwrap();
        for stream in [&client, &server] {
            assert!(owns_socket(stream, std::process::id()));
            assert!(!owns_socket(stream, 0));
        }
    }
}
