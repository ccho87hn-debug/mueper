"""Mueper server: yt-dlp 기반 mp3 추출 + Range 스트리밍 (Flask 단일 파일)."""
import hmac
import json
import os
import queue
import re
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


if __name__ == "__main__":
    app.run(host=os.environ.get("MUSICBOX_HOST", "127.0.0.1"),
            port=int(os.environ.get("MUSICBOX_PORT", "8080")), threaded=True)
