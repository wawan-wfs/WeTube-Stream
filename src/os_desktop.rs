//! Native Windows desktop integration: system tray icon, global media hotkeys,
//! and taskbar download progress via direct Win32/COM FFI (no-op on other OSes).
use futures::channel::mpsc::UnboundedReceiver;
use gpui_kit::Window;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
#[allow(dead_code)]
pub enum DesktopEvent {
    ToggleWindow,
    ShowWindow,
    PlayPause,
    Next,
    Prev,
    Stop,
    ToggleMute,
    Quit,
}

/// Normalizes and truncates tray tooltip text to fit Win32 NOTIFYICONDATAW (128 UTF-16 code units).
pub fn truncate_tray_tip(text: &str) -> String {
    let cleaned: String = text
        .chars()
        .map(|c| if matches!(c, '\r' | '\n' | '\t') { ' ' } else { c })
        .collect::<String>()
        .trim()
        .to_string();
    if cleaned.is_empty() {
        return "WeTube Stream".into();
    }
    let count = cleaned.chars().count();
    if count <= 120 {
        return cleaned;
    }
    let mut out: String = cleaned.chars().take(119).collect();
    out.push('…');
    out
}

/// Converts a 0.0..=1.0 progress fraction to taskbar progress units out of 1000.
pub fn taskbar_progress_units(fraction: f32) -> u64 {
    if !fraction.is_finite() {
        return 0;
    }
    (fraction.clamp(0.0, 1.0) * 1000.0).round() as u64
}

#[cfg(windows)]
mod win {
    use super::{DesktopEvent, taskbar_progress_units, truncate_tray_tip};
    use futures::channel::mpsc::{UnboundedReceiver, UnboundedSender, unbounded};
    use gpui_kit::Window;
    use parking_lot::Mutex;
    use raw_window_handle::{HasWindowHandle, RawWindowHandle};
    use std::ffi::c_void;
    use std::sync::OnceLock;
    use std::sync::atomic::{AtomicIsize, Ordering};

    const WM_APP: u32 = 0x8000;
    const WM_TRAY: u32 = WM_APP + 1;
    const WM_SYNC: u32 = WM_APP + 2;
    const WM_PROGRESS: u32 = WM_APP + 3;
    const WM_SHUTDOWN: u32 = WM_APP + 4;

    const WM_NULL: u32 = 0x0000;
    const WM_CONTEXTMENU: u32 = 0x007B;
    const WM_LBUTTONUP: u32 = 0x0202;
    const WM_LBUTTONDBLCLK: u32 = 0x0203;
    const WM_RBUTTONUP: u32 = 0x0205;
    const WM_HOTKEY: u32 = 0x0312;

    const HWND_MESSAGE: isize = -3;

    const SW_HIDE: i32 = 0;
    const SW_SHOW: i32 = 5;
    const SW_RESTORE: i32 = 9;

    const NIF_MESSAGE: u32 = 0x0000_0001;
    const NIF_ICON: u32 = 0x0000_0002;
    const NIF_TIP: u32 = 0x0000_0004;
    const NIM_ADD: u32 = 0x0000_0000;
    const NIM_MODIFY: u32 = 0x0000_0001;
    const NIM_DELETE: u32 = 0x0000_0002;

    const IMAGE_ICON: u32 = 1;
    const IDI_APPLICATION: usize = 32512;

    const MF_STRING: u32 = 0x0000_0000;
    const MF_SEPARATOR: u32 = 0x0000_0800;
    const TPM_RIGHTBUTTON: u32 = 0x0002;
    const TPM_NONOTIFY: u32 = 0x0080;
    const TPM_RETURNCMD: u32 = 0x0100;

    const CMD_SHOW: u32 = 1001;
    const CMD_PLAY_PAUSE: u32 = 1002;
    const CMD_NEXT: u32 = 1003;
    const CMD_MUTE: u32 = 1004;
    const CMD_QUIT: u32 = 1005;

    const MOD_NOREPEAT: u32 = 0x4000;
    const VK_MEDIA_NEXT_TRACK: u32 = 0xB0;
    const VK_MEDIA_PREV_TRACK: u32 = 0xB1;
    const VK_MEDIA_STOP: u32 = 0xB2;
    const VK_MEDIA_PLAY_PAUSE: u32 = 0xB3;

    const HK_PLAY_PAUSE: i32 = 1;
    const HK_NEXT: i32 = 2;
    const HK_PREV: i32 = 3;
    const HK_STOP: i32 = 4;

