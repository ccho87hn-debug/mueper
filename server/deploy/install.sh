#!/usr/bin/env bash
# Mueper 서버 설치 (Linux Lite / Ubuntu 계열). sudo로 실행: sudo ./install.sh
set -euo pipefail
[ "$(id -u)" -eq 0 ] || { echo "sudo로 실행하세요"; exit 1; }

RUN_USER="${SUDO_USER:-$(logname)}"
HOME_DIR="$(getent passwd "$RUN_USER" | cut -d: -f6)"
SRC="$(cd "$(dirname "$0")/.." && pwd)"
DEST=/opt/mueper

apt-get update
apt-get install -y ffmpeg python3-flask curl ca-certificates qrencode

# yt-dlp 최신 바이너리 (apt 버전은 오래되어 자주 깨짐)
curl -fL https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp -o /usr/local/bin/yt-dlp
chmod a+rx /usr/local/bin/yt-dlp

install -d "$DEST"
install -m 644 "$SRC/app.py" "$DEST/app.py"
install -d -o "$RUN_USER" "$HOME_DIR/music"

# 토큰: 최초 설치 시 자동 생성, 재설치해도 유지
if [ ! -f /etc/mueper.env ]; then
  TOKEN="$(python3 -c 'import secrets;print(secrets.token_urlsafe(24))')"
  cat > /etc/mueper.env <<ENV
MUSICBOX_TOKEN=$TOKEN
MUSICBOX_DIR=$HOME_DIR/music
MUSICBOX_HOST=127.0.0.1
MUSICBOX_PORT=8080
ENV
  chmod 600 /etc/mueper.env
fi

sed "s/__USER__/$RUN_USER/" "$SRC/deploy/mueper.service" > /etc/systemd/system/mueper.service
install -m 644 "$SRC/deploy/yt-dlp-update.service" /etc/systemd/system/
install -m 644 "$SRC/deploy/yt-dlp-update.timer" /etc/systemd/system/

# 짧은 관리 명령어: mueper qr / status / restart / logs / token / update
sed "s|__REPO__|$(cd "$SRC/.." && pwd)|" "$SRC/deploy/mueper" > /usr/local/bin/mueper
chmod 755 /usr/local/bin/mueper

systemctl daemon-reload
systemctl enable mueper.service
systemctl restart mueper.service      # 업데이트 때도 새 코드로 바로 바뀌게
systemctl enable --now yt-dlp-update.timer

echo
echo "설치 완료. 앱에 넣을 토큰:"
grep MUSICBOX_TOKEN /etc/mueper.env
echo "앞으로는 짧은 명령어를 쓰세요: mueper qr (QR), mueper status, mueper update"
echo "확인: curl -H \"X-Token: <토큰>\" http://127.0.0.1:8080/api/library"
