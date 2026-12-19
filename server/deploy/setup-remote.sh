#!/usr/bin/env bash
# Tailscale 설치 + HTTPS 공개 + 덮개 닫아도 안 꺼지게 설정. 실행: ./deploy/setup-remote.sh
set -uo pipefail
say() { printf '\n== %s\n' "$*"; }

[ -f /etc/mueper.env ] || { echo "먼저 sudo ./deploy/install.sh 로 서버를 설치하세요."; exit 1; }
systemctl is-active --quiet mueper || { echo "mueper 서비스가 꺼져 있어요: sudo systemctl start mueper"; exit 1; }

say "1/4 Tailscale 설치"
if ! command -v tailscale >/dev/null; then
  curl -fsSL https://tailscale.com/install.sh | sh || { echo "Tailscale 설치 실패"; exit 1; }
else
  echo "이미 설치됨"
fi

say "2/4 Tailscale 로그인"
if ! sudo tailscale status >/dev/null 2>&1; then
  echo "아래에 링크가 나오면 브라우저로 열어 로그인하세요 (폰과 같은 계정)."
  sudo tailscale up || { echo "로그인 실패"; exit 1; }
else
  echo "이미 로그인됨"
fi

say "3/4 HTTPS 공개 (tailnet 안에서만)"
until sudo tailscale serve --bg --https=443 http://127.0.0.1:8080; do
  echo
  echo "→ 위 메시지의 링크(또는 login.tailscale.com/admin/dns)에서"
  echo "  MagicDNS 와 HTTPS Certificates 를 켜세요."
  read -r -p "켰으면 Enter (중단은 Ctrl+C): " _
done

say "4/4 덮개를 닫아도 꺼지지 않게 설정"
sudo mkdir -p /etc/systemd/logind.conf.d
printf '[Login]\nHandleLidSwitch=ignore\nHandleLidSwitchExternalPower=ignore\nHandleLidSwitchDocked=ignore\n' \
  | sudo tee /etc/systemd/logind.conf.d/mueper.conf >/dev/null
sudo systemctl kill -s HUP systemd-logind 2>/dev/null || true

HOST=$(tailscale status --json | python3 -c 'import json,sys;print(json.load(sys.stdin)["Self"]["DNSName"].rstrip("."))')
TOKEN=$(sudo grep '^MUSICBOX_TOKEN=' /etc/mueper.env | cut -d= -f2)
URL="https://$HOST"

say "접속 확인"
if curl -fsS -m 15 -H "X-Token: $TOKEN" "$URL/api/library" >/dev/null; then
  echo "성공: $URL 에서 서버가 응답합니다."
else
  echo "아직 응답이 없어요. 인증서 발급에 1~2분 걸릴 수 있으니 잠시 뒤 다시 실행하세요."
fi

cat <<OUT

================ 앱 빌드에 넣을 값 (android/local.properties) ================
SERVER_URL=$URL
MUSICBOX_TOKEN=$TOKEN
===============================================================================
토큰은 비밀번호입니다. 남에게 보내거나 GitHub에 올리지 마세요.
폰에도 Tailscale 앱을 설치해 같은 계정으로 로그인하고 켜 두세요.
OUT
