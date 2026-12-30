import argparse
import asyncio
import atexit
import json
import os
import socket
import sys
import time
from contextlib import asynccontextmanager
from dataclasses import asdict
from pathlib import Path
from typing import Optional, Tuple

_IS_WINDOWLESS = sys.stdout is None or sys.stderr is None
if _IS_WINDOWLESS:
    _log_path = Path(__file__).resolve().parent / "server.log"
    _log_file = open(_log_path, "a", encoding="utf-8", buffering=1)
    if sys.stdout is None:
        sys.stdout = _log_file
    if sys.stderr is None:
        sys.stderr = _log_file
else:
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    if hasattr(sys.stderr, "reconfigure"):
        sys.stderr.reconfigure(encoding="utf-8", errors="replace")

import uvicorn
from fastapi import FastAPI, HTTPException, Response, WebSocket, WebSocketDisconnect
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel

from discovery import DISCOVERY_PORT, DiscoveryResponder, get_lan_ips
from win_apps import launch_app, list_installed_apps
from win_capture import (
    WindowManager,
    capture_monitor_image,
    capture_window_image,
    encode_frame,
    frames_similar,
    list_monitors,
)
from win_input import (
    click_at_current_cursor,
    get_clipboard_text,
    mouse_button_down,
    mouse_button_up,
    move_cursor_relative,
    scroll_at_current_cursor,
    send_click,
    send_key,
    send_scroll,
    send_text,
    set_clipboard_text,
)

DEFAULT_PORT = 19875
window_manager = WindowManager()
discovery_responder: Optional[DiscoveryResponder] = None

atexit.register(window_manager.restore_all)


@asynccontextmanager
async def lifespan(_app: FastAPI):
    global discovery_responder
    discovery_responder = DiscoveryResponder(http_port=app.state.http_port)
    discovery_responder.start()
    yield
    if discovery_responder:
        discovery_responder.stop()
    window_manager.restore_all()


app = FastAPI(title="AgentPeek PC Server", version="1.2.0", lifespan=lifespan)
app.state.http_port = DEFAULT_PORT
app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_methods=["*"],
    allow_headers=["*"],
)


class PortraitRequest(BaseModel):
    enable: bool = True
    aspect: float = 0.54


class ClickRequest(BaseModel):
    nx: float
    ny: float
    button: str = "left"
    crop: Optional[Tuple[float, float, float, float]] = None


class ScrollRequest(BaseModel):
    nx: float = 0.5
    ny: float = 0.5
    delta: int = -3
    crop: Optional[Tuple[float, float, float, float]] = None


class TextRequest(BaseModel):
    text: str
    enter: bool = True


class KeyRequest(BaseModel):
    key: str


class LaunchAppRequest(BaseModel):
    path: str = ""
    command: str = ""


class ClipboardSetRequest(BaseModel):
    text: str
    paste: bool = False


@app.get("/api/health")
def health():
    return {
        "ok": True,
        "hostname": socket.gethostname(),
        "ips": get_lan_ips(),
        "port": app.state.http_port,
        "version": "1.2.0",
    }


@app.get("/api/monitors")
def api_monitors():
    mons = list_monitors()
    return {"monitors": [asdict(m) for m in mons]}


@app.get("/api/windows")
def list_windows():
    wins = window_manager.list_windows()
    return {"windows": [asdict(w) for w in wins]}


@app.get("/api/apps")
def api_apps(q: str = ""):
    apps = list_installed_apps(query=q)
    return {"apps": [asdict(a) for a in apps]}


@app.post("/api/apps/launch")
def api_launch_app(req: LaunchAppRequest):
    ok, msg = launch_app(path=req.path, command=req.command)
    return {"ok": ok, "message": msg}


@app.get("/api/clipboard")
def api_get_clipboard():
    return {"ok": True, "text": get_clipboard_text()}


@app.post("/api/clipboard")
def api_set_clipboard(req: ClipboardSetRequest):
    ok = set_clipboard_text(req.text)
    if ok and req.paste:
        send_key(None, "ctrl_v")
    return {"ok": ok}