    const COINIT_APARTMENTTHREADED: u32 = 0x2;
    const CLSCTX_INPROC_SERVER: u32 = 0x1;
    const TBPF_NOPROGRESS: u32 = 0x0;
    const TBPF_NORMAL: u32 = 0x2;
    const TBPF_ERROR: u32 = 0x4;

    #[repr(C)]
    struct PointW {
        x: i32,
        y: i32,
    }

    #[repr(C)]
    struct MsgW {
        hwnd: isize,
        message: u32,
        w_param: usize,
        l_param: isize,
        time: u32,
        pt: PointW,
    }

    #[repr(C)]
    struct WndClassW {
        style: u32,
        lpfn_wnd_proc: unsafe extern "system" fn(isize, u32, usize, isize) -> isize,
        cb_cls_extra: i32,
        cb_wnd_extra: i32,
        h_instance: isize,
        h_icon: isize,
        h_cursor: isize,
        hbr_background: isize,
        lpsz_menu_name: *const u16,
        lpsz_class_name: *const u16,
    }

    #[repr(C)]
    struct NotifyIconDataW {
        cb_size: u32,
        h_wnd: isize,
        u_id: u32,
        u_flags: u32,
        u_callback_message: u32,
        h_icon: isize,
        sz_tip: [u16; 128],
        dw_state: u32,
        dw_state_mask: u32,
        sz_info: [u16; 256],
        u_timeout_or_version: u32,
        sz_info_title: [u16; 64],
        dw_info_flags: u32,
        guid_item: [u8; 16],
        h_balloon_icon: isize,
    }

    #[repr(C)]
    struct Guid {
        data1: u32,
        data2: u16,
        data3: u16,
        data4: [u8; 8],
    }

    const CLSID_TASKBAR_LIST: Guid = Guid {
        data1: 0x56FDF344,
        data2: 0xFD6D,
        data3: 0x11d0,
        data4: [0x95, 0x8A, 0x00, 0x60, 0x97, 0xC9, 0xA0, 0x90],
    };

    const IID_ITASKBAR_LIST3: Guid = Guid {
        data1: 0xEA1AFB91,
        data2: 0x9E28,
        data3: 0x4B86,
        data4: [0x90, 0xE9, 0x9E, 0x9F, 0x8A, 0x5E, 0xEF, 0xAF],
    };

    #[link(name = "kernel32")]
    unsafe extern "system" {
        fn GetModuleHandleW(name: *const u16) -> isize;
    }

    #[link(name = "user32")]
    unsafe extern "system" {
        fn RegisterClassW(wc: *const WndClassW) -> u16;
        fn CreateWindowExW(
            ex_style: u32,
            class_name: *const u16,
            window_name: *const u16,
            style: u32,
            x: i32,
            y: i32,
            w: i32,
            h: i32,
            parent: isize,
            menu: isize,
            instance: isize,
            param: *mut c_void,
        ) -> isize;
        fn DefWindowProcW(hwnd: isize, msg: u32, wparam: usize, lparam: isize) -> isize;
        fn DestroyWindow(hwnd: isize) -> i32;
        fn GetMessageW(msg: *mut MsgW, hwnd: isize, min: u32, max: u32) -> i32;
        fn TranslateMessage(msg: *const MsgW) -> i32;
        fn DispatchMessageW(msg: *const MsgW) -> isize;
        fn PostMessageW(hwnd: isize, msg: u32, wparam: usize, lparam: isize) -> i32;
        fn PostQuitMessage(code: i32);
        fn LoadImageW(inst: isize, name: *const u16, kind: u32, cx: i32, cy: i32, flags: u32) -> isize;
        fn LoadIconW(inst: isize, name: *const u16) -> isize;
        fn DestroyIcon(icon: isize) -> i32;
        fn CreatePopupMenu() -> isize;
        fn AppendMenuW(menu: isize, flags: u32, id: usize, item: *const u16) -> i32;
        fn DestroyMenu(menu: isize) -> i32;
        fn TrackPopupMenu(menu: isize, flags: u32, x: i32, y: i32, reserved: i32, hwnd: isize, rect: *const c_void) -> u32;
        fn GetCursorPos(pt: *mut PointW) -> i32;
        fn SetForegroundWindow(hwnd: isize) -> i32;
        fn RegisterHotKey(hwnd: isize, id: i32, modifiers: u32, vk: u32) -> i32;
        fn UnregisterHotKey(hwnd: isize, id: i32) -> i32;
        fn ShowWindowAsync(hwnd: isize, cmd: i32) -> i32;
        fn IsIconic(hwnd: isize) -> i32;
        fn IsWindowVisible(hwnd: isize) -> i32;
    }

