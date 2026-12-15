# networkprog-team10

네트워크프로그래밍 10조(윤진영, 채민우)의 2인 협동 서바이벌 게임 **커비 서바이벌**. Java 21 Swing과 TCP 소켓으로 만들었고, 외부 라이브러리는 쓰지 않는다.

## 실행 방법

1. 빌드 (레포 루트에서). Eclipse로 열면 자동으로 빌드된다.

   ```bash
   # Git Bash
   javac -encoding UTF-8 -d bin $(find src -name "*.java")
   ```

   ```powershell
   # PowerShell
   javac -encoding UTF-8 -d bin (Get-ChildItem -Recurse src -Filter *.java).FullName
   ```

2. 서버 실행: `java -cp bin server.GameServer` (포트 30000. 랭킹 기록은 서버를 실행한 폴더의 `ranking.txt`에 쌓인다)
3. 클라이언트 2개 실행: 터미널 두 개에서 각각 `java -cp bin client.GameClient`
   - 레포 루트에서 실행해야 `assets/images/`의 그림을 찾는다.
   - 다른 PC의 서버에 접속할 때는 타이틀 화면 오른쪽 아래 서버 주소 칸에 서버 PC의 IP를 넣는다 (기본값 `localhost`).
4. 그림 파일은 저작권 때문에 git에 올리지 않는다. 팀원에게 받아 `assets/images/`에 넣는다. 그림이 없어도 도형으로 그려져 실행은 된다 (`assets/README.md`).

## 조작

| 할 일 | 키 |
| --- | --- |
| 이동 (공격은 자동) | 방향키 또는 WASD |
| 레벨업·보물상자 카드 고르기 | 카드 클릭 또는 1·2·3 |
| 쓰러졌을 때 동료 보기 | 스페이스바를 누르고 있기 |
| 결과 창에서 로비로 | 엔터 또는 "로비로" |

## 문서

- `docs/proposal.md`: 기능 우선순위, 역할 분담, 주차별 일정
- `docs/protocol.md`: 메시지 목록과 형식
- `docs/game-design.md`: 플레이어·몬스터·보스·무기·업그레이드·맵의 수치와 행동, 화면 연출
- `assets/README.md`: 그림 파일 목록과 출처
