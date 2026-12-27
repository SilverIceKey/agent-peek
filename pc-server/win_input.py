import ctypes
import time
from typing import Optional, Tuple

import win32api
import win32clipboard
import win32con
import win32gui
import win32process

from win_capture import WindowManager, get_monitor_rect

user32 = ctypes.windll.user32

# Win32 SendInput structures for direct Unicode typing without touching clipboard
INPUT_KEYBOARD = 1
KEYEVENTF_UNICODE = 0x0004
KEYEVENTF_KEYUP = 0x0002


class _MOUSEINPUT(ctypes.Structure):
    _fields_ = [
        ("dx", ctypes.c_long),
        ("dy", ctypes.c_long),
        ("mouseData", ctypes.c_ulong),
        ("dwFlags", ctypes.c_ulong),
        ("time", ctypes.c_ulong),
        ("dwExtraInfo", ctypes.c_void_p),
    ]


class _KEYBDINPUT(ctypes.Structure):
    _fields_ = [
        ("wVk", ctypes.c_ushort),
        ("wScan", ctypes.c_ushort),
        ("dwFlags", ctypes.c_ulong),
        ("time", ctypes.c_ulong),
        ("dwExtraInfo", ctypes.c_void_p),
    ]


class _INPUT_UNION(ctypes.Union):
    _fields_ = [("mi", _MOUSEINPUT), ("ki", _KEYBDINPUT)]


class _INPUT(ctypes.Structure):
    _fields_ = [("type", ctypes.c_ulong), ("union", _INPUT_UNION)]


def _send_unicode_text(text: str) -> None:
    """Types arbitrary Unicode text (Chinese, English, symbols, emojis) directly via SendInput."""
    utf16 = text.encode("utf-16-le")
    code_units = [int.from_bytes(utf16[i : i + 2], "little") for i in range(0, len(utf16), 2)]
    events = []
    for unit in code_units:
        if unit == 0x000A:  # '\n' -> Enter key
            down = _INPUT(type=INPUT_KEYBOARD, union=_INPUT_UNION(ki=_KEYBDINPUT(wVk=win32con.VK_RETURN, wScan=0, dwFlags=0)))
            up = _INPUT(type=INPUT_KEYBOARD, union=_INPUT_UNION(ki=_KEYBDINPUT(wVk=win32con.VK_RETURN, wScan=0, dwFlags=KEYEVENTF_KEYUP)))
            events.extend([down, up])
            continue
        if unit == 0x000D:
            continue
        down = _INPUT(type=INPUT_KEYBOARD, union=_INPUT_UNION(ki=_KEYBDINPUT(wVk=0, wScan=unit, dwFlags=KEYEVENTF_UNICODE)))
        up = _INPUT(type=INPUT_KEYBOARD, union=_INPUT_UNION(ki=_KEYBDINPUT(wVk=0, wScan=unit, dwFlags=KEYEVENTF_UNICODE | KEYEVENTF_KEYUP)))
        events.extend([down, up])
    if events:
        arr = (_INPUT * len(events))(*events)
        user32.SendInput(len(events), arr, ctypes.sizeof(_INPUT))

VK_MAP = {
    "enter": (win32con.VK_RETURN, []),
    "escape": (win32con.VK_ESCAPE, []),
    "esc": (win32con.VK_ESCAPE, []),
    "tab": (win32con.VK_TAB, []),
    "backspace": (win32con.VK_BACK, []),
    "up": (win32con.VK_UP, []),
    "down": (win32con.VK_DOWN, []),
    "left": (win32con.VK_LEFT, []),
    "right": (win32con.VK_RIGHT, []),
    "page_up": (win32con.VK_PRIOR, []),
    "page_down": (win32con.VK_NEXT, []),
    "space": (win32con.VK_SPACE, []),
    "win": (win32con.VK_LWIN, []),
    "win_d": (ord("D"), [win32con.VK_LWIN]),
    "win_e": (ord("E"), [win32con.VK_LWIN]),
    "alt_tab": (win32con.VK_TAB, [win32con.VK_MENU]),
    "alt_f4": (win32con.VK_F4, [win32con.VK_MENU]),
    "ctrl_shift_esc": (win32con.VK_ESCAPE, [win32con.VK_CONTROL, win32con.VK_SHIFT]),
    "ctrl_w": (ord("W"), [win32con.VK_CONTROL]),
    "ctrl_c": (ord("C"), [win32con.VK_CONTROL]),
    "ctrl_v": (ord("V"), [win32con.VK_CONTROL]),
    "ctrl_a": (ord("A"), [win32con.VK_CONTROL]),
    "ctrl_z": (ord("Z"), [win32con.VK_CONTROL]),
    "ctrl_enter": (win32con.VK_RETURN, [win32con.VK_CONTROL]),
    "shift_enter": (win32con.VK_RETURN, [win32con.VK_SHIFT]),
    "zoom_in": (0xBB, [win32con.VK_CONTROL]),      # Ctrl + '=' (Zoom In in VS Code/Cursor/Antigravity/Chrome)
    "zoom_out": (0xBD, [win32con.VK_CONTROL]),     # Ctrl + '-' (Zoom Out)
    "zoom_reset": (ord("0"), [win32con.VK_CONTROL]),
}