    #[link(name = "shell32")]
    unsafe extern "system" {
        fn Shell_NotifyIconW(message: u32, data: *const NotifyIconDataW) -> i32;
    }

    #[link(name = "ole32")]
    unsafe extern "system" {
        fn CoInitializeEx(reserved: *mut c_void, coinit: u32) -> i32;
        fn CoUninitialize();
        fn CoCreateInstance(
            rclsid: *const Guid,
            outer: *mut c_void,
            cls_context: u32,
            riid: *const Guid,
            ppv: *mut *mut c_void,
        ) -> i32;
    }

    struct HostState {
        tray_enabled: bool,
        media_keys_enabled: bool,
        accent: u32,
        tooltip: String,
        progress: Option<(f32, bool)>,
        tx: Option<UnboundedSender<DesktopEvent>>,
    }

    impl Default for HostState {
        fn default() -> Self {
            Self {
                tray_enabled: false,
                media_keys_enabled: false,
                accent: 0xff0033,
                tooltip: "WeTube Stream".into(),
                progress: None,
                tx: None,
            }
        }
    }

    struct ThreadRuntime {
        tray_added: bool,
        tray_icon: isize,
        tray_icon_owned: bool,
        tray_accent: u32,
        hotkeys_active: bool,
        taskbar: *mut c_void,
    }

    impl Default for ThreadRuntime {
        fn default() -> Self {
            Self {
                tray_added: false,
                tray_icon: 0,
                tray_icon_owned: false,
                tray_accent: 0,
                hotkeys_active: false,
                taskbar: std::ptr::null_mut(),
            }
        }
    }

    thread_local! {
        static RT: std::cell::RefCell<ThreadRuntime> = std::cell::RefCell::new(ThreadRuntime::default());
    }

    static STATE: OnceLock<Mutex<HostState>> = OnceLock::new();
    static HOST_HWND: AtomicIsize = AtomicIsize::new(0);
    static MAIN_HWND: AtomicIsize = AtomicIsize::new(0);
    static QUITTING: std::sync::atomic::AtomicBool = std::sync::atomic::AtomicBool::new(false);
    static HOST_THREAD: OnceLock<Mutex<Option<std::thread::JoinHandle<()>>>> = OnceLock::new();

