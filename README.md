# lenovo

```
cd ~ && curl -L -o mueper-server.deb https://github.com/ccho87hn-debug/mueper/raw/claude/serene-clarke-4w2mb0/dist/mueper-server_1.0_all.deb
file mueper-server.deb


sudo apt update && sudo apt install -y ibus ibus-hangul im-config libglib2.0-bin && im-config -n ibus && gsettings set org.freedesktop.ibus.general preload-engines "['hangul']" && gsettings set org.freedesktop.ibus.general engines-order "['hangul']" && gsettings set org.freedesktop.ibus.general use-system-keyboard-layout true && sudo sed -i 's/^XKBOPTIONS=.*/XKBOPTIONS="korean:ralt_hangul,korean:rctrl_hanja"/' /etc/default/keyboard && sudo reboot
```

# Mueper

개인용 음악 서버(리눅스 노트북) + 안드로이드 앱.
노트북이 유튜브에서 mp3를 추출해 저장하고, 폰 앱은 곡을 요청한 뒤 **스트리밍으로만** 재생합니다 (폰에 파일 저장 없음).

```
server/    Flask 서버 (app.py) + 배포 파일 (deploy/)
android/   Kotlin + Jetpack Compose 앱
```

## 1. 서버 설치 (노트북 A)

```bash
git clone <이 저장소> && cd mueper/server
sudo ./deploy/install.sh
```

`install.sh`가 하는 일: ffmpeg·python3-flask 설치, yt-dlp 최신 바이너리를 `/usr/local/bin`에 설치,
`/opt/mueper`에 서버 복사, 랜덤 토큰을 `/etc/mueper.env`에 생성, systemd 서비스(부팅 시 자동 실행, 죽으면 재시작)와
**주 1회 yt-dlp 자동 업데이트 타이머** 등록. 끝나면 토큰이 출력됩니다 (앱 빌드에 사용).

- 노래 저장 위치: `~/music` (`/etc/mueper.env`의 `MUSICBOX_DIR`)
- 서버는 `127.0.0.1:8080`에만 열립니다. 외부 노출은 아래 Tailscale이 담당합니다.
- 상태 확인: `systemctl status mueper`, 로그: `journalctl -u mueper -f`, 타이머: `systemctl list-timers yt-dlp-update.timer`

동작 확인:

```bash
TOKEN=$(sudo grep MUSICBOX_TOKEN /etc/mueper.env | cut -d= -f2)
curl -H "X-Token: $TOKEN" "http://127.0.0.1:8080/api/search?q=아이유"
curl -H "X-Token: $TOKEN" -H 'Content-Type: application/json' -d '{"id":"<영상ID 11자>"}' http://127.0.0.1:8080/api/download
curl -H "X-Token: $TOKEN" http://127.0.0.1:8080/api/jobs
curl -H "X-Token: $TOKEN" http://127.0.0.1:8080/api/library
curl -H "X-Token: $TOKEN" -H "Range: bytes=0-99" -i "http://127.0.0.1:8080/api/stream/<파일명>.mp3"   # 206이면 시킹 가능
```

### API

| 메서드 | 경로 | 설명 |
|---|---|---|
| GET | `/api/search?q=` | 유튜브 8개 검색 (id, title, channel, duration, thumbnail) |
| POST | `/api/download` `{id}` | mp3 추출 요청 (한 번에 하나씩 처리, 중복 요청은 합침) |
| GET | `/api/jobs` | 작업 상태: `queued` / `downloading` / `done` / `error` |
| GET | `/api/library` | 저장된 mp3 (최신순) |
| GET | `/api/stream/<file>` | Range 지원 스트리밍 |
| DELETE | `/api/library/<file>` | 곡 파일 삭제 (재생목록에서도 빠짐, 되돌릴 수 없음) |
| GET/POST | `/api/playlists` | 재생목록 목록 / 새로 만들기 `{name}` |
| PUT/DELETE | `/api/playlists/<id>` | 이름·곡 변경 `{name?, files?}` / 목록 삭제 (곡 파일은 유지) |

인증: `X-Token` 헤더 또는 `?token=` 쿼리.