def activate_window(hwnd: int) -> bool:
    """Reliably brings target window to foreground on Windows 10/11."""
    if not win32gui.IsWindow(hwnd):
        return False
    if win32gui.IsIconic(hwnd):
        win32gui.ShowWindow(hwnd, win32con.SW_RESTORE)

    fg_hwnd = win32gui.GetForegroundWindow()
    if fg_hwnd == hwnd:
        return True

    try:
        # Pressing/releasing an Alt key unlocks SetForegroundWindow in Windows
        win32api.keybd_event(win32con.VK_MENU, 0, win32con.KEYEVENTF_EXTENDEDKEY, 0)
        win32api.keybd_event(
            win32con.VK_MENU,
            0,
            win32con.KEYEVENTF_EXTENDEDKEY | win32con.KEYEVENTF_KEYUP,
            0,
        )
        win32gui.SetForegroundWindow(hwnd)
    except Exception:
        try:
            fg_tid, _ = win32process.GetWindowThreadProcessId(fg_hwnd) if fg_hwnd else (0, 0)
            target_tid, _ = win32process.GetWindowThreadProcessId(hwnd)
            cur_tid = win32api.GetCurrentThreadId()
            if fg_tid and fg_tid != cur_tid:
                user32.AttachThreadInput(fg_tid, cur_tid, True)
            if target_tid and target_tid != cur_tid:
                user32.AttachThreadInput(target_tid, cur_tid, True)
            win32gui.BringWindowToTop(hwnd)
            win32gui.ShowWindow(hwnd, win32con.SW_SHOW)
            win32gui.SetForegroundWindow(hwnd)
            if fg_tid and fg_tid != cur_tid:
                user32.AttachThreadInput(fg_tid, cur_tid, False)
            if target_tid and target_tid != cur_tid:
                user32.AttachThreadInput(target_tid, cur_tid, False)
        except Exception:
            return False

    time.sleep(0.03)
    return True


def _map_rect_to_screen(
    rect: Tuple[int, int, int, int],
    nx: float,
    ny: float,
    crop: Optional[Tuple[float, float, float, float]] = None,
) -> Tuple[int, int]:
    l, t, r, b = rect
    w, h = r - l, b - t
    if crop is not None:
        cx, cy, cw, ch = crop
        full_nx = cx + max(0.0, min(1.0, nx)) * cw
        full_ny = cy + max(0.0, min(1.0, ny)) * ch
    else:
        full_nx = max(0.0, min(1.0, nx))
        full_ny = max(0.0, min(1.0, ny))
    sx = int(l + full_nx * w)
    sy = int(t + full_ny * h)
    return sx, sy


def _click_screen_pos(sx: int, sy: int, button: str = "left") -> None:
    win32api.SetCursorPos((sx, sy))
    time.sleep(0.015)
    if button == "right":
        win32api.mouse_event(win32con.MOUSEEVENTF_RIGHTDOWN, sx, sy, 0, 0)
        win32api.mouse_event(win32con.MOUSEEVENTF_RIGHTUP, sx, sy, 0, 0)
    elif button == "double":
        for _ in range(2):
            win32api.mouse_event(win32con.MOUSEEVENTF_LEFTDOWN, sx, sy, 0, 0)
            win32api.mouse_event(win32con.MOUSEEVENTF_LEFTUP, sx, sy, 0, 0)
            time.sleep(0.04)
    else:
        win32api.mouse_event(win32con.MOUSEEVENTF_LEFTDOWN, sx, sy, 0, 0)
        win32api.mouse_event(win32con.MOUSEEVENTF_LEFTUP, sx, sy, 0, 0)


def send_click(
    hwnd: Optional[int],
    nx: float,
    ny: float,
    button: str = "left",
    crop: Optional[Tuple[float, float, float, float]] = None,
    monitor_id: Optional[int] = None,
) -> bool:
    if monitor_id is not None:
        rect = get_monitor_rect(monitor_id)
    else:
        if hwnd is None or not activate_window(hwnd):
            return False
        rect = WindowManager.get_window_rect(hwnd)
    sx, sy = _map_rect_to_screen(rect, nx, ny, crop)
    _click_screen_pos(sx, sy, button)
    return True