    fn state() -> &'static Mutex<HostState> {
        STATE.get_or_init(|| Mutex::new(HostState::default()))
    }

    fn utf16_z(s: &str) -> Vec<u16> {
        s.encode_utf16().chain(std::iter::once(0)).collect()
    }

    fn fill_tip(buf: &mut [u16; 128], tip: &str) {
        buf.fill(0);
        for (dst, ch) in buf[..127].iter_mut().zip(tip.encode_utf16()) {
            *dst = ch;
        }
    }

    fn icon_resource_id(accent: u32) -> u16 {
        crate::ui::app_icon::ACCENTS
            .iter()
            .position(|a| *a == crate::ui::app_icon::icon_accent(accent))
            .map(|i| 101 + i as u16)
            .unwrap_or(101)
    }

    unsafe fn load_tray_icon(accent: u32) -> (isize, bool) {
        unsafe {
            let inst = GetModuleHandleW(std::ptr::null());
            let res_id = icon_resource_id(accent) as usize as *const u16;
            let h = LoadImageW(inst, res_id, IMAGE_ICON, 16, 16, 0);
            if h != 0 {
                (h, true)
            } else {
                (LoadIconW(0, IDI_APPLICATION as *const u16), false)
            }
        }
    }

    fn emit(ev: DesktopEvent) {
        if let Some(tx) = &state().lock().tx {
            let _ = tx.unbounded_send(ev);
        }
    }

    unsafe fn sync_tray(hwnd: isize) {
        let (enabled, accent, tip) = {
            let st = state().lock();
            (st.tray_enabled, st.accent, st.tooltip.clone())
        };
        RT.with(|rt| {
            let mut rt = rt.borrow_mut();
            let mut nid = NotifyIconDataW {
                cb_size: std::mem::size_of::<NotifyIconDataW>() as u32,
                h_wnd: hwnd,
                u_id: 1,
                u_flags: NIF_MESSAGE | NIF_ICON | NIF_TIP,
                u_callback_message: WM_TRAY,
                h_icon: 0,
                sz_tip: [0; 128],
                dw_state: 0,
                dw_state_mask: 0,
                sz_info: [0; 256],
                u_timeout_or_version: 0,
                sz_info_title: [0; 64],
                dw_info_flags: 0,
                guid_item: [0; 16],
                h_balloon_icon: 0,
            };
            if enabled {
                if rt.tray_icon == 0 || rt.tray_accent != accent {
                    if rt.tray_icon != 0 && rt.tray_icon_owned {
                        unsafe { DestroyIcon(rt.tray_icon) };
                    }
                    let (icon_h, owned) = unsafe { load_tray_icon(accent) };
                    rt.tray_icon = icon_h;
                    rt.tray_icon_owned = owned;
                    rt.tray_accent = accent;
                }
                nid.h_icon = rt.tray_icon;
                fill_tip(&mut nid.sz_tip, &truncate_tray_tip(&tip));
                let op = if rt.tray_added { NIM_MODIFY } else { NIM_ADD };
                if unsafe { Shell_NotifyIconW(op, &nid) } != 0 {
                    rt.tray_added = true;
                }
            } else if rt.tray_added {
                unsafe { Shell_NotifyIconW(NIM_DELETE, &nid) };
                rt.tray_added = false;
            }
        });
    }

    unsafe fn sync_hotkeys(hwnd: isize) {
        let enabled = state().lock().media_keys_enabled;
        RT.with(|rt| {
            let mut rt = rt.borrow_mut();
            if enabled && !rt.hotkeys_active {
                unsafe {
                    RegisterHotKey(hwnd, HK_PLAY_PAUSE, MOD_NOREPEAT, VK_MEDIA_PLAY_PAUSE);
                    RegisterHotKey(hwnd, HK_NEXT, MOD_NOREPEAT, VK_MEDIA_NEXT_TRACK);
                    RegisterHotKey(hwnd, HK_PREV, MOD_NOREPEAT, VK_MEDIA_PREV_TRACK);
                    RegisterHotKey(hwnd, HK_STOP, MOD_NOREPEAT, VK_MEDIA_STOP);
                }
                rt.hotkeys_active = true;
            } else if !enabled && rt.hotkeys_active {
                for id in [HK_PLAY_PAUSE, HK_NEXT, HK_PREV, HK_STOP] {
                    unsafe { UnregisterHotKey(hwnd, id) };
                }
                rt.hotkeys_active = false;
            }
        });
    }

    unsafe fn ensure_taskbar() -> *mut c_void {
        RT.with(|rt| {
            let mut rt = rt.borrow_mut();
            if !rt.taskbar.is_null() {
                return rt.taskbar;
            }
            let mut ptr: *mut c_void = std::ptr::null_mut();
            let hr = unsafe { CoCreateInstance(&CLSID_TASKBAR_LIST, std::ptr::null_mut(), CLSCTX_INPROC_SERVER, &IID_ITASKBAR_LIST3, &mut ptr) };
            if hr >= 0 && !ptr.is_null() {
                let vtbl = unsafe { *(ptr as *const *const *const c_void) };
                let hr_init: unsafe extern "system" fn(*mut c_void) -> i32 = unsafe { std::mem::transmute(*vtbl.add(3)) };
                if unsafe { hr_init(ptr) } >= 0 {
                    rt.taskbar = ptr;
                } else {
                    let release: unsafe extern "system" fn(*mut c_void) -> u32 = unsafe { std::mem::transmute(*vtbl.add(2)) };
                    unsafe { release(ptr) };
                }
            }
            rt.taskbar
        })
    }

    unsafe fn sync_progress() {
        let main = MAIN_HWND.load(Ordering::SeqCst);
        if main == 0 {
            return;
        }
        let tb = unsafe { ensure_taskbar() };
        if tb.is_null() {
            return;
        }
        let progress = state().lock().progress;
        let vtbl = unsafe { *(tb as *const *const *const c_void) };
        let set_val: unsafe extern "system" fn(*mut c_void, isize, u64, u64) -> i32 = unsafe { std::mem::transmute(*vtbl.add(9)) };
        let set_state: unsafe extern "system" fn(*mut c_void, isize, u32) -> i32 = unsafe { std::mem::transmute(*vtbl.add(10)) };
        match progress {
            Some((frac, error)) => {
                let state_flag = if error { TBPF_ERROR } else { TBPF_NORMAL };
                unsafe {
                    set_state(tb, main, state_flag);
                    set_val(tb, main, taskbar_progress_units(frac), 1000);
                }
            }
            None => unsafe {
                set_state(tb, main, TBPF_NOPROGRESS);
            },
        }
    }

    unsafe fn show_tray_menu(hwnd: isize) {
        unsafe {
            let menu = CreatePopupMenu();
            if menu == 0 {
                return;
            }
            let entries = [
                (CMD_SHOW, "Show / Hide WeTube Stream"),
                (CMD_PLAY_PAUSE, "Play / Pause"),
                (CMD_NEXT, "Next video"),
                (CMD_MUTE, "Mute / Unmute"),
            ];
            for (cmd, label) in entries {
                let w = utf16_z(label);
                AppendMenuW(menu, MF_STRING, cmd as usize, w.as_ptr());
            }
            AppendMenuW(menu, MF_SEPARATOR, 0, std::ptr::null());
            let quit = utf16_z("Quit WeTube Stream");
            AppendMenuW(menu, MF_STRING, CMD_QUIT as usize, quit.as_ptr());

            let mut pt = PointW { x: 0, y: 0 };
            GetCursorPos(&mut pt);
            SetForegroundWindow(hwnd);
            let picked = TrackPopupMenu(menu, TPM_RIGHTBUTTON | TPM_NONOTIFY | TPM_RETURNCMD, pt.x, pt.y, 0, hwnd, std::ptr::null());
            DestroyMenu(menu);
            PostMessageW(hwnd, WM_NULL, 0, 0);

            match picked {
                CMD_SHOW => emit(DesktopEvent::ToggleWindow),
                CMD_PLAY_PAUSE => emit(DesktopEvent::PlayPause),
                CMD_NEXT => emit(DesktopEvent::Next),
                CMD_MUTE => emit(DesktopEvent::ToggleMute),
                CMD_QUIT => emit(DesktopEvent::Quit),
                _ => {}
            }
        }
    }

    unsafe fn teardown_runtime(hwnd: isize) {
        RT.with(|rt| {
            let mut rt = rt.borrow_mut();
            if rt.tray_added {
                let nid = NotifyIconDataW {
                    cb_size: std::mem::size_of::<NotifyIconDataW>() as u32,
                    h_wnd: hwnd,
                    u_id: 1,
                    u_flags: 0,
                    u_callback_message: 0,
                    h_icon: 0,
                    sz_tip: [0; 128],
                    dw_state: 0,
                    dw_state_mask: 0,
                    sz_info: [0; 256],
                    u_timeout_or_version: 0,
                    sz_info_title: [0; 64],
                    dw_info_flags: 0,
                    guid_item: [0; 16],
                    h_balloon_icon: 0,
                };
                unsafe { Shell_NotifyIconW(NIM_DELETE, &nid) };
                rt.tray_added = false;
            }
            if rt.tray_icon != 0 {
                if rt.tray_icon_owned {
                    unsafe { DestroyIcon(rt.tray_icon) };
                }
                rt.tray_icon = 0;
                rt.tray_icon_owned = false;
            }
            if rt.hotkeys_active {
                for id in [HK_PLAY_PAUSE, HK_NEXT, HK_PREV, HK_STOP] {
                    unsafe { UnregisterHotKey(hwnd, id) };
                }
                rt.hotkeys_active = false;
            }
            if !rt.taskbar.is_null() {
                let vtbl = unsafe { *(rt.taskbar as *const *const *const c_void) };
                let release: unsafe extern "system" fn(*mut c_void) -> u32 = unsafe { std::mem::transmute(*vtbl.add(2)) };
                unsafe { release(rt.taskbar) };
                rt.taskbar = std::ptr::null_mut();
            }
        });
    }

    unsafe extern "system" fn wnd_proc(hwnd: isize, msg: u32, wparam: usize, lparam: isize) -> isize {
        match msg {
            WM_TRAY => {
                let ev = (lparam as u32) & 0xFFFF;
                match ev {
                    WM_LBUTTONUP | WM_LBUTTONDBLCLK => emit(DesktopEvent::ToggleWindow),
                    WM_RBUTTONUP | WM_CONTEXTMENU => unsafe { show_tray_menu(hwnd) },
                    _ => {}
                }
                0
            }
            WM_HOTKEY => {
                match wparam as i32 {
                    HK_PLAY_PAUSE => emit(DesktopEvent::PlayPause),
                    HK_NEXT => emit(DesktopEvent::Next),
                    HK_PREV => emit(DesktopEvent::Prev),
                    HK_STOP => emit(DesktopEvent::Stop),
                    _ => {}
                }
                0
            }
            WM_SYNC => unsafe {
                sync_tray(hwnd);
                sync_hotkeys(hwnd);
                0
            },
            WM_PROGRESS => unsafe {
                sync_progress();
                0
            },
            WM_SHUTDOWN => unsafe {
                teardown_runtime(hwnd);
                DestroyWindow(hwnd);
                PostQuitMessage(0);
                HOST_HWND.store(0, Ordering::SeqCst);
                0
            },
            _ => unsafe { DefWindowProcW(hwnd, msg, wparam, lparam) },
        }
    }

    pub fn start() -> Option<UnboundedReceiver<DesktopEvent>> {
        let (tx, rx) = unbounded();
        state().lock().tx = Some(tx);
        let handle = std::thread::Builder::new()
            .name("wetube-os-desktop".into())
            .spawn(|| unsafe {
                let _ = CoInitializeEx(std::ptr::null_mut(), COINIT_APARTMENTTHREADED);
                let inst = GetModuleHandleW(std::ptr::null());
                let cls = utf16_z("WeTubeStreamDesktopHost");
                let wc = WndClassW {
                    style: 0,
                    lpfn_wnd_proc: wnd_proc,
                    cb_cls_extra: 0,
                    cb_wnd_extra: 0,
                    h_instance: inst,
                    h_icon: 0,
                    h_cursor: 0,
                    hbr_background: 0,
                    lpsz_menu_name: std::ptr::null(),
                    lpsz_class_name: cls.as_ptr(),
                };
                RegisterClassW(&wc);
                let hwnd = CreateWindowExW(
                    0,
                    cls.as_ptr(),
                    cls.as_ptr(),
                    0,
                    0,
                    0,
                    0,
                    0,
                    HWND_MESSAGE,
                    0,
                    inst,
                    std::ptr::null_mut(),
                );
                if hwnd == 0 {
                    CoUninitialize();
                    return;
                }
                HOST_HWND.store(hwnd, Ordering::SeqCst);
                sync_tray(hwnd);
                sync_hotkeys(hwnd);
                let mut msg = std::mem::zeroed::<MsgW>();
                while GetMessageW(&mut msg, 0, 0, 0) > 0 {
                    TranslateMessage(&msg);
                    DispatchMessageW(&msg);
                }
                CoUninitialize();
            })
            .ok()?;
        *HOST_THREAD.get_or_init(|| Mutex::new(None)).lock() = Some(handle);
        Some(rx)
    }

    fn hwnd_of(window: &Window) -> Option<isize> {
        let h = HasWindowHandle::window_handle(window).ok()?;
        match h.as_raw() {
            RawWindowHandle::Win32(w) => Some(w.hwnd.get()),
            _ => None,
        }
    }

    pub fn set_main_window(window: &Window) {
        if let Some(h) = hwnd_of(window) {
            MAIN_HWND.store(h, Ordering::SeqCst);
            let host = HOST_HWND.load(Ordering::SeqCst);
            if host != 0 {
                unsafe { PostMessageW(host, WM_PROGRESS, 0, 0) };
            }
        }
    }

    pub fn sync_settings(tray_enabled: bool, media_keys_enabled: bool, accent: u32) {
        {
            let mut st = state().lock();
            st.tray_enabled = tray_enabled;
            st.media_keys_enabled = media_keys_enabled;
            st.accent = accent;
        }
        let host = HOST_HWND.load(Ordering::SeqCst);
        if host != 0 {
            unsafe { PostMessageW(host, WM_SYNC, 0, 0) };
        }
    }

    pub fn set_tray_tooltip(text: &str) {
        {
            let mut st = state().lock();
            st.tooltip = truncate_tray_tip(text);
            if !st.tray_enabled {
                return;
            }
        }
        let host = HOST_HWND.load(Ordering::SeqCst);
        if host != 0 {
            unsafe { PostMessageW(host, WM_SYNC, 0, 0) };
        }
    }

    pub fn set_taskbar_progress(fraction: Option<f32>, error: bool) {
        state().lock().progress = fraction.map(|f| (f.clamp(0.0, 1.0), error));
        let host = HOST_HWND.load(Ordering::SeqCst);
        if host != 0 {
            unsafe { PostMessageW(host, WM_PROGRESS, 0, 0) };
        }
    }

    pub fn hide_main_window(window: &Window) {
        if let Some(hwnd) = hwnd_of(window) {
            unsafe { ShowWindowAsync(hwnd, SW_HIDE) };
        }
    }

    pub fn show_main_window(window: &Window) {
        if let Some(hwnd) = hwnd_of(window) {
            unsafe {
                ShowWindowAsync(hwnd, SW_SHOW);
                if IsIconic(hwnd) != 0 {
                    ShowWindowAsync(hwnd, SW_RESTORE);
                }
                SetForegroundWindow(hwnd);
            }
        }
    }

    pub fn toggle_main_window(window: &Window) {
        if let Some(hwnd) = hwnd_of(window) {
            let visible = unsafe { IsWindowVisible(hwnd) != 0 && IsIconic(hwnd) == 0 };
            if visible {
                hide_main_window(window);
            } else {
                show_main_window(window);
            }
        }
    }

    pub fn mark_quitting() {
        QUITTING.store(true, Ordering::SeqCst);
    }

    pub fn is_quitting() -> bool {
        QUITTING.load(Ordering::SeqCst)
    }

    pub fn shutdown() {
        mark_quitting();
        let host = HOST_HWND.swap(0, Ordering::SeqCst);
        if host != 0 {
            unsafe { PostMessageW(host, WM_SHUTDOWN, 0, 0) };
        }
        if let Some(m) = HOST_THREAD.get()
            && let Some(h) = m.lock().take()
        {
            for _ in 0..30 {
                if h.is_finished() {
                    let _ = h.join();
                    return;
                }
                std::thread::sleep(std::time::Duration::from_millis(20));
            }
        }
    }
}

