//! 主页背景属于当前登录用户。主窗口的 WebView 每次都是新的，不能依赖它的 IndexedDB，
//! 也不能把个人照片交给 Windows 服务，或放进所有账户共享的安装目录。

use std::fs;
use std::io::{ErrorKind, Read};
use std::path::{Path, PathBuf};

use airhand_link::Problem;
use anyhow::{Result, ensure};
use tauri::Manager;
use tauri::ipc::{InvokeBody, Request, Response};

const MAX_BYTES: usize = 32 * 1024 * 1024;
const DEFAULT: &[u8] = b"smoke";

fn path(window: &tauri::WebviewWindow) -> Result<PathBuf, Problem> {
    if window.label() != crate::CONSOLE {
        return Err(Problem::NoSession);
    }
    crate::user_file(window.app_handle(), "wallpaper")
}

// 一个文件只存当前预设名或 WebView 缩放、重新编码的位图。只检查大小和签名，
// 解码仍在 WebView 内进行。没有自定义路径、原文件名或可执行的网页内容。
fn valid(data: &[u8]) -> bool {
    data.len() <= MAX_BYTES
        && (matches!(data, b"smoke" | b"aurora" | b"iris")
            || data.starts_with(b"\x89PNG\r\n\x1a\n")
            || (data.starts_with(b"RIFF") && data.get(8..12) == Some(b"WEBP")))
}

fn load(path: &Path) -> Result<Vec<u8>> {
    let file = match fs::File::open(path) {
        Err(e) if e.kind() == ErrorKind::NotFound => return Ok(DEFAULT.to_vec()),
        other => other?,
    };
    let mut data = Vec::new();
    file.take(MAX_BYTES as u64 + 1).read_to_end(&mut data)?;
    ensure!(valid(&data), "invalid wallpaper");
    Ok(data)
}

fn save(path: &Path, data: &[u8]) -> Result<()> {
    ensure!(valid(data), "invalid wallpaper");
    if data == DEFAULT {
        return match fs::remove_file(path) {
            Err(e) if e.kind() == ErrorKind::NotFound => Ok(()),
            other => Ok(other?),
        };
    }
    crate::config::write_atomic(path, data)
}

#[tauri::command]
pub(crate) async fn wallpaper_load(window: tauri::WebviewWindow) -> Result<Response, Problem> {
    let path = path(&window)?;
    tauri::async_runtime::spawn_blocking(move || load(&path))
        .await
        .map_err(Problem::failed)?
        .map(Response::new)
        .map_err(Problem::failed)
}

#[tauri::command]
pub(crate) async fn wallpaper_save(
    window: tauri::WebviewWindow,
    request: Request<'_>,
) -> Result<(), Problem> {
    let path = path(&window)?;
    let data = match request.body() {
        InvokeBody::Raw(bytes) if bytes.len() <= MAX_BYTES => bytes.clone(),
        _ => return Err(Problem::failed("invalid wallpaper payload")),
    };
    tauri::async_runtime::spawn_blocking(move || save(&path, &data))
        .await
        .map_err(Problem::failed)?
        .map_err(Problem::failed)
}

// Account state also holds bounded device thumbnails. DPAPI output is base64 encoded.
const MAX_ACCOUNT_BYTES: usize = 4 * 1024 * 1024;
const MAX_ACCOUNT_FILE: usize = MAX_ACCOUNT_BYTES * 2;
const MAX_OS_WALLPAPER_BYTES: u64 = 25 * 1024 * 1024;

#[tauri::command]
pub(crate) async fn account_load(window: tauri::WebviewWindow) -> Result<String, Problem> {
    if window.label() != crate::CONSOLE {
        return Err(Problem::NoSession);
    }
    let path = crate::user_file(window.app_handle(), "account.json")?;
    tauri::async_runtime::spawn_blocking(move || read_account(&path))
    .await
    .map_err(Problem::failed)?
    .map_err(Problem::failed)
}

pub(crate) fn read_account(path: &std::path::Path) -> Result<String> {
    let file = match fs::File::open(path) {
        Err(e) if e.kind() == ErrorKind::NotFound => return Ok(String::new()),
        other => other?,
    };
    let mut buf = Vec::new();
    file.take(MAX_ACCOUNT_FILE as u64 + 1).read_to_end(&mut buf)?;
    if buf.len() > MAX_ACCOUNT_FILE {
        return Ok(String::new());
    }
    let text = String::from_utf8(buf)?;
    if let Some(sealed) = text.strip_prefix("v1:") {
        let data = crate::config::secret::open_bytes(sealed, crate::config::secret::Kind::Account)?;
        return Ok(String::from_utf8(data)?);
    }
    // Migrate a previous plaintext account even on offline startup.
    if text.trim_start().starts_with('{') {
        save_account(path, &text)?;
    }
    Ok(text)
}