@app.get("/api/windows/{hwnd}/thumb")
def window_thumbnail(hwnd: int):
    img = capture_window_image(hwnd)
    if img is None:
        raise HTTPException(status_code=404, detail="Window cannot be captured (minimized or closed)")
    jpg, _, _ = encode_frame(img, max_width=360, quality=65, fmt="jpeg")
    return Response(content=jpg, media_type="image/jpeg")


@app.post("/api/windows/{hwnd}/portrait")
def toggle_portrait(hwnd: int, req: PortraitRequest):
    ok = window_manager.set_portrait_mode(hwnd, req.enable, req.aspect)
    return {"ok": ok, "portrait": window_manager.is_portrait_adapted(hwnd)}


@app.post("/api/windows/{hwnd}/restore")
def restore_window(hwnd: int):
    ok = window_manager.restore_window_rect(hwnd)
    return {"ok": ok, "portrait": window_manager.is_portrait_adapted(hwnd)}


@app.post("/api/windows/{hwnd}/click")
def api_click(hwnd: int, req: ClickRequest):
    ok = send_click(hwnd, req.nx, req.ny, req.button, req.crop)
    return {"ok": ok}


@app.post("/api/windows/{hwnd}/scroll")
def api_scroll(hwnd: int, req: ScrollRequest):
    ok = send_scroll(hwnd, req.nx, req.ny, req.delta, req.crop)
    return {"ok": ok}


@app.post("/api/windows/{hwnd}/text")
def api_text(hwnd: int, req: TextRequest):
    ok = send_text(hwnd, req.text, req.enter)
    return {"ok": ok}


@app.post("/api/windows/{hwnd}/key")
def api_key(hwnd: int, req: KeyRequest):
    ok = send_key(hwnd, req.key)
    return {"ok": ok}


def _parse_stream_target(target: str) -> Tuple[Optional[int], Optional[int]]:
    """
    Parses stream target string:
    - "monitor:1" / "monitor:0" -> (None, monitor_id)
    - "123456" -> (hwnd, None)
    """
    if target.startswith("monitor:"):
        try:
            return None, int(target.split(":", 1)[1])
        except ValueError:
            return None, 1
    try:
        val = int(target)
        if val <= 0:
            return None, abs(val)
        return val, None
    except ValueError:
        return None, 1