#[cfg(target_os = "linux")]
mod win {
    use super::DesktopEvent;
    use futures::channel::mpsc::{UnboundedReceiver, unbounded};
    use gpui_kit::Window;
    use std::sync::atomic::{AtomicBool, Ordering};

    static QUITTING: AtomicBool = AtomicBool::new(false);
    static MEDIA_KEYS_ENABLED: AtomicBool = AtomicBool::new(true);

    pub fn start() -> Option<UnboundedReceiver<DesktopEvent>> {
        let (tx, rx) = unbounded();
        // Lightweight MPRIS2/playerctl bridge for Linux desktop media keys (no external crates).
        std::thread::Builder::new()
            .name("wetube-linux-media".into())
            .spawn(move || {
                let mut child = std::process::Command::new("dbus-monitor")
                    .args([
                        "--session",
                        "type='signal',interface='org.mpris.MediaPlayer2.Player'",
                    ])
                    .stdout(std::process::Stdio::piped())
                    .stderr(std::process::Stdio::null())
                    .spawn();
                let Ok(ref mut proc) = child else { return };
                let Some(stdout) = proc.stdout.take() else { return };
                use std::io::BufRead;
                let reader = std::io::BufReader::new(stdout);
                for line in reader.lines().map_while(Result::ok) {
                    if QUITTING.load(Ordering::Relaxed) {
                        let _ = proc.kill();
                        break;
                    }
                    if !MEDIA_KEYS_ENABLED.load(Ordering::Relaxed) {
                        continue;
                    }
                    let ev = if line.contains("member=PlayPause") {
                        Some(DesktopEvent::PlayPause)
                    } else if line.contains("member=Next") {
                        Some(DesktopEvent::Next)
                    } else if line.contains("member=Previous") {
                        Some(DesktopEvent::Prev)
                    } else if line.contains("member=Stop") {
                        Some(DesktopEvent::Stop)
                    } else {
                        None
                    };
                    if let Some(ev) = ev {
                        let _ = tx.unbounded_send(ev);
                    }
                }
            })
            .ok();
        Some(rx)
    }

