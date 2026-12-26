//! Quick launch uses only shell items enumerated in the signed-in user's AppsFolder.
//! The peer supplies a stable opaque ID, never a path, argument, or command line.
use crate::host::{desktop, user_process};
use base64::Engine;
use sha2::{Digest, Sha256};
use std::io::{Read, Write};
use std::sync::Mutex;
use windows::Win32::{
    Foundation::SIZE,
    Graphics::Gdi::*,
    System::Com::*,
    UI::{Shell::*, WindowsAndMessaging::SW_SHOWNORMAL},
};
use windows::core::Interface;

type Apps = Vec<(String, String, String)>;
const LIMIT: u64 = 12 * 1024 * 1024;

pub fn request(launch: Option<String>) -> Option<Apps> {
    static BUSY: Mutex<()> = Mutex::new(());
    let _guard = BUSY.try_lock().ok()?;
    if !super::allowed() || !desktop::user_desktop() || launch.as_ref().is_some_and(|id| !valid(id))
    {
        return None;
    }
    if !crate::winsvc::is_agent() {
        return enumerate(launch.as_deref());
    }
    let token = user_process::user_token().ok()?;
    let mut child = user_process::launch(&token, "--quick-apps").ok()?;
    serde_json::to_writer(&mut child.input, &launch).ok()?;
    drop(child.input);
    let apps: Apps = serde_json::from_reader(child.output.take(LIMIT)).ok()?;
    if apps.len() > 1500
        || apps
            .iter()
            .any(|(id, name, icon)| !valid(id) || name.len() > 512 || icon.len() > 6400)
    {
        return None;
    }
    Some(apps)
}

fn valid(id: &str) -> bool {
    id.len() == 64 && id.bytes().all(|b| b.is_ascii_hexdigit())
}

pub fn helper_main() -> i32 {
    let Ok(launch) = serde_json::from_reader::<_, Option<String>>(std::io::stdin().take(128))
    else {
        return 1;
    };
    let Some(apps) = enumerate(launch.as_deref()) else {
        return 1;
    };
    let mut out = std::io::stdout().lock();
    if serde_json::to_writer(&mut out, &apps).is_ok() && out.flush().is_ok() {
        0
    } else {
        1
    }
}

fn name_of(item: &IShellItem, kind: SIGDN) -> Option<String> {
    unsafe {
        let name = item.GetDisplayName(kind).ok()?;
        let text = name.to_string().ok();
        CoTaskMemFree(Some(name.0.cast()));
        text.filter(|s| !s.trim().is_empty())
    }
}

// Request only a small shell icon. Always delete the caller-owned bitmap.
fn icon(item: &IShellItem) -> Option<String> {
    let factory: IShellItemImageFactory = item.cast().ok()?;
    let mut pixels = [0u8; 32 * 32 * 4];
    unsafe {
        let bitmap = factory
            .GetImage(SIZE { cx: 32, cy: 32 }, SIIGBF_ICONONLY)
            .ok()?;
        let dc = CreateCompatibleDC(None);
        let mut info = BITMAPINFO::default();
        info.bmiHeader.biSize = std::mem::size_of::<BITMAPINFOHEADER>() as u32;
        info.bmiHeader.biWidth = 32;
        info.bmiHeader.biHeight = -32;
        info.bmiHeader.biPlanes = 1;
        info.bmiHeader.biBitCount = 32;
        let rows = GetDIBits(
            dc,
            bitmap,
            0,
            32,
            Some(pixels.as_mut_ptr().cast()),
            &mut info,
            DIB_RGB_COLORS,
        );
        let _ = DeleteDC(dc);
        let _ = DeleteObject(bitmap.into());
        if rows != 32 {
            return None;
        }
    }
    if pixels.chunks_exact(4).all(|p| p[3] == 0) {
        return None;
    }
    for pixel in pixels.chunks_exact_mut(4) {
        pixel.swap(0, 2);
    }
    let mut bytes = Vec::new();
    {
        let mut encoder = png::Encoder::new(&mut bytes, 32, 32);
        encoder.set_color(png::ColorType::Rgba);
        encoder.set_depth(png::BitDepth::Eight);
        encoder
            .write_header()
            .ok()?
            .write_image_data(&pixels)
            .ok()?;
    }
    Some(base64::engine::general_purpose::STANDARD.encode(bytes)).filter(|s| s.len() <= 6400)
}

fn enumerate(launch: Option<&str>) -> Option<Apps> {
    if !desktop::user_desktop() {
        return None;
    }
    struct Apartment;
    impl Drop for Apartment {
        fn drop(&mut self) {
            unsafe { CoUninitialize() }
        }
    }
    unsafe {
        CoInitializeEx(None, COINIT_APARTMENTTHREADED).ok().ok()?;
        let _apt = Apartment;
        let folder: IShellItem =
            SHGetKnownFolderItem(&FOLDERID_AppsFolder, KF_FLAG_DEFAULT, None).ok()?;
        let items: IEnumShellItems = folder.BindToHandler(None, &BHID_EnumItems).ok()?;
        let mut apps = Vec::new();
        let mut seen = std::collections::HashSet::new();
        loop {
            let mut one = [None];
            items.Next(&mut one, None).ok()?;
            let Some(item) = one[0].take() else { break };
            let Some(key) = name_of(&item, SIGDN_DESKTOPABSOLUTEPARSING) else {
                continue;
            };
            let id = format!("{:x}", Sha256::digest(key.as_bytes()));
            if let Some(target) = launch {
                if target != id {
                    continue;
                }
                if !desktop::user_desktop() {
                    return None;
                }
                let pidl = SHGetIDListFromObject(&item).ok()?;
                let mut info = SHELLEXECUTEINFOW {
                    cbSize: std::mem::size_of::<SHELLEXECUTEINFOW>() as u32,
                    fMask: SEE_MASK_IDLIST | SEE_MASK_FLAG_NO_UI | SEE_MASK_NOASYNC,
                    lpIDList: pidl.cast(),
                    nShow: SW_SHOWNORMAL.0,
                    ..Default::default()
                };
                let result = ShellExecuteExW(&mut info);
                CoTaskMemFree(Some(pidl.cast()));
                return result.ok().map(|_| vec![]);
            }
            if !seen.insert(id.clone()) {
                continue;
            }
            if let Some(name) = name_of(&item, SIGDN_NORMALDISPLAY).filter(|s| s.len() <= 512) {
                apps.push((id, name, icon(&item).unwrap_or_default()));
                if apps.len() >= 1500 {
                    break;
                }
            }
        }
        if launch.is_some() {
            return None;
        }
        apps.sort_by_cached_key(|a| a.1.to_lowercase());
        Some(apps)
    }
}
