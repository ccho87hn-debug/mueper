#!/usr/bin/env bash
# 앱 서명 키를 한 번만 만든다. 이 키는 저장소에 올리지 않는다(.gitignore).
# 실행: cd android && ./make-keystore.sh
set -euo pipefail
command -v keytool >/dev/null || { echo "JDK가 필요해요: sudo apt install -y openjdk-17-jdk"; exit 1; }
DIR="$(cd "$(dirname "$0")" && pwd)/keystore"
mkdir -p "$DIR"
[ ! -e "$DIR/mueper.jks" ] || { echo "이미 $DIR/mueper.jks 가 있어요. 지우면 앱을 덮어 설치할 수 없게 되니 백업하세요."; exit 1; }

PASS=$(python3 -c 'import secrets;print(secrets.token_urlsafe(18))')
keytool -genkeypair -noprompt -keystore "$DIR/mueper.jks" -alias mueper \
  -keyalg RSA -keysize 2048 -validity 36500 -storepass "$PASS" -keypass "$PASS" \
  -dname "CN=Mueper, O=Personal" >/dev/null
printf 'password=%s\n' "$PASS" > "$DIR/keystore.properties"
chmod 600 "$DIR/mueper.jks" "$DIR/keystore.properties"

echo "만들었어요: $DIR/mueper.jks  (이 파일을 잃어버리지 마세요. 백업 필수)"
echo
echo "== GitHub 저장소 → Settings → Secrets and variables → Actions → New repository secret =="
echo "1) 이름: KEYSTORE_BASE64"
echo "   값은 아래 명령의 출력 전체:"
echo "   base64 -w0 $DIR/mueper.jks"
echo "2) 이름: KEYSTORE_PASSWORD"
echo "   값: $PASS"
echo
echo "※ 비밀번호와 키 파일은 남에게 보이거나 GitHub에 올리지 마세요."