    pub fn set_main_window(_window: &Window) {}
    pub fn sync_settings(_tray_enabled: bool, media_keys_enabled: bool, _accent: u32) {
        MEDIA_KEYS_ENABLED.store(media_keys_enabled, Ordering::Relaxed);
    }
    pub fn set_tray_tooltip(_text: &str) {}
    pub fn set_taskbar_progress(_fraction: Option<f32>, _error: bool) {}
    pub fn hide_main_window(_window: &Window) {}
    pub fn show_main_window(window: &Window) {
        let _ = window;
    }
    pub fn toggle_main_window(_window: &Window) {}
    pub fn mark_quitting() {
        QUITTING.store(true, Ordering::SeqCst);
    }
    pub fn is_quitting() -> bool {
        QUITTING.load(Ordering::Relaxed)
    }
    pub fn shutdown() {
        QUITTING.store(true, Ordering::SeqCst);
    }
}

#[cfg(target_os = "macos")]
mod win {
    use super::DesktopEvent;
    use futures::channel::mpsc::UnboundedReceiver;
    use gpui_kit::Window;
    use std::sync::atomic::{AtomicBool, Ordering};

    static QUITTING: AtomicBool = AtomicBool::new(false);
    static MEDIA_KEYS_ENABLED: AtomicBool = AtomicBool::new(true);

