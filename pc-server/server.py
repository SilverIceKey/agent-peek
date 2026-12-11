import argparse
import asyncio
import atexit
import json
import socket
import sys
import time
from contextlib import asynccontextmanager

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
if hasattr(sys.stderr, "reconfigure"):
    sys.stderr.reconfigure(encoding="utf-8", errors="replace")
from dataclasses import asdict
from typing import Optional, Tuple

import uvicorn
from fastapi import FastAPI, HTTPException, Response, WebSocket, WebSocketDisconnect
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel

from discovery import DISCOVERY_PORT, DiscoveryResponder, get_lan_ips
from win_capture import WindowManager, capture_window_image, encode_frame, frames_similar
from win_input import send_click, send_key, send_scroll, send_text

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


app = FastAPI(title="AgentPeek PC Server", version="1.0.0", lifespan=lifespan)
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


@app.get("/api/health")
def health():
    return {
        "ok": True,
        "hostname": socket.gethostname(),
        "ips": get_lan_ips(),
        "port": app.state.http_port,
        "version": "1.0.0",
    }


@app.get("/api/windows")
def list_windows():
    wins = window_manager.list_windows()
    return {"windows": [asdict(w) for w in wins]}


@app.get("/api/windows/{hwnd}/thumb")
def window_thumbnail(hwnd: int):
    img = capture_window_image(hwnd)
    if img is None:
        raise HTTPException(status_code=404, detail="Window cannot be captured (minimized or closed)")
    jpg, _, _ = encode_frame(img, max_width=360, quality=65)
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


@app.websocket("/ws/stream/{hwnd}")
async def ws_stream(websocket: WebSocket, hwnd: int):
    await websocket.accept()

    state = {
        "crop": None,  # Optional[Tuple[float, float, float, float]]
        "quality": 92,
        "max_width": 0,  # 0 = native 1:1 resolution (no downscale blur)
        "format": "png",
        "fps": 8,
        "force_frame": True,
        "closed": False,
    }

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
                    await asyncio.to_thread(send_click, hwnd, nx, ny, btn, state["crop"])
                    state["force_frame"] = True

                elif mtype == "scroll":
                    nx = float(msg.get("nx", 0.5))
                    ny = float(msg.get("ny", 0.5))
                    delta = int(msg.get("delta", -3))
                    await asyncio.to_thread(send_scroll, hwnd, nx, ny, delta, state["crop"])
                    state["force_frame"] = True

                elif mtype == "text":
                    text = str(msg.get("text", ""))
                    enter = bool(msg.get("enter", True))
                    await asyncio.to_thread(send_text, hwnd, text, enter)
                    state["force_frame"] = True

                elif mtype == "key":
                    key = str(msg.get("key", ""))
                    await asyncio.to_thread(send_key, hwnd, key)
                    state["force_frame"] = True

                elif mtype == "portrait":
                    enable = bool(msg.get("enable", True))
                    aspect = float(msg.get("aspect", 0.54))
                    ok = await asyncio.to_thread(window_manager.set_portrait_mode, hwnd, enable, aspect)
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

                elif mtype == "ping":
                    await websocket.send_text(json.dumps({"type": "pong", "ts": msg.get("ts", 0)}))

        except WebSocketDisconnect:
            state["closed"] = True
        except Exception:
            state["closed"] = True

    async def send_loop():
        prev_thumb = None
        last_sent = 0.0
        last_meta = (0, 0, False)
        try:
            while not state["closed"]:
                t0 = time.monotonic()
                img = await asyncio.to_thread(capture_window_image, hwnd)
                if img is None:
                    await websocket.send_text(
                        json.dumps({"type": "error", "message": "窗口已最小化或关闭"})
                    )
                    await asyncio.sleep(0.8)
                    continue

                now = time.monotonic()
                similar, curr_thumb = await asyncio.to_thread(frames_similar, prev_thumb, img)
                should_send = state["force_frame"] or (not similar) or (now - last_sent >= 1.5)

                if should_send:
                    jpg, fw, fh = await asyncio.to_thread(
                        encode_frame,
                        img,
                        state["crop"],
                        state["max_width"],
                        state["quality"],
                        state["format"],
                    )
                    portrait_now = window_manager.is_portrait_adapted(hwnd)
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
                    await websocket.send_bytes(jpg)
                    prev_thumb = curr_thumb
                    last_sent = now
                    state["force_frame"] = False

                interval = 1.0 / max(2, state["fps"])
                elapsed = time.monotonic() - t0
                await asyncio.sleep(max(0.02, interval - elapsed))
        except Exception:
            state["closed"] = True

    recv_task = asyncio.create_task(recv_loop())
    send_task = asyncio.create_task(send_loop())
    done, pending = await asyncio.wait(
        [recv_task, send_task], return_when=asyncio.FIRST_COMPLETED
    )
    for task in pending:
        task.cancel()


def main():
    parser = argparse.ArgumentParser(description="AgentPeek PC Server")
    parser.add_argument("--host", default="0.0.0.0")
    parser.add_argument("--port", type=int, default=DEFAULT_PORT)
    args = parser.parse_args()

    app.state.http_port = args.port
    ips = get_lan_ips()
    print("=" * 56)
    print("  AgentPeek PC Server 启动成功")
    print(f"  主机名: {socket.gethostname()}")
    for ip in ips:
        print(f"  局域网地址: http://{ip}:{args.port}")
    print(f"  局域网自动发现 UDP 端口: {DISCOVERY_PORT}")
    print("  保持此窗口运行，在手机上打开 AgentPeek App 即可连接")
    print("=" * 56)

    uvicorn.run(app, host=args.host, port=args.port, log_level="warning")


if __name__ == "__main__":
    main()
