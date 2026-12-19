#!/usr/bin/env bash
# 앱의 [QR로 연결]로 찍을 QR을 터미널에 출력한다. 실행: ./deploy/show-qr.sh
set -euo pipefail
command -v qrencode >/dev/null || { echo "qrencode가 없어요: sudo apt install -y qrencode"; exit 1; }
command -v tailscale >/dev/null || { echo "tailscale이 설치돼 있지 않아요 (먼저 ./deploy/setup-remote.sh)"; exit 1; }

TOKEN=$(sudo grep '^MUSICBOX_TOKEN=' /etc/mueper.env | cut -d= -f2-)
[ -n "$TOKEN" ] || { echo "/etc/mueper.env 에서 토큰을 못 찾았어요"; exit 1; }
HOST=$(tailscale status --json | python3 -c 'import json,sys;print(json.load(sys.stdin)["Self"]["DNSName"].rstrip("."))')
[ -n "$HOST" ] || { echo "Tailscale 주소를 못 찾았어요 (tailscale status 확인)"; exit 1; }

URL_ENC=$(python3 -c 'import sys,urllib.parse;print(urllib.parse.quote(sys.argv[1],safe=""))' "https://$HOST")
TOKEN_ENC=$(python3 -c 'import sys,urllib.parse;print(urllib.parse.quote(sys.argv[1],safe=""))' "$TOKEN")

echo "※ 이 QR에는 서버 토큰이 들어 있어요. 화면을 남에게 보이거나 캡처해서 공유하지 마세요."
echo
qrencode -t ansiutf8 "mueper://connect?url=${URL_ENC}&token=${TOKEN_ENC}"
echo
echo "서버 주소: https://$HOST"
