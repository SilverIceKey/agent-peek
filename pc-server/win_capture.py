import ctypes
import ctypes.wintypes as wintypes
import io
import threading
from dataclasses import dataclass
from typing import Dict, List, Optional, Tuple

import mss
import psutil
import win32api
import win32con
import win32gui
import win32process
import win32ui
from PIL import Image, ImageChops, ImageDraw

# Make process Per-Monitor DPI Aware V2 so window rects and PrintWindow match physical pixels.
try:
    ctypes.windll.user32.SetProcessDpiAwarenessContext(ctypes.c_void_p(-4))
except Exception:
    try:
        ctypes.windll.shcore.SetProcessDpiAwareness(2)
    except Exception:
        pass

user32 = ctypes.windll.user32
dwmapi = ctypes.windll.dwmapi

PW_RENDERFULLCONTENT = 0x00000002
DWMWA_EXTENDED_FRAME_BOUNDS = 9
DWMWA_CLOAKED = 14

# Prioritize AI IDEs / Agent clients / Terminals / Browsers at the top of the list.
PRIORITY_PROCESSES = {
    "antigravity.exe": 100,
    "cursor.exe": 95,
    "code.exe": 90,
    "windsurf.exe": 90,
    "zed.exe": 85,
    "trae.exe": 85,
    "kiro.exe": 85,
    "idea64.exe": 80,
    "pycharm64.exe": 80,
    "studio64.exe": 80,
    "windowsterminal.exe": 75,
    "powershell.exe": 70,
    "pwsh.exe": 70,
    "cmd.exe": 65,
    "chrome.exe": 50,
    "msedge.exe": 50,
    "firefox.exe": 50,
}

IGNORED_CLASSES = {
    "Progman",
    "WorkerW",
    "Shell_TrayWnd",
    "Shell_SecondaryTrayWnd",
    "Windows.UI.Core.CoreWindow",
    "ApplicationFrameWindow",
}

IGNORED_PROCESSES = {
    "textinputhost.exe",
    "searchhost.exe",
    "startmenuexperiencehost.exe",
    "shellexperiencehost.exe",
    "lockapp.exe",
    "systemsettings.exe",
}


@dataclass
class MonitorInfo:
    id: int
    name: str
    left: int
    top: int
    width: int
    height: int


def list_monitors() -> List[MonitorInfo]:
    """Returns physical monitors (1..N) plus combined virtual desktop (0) when multi-monitor."""
    monitors: List[MonitorInfo] = []
    try:
        with mss.mss() as sct:
            raw = sct.monitors
            # raw[0] is virtual bounding box of all monitors; raw[1..] are individual monitors
            for idx in range(1, len(raw)):
                m = raw[idx]
                label = f"主显示器 (屏幕 {idx})" if idx == 1 else f"扩展显示器 (屏幕 {idx})"
                monitors.append(
                    MonitorInfo(
                        id=idx,
                        name=label,
                        left=int(m["left"]),
                        top=int(m["top"]),
                        width=int(m["width"]),
                        height=int(m["height"]),
                    )
                )
            if len(raw) > 2:
                m0 = raw[0]
                monitors.append(
                    MonitorInfo(
                        id=0,
                        name="全部屏幕拼接",
                        left=int(m0["left"]),
                        top=int(m0["top"]),
                        width=int(m0["width"]),
                        height=int(m0["height"]),
                    )
                )
    except Exception:
        w = user32.GetSystemMetrics(0)
        h = user32.GetSystemMetrics(1)
        monitors.append(MonitorInfo(id=1, name="主显示器", left=0, top=0, width=w, height=h))
    return monitors


def get_monitor_rect(monitor_id: int) -> Tuple[int, int, int, int]:
    """Returns (left, top, right, bottom) for monitor_id (0=all, 1..N=individual)."""
    try:
        with mss.mss() as sct:
            raw = sct.monitors
            idx = monitor_id if 0 <= monitor_id < len(raw) else (1 if len(raw) > 1 else 0)
            m = raw[idx]
            l, t = int(m["left"]), int(m["top"])
            return l, t, l + int(m["width"]), t + int(m["height"])
    except Exception:
        w = user32.GetSystemMetrics(0)
        h = user32.GetSystemMetrics(1)
        return 0, 0, w, h