    pub fn start() -> Option<UnboundedReceiver<DesktopEvent>> {
        None
    }
    pub fn set_main_window(_window: &Window) {}
    pub fn sync_settings(_tray_enabled: bool, media_keys_enabled: bool, _accent: u32) {
        MEDIA_KEYS_ENABLED.store(media_keys_enabled, Ordering::Relaxed);
    }
    pub fn set_tray_tooltip(_text: &str) {}
    pub fn set_taskbar_progress(_fraction: Option<f32>, _error: bool) {}
    pub fn hide_main_window(_window: &Window) {}
    pub fn show_main_window(window: &Window) {
        let _ = window;
    }
    pub fn toggle_main_window(_window: &Window) {}
    pub fn mark_quitting() {
        QUITTING.store(true, Ordering::SeqCst);
    }
    pub fn is_quitting() -> bool {
        QUITTING.load(Ordering::Relaxed)
    }
    pub fn shutdown() {
        QUITTING.store(true, Ordering::SeqCst);
    }
}

#[cfg(not(any(windows, target_os = "linux", target_os = "macos")))]
mod win {
    use super::DesktopEvent;
    use futures::channel::mpsc::UnboundedReceiver;
    use gpui_kit::Window;

    pub fn start() -> Option<UnboundedReceiver<DesktopEvent>> {
        None
    }
    pub fn set_main_window(_window: &Window) {}
    pub fn sync_settings(_tray_enabled: bool, _media_keys_enabled: bool, _accent: u32) {}
    pub fn set_tray_tooltip(_text: &str) {}
    pub fn set_taskbar_progress(_fraction: Option<f32>, _error: bool) {}
    pub fn hide_main_window(_window: &Window) {}
    pub fn show_main_window(window: &Window) {
        let _ = window;
    }
    pub fn toggle_main_window(_window: &Window) {}
    pub fn mark_quitting() {}
    pub fn is_quitting() -> bool {
        true
    }
    pub fn shutdown() {}
}