### 짧은 관리 명령어
설치하면 `mueper` 명령어가 생깁니다.

| 명령 | 하는 일 |
|---|---|
| `mueper qr` | 앱 연결용 QR 띄우기 |
| `mueper status` | 서버 상태 |
| `mueper restart` | 서버 재시작 |
| `mueper logs` | 최근 로그 50줄 |
| `mueper token` | 토큰 보기 |
| `mueper update` | 최신 코드 받고 다시 설치(재시작 포함) |

## 2. 덮개를 닫아도 안 꺼지게 하기

```bash
sudo nano /etc/systemd/logind.conf
```

아래 두 줄의 주석(`#`)을 풀고 값을 바꿉니다.

```
HandleLidSwitch=ignore
HandleLidSwitchExternalPower=ignore
```

```bash
sudo systemctl restart systemd-logind   # 로그인 세션이 끊길 수 있으니 재부팅해도 됩니다
```

화면 잠금/절전 설정(설정 → 전원 관리)에서 "절전 모드 진입"도 끄세요.

## 3. Tailscale (노트북 A와 폰 B 모두)

> 빠른 방법: `./server/deploy/setup-remote.sh` 한 번이면 아래 2·3번(덮개 설정, Tailscale, HTTPS 공개)을 자동으로 하고 앱에 넣을 값까지 출력합니다. 로그인과 콘솔에서 HTTPS 켜기만 직접 하면 됩니다.

노트북:

```bash
curl -fsSL https://tailscale.com/install.sh | sh
sudo tailscale up
```

폰: Play 스토어/Tailscale 앱 설치 → 같은 계정으로 로그인.

