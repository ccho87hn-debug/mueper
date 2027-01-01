"""Mueper server: yt-dlp 기반 mp3 추출 + Range 스트리밍 (Flask 단일 파일)."""
import hmac
import json
import os
import queue
import re
import secrets
import subprocess
import threading
import time
from pathlib import Path

from flask import Flask, abort, jsonify, request, send_file

TOKEN = os.environ.get("MUSICBOX_TOKEN", "")
MUSIC_DIR = Path(os.environ.get("MUSICBOX_DIR", str(Path.home() / "music"))).resolve()
YTDLP = os.environ.get("YTDLP_BIN", "yt-dlp")
MAX_JOBS = 50
ID_RE = re.compile(r"^[A-Za-z0-9_-]{11}$")
FILE_ID_RE = re.compile(r"\[([A-Za-z0-9_-]{11})\]\.mp3$")

app = Flask(__name__)
app.json.ensure_ascii = False
MUSIC_DIR.mkdir(parents=True, exist_ok=True)

jobs = {}            # video id -> dict
jobs_lock = threading.Lock()
work_q = queue.Queue()


@app.before_request
def check_token():
    if not TOKEN:
        abort(503, "MUSICBOX_TOKEN is not set")
    given = request.headers.get("X-Token") or request.args.get("token") or ""
    if not hmac.compare_digest(given.encode(), TOKEN.encode()):
        abort(401)


@app.errorhandler(Exception)
def on_error(e):
    code = getattr(e, "code", 500) or 500
    return jsonify(error=getattr(e, "description", str(e))), code


def find_file(video_id):
    for p in MUSIC_DIR.glob(f"*[[]{video_id}[]].mp3"):
        return p
    return None


# ---------- search ----------
@app.get("/api/search")
def search():
    q = (request.args.get("q") or "").strip()
    if not q:
        abort(400, "q required")
    try:
        r = subprocess.run(
            [YTDLP, "--flat-playlist", "-J", f"ytsearch8:{q}"],
            capture_output=True, text=True, timeout=60)
    except subprocess.TimeoutExpired:
        abort(504, "search timeout")
    if r.returncode != 0:
        abort(502, (r.stderr or "yt-dlp failed").strip()[-300:])
    data = json.loads(r.stdout)
    out = []
    for e in data.get("entries") or []:
        vid = e.get("id") or ""
        if not ID_RE.match(vid):
            continue
        thumbs = e.get("thumbnails") or []
        thumb = e.get("thumbnail") or (thumbs[-1].get("url") if thumbs else None) \
            or f"https://i.ytimg.com/vi/{vid}/mqdefault.jpg"
        out.append({
            "id": vid,
            "title": e.get("title") or "",
            "channel": e.get("channel") or e.get("uploader") or "",
            "duration": e.get("duration"),
            "thumbnail": thumb,
        })
    return jsonify(out)


# ---------- download ----------
def worker():
    while True:
        vid = work_q.get()
        job = jobs[vid]
        job.update(status="downloading", updated=time.time())
        try:
            cmd = [YTDLP, "-x", "--audio-format", "mp3", "--audio-quality", "0",
                   "--embed-metadata", "--no-playlist", "--trim-filenames", "120",
                   "-o", str(MUSIC_DIR / "%(title)s [%(id)s].%(ext)s"),
                   "--", f"https://www.youtube.com/watch?v={vid}"]
            r = subprocess.run(cmd, capture_output=True, text=True, timeout=1800)
            if r.returncode == 0 and find_file(vid):
                job.update(status="done", error=None)
            else:
                job.update(status="error", error=(r.stderr or "failed").strip()[-300:])
        except Exception as ex:  # noqa: BLE001
            job.update(status="error", error=str(ex)[:300])
        job["updated"] = time.time()


threading.Thread(target=worker, daemon=True).start()


@app.post("/api/download")
def download():
    body = request.get_json(silent=True) or {}
    vid = str(body.get("id") or "")
    if not ID_RE.match(vid):
        abort(400, "invalid id")
    with jobs_lock:
        job = jobs.get(vid)
        if job and job["status"] in ("queued", "downloading"):
            return jsonify(job)                     # 중복 요청은 합친다
        if find_file(vid):
            job = {"id": vid, "status": "done", "error": None, "updated": time.time()}
            jobs[vid] = job
            return jsonify(job)
        job = {"id": vid, "status": "queued", "error": None, "updated": time.time()}
        jobs[vid] = job
        if len(jobs) > MAX_JOBS:
            old = sorted((j["updated"], k) for k, j in jobs.items()
                         if j["status"] in ("done", "error"))
            for _, k in old[: len(jobs) - MAX_JOBS]:
                del jobs[k]
        work_q.put(vid)
    return jsonify(job), 202


@app.get("/api/jobs")
def list_jobs():
    with jobs_lock:
        items = sorted(jobs.values(), key=lambda j: j["updated"], reverse=True)
        return jsonify([dict(j) for j in items])