def draw_cursor_overlay(img: Image.Image, origin_x: int, origin_y: int) -> Tuple[int, int]:
    """Draws a crisp mouse cursor arrow onto img if cursor lies inside [origin_x..+w, origin_y..+h]."""
    try:
        cx, cy = win32api.GetCursorPos()
    except Exception:
        return -1, -1
    rx = cx - origin_x
    ry = cy - origin_y
    w, h = img.size
    if 0 <= rx < w and 0 <= ry < h:
        draw = ImageDraw.Draw(img)
        # Classic pointer arrow polygon scaled slightly for readability on mobile
        s = 1.25
        pts = [
            (rx, ry),
            (rx, ry + int(18 * s)),
            (rx + int(4.5 * s), ry + int(14 * s)),
            (rx + int(8 * s), ry + int(20 * s)),
            (rx + int(10.5 * s), ry + int(18.5 * s)),
            (rx + int(7 * s), ry + int(12.5 * s)),
            (rx + int(13 * s), ry + int(12.5 * s)),
        ]
        draw.polygon(pts, fill=(255, 255, 255), outline=(15, 23, 42))
    return cx, cy


def capture_monitor_image(monitor_id: int = 1, include_cursor: bool = True) -> Optional[Image.Image]:
    """Captures the entire monitor desktop via mss (fast, includes taskbar & all windows)."""
    try:
        with mss.mss() as sct:
            raw = sct.monitors
            idx = monitor_id if 0 <= monitor_id < len(raw) else (1 if len(raw) > 1 else 0)
            m = raw[idx]
            shot = sct.grab(m)
            img = Image.frombytes("RGB", shot.size, shot.bgra, "raw", "BGRX")
            if include_cursor:
                draw_cursor_overlay(img, int(m["left"]), int(m["top"]))
            return img
    except Exception:
        return None


@dataclass
class WindowInfo:
    hwnd: int
    title: str
    process_name: str
    pid: int
    x: int
    y: int
    width: int
    height: int
    minimized: bool
    priority: int
    is_portrait_adapted: bool = False


