import json
import socket
import threading
from typing import List

DISCOVERY_PORT = 19876
DISCOVERY_MAGIC = b"AGENTPEEK_DISCOVER"


def get_lan_ips() -> List[str]:
    ips: List[str] = []
    # Primary outbound IP trick
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("8.8.8.8", 80))
        primary = s.getsockname()[0]
        s.close()
        if primary and not primary.startswith("127."):
            ips.append(primary)
    except Exception:
        pass

    try:
        hostname = socket.gethostname()
        for info in socket.getaddrinfo(hostname, None, socket.AF_INET):
            ip = info[4][0]
            if ip and not ip.startswith("127.") and not ip.startswith("169.254.") and ip not in ips:
                ips.append(ip)
    except Exception:
        pass
    return ips or ["127.0.0.1"]


class DiscoveryResponder:
    """Listens on UDP 19876 and replies with PC host info so Android auto-discovers on LAN."""

    def __init__(self, http_port: int) -> None:
        self.http_port = http_port
        self._stop = threading.Event()
        self._thread: threading.Thread | None = None
        self._sock: socket.socket | None = None

    def start(self) -> None:
        self._thread = threading.Thread(target=self._run, daemon=True)
        self._thread.start()

    def stop(self) -> None:
        self._stop.set()
        if self._sock:
            try:
                self._sock.close()
            except Exception:
                pass

    def _run(self) -> None:
        sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        self._sock = sock
        sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        try:
            sock.bind(("0.0.0.0", DISCOVERY_PORT))
        except OSError:
            return
        sock.settimeout(1.0)

        while not self._stop.is_set():
            try:
                data, addr = sock.recvfrom(1024)
            except socket.timeout:
                continue
            except OSError:
                break

            if DISCOVERY_MAGIC in data:
                ips = get_lan_ips()
                payload = json.dumps(
                    {
                        "type": "AGENTPEEK_HERE",
                        "name": socket.gethostname(),
                        "ip": ips[0],
                        "ips": ips,
                        "port": self.http_port,
                        "version": "1.0.0",
                    }
                ).encode("utf-8")
                try:
                    sock.sendto(payload, addr)
                except OSError:
                    pass