# ---------- library / stream ----------
@app.get("/api/library")
def library():
    items = []
    for p in MUSIC_DIR.glob("*.mp3"):
        if not p.is_file():
            continue
        st = p.stat()
        m = FILE_ID_RE.search(p.name)
        title = FILE_ID_RE.sub("", p.name) if m else p.stem
        items.append({"file": p.name, "title": title.strip(),
                      "id": m.group(1) if m else None,
                      "size": st.st_size, "mtime": st.st_mtime})
    items.sort(key=lambda i: i["mtime"], reverse=True)
    return jsonify(items)


@app.get("/api/stream/<path:file>")
def stream(file):
    if "/" in file or "\\" in file or not file.endswith(".mp3"):
        abort(400, "bad file")
    p = (MUSIC_DIR / file).resolve()
    if p.parent != MUSIC_DIR or not p.is_file():
        abort(404, "not found")
    return send_file(p, mimetype="audio/mpeg", conditional=True, max_age=0)


# ---------- playlists (서버에 저장, 곡 파일은 건드리지 않음) ----------
PL_FILE = MUSIC_DIR / "playlists.json"
PL_ID_RE = re.compile(r"^[0-9a-f]{12}$")
PL_MAX, PL_FILES_MAX, PL_NAME_MAX = 100, 1000, 50
pl_lock = threading.Lock()


def pl_load():
    try:
        data = json.loads(PL_FILE.read_text(encoding="utf-8"))
        return data if isinstance(data, list) else []
    except (OSError, ValueError):
        return []


def pl_save(items):
    tmp = PL_FILE.with_name(PL_FILE.name + ".tmp")
    tmp.write_text(json.dumps(items, ensure_ascii=False), encoding="utf-8")
    os.replace(tmp, PL_FILE)          # 원자적 교체


def pl_name(v):
    if not isinstance(v, str) or not v.strip() or len(v.strip()) > PL_NAME_MAX:
        abort(400, f"name must be 1-{PL_NAME_MAX} chars")
    return v.strip()


def pl_files(v):
    """저장 폴더 안의 .mp3 파일명만 허용 (존재 여부는 묻지 않음: 지워진 곡은 앱에서 흐리게 표시)."""
    if not isinstance(v, list) or len(v) > PL_FILES_MAX:
        abort(400, "files must be a list")
    out = []
    for f in v:
        if (not isinstance(f, str) or "/" in f or "\\" in f or "\x00" in f
                or not f.endswith(".mp3") or (MUSIC_DIR / f).resolve().parent != MUSIC_DIR):
            abort(400, "invalid file name")
        if f not in out:
            out.append(f)
    return out


@app.get("/api/playlists")
def playlists_list():
    with pl_lock:
        return jsonify(pl_load())


@app.post("/api/playlists")
def playlists_create():
    body = request.get_json(silent=True) or {}
    name = pl_name(body.get("name"))
    with pl_lock:
        items = pl_load()
        if len(items) >= PL_MAX:
            abort(400, "too many playlists")
        pl = {"id": secrets.token_hex(6), "name": name, "files": []}
        items.append(pl)
        pl_save(items)
    return jsonify(pl), 201


@app.put("/api/playlists/<pid>")
def playlists_update(pid):
    if not PL_ID_RE.match(pid):
        abort(404, "not found")
    body = request.get_json(silent=True) or {}
    with pl_lock:
        items = pl_load()
        pl = next((p for p in items if p.get("id") == pid), None)
        if pl is None:
            abort(404, "not found")
        if "name" in body:
            pl["name"] = pl_name(body["name"])
        if "files" in body:
            pl["files"] = pl_files(body["files"])
        pl_save(items)
        return jsonify(pl)


@app.delete("/api/playlists/<pid>")
def playlists_delete(pid):
    if not PL_ID_RE.match(pid):
        abort(404, "not found")
    with pl_lock:                      # 목록만 지운다. mp3 파일은 그대로.
        items = pl_load()
        kept = [p for p in items if p.get("id") != pid]
        if len(kept) == len(items):
            abort(404, "not found")
        pl_save(kept)
    return jsonify(ok=True)


# ---------- 곡 삭제 (mp3 파일을 지우고 재생목록에서도 뺀다) ----------
@app.delete("/api/library/<path:file>")
def library_delete(file):
    if "/" in file or "\\" in file or not file.endswith(".mp3"):
        abort(400, "bad file")
    p = (MUSIC_DIR / file).resolve()
    if p.parent != MUSIC_DIR or not p.is_file():
        abort(404, "not found")
    m = FILE_ID_RE.search(p.name)
    with jobs_lock:
        if m and jobs.get(m.group(1), {}).get("status") in ("queued", "downloading"):
            abort(409, "still downloading")
        p.unlink()
        if m:
            jobs.pop(m.group(1), None)   # 다시 받을 수 있게 완료 기록도 지운다
    with pl_lock:
        items = pl_load()
        changed = False
        for pl in items:
            if file in pl.get("files", []):
                pl["files"] = [f for f in pl["files"] if f != file]
                changed = True
        if changed:
            pl_save(items)
    return jsonify(ok=True)


if __name__ == "__main__":
    app.run(host=os.environ.get("MUSICBOX_HOST", "127.0.0.1"),
            port=int(os.environ.get("MUSICBOX_PORT", "8080")), threaded=True)