HTTPS 활성화 (최초 1회): Tailscale 관리 콘솔(https://login.tailscale.com/admin/dns)에서
**MagicDNS**와 **HTTPS Certificates**를 켭니다. 그다음 노트북에서:

```bash
sudo tailscale serve --bg --https=443 http://127.0.0.1:8080
tailscale serve status        # https://<기기이름>.<tailnet>.ts.net 주소 확인
```

이 `https://...ts.net` 주소가 앱의 `SERVER_URL`입니다. 포트포워딩은 필요 없습니다.
폰에서 Tailscale이 켜져 있어야 접속됩니다.

## 4. 안드로이드 앱 설치

서버 주소와 토큰은 **앱에서 입력**합니다. 빌드할 때 넣지 않으므로 APK 하나를 누구나 같은 파일로 쓸 수 있습니다.

### 방법 A: GitHub Releases에서 APK 받기 (추천)
1. 폰 브라우저에서 이 저장소의 **Releases** 페이지를 열고 최신 `mueper.apk`를 받습니다.
2. 파일을 열어 설치합니다. "출처를 알 수 없는 앱" 허용을 물으면 브라우저를 허용합니다.
3. 앱을 열면 연결 화면이 나옵니다. 둘 중 하나로 연결합니다.
   - **QR로 연결:** 노트북에서 `./server/deploy/show-qr.sh`를 실행하고, 앱의 [QR로 연결]로 화면의 QR을 찍습니다.
   - **직접 입력:** 서버 주소(`https://...ts.net`)와 토큰(`sudo grep MUSICBOX_TOKEN /etc/mueper.env`)을 입력합니다.
4. 처음 재생할 때 알림 권한과 배터리 최적화 제외 안내가 나오면 허용하세요.

업데이트는 새 APK를 받아 **그 위에 덮어서 설치**하면 됩니다. 저장된 연결 정보는 유지됩니다.
(저장소를 비공개로 바꿨다면 폰 브라우저에서 GitHub에 로그인해야 받을 수 있습니다.)
서버를 바꾸고 싶으면 앱의 "내 노래" 탭 오른쪽 위 **서버 변경**을 누르세요.

### 방법 B: 직접 빌드
필요: JDK 17 (JDK 25는 Kotlin 때문에 빌드가 실패합니다), Android SDK (platform 35, build-tools 35).

```bash
cd android
echo "sdk.dir=/path/to/Android/Sdk" > local.properties
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew assembleDebug
```

APK 위치: `android/app/build/outputs/apk/debug/app-debug.apk` (서버 주소·토큰은 들어 있지 않습니다)

### 업데이트를 덮어서 설치하려면: 서명 키 (한 번만 설정)
안드로이드는 앱 서명이 같아야 덮어 설치합니다. 키는 **저장소에 올리지 않고** GitHub Secrets에 둡니다.

```bash
cd android && ./make-keystore.sh
```

화면에 나오는 안내대로 저장소 Settings → Secrets and variables → Actions에 두 개를 등록합니다.
- `KEYSTORE_BASE64`: `base64 -w0 android/keystore/mueper.jks` 의 출력
- `KEYSTORE_PASSWORD`: 스크립트가 보여준 비밀번호

`android/keystore/mueper.jks`는 **백업**해 두세요 (잃어버리면 이후 덮어 설치가 안 됩니다). 이 파일과 `keystore.properties`는 `.gitignore`로 막혀 있습니다.
같은 키를 PC에서도 쓰려면 `android/keystore/`에 두면 debug/release 빌드가 모두 이 키로 서명됩니다.

### 새 버전 배포 (Releases)
```bash
git tag v1.1 && git push origin v1.1
```
태그를 올리면 GitHub Actions가 APK를 빌드해 Releases에 `mueper.apk`로 붙입니다. (`.github/workflows/android.yml`, 수동 실행도 가능)
Secrets를 등록하지 않으면 임시 키로 서명되어 기존 앱 위에 덮어 설치되지 않을 수 있습니다.

## 앱 구성

- 하단 탭 2개: **검색**(후보 → 받기 → 대기/받는 중/완료/오류 표시), **내 노래**(전체 곡 / 재생목록)
- 하단 재생 바: 이전곡 / 재생·일시정지 / 다음곡
- **재생목록:** 서버에 저장됩니다(앱을 지워도 유지). 곡 옆 버튼으로 추가, 목록에서 곡 빼기·이름 변경·목록 삭제. 곡 파일은 삭제되지 않습니다.
- 재생은 Media3 `MediaSessionService`(포그라운드 서비스, `mediaPlayback`)라서 화면을 꺼도 유지되고 알림·잠금화면·블루투스 버튼이 동작합니다.
- 파일은 캐시/다운로드하지 않습니다 (ExoPlayer 메모리 버퍼만 사용). 연결 정보는 폰 안에서 Android Keystore 키로 암호화해 저장합니다.
- **곡 삭제:** 전체 곡에서 곡 옆 ⋮ → 삭제. 서버의 mp3가 지워지고 담긴 리스트에서도 빠집니다 (확인 창 있음).
- **진행 막대:** 재생 바 위 막대를 누르거나 끌어서 원하는 위치로 이동합니다.
- 만들지 않은 것: 반복·셔플, 계정.

## 백그라운드 재생이 끊길 때 (폰 절전 설정)

앱은 첫 재생 때 "배터리 최적화 제외"를 한 번 물어봅니다. 그래도 화면을 끄면 재생이 멈추면 폰 제조사의 절전 기능 때문입니다.

- **공통:** 설정 → 앱 → Mueper → 배터리 → "제한 없음"(또는 "최적화 안 함")
- **삼성:** 설정 → 배터리 → 백그라운드 사용 제한 → "사용하지 않는 앱을 절전 모드로 전환" 끄기, 또는 "절전 모드에 들어가지 않는 앱"에 Mueper 추가
- **샤오미/Redmi/POCO:** 설정 → 앱 → 앱 관리 → Mueper → 절전 모드 → "제한 없음", 그리고 "자동 시작" 허용
- **화웨이/오너/기타 중국 제조사:** 배터리 → 앱 실행 관리 → Mueper를 "수동 관리"로 바꾸고 백그라운드 활동 허용
- **알림 권한:** 거부했다면 설정 → 앱 → Mueper → 알림 허용. 허용하지 않으면 알림창/잠금화면 컨트롤이 보이지 않습니다.

네트워크가 잠깐 끊기면 앱이 자동으로 재시도하고, 연결이 돌아오면 이어서 재생합니다.