fn save_account(path: &Path, data: &str) -> Result<()> {
    let encrypted = crate::config::secret::seal_bytes(
        data.as_bytes(),
        crate::config::secret::Kind::Account,
    )?;
    crate::config::write_atomic(path, format!("v1:{encrypted}").as_bytes())
}

#[tauri::command]
pub(crate) async fn account_save(
    window: tauri::WebviewWindow,
    data: String,
) -> Result<(), Problem> {
    if window.label() != crate::CONSOLE {
        return Err(Problem::NoSession);
    }
    if data.len() > MAX_ACCOUNT_BYTES {
        return Err(Problem::failed("account payload too large"));
    }
    let path = crate::user_file(window.app_handle(), "account.json")?;
    tauri::async_runtime::spawn_blocking(move || -> Result<()> {
        crate::presence::account_changed(&data);
        if data.is_empty() {
            return match fs::remove_file(&path) {
                Err(e) if e.kind() == ErrorKind::NotFound => Ok(()),
                other => Ok(other?),
            };
        }
        save_account(&path, &data)
    })
    .await
    .map_err(Problem::failed)?
    .map_err(Problem::failed)
}

#[cfg(windows)]
fn read_os_wallpaper() -> Vec<u8> {
    use winreg::RegKey;
    use winreg::enums::HKEY_CURRENT_USER;

    let read_if_valid = |p: &Path| -> Option<Vec<u8>> {
        let meta = fs::metadata(p).ok()?;
        if !meta.is_file() || meta.len() == 0 || meta.len() > MAX_OS_WALLPAPER_BYTES {
            return None;
        }
        fs::read(p).ok()
    };

    if let Ok(key) = RegKey::predef(HKEY_CURRENT_USER).open_subkey("Control Panel\\Desktop") {
        if let Ok(wp) = key.get_value::<String, _>("WallPaper") {
            let trimmed = wp.trim();
            if !trimmed.is_empty() {
                if let Some(bytes) = read_if_valid(Path::new(trimmed)) {
                    return bytes;
                }
            }
        }
    }
    if let Some(appdata) = std::env::var_os("APPDATA") {
        let transcoded = PathBuf::from(appdata)
            .join("Microsoft")
            .join("Windows")
            .join("Themes")
            .join("TranscodedWallpaper");
        if let Some(bytes) = read_if_valid(&transcoded) {
            return bytes;
        }
    }
    Vec::new()
}

#[cfg(not(windows))]
fn read_os_wallpaper() -> Vec<u8> {
    Vec::new()
}

#[tauri::command]
pub(crate) async fn os_wallpaper(window: tauri::WebviewWindow) -> Result<Response, Problem> {
    if window.label() != crate::CONSOLE {
        return Err(Problem::NoSession);
    }
    let bytes = tauri::async_runtime::spawn_blocking(read_os_wallpaper)
        .await
        .map_err(Problem::failed)?;
    Ok(Response::new(bytes))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn wallpaper_survives_reopening_and_replaces_old_photos() {
        let dir = std::env::temp_dir().join(format!("airhand-wallpaper-{}", rand::random::<u64>()));
        let path = dir.join("wallpaper");
        assert_eq!(load(&path).unwrap(), DEFAULT);
        let webp = include_bytes!("../../src/components/smoke.webp");
        let png = include_bytes!("../icons/32x32.png");
        for data in [b"aurora".as_slice(), webp, png, b"iris"] {
            save(&path, data).unwrap();
            assert_eq!(load(&path).unwrap(), data);
            assert_eq!(fs::read_dir(&dir).unwrap().count(), 1);
        }
        assert!(save(&path, b"file:///photo.png").is_err());
        assert!(save(&path, b"<svg/>").is_err());
        assert_eq!(load(&path).unwrap(), b"iris");
        save(&path, DEFAULT).unwrap();
        save(&path, DEFAULT).unwrap();
        assert!(!path.exists());
        assert_eq!(load(&path).unwrap(), DEFAULT);
        fs::remove_dir(dir).unwrap();
    }
}