class WindowManager:
    def __init__(self) -> None:
        self._saved_rects: Dict[int, Tuple[int, int, int, int, bool]] = {}
        self._lock = threading.Lock()

    @staticmethod
    def _is_cloaked(hwnd: int) -> bool:
        cloaked = ctypes.c_int(0)
        res = dwmapi.DwmGetWindowAttribute(
            wintypes.HWND(hwnd),
            wintypes.DWORD(DWMWA_CLOAKED),
            ctypes.byref(cloaked),
            ctypes.sizeof(cloaked),
        )
        return res == 0 and cloaked.value != 0

    @staticmethod
    def get_window_rect(hwnd: int) -> Tuple[int, int, int, int]:
        """Returns (left, top, right, bottom) in physical screen pixels."""
        rect = wintypes.RECT()
        res = dwmapi.DwmGetWindowAttribute(
            wintypes.HWND(hwnd),
            wintypes.DWORD(DWMWA_EXTENDED_FRAME_BOUNDS),
            ctypes.byref(rect),
            ctypes.sizeof(rect),
        )
        if res == 0 and (rect.right - rect.left) > 0 and (rect.bottom - rect.top) > 0:
            return rect.left, rect.top, rect.right, rect.bottom
        return win32gui.GetWindowRect(hwnd)

    def list_windows(self) -> List[WindowInfo]:
        results: List[WindowInfo] = []

        def _enum_cb(hwnd: int, _extra) -> bool:
            if not win32gui.IsWindowVisible(hwnd):
                return True
            if self._is_cloaked(hwnd):
                return True
            title = win32gui.GetWindowText(hwnd).strip()
            if not title:
                return True
            cls = win32gui.GetClassName(hwnd)
            if cls in IGNORED_CLASSES:
                return True

            ex_style = win32gui.GetWindowLong(hwnd, win32con.GWL_EXSTYLE)
            if ex_style & win32con.WS_EX_TOOLWINDOW:
                return True

            minimized = bool(win32gui.IsIconic(hwnd))
            try:
                if minimized:
                    placement = win32gui.GetWindowPlacement(hwnd)
                    l, t, r, b = placement[4]
                else:
                    l, t, r, b = self.get_window_rect(hwnd)
            except Exception:
                return True

            w, h = r - l, b - t
            if w < 120 or h < 80:
                return True

            try:
                _, pid = win32process.GetWindowThreadProcessId(hwnd)
                proc_name = psutil.Process(pid).name()
            except Exception:
                pid = 0
                proc_name = "unknown"

            proc_lower = proc_name.lower()
            if proc_lower in IGNORED_PROCESSES:
                return True

            priority = PRIORITY_PROCESSES.get(proc_lower, 10)
            if any(k in title.lower() for k in ("antigravity", "cursor", "visual studio code", "claude", "codex", "agent")):
                priority = max(priority, 92)
            if minimized:
                priority -= 30

            with self._lock:
                adapted = hwnd in self._saved_rects

            results.append(
                WindowInfo(
                    hwnd=hwnd,
                    title=title,
                    process_name=proc_name,
                    pid=pid,
                    x=l,
                    y=t,
                    width=w,
                    height=h,
                    minimized=minimized,
                    priority=priority,
                    is_portrait_adapted=adapted,
                )
            )
            return True

        win32gui.EnumWindows(_enum_cb, None)
        results.sort(key=lambda w: (-w.priority, w.title.lower()))
        return results

    def is_portrait_adapted(self, hwnd: int) -> bool:
        with self._lock:
            return hwnd in self._saved_rects

    def set_portrait_mode(self, hwnd: int, enable: bool, aspect: float = 0.54) -> bool:
        """
        Temporarily resizes the target window to a phone-friendly portrait aspect ratio
        (width / height ~= aspect), saving the original rect for restoration.
        """
        if not win32gui.IsWindow(hwnd):
            return False

        if not enable:
            return self.restore_window_rect(hwnd)

        with self._lock:
            if hwnd not in self._saved_rects:
                was_max = bool(win32gui.GetWindowPlacement(hwnd)[1] == win32con.SW_SHOWMAXIMIZED)
                if was_max:
                    # Save normal rect from placement
                    l, t, r, b = win32gui.GetWindowPlacement(hwnd)[4]
                else:
                    l, t, r, b = win32gui.GetWindowRect(hwnd)
                self._saved_rects[hwnd] = (l, t, r - l, b - t, was_max)

        # Un-minimize / un-maximize first so SetWindowPos takes effect
        win32gui.ShowWindow(hwnd, win32con.SW_RESTORE)

        # Get work area of the monitor containing this window
        monitor = win32api_monitor_work_area(hwnd)
        ml, mt, mr, mb = monitor
        mw, mh = mr - ml, mb - mt

        target_h = int(mh * 0.94)
        clamped_aspect = max(0.42, min(0.75, aspect))
        target_w = max(460, min(int(target_h * clamped_aspect), int(mw * 0.65)))

        target_x = ml + max(0, (mw - target_w) // 2)
        target_y = mt + max(0, (mh - target_h) // 2)

        win32gui.SetWindowPos(
            hwnd,
            win32con.HWND_TOP,
            target_x,
            target_y,
            target_w,
            target_h,
            win32con.SWP_SHOWWINDOW,
        )
        return True

    def restore_window_rect(self, hwnd: int) -> bool:
        with self._lock:
            saved = self._saved_rects.pop(hwnd, None)
        if not saved or not win32gui.IsWindow(hwnd):
            return False
        x, y, w, h, was_max = saved
        win32gui.ShowWindow(hwnd, win32con.SW_RESTORE)
        win32gui.SetWindowPos(
            hwnd,
            win32con.HWND_TOP,
            x,
            y,
            w,
            h,
            win32con.SWP_NOZORDER | win32con.SWP_SHOWWINDOW,
        )
        if was_max:
            win32gui.ShowWindow(hwnd, win32con.SW_MAXIMIZE)
        return True

    def restore_all(self) -> None:
        with self._lock:
            hwnds = list(self._saved_rects.keys())
        for hwnd in hwnds:
            try:
                self.restore_window_rect(hwnd)
            except Exception:
                pass


def win32api_monitor_work_area(hwnd: int) -> Tuple[int, int, int, int]:
    """Returns work area (left, top, right, bottom) of the monitor hosting hwnd."""
    import win32api

    try:
        hmon = win32api.MonitorFromWindow(hwnd, win32con.MONITOR_DEFAULTTONEAREST)
        info = win32api.GetMonitorInfo(hmon)
        return info["Work"]
    except Exception:
        w = user32.GetSystemMetrics(0)
        h = user32.GetSystemMetrics(1)
        return 0, 0, w, h


def _is_mostly_black(img: Image.Image) -> bool:
    """Quickly checks if a PrintWindow capture failed and returned an all-black frame."""
    small = img.resize((32, 32))
    extrema = small.getextrema()
    # extrema is ((minR, maxR), (minG, maxG), (minB, maxB))
    return all(hi <= 2 for _, hi in extrema)


def capture_window_image(hwnd: int, include_cursor: bool = True) -> Optional[Image.Image]:
    """
    Captures only the target window using PrintWindow(PW_RENDERFULLCONTENT).
    Falls back to mss screen-region crop if PrintWindow returns a black frame.
    """
    if not win32gui.IsWindow(hwnd):
        return None
    if win32gui.IsIconic(hwnd):
        return None

    try:
        l, t, r, b = win32gui.GetWindowRect(hwnd)
        ext_l, ext_t, ext_r, ext_b = WindowManager.get_window_rect(hwnd)
    except Exception:
        return None

    w, h = r - l, b - t
    if w <= 0 or h <= 0:
        return None

    img: Optional[Image.Image] = None
    hwnd_dc = None
    mfc_dc = None
    save_dc = None
    bitmap = None

    try:
        hwnd_dc = win32gui.GetWindowDC(hwnd)
        mfc_dc = win32ui.CreateDCFromHandle(hwnd_dc)
        save_dc = mfc_dc.CreateCompatibleDC()
        bitmap = win32ui.CreateBitmap()
        bitmap.CreateCompatibleBitmap(mfc_dc, w, h)
        save_dc.SelectObject(bitmap)

        ok = user32.PrintWindow(hwnd, save_dc.GetSafeHdc(), PW_RENDERFULLCONTENT)
        if ok:
            bmpinfo = bitmap.GetInfo()
            bmpstr = bitmap.GetBitmapBits(True)
            full_img = Image.frombuffer(
                "RGB",
                (bmpinfo["bmWidth"], bmpinfo["bmHeight"]),
                bmpstr,
                "raw",
                "BGRX",
                0,
                1,
            )
            # Trim invisible DWM shadow borders to match extended frame bounds
            crop_l = max(0, ext_l - l)
            crop_t = max(0, ext_t - t)
            crop_r = min(w, ext_r - l)
            crop_b = min(h, ext_b - t)
            if crop_r - crop_l > 50 and crop_b - crop_t > 50:
                img = full_img.crop((crop_l, crop_t, crop_r, crop_b))
            else:
                img = full_img
    except Exception:
        img = None
    finally:
        if bitmap is not None:
            try:
                win32gui.DeleteObject(bitmap.GetHandle())
            except Exception:
                pass
        if save_dc is not None:
            try:
                save_dc.DeleteDC()
            except Exception:
                pass
        if mfc_dc is not None:
            try:
                mfc_dc.DeleteDC()
            except Exception:
                pass
        if hwnd_dc is not None:
            try:
                win32gui.ReleaseDC(hwnd, hwnd_dc)
            except Exception:
                pass

    # Fallback to mss screen crop if PrintWindow returned black
    if img is None or _is_mostly_black(img):
        try:
            cw, ch = ext_r - ext_l, ext_b - ext_t
            if cw > 0 and ch > 0:
                with mss.mss() as sct:
                    shot = sct.grab({"left": ext_l, "top": ext_t, "width": cw, "height": ch})
                    img = Image.frombytes("RGB", shot.size, shot.bgra, "raw", "BGRX")
        except Exception:
            pass

    if img is not None and include_cursor:
        draw_cursor_overlay(img, ext_l, ext_t)

    return img


def encode_frame(
    img: Image.Image,
    crop: Optional[Tuple[float, float, float, float]] = None,
    max_width: int = 0,
    quality: int = 92,
    fmt: str = "jpeg",
    fast: bool = False,
) -> Tuple[bytes, int, int]:
    """Applies optional normalized crop (x, y, w, h), optional resize, and encodes PNG or JPEG."""
    w, h = img.size
    if crop is not None:
        cx, cy, cw, ch = crop
        cx = max(0.0, min(0.95, cx))
        cy = max(0.0, min(0.95, cy))
        cw = max(0.05, min(1.0 - cx, cw))
        ch = max(0.05, min(1.0 - cy, ch))
        x1 = int(w * cx)
        y1 = int(h * cy)
        x2 = int(w * (cx + cw))
        y2 = int(h * (cy + ch))
        if x2 - x1 >= 32 and y2 - y1 >= 32:
            img = img.crop((x1, y1, x2, y2))

    cw, ch = img.size
    if max_width > 0 and cw > max_width:
        scale = max_width / float(cw)
        resample = Image.Resampling.BILINEAR if fast else Image.Resampling.LANCZOS
        img = img.resize((max_width, max(1, int(ch * scale))), resample)

    buf = io.BytesIO()
    if fmt.lower() == "png" and not fast:
        img.save(buf, format="PNG", compress_level=1)
    else:
        # fast=True uses standard 4:2:0 JPEG for ultra-low-latency 24fps cursor/scroll motion;
        # fast=False uses 4:4:4 (subsampling=0) for razor-sharp static text.
        subsampling = 2 if fast else 0
        q = max(45, min(95, quality))
        img.save(buf, format="JPEG", quality=q, subsampling=subsampling, optimize=False)
    return buf.getvalue(), img.size[0], img.size[1]


def frames_similar(prev_thumb: Optional[Image.Image], curr_img: Image.Image) -> Tuple[bool, Image.Image]:
    """Fast downsampled pixel diff to avoid re-sending identical idle frames."""
    curr_thumb = curr_img.resize((64, 64))
    if prev_thumb is None or prev_thumb.size != curr_thumb.size:
        return False, curr_thumb
    diff = ImageChops.difference(prev_thumb, curr_thumb)
    if diff.getbbox() is None:
        return True, curr_thumb
    # Check max channel diff
    extrema = diff.getextrema()
    if all(hi <= 3 for _, hi in extrema):
        return True, curr_thumb
    return False, curr_thumb