def move_cursor_relative(dx: int, dy: int) -> Tuple[int, int]:
    """Moves mouse cursor by relative pixel delta (for UU-style touchpad mode)."""
    cx, cy = win32api.GetCursorPos()
    nx, ny = cx + dx, cy + dy
    win32api.SetCursorPos((nx, ny))
    return nx, ny


def click_at_current_cursor(button: str = "left") -> bool:
    cx, cy = win32api.GetCursorPos()
    _click_screen_pos(cx, cy, button)
    return True


def mouse_button_down(button: str = "left") -> bool:
    cx, cy = win32api.GetCursorPos()
    flag = win32con.MOUSEEVENTF_RIGHTDOWN if button == "right" else win32con.MOUSEEVENTF_LEFTDOWN
    win32api.mouse_event(flag, cx, cy, 0, 0)
    return True


def mouse_button_up(button: str = "left") -> bool:
    cx, cy = win32api.GetCursorPos()
    flag = win32con.MOUSEEVENTF_RIGHTUP if button == "right" else win32con.MOUSEEVENTF_LEFTUP
    win32api.mouse_event(flag, cx, cy, 0, 0)
    return True


def scroll_at_current_cursor(delta: int) -> bool:
    cx, cy = win32api.GetCursorPos()
    win32api.mouse_event(win32con.MOUSEEVENTF_WHEEL, cx, cy, int(delta * 120), 0)
    return True


def send_scroll(
    hwnd: Optional[int],
    nx: float,
    ny: float,
    delta: int,
    crop: Optional[Tuple[float, float, float, float]] = None,
    monitor_id: Optional[int] = None,
) -> bool:
    """delta > 0 scrolls up, delta < 0 scrolls down (in wheel notches, scaled by 120)."""
    if monitor_id is not None:
        rect = get_monitor_rect(monitor_id)
    else:
        if hwnd is None or not activate_window(hwnd):
            return False
        rect = WindowManager.get_window_rect(hwnd)
    sx, sy = _map_rect_to_screen(rect, nx, ny, crop)
    win32api.SetCursorPos((sx, sy))
    wheel_amount = int(delta * 120)
    win32api.mouse_event(win32con.MOUSEEVENTF_WHEEL, sx, sy, wheel_amount, 0)
    return True


def _press_vk(vk: int, modifiers: list) -> None:
    for mod in modifiers:
        win32api.keybd_event(mod, 0, 0, 0)
    win32api.keybd_event(vk, 0, 0, 0)
    time.sleep(0.015)
    win32api.keybd_event(vk, 0, win32con.KEYEVENTF_KEYUP, 0)
    for mod in reversed(modifiers):
        win32api.keybd_event(mod, 0, win32con.KEYEVENTF_KEYUP, 0)


def send_key(hwnd: Optional[int], key_name: str) -> bool:
    spec = VK_MAP.get(key_name.lower())
    if not spec:
        return False
    if hwnd is not None and not activate_window(hwnd):
        return False
    vk, mods = spec
    _press_vk(vk, mods)
    return True


def get_clipboard_text() -> str:
    """Safely reads current Unicode text from Windows clipboard."""
    for _ in range(3):
        try:
            win32clipboard.OpenClipboard()
            try:
                if win32clipboard.IsClipboardFormatAvailable(win32con.CF_UNICODETEXT):
                    data = win32clipboard.GetClipboardData(win32con.CF_UNICODETEXT)
                    return str(data) if data is not None else ""
                return ""
            finally:
                win32clipboard.CloseClipboard()
        except Exception:
            time.sleep(0.03)
    return ""


def set_clipboard_text(text: str) -> bool:
    """Safely writes Unicode text to Windows clipboard."""
    for _ in range(3):
        try:
            win32clipboard.OpenClipboard()
            try:
                win32clipboard.EmptyClipboard()
                win32clipboard.SetClipboardData(win32con.CF_UNICODETEXT, text)
                return True
            finally:
                win32clipboard.CloseClipboard()
        except Exception:
            time.sleep(0.03)
    return False


def send_text(hwnd: Optional[int], text: str, press_enter: bool = False) -> bool:
    """
    Types arbitrary Unicode text (Chinese, English, symbols) directly into the focused PC screen
    via Win32 SendInput(KEYEVENTF_UNICODE) without disturbing the Windows clipboard.
    """
    if not text:
        return False
    if hwnd is not None and not activate_window(hwnd):
        return False

    _send_unicode_text(text)
    if press_enter:
        time.sleep(0.03)
        _press_vk(win32con.VK_RETURN, [])
    return True