@app.websocket("/ws/stream/{target}")
async def ws_stream(websocket: WebSocket, target: str):
    await websocket.accept()
    hwnd, monitor_id = _parse_stream_target(target)

    state = {
        "crop": None,  # Optional[Tuple[float, float, float, float]]
        "quality": 92,
        "max_width": 0,  # 0 = native 1:1 resolution
        "format": "png",
        "fps": 10,
        "force_frame": True,
        "interactive_until": 0.0,
        "need_sharp_refresh": False,
        "closed": False,
        "last_clip": None,
    }

    def mark_interactive(duration: float = 0.45) -> None:
        state["interactive_until"] = max(state["interactive_until"], time.monotonic() + duration)
        state["force_frame"] = True
        state["need_sharp_refresh"] = True

    async def recv_loop():
        try:
            while True:
                raw = await websocket.receive_text()
                msg = json.loads(raw)
                mtype = msg.get("type")

                if mtype == "config":
                    crop_val = msg.get("crop")
                    if isinstance(crop_val, list) and len(crop_val) == 4:
                        state["crop"] = tuple(float(v) for v in crop_val)
                    else:
                        state["crop"] = None
                    if "quality" in msg:
                        state["quality"] = int(msg["quality"])
                    if "max_width" in msg:
                        state["max_width"] = int(msg["max_width"])
                    if "format" in msg:
                        state["format"] = str(msg["format"])
                    if "fps" in msg:
                        state["fps"] = max(2, min(20, int(msg["fps"])))
                    state["force_frame"] = True

                elif mtype == "click":
                    nx = float(msg.get("nx", 0.5))
                    ny = float(msg.get("ny", 0.5))
                    btn = str(msg.get("button", "left"))
                    await asyncio.to_thread(
                        send_click, hwnd, nx, ny, btn, state["crop"], monitor_id
                    )
                    mark_interactive(0.35)

                elif mtype == "mouse_move":
                    dx = int(msg.get("dx", 0))
                    dy = int(msg.get("dy", 0))
                    await asyncio.to_thread(move_cursor_relative, dx, dy)
                    mark_interactive(0.45)

                elif mtype == "mouse_click_here":
                    btn = str(msg.get("button", "left"))
                    await asyncio.to_thread(click_at_current_cursor, btn)
                    mark_interactive(0.35)

                elif mtype == "mouse_down":
                    btn = str(msg.get("button", "left"))
                    await asyncio.to_thread(mouse_button_down, btn)
                    mark_interactive(0.5)

                elif mtype == "mouse_up":
                    btn = str(msg.get("button", "left"))
                    await asyncio.to_thread(mouse_button_up, btn)
                    mark_interactive(0.35)

                elif mtype == "scroll_here":
                    delta = int(msg.get("delta", -2))
                    await asyncio.to_thread(scroll_at_current_cursor, delta)
                    mark_interactive(0.45)

                elif mtype == "scroll":
                    nx = float(msg.get("nx", 0.5))
                    ny = float(msg.get("ny", 0.5))
                    delta = int(msg.get("delta", -3))
                    await asyncio.to_thread(
                        send_scroll, hwnd, nx, ny, delta, state["crop"], monitor_id
                    )
                    mark_interactive(0.45)

                elif mtype == "text":
                    text = str(msg.get("text", ""))
                    enter = bool(msg.get("enter", False))
                    await asyncio.to_thread(send_text, hwnd, text, enter)
                    mark_interactive(0.35)

                elif mtype == "key":
                    key = str(msg.get("key", ""))
                    await asyncio.to_thread(send_key, hwnd, key)
                    mark_interactive(0.35)

                elif mtype == "portrait" and hwnd is not None:
                    enable = bool(msg.get("enable", True))
                    aspect = float(msg.get("aspect", 0.54))
                    ok = await asyncio.to_thread(
                        window_manager.set_portrait_mode, hwnd, enable, aspect
                    )
                    state["force_frame"] = True
                    await websocket.send_text(
                        json.dumps(
                            {
                                "type": "portrait_state",
                                "ok": ok,
                                "portrait": window_manager.is_portrait_adapted(hwnd),
                            }
                        )
                    )

                elif mtype == "clipboard_get":
                    clip = await asyncio.to_thread(get_clipboard_text)
                    state["last_clip"] = clip
                    await websocket.send_text(
                        json.dumps({"type": "clipboard_data", "text": clip})
                    )

                elif mtype == "clipboard_set":
                    text = str(msg.get("text", ""))
                    paste = bool(msg.get("paste", False))
                    ok = await asyncio.to_thread(set_clipboard_text, text)
                    if ok:
                        state["last_clip"] = text
                        if paste:
                            await asyncio.to_thread(send_key, hwnd, "ctrl_v")
                            state["force_frame"] = True
                    await websocket.send_text(
                        json.dumps({"type": "clipboard_ack", "ok": ok})
                    )

                elif mtype == "ping":
                    await websocket.send_text(
                        json.dumps({"type": "pong", "ts": msg.get("ts", 0)})
                    )

        except WebSocketDisconnect:
            state["closed"] = True
        except Exception:
            state["closed"] = True

    async def send_loop():
        import win32api

        prev_thumb = None
        last_cursor = (-1, -1)
        last_sent = 0.0
        last_clip_check = 0.0
        last_meta = (0, 0, False)
        try:
            while not state["closed"]:
                t0 = time.monotonic()
                if monitor_id is not None:
                    img = await asyncio.to_thread(capture_monitor_image, monitor_id, True)
                else:
                    img = await asyncio.to_thread(capture_window_image, hwnd, True)

                if img is None:
                    await websocket.send_text(
                        json.dumps({"type": "error", "message": "窗口已最小化或关闭"})
                    )
                    await asyncio.sleep(0.8)
                    continue

                now = time.monotonic()
                # Lightweight clipboard change watcher every ~1.4s
                if now - last_clip_check >= 1.4:
                    last_clip_check = now
                    clip_now = await asyncio.to_thread(get_clipboard_text)
                    if state["last_clip"] is None:
                        state["last_clip"] = clip_now
                    elif clip_now != state["last_clip"] and clip_now:
                        state["last_clip"] = clip_now
                        await websocket.send_text(
                            json.dumps({"type": "clipboard_data", "text": clip_now})
                        )

                try:
                    cur_pos = win32api.GetCursorPos()
                except Exception:
                    cur_pos = (-1, -1)
                cursor_moved = cur_pos != last_cursor
                if cursor_moved:
                    mark_interactive(0.35)

                is_interactive = now < state["interactive_until"]
                similar, curr_thumb = await asyncio.to_thread(frames_similar, prev_thumb, img)
                need_idle_sharp = (not is_interactive) and state["need_sharp_refresh"]
                should_send = (
                    state["force_frame"]
                    or cursor_moved
                    or need_idle_sharp
                    or (not similar)
                    or (now - last_sent >= 1.5)
                )

                if should_send:
                    last_cursor = cur_pos
                    if is_interactive:
                        # High-FPS fast JPEG during active cursor/scroll motion (silky smooth!)
                        enc_fmt = "jpeg"
                        enc_q = 76
                        enc_max_w = 1280 if state["max_width"] == 0 else min(1280, state["max_width"])
                        enc_fast = True
                    else:
                        # Razor-sharp full-res PNG / 4:4:4 JPEG as soon as motion settles!
                        enc_fmt = state["format"]
                        enc_q = state["quality"]
                        enc_max_w = state["max_width"]
                        enc_fast = False
                        state["need_sharp_refresh"] = False

                    data, fw, fh = await asyncio.to_thread(
                        encode_frame,
                        img,
                        state["crop"],
                        enc_max_w,
                        enc_q,
                        enc_fmt,
                        enc_fast,
                    )
                    portrait_now = (
                        window_manager.is_portrait_adapted(hwnd) if hwnd is not None else False
                    )
                    if (fw, fh, portrait_now) != last_meta:
                        last_meta = (fw, fh, portrait_now)
                        await websocket.send_text(
                            json.dumps(
                                {
                                    "type": "meta",
                                    "width": fw,
                                    "height": fh,
                                    "portrait": portrait_now,
                                }
                            )
                        )
                    await websocket.send_bytes(data)
                    prev_thumb = curr_thumb
                    last_sent = now
                    state["force_frame"] = False

                target_fps = 24 if is_interactive else max(2, state["fps"])
                interval = 1.0 / target_fps
                elapsed = time.monotonic() - t0
                await asyncio.sleep(max(0.012, interval - elapsed))
        except Exception:
            state["closed"] = True

    recv_task = asyncio.create_task(recv_loop())
    send_task = asyncio.create_task(send_loop())
    done, pending = await asyncio.wait(
        [recv_task, send_task], return_when=asyncio.FIRST_COMPLETED
    )
    for task in pending:
        task.cancel()