pub fn start() -> Option<UnboundedReceiver<DesktopEvent>> {
    win::start()
}

pub fn set_main_window(window: &Window) {
    win::set_main_window(window);
}

pub fn sync_settings(tray_enabled: bool, media_keys_enabled: bool, accent: u32) {
    win::sync_settings(tray_enabled, media_keys_enabled, accent);
}

pub fn set_tray_tooltip(text: &str) {
    win::set_tray_tooltip(text);
}

pub fn set_taskbar_progress(fraction: Option<f32>, error: bool) {
    win::set_taskbar_progress(fraction, error);
}

pub fn hide_main_window(window: &Window) {
    win::hide_main_window(window);
}

pub fn show_main_window(window: &Window) {
    win::show_main_window(window);
}

pub fn toggle_main_window(window: &Window) {
    win::toggle_main_window(window);
}

pub fn mark_quitting() {
    win::mark_quitting();
}

pub fn is_quitting() -> bool {
    win::is_quitting()
}

pub fn shutdown() {
    win::shutdown();
}

#[cfg(test)]
mod tests {
    use super::{taskbar_progress_units, truncate_tray_tip};

    #[test]
    fn tray_tooltip_normalizes_and_bounds_length() {
        assert_eq!(truncate_tray_tip("   \n\t "), "WeTube Stream");
        assert_eq!(truncate_tray_tip("Line 1\nLine 2\tPlaying"), "Line 1 Line 2 Playing");
        let long = "a".repeat(160);
        let truncated = truncate_tray_tip(&long);
        assert_eq!(truncated.chars().count(), 120);
        assert!(truncated.ends_with('…'));
    }

    #[test]
    fn taskbar_progress_clamps_and_handles_non_finite() {
        assert_eq!(taskbar_progress_units(-0.5), 0);
        assert_eq!(taskbar_progress_units(0.0), 0);
        assert_eq!(taskbar_progress_units(0.456), 456);
        assert_eq!(taskbar_progress_units(1.5), 1000);
        assert_eq!(taskbar_progress_units(f32::NAN), 0);
        assert_eq!(taskbar_progress_units(f32::INFINITY), 0);
    }
}
