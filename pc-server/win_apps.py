import os
import subprocess
from dataclasses import dataclass
from pathlib import Path
from typing import Dict, List

PRIORITY_KEYWORDS = {
    "antigravity": 100,
    "cursor": 98,
    "visual studio code": 96,
    "code": 95,
    "windsurf": 94,
    "trae": 92,
    "chrome": 88,
    "edge": 86,
    "firefox": 84,
    "terminal": 85,
    "powershell": 82,
    "wechat": 80,
    "微信": 80,
    "qq": 78,
    "explorer": 76,
    "文件资源管理器": 76,
    "notepad": 74,
    "记事本": 74,
    "steam": 70,
    "task manager": 68,
}

IGNORED_NAME_KEYWORDS = (
    "uninstall",
    "卸载",
    "help",
    "readme",
    "manual",
    "documentation",
    "release notes",
    "website",
    "license",
    "changelog",
)

BUILTIN_APPS = [
    ("文件资源管理器", "explorer.exe", "系统", 80),
    ("Windows 终端", "wt.exe", "开发", 85),
    ("PowerShell", "powershell.exe", "开发", 82),
    ("命令提示符 (CMD)", "cmd.exe", "开发", 75),
    ("记事本", "notepad.exe", "系统", 74),
    ("任务管理器", "taskmgr.exe", "系统", 72),
    ("计算器", "calc.exe", "系统", 65),
]


@dataclass
class AppEntry:
    name: str
    path: str
    category: str
    priority: int = 10


def _score_name(name: str) -> int:
    low = name.lower()
    best = 10
    for kw, score in PRIORITY_KEYWORDS.items():
        if kw in low:
            best = max(best, score)
    return best


def list_installed_apps(query: str = "", limit: int = 80) -> List[AppEntry]:
    seen: Dict[str, AppEntry] = {}

    for name, cmd, cat, prio in BUILTIN_APPS:
        seen[name.lower()] = AppEntry(name=name, path=cmd, category=cat, priority=prio)

    scan_dirs: List[tuple[Path, str]] = []
    appdata = os.environ.get("APPDATA")
    progdata = os.environ.get("PROGRAMDATA")
    userprofile = os.environ.get("USERPROFILE")

    if appdata:
        scan_dirs.append((Path(appdata) / "Microsoft" / "Windows" / "Start Menu" / "Programs", "开始菜单"))
    if progdata:
        scan_dirs.append((Path(progdata) / "Microsoft" / "Windows" / "Start Menu" / "Programs", "开始菜单"))
    if userprofile:
        scan_dirs.append((Path(userprofile) / "Desktop", "桌面"))

    for base_dir, category in scan_dirs:
        if not base_dir.exists():
            continue
        try:
            for item in base_dir.rglob("*.lnk"):
                stem = item.stem.strip()
                if not stem:
                    continue
                low = stem.lower()
                if any(bad in low for bad in IGNORED_NAME_KEYWORDS):
                    continue
                if low not in seen:
                    seen[low] = AppEntry(
                        name=stem,
                        path=str(item),
                        category=category,
                        priority=_score_name(stem),
                    )
        except Exception:
            continue

    items = list(seen.values())
    q = query.strip().lower()
    if q:
        items = [a for a in items if q in a.name.lower() or q in a.path.lower()]

    items.sort(key=lambda a: (-a.priority, a.name.lower()))
    return items[:limit]


def launch_app(path: str = "", command: str = "") -> tuple[bool, str]:
    """Launches an app shortcut (.lnk), executable, URL, or shell command on the PC."""
    target = (path or command).strip()
    if not target:
        return False, "未指定要打开的程序或命令"

    try:
        if os.path.exists(target):
            os.startfile(target)
            return True, f"已启动: {Path(target).stem}"
        # Allow launching known executables / URLs / shell commands
        if target.startswith(("http://", "https://")):
            os.startfile(target)
            return True, f"已打开链接: {target}"
        subprocess.Popen(
            target,
            shell=True,
            creationflags=getattr(subprocess, "DETACHED_PROCESS", 0)
            | getattr(subprocess, "CREATE_NEW_PROCESS_GROUP", 0),
        )
        return True, f"已执行: {target}"
    except Exception as exc:
        return False, f"启动失败: {exc}"