def _is_port_in_use(port: int) -> bool:
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as s:
        s.settimeout(0.3)
        return s.connect_ex(("127.0.0.1", port)) == 0


def main():
    parser = argparse.ArgumentParser(description="AgentPeek PC Server")
    parser.add_argument("--host", default="0.0.0.0")
    parser.add_argument("--port", type=int, default=DEFAULT_PORT)
    args = parser.parse_args()

    if _is_port_in_use(args.port):
        print(f"[AgentPeek] 端口 {args.port} 已在运行中，跳过重复启动。")
        return

    app.state.http_port = args.port
    ips = get_lan_ips()
    print("=" * 56)
    print(f"  AgentPeek PC Server v1.2 启动成功 ({time.strftime('%Y-%m-%d %H:%M:%S')})")
    print(f"  主机名: {socket.gethostname()}")
    for ip in ips:
        print(f"  局域网地址: http://{ip}:{args.port}")
    print(f"  局域网自动发现 UDP 端口: {DISCOVERY_PORT}")
    print("  支持: 单窗口监控 / 全屏桌面 / 应用启动 / 共享剪切板")
    print("=" * 56)

    uvicorn.run(
        app,
        host=args.host,
        port=args.port,
        log_level="warning",
        log_config=None if _IS_WINDOWLESS else uvicorn.config.LOGGING_CONFIG,
    )


if __name__ == "__main__":
    main()
