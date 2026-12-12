# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## 프로젝트 개요

네트워크프로그래밍 10조의 **2인 협동 서바이벌 게임 "커비 서바이벌"**. 순수 Java(JDK 21) 프로젝트이며, 빌드 도구(Maven/Gradle) 없이 Eclipse 프로젝트 설정(`.project`, `.classpath`)으로 관리된다. 외부 라이브러리 의존성은 없다.

현재 진행 상황: `GameServer`에 접속 받기, 플레이어별 수신 스레드(`UserService`), 플레이어별 송신 스레드와 대기열(`WriteOne`), 전체 전송(`WriteAll`), 한 플레이어에게 전송(`writeToPlayer`), 정원 초과 접속 거절(`JOIN_FAIL|FULL`. 참가 인원 2명은 `JOIN`을 받을 때 세고, 연결은 랭킹만 보는 연결을 포함해 4개까지 받는다. 참가 전 연결이 10초 동안 아무것도 보내지 않으면 끊는다. 참가와 퇴장은 `joinLock` 안에서 처리)까지 구현되어 있다. `common.Protocol`에는 포트, 틱, 구분 문자, 접속·로비·게임·랭킹 메시지 종류(`LEVELUP`·`SELECT`·`RESUME`·`GAMEOVER`·`RANK_REQ`·`RANK`·`PARTNER_LEFT` 포함), 거절 사유(색 중복 포함), `GAMEOVER` 결과(`CLEAR`/`FAIL`), 캐릭터(색) 코드 `C1`~`C4`, STATE의 `T`·`P`·`M`·`W`·`G`·`B` 항목, 몬스터 종류 1~4·보스 종류 1~2·보스 상태 0~3·무기 종류 1~6 번호, `LEVELUP` 종류(`PICK_LEVELUP`/`PICK_CHEST`), 업그레이드 코드(`W_SHOT`~`U_HEAL`, `W_FLAME`·`W_FREEZE` 포함), 플레이어·몬스터·보스·보석 반지름, 보스 충격파 범위가 있고, 나머지 메시지 종류와 P3 상수는 이름만 정해 두었다(목록은 `docs/protocol.md` 7장). `UserService`에 메시지 종류별 분기(`JOIN`, `READY`, `INPUT`, `SELECT`, `RANK_REQ`, `QUIT`. `RANK_REQ`는 참가 전 연결(타이틀의 랭킹 버튼)에도 `RankingStore.topRanks()`로 답한다)와 `setPlayerId`/`getPlayerId`, `setUserName`/`getUserName`이 있다. `startGame()`이 `START`를 보내고 게임 루프(`GameLoop`, `Player`, `Monster`, `Weapon`, `Projectile`, `Boomerang`, `Slash`, `Gem`, `Boss`, `Breath`)를 시작하며, 게임 루프는 약 30회/초로 다음을 하고 `STATE`(`T`, `P`, `M`, `W`, `G` 항목, `T`의 레벨·경험치·필요 경험치·처치 수 포함)를 보낸다: `INPUT` 방향대로 플레이어 이동, 경과 시간 단계(0:00·1:00·3:00·5:00·8:00)마다 생성 간격(1.0~0.4초)·한 번에 만드는 수(1~3)·종류 비율을 바꿔 살아 있는 플레이어에게서 700px 떨어진 화면 밖에 몬스터 생성(종류 1~4, 최대 150마리, 5:00부터 새 몬스터 체력 ×1.5. 5:00·8:00에는 보스 1·2(`Boss`, `Monster`를 이어받음)도 한 마리씩 생성: 보스 1은 3초마다 0.5초 대시, 보스 2는 5초마다 1초 점프(점프 중 접촉 피해 없음) 후 착지 충격파 110px·25, `STATE`의 `B` 항목. 보스를 처치하면 보석 대신 보물상자로 레벨업처럼 멈추고 `LEVELUP` 마지막 값 1(레벨 그대로). 클라이언트는 `B` 항목으로 보스를 그린다: 그림이 없으면 도형, 머리 위·화면 위쪽 체력 바, 체력이 줄면 0.1초 하얗게, 대시 중 붉은 기운, 점프 중 그림만 띄우고 그림자는 바닥(도착점이 오면 그 자리에 충격파 범위 표시), 착지 때 110px까지 퍼지는 충격파 원, 보물상자는 창 제목 "보물상자!")과 가장 가까운 살아 있는 플레이어 추적(브론토 버트는 옆으로 ±24px 물결, 블레이드 나이트는 120px 안에서 0.5초 멈칫한 뒤 80px 돌진, `M`에 최근 3틱 피격 값·얼음·화상), 플레이어마다 로비에서 고른 시작 무기 하나로 시작(`startGame()`이 `getWeapon`으로 읽어 지급), 투사체 무기는 사거리(480px) 안의 가까운 몬스터에게 자동 발사(무기 레벨에 따라 2발·관통), 커터(220px 안의 가장 가까운 몬스터 쪽으로 부메랑을 던져 220px 날아갔다가 돌아옴. 관통하며 가는 길·오는 길에 한 번씩 피해, 돌아온 뒤 0.5초 후 다시 던짐, 던진 플레이어가 쓰러지면 사라짐. `W,2,…,0`), 스파크(0.5초마다 주변 반지름 60 원 안의 몬스터 모두에게 피해. 살아 있는 동안 매 틱 `W,3,x,y,반지름,0`), 소드(1.2초마다 160px 안의 가장 가까운 몬스터 쪽, 없으면 보는 쪽으로 앞쪽 반원 베기. 0.2초 동안 `W,4,x,y,범위,각도` 전송, Lv5는 한 바퀴라 `W` 2개. 투사체 `W`의 각도는 0), 파이어(2초마다 0.5초 동안 160px 안의 가장 가까운 몬스터 쪽, 없으면 보는 쪽으로 120px·60° 부채꼴에 불을 뿜어 3틱마다 피해 2와 화상(2초 동안 0.5초마다 1). `W,5,x,y,거리,각도,폭`), 아이스(3초마다 같은 방향 규칙으로 100px·90° 부채꼴에 피해 3과 1.5초 얼림(움직이지 않고 접촉 피해 없음). 보스는 얼지 않고 1초 동안 속도 절반. 0.3초 동안 `W,6,x,y,거리,각도,폭`), 투사체-몬스터 충돌(몬스터 체력 감소·처치), 몬스터-플레이어 충돌(닿은 몬스터 중 가장 큰 피해, 맞은 뒤 0.5초 무적, 체력 0이면 `DOWN`으로 이동·공격 불가), 부활(살아 있는 동료가 60px 안에 3초 머무르면 체력 50·2초 무적으로 일어남, 벗어나면 진행도가 초당 20씩 줄어듦, 동료의 `U_REVIVE` 1번당 시간 -25%, 진행도는 `P`의 마지막 값), 처치한 자리에 경험치 보석 드롭(최대 150개, 꽉 차면 경험치를 바로 팀에), 살아 있는 플레이어가 40px 안에 오면 획득해 팀 경험치에 더하기(필요 경험치 = 레벨 × 6), 필요량에 도달하면 한 레벨 올리고 일시정지(`STATE`·남은 시간 멈춤) → 플레이어마다 후보 3개를 뽑아 후보별 지금 레벨(무기는 무기 레벨, 나머지는 고른 횟수)과 함께 `LEVELUP` → 두 명 모두 `SELECT`하면 게임 루프 스레드에서 업그레이드 적용 후 `RESUME`(무기 6종 모두 후보, 무기 1~6의 Lv2~5 강화 반영. 로비에서 시작 무기로 5·6을 고르는 일은 아직 안 됨). 그 틱의 `STATE`를 보낸 뒤 레벨업보다 먼저 승패를 판정해, 제한 시간을 버티면 `CLEAR`, 두 명 모두 쓰러지면 `FAIL`로 판정한다. 게임 루프가 결과·생존 시간·처치 수·레벨과 플레이어별 통계(처치 수·가한 피해량. 모든 무기 피해가 `GameLoop.hit`을 거치며 쏜 플레이어 몫으로, 화상은 마지막으로 불을 맞힌 플레이어 몫으로 셈)를 `GameServer.endGame()`에 넘기면 `endGame()`이 `GAMEOVER|결과,생존시간,처치수,레벨,ID,처치수,피해량,ID,처치수,피해량`을 보내고 `onGameEnd()`를 불러 로비로 되돌린다(루프를 먼저 멈춰서 바로 다시 준비해도 시작된다. `GameServer.endGame()`이 `GAMEOVER` → `onGameEnd()` 다음에 `RankingStore.addRecord()`로 기록을 저장한다. 닉네임은 `onGameEnd()` 전에 읽어 둔다). `LobbyManager`는 `JOIN` 시 빈 플레이어 ID(1 또는 2)와 기본 색·시작 무기를 넣어 `JOIN_OK`와 `LOBBY`를 보내고, `READY`의 색 중복·닉네임 형식(완성된 한글·영문·숫자 1~8자. 쉼표가 들어가 값 개수가 넘치면 `BAD_NAME`)·닉네임 중복을 확인해 거절하면 `READY_FAIL`, 저장하면 `LOBBY`를 보내며(메시지는 잠금 안에서 보내 바뀐 순서대로 나간다), 두 명 모두 준비하면 `startGame()`을 부른다. 퇴장 시 남은 플레이어의 준비를 0으로 되돌리고 `PARTNER_LEFT` → `LOBBY` 순서로 보낸다(게임 중이었다면 `GameServer`가 먼저 게임 루프를 멈춘 뒤 부른다). 클라이언트는 `PARTNER_LEFT`를 받으면 로비 아래 안내 줄에 "상대방이 연결을 종료하였습니다"를 띄우고, 게임 화면(레벨업 창·결과 창 포함)이었으면 로비로 돌아간다(새 상대가 들어오거나 버튼을 누르면 안내를 지운다). `getColor`/`getWeapon`이 있다. `onGameEnd()`(두 명의 준비 해제 후 `LOBBY`)도 있다. 클라이언트는 화면 배경 그림 위에 부품을 겹치는 공통 부모(`BackgroundPanel`)와 버튼(`MenuButton`), 접속(타이틀) 화면(`ConnectPanel`: 플레이·랭킹·나가기, 서버 주소·접속), 로비 화면(`LobbyPanel`: 카드 두 장에 플레이어 1·2, 내 카드에서 닉네임·색·시작 무기 선택, 준비·랭킹 버튼), 랭킹 화면(`RankingPanel`: 로비의 랭킹 버튼 → `RANK_REQ` 전송, `RANK`를 받아 액자 안에 상위 10개 표. 타이틀의 랭킹 버튼은 `JOIN` 없이 랭킹용 연결을 잠깐 만들어 `RANK_REQ`를 보내고, `RANK`를 받거나 3초가 지나면 끊음), 게임 화면(`GamePanel`: `STATE`의 `T`·`P`·`M`·`W`·`G` 그리기(경험치 보석은 판정 크기의 2배로), `LEVELUP`을 받으면 후보 3장을 띄우는 레벨업 선택 창(클릭 또는 1·2·3 키 → `SELECT`, 고른 뒤 "동료 선택 대기 중", `RESUME`이면 닫기, 카드마다 지금 레벨 `Lv n`. 새 게임을 시작하면 결과 창·레벨업 창을 지움), `GAMEOVER`를 받으면 결과 창(클리어/게임 오버, 생존 시간·처치 수·도달 레벨, 로비로 버튼 또는 엔터 → 로비 화면), 소드 베기 효과(각도대로 돌린 반원, 0.2초 동안 흐려짐. 베기는 벤 플레이어와 각도로 구분), 커터 회전, 몬스터 피격 시 하얗게 깜빡임과 가까운 플레이어 쪽으로 뒤집기, 로비에서 고른 색으로 캐릭터 그리기, 머리 위 체력 바와 HUD(경험치 바·레벨·남은 시간·내 체력), 피격 효과, 쓰러짐 표시(무덤, 부활 진행도가 0보다 크면 무덤 둘레 원호와 게이지, 내가 쓰러지면 안내 문구), 바닥 그림, 내 캐릭터 중심 카메라, 방향이 바뀔 때만 `INPUT` 전송), `STATE`·`LOBBY` 파싱(`GameState`, `LobbyState`), 코드별 화면 이름·색 표(`Codes`), 통신 계층(`client/net`), 그림 로딩(`Assets`, 그림이 없으면 도형으로 그림)까지 있다. `RankingStore`(채민우)는 서버를 실행한 폴더의 `ranking.txt`에 끝난 게임마다 한 줄(`닉네임1,닉네임2,결과,생존시간,처치수,레벨`)을 덧붙이고, 서버가 시작할 때 읽어 생존 시간 → 처치 수 순으로 정렬해 들고 있다(`ranking.txt`는 git에 올리지 않는다). 참가한 플레이어가 나가면 `logout()`이 `lobby.onLeave()`를 부르기 전에 게임 루프를 멈춘다(`GAMEOVER`·기록 없음. 송신 오류는 소켓만 닫고 그 플레이어의 수신 스레드가 퇴장 처리. `WriteOne`은 대기열에 넣기만 하고 송신 스레드가 보내며, 보내지 못한 메시지가 150개(`STATE` 약 5초 분량) 쌓이면 받지 않는 연결로 보고 소켓을 닫는다. 퇴장할 때는 남은 메시지를 최대 0.5초 동안 보낸 뒤 닫는다). 예상하지 못한 오류가 나면 수신 스레드는 그 메시지만 건너뛰고, 게임 루프는 그 틱을 건너뛰되 1초(30틱) 연달아 나면 `FAIL`로 게임을 끝낸다. 진행 상황이 바뀌면 이 문단을 고친다.

## 빌드 및 실행

소스 루트는 `src/`, 컴파일 출력은 `bin/`(gitignore 대상)이다. Eclipse에서는 자동 빌드되며, CLI에서는 다음과 같이 빌드한다.

```bash
# 빌드 (Git Bash)
javac -encoding UTF-8 -d bin $(find src -name "*.java")

# 서버 실행 → 클라이언트는 별도 터미널에서 2개 실행 (2인 플레이)
# 레포 루트에서 실행해야 assets/images/ 상대 경로로 그림을 찾는다 (Eclipse 실행도 작업 폴더가 프로젝트 루트)
java -cp bin server.GameServer
java -cp bin client.GameClient
```

```powershell
# 빌드 (PowerShell)
javac -encoding UTF-8 -d bin (Get-ChildItem -Recurse src -Filter *.java).FullName
```

테스트 프레임워크와 린터는 아직 설정되어 있지 않다.

## 아키텍처

클라이언트-서버 구조이며, 패키지가 역할별로 나뉜다.

- `server` — `GameServer`: 서버 진입점(`main`). 두 플레이어의 접속을 받고 게임 상태를 관리하는 쪽.
- `client` — `GameClient`: 클라이언트 진입점(`main`). 각 플레이어가 실행한다.
- `common` — `Protocol`: 서버와 클라이언트가 **공유**하는 통신 규약(메시지 타입, 포맷 등)을 정의하는 곳.

`common` 패키지는 서버·클라이언트 양쪽에서 사용되므로, 프로토콜을 변경할 때는 `server`와 `client` 양쪽의 송수신 코드를 함께 수정해야 한다. `server`와 `client`는 서로를 직접 참조하지 않고 `common`만 공유하는 구조를 유지한다.

### 계획된 파일 구성과 담당

같은 파일을 두 사람이 동시에 고치지 않도록 파일 단위로 담당을 나눈다. 아래는 계획이며, 파일을 새로 만들 때 이 구분을 따른다.

| 위치 | 역할 | 담당 |
| --- | --- | --- |
| `server/GameServer` (내부 클래스 `UserService` 포함) | 서버 진입점, 접속 받기(accept), 접속자 목록(`UserVec`), 플레이어별 수신 스레드(`UserService`), 플레이어별 송신 스레드와 대기열(`WriteOne`), 전체 전송(`WriteAll`), 메시지 종류에 따라 로비·게임·랭킹 처리로 넘기기 | 윤진영 |
| `server` 게임 관련 클래스 (게임 루프, 플레이어, 몬스터, 무기 등) | 게임 루프, `STATE` 전송, 게임 로직 전체 | 윤진영 |
| `server/LobbyManager` | 로비 처리 (`JOIN`, `READY`, `READY_FAIL`, `LOBBY`), 게임 시작 판단 (`startGame()` 호출) | 채민우 |
| `server/RankingStore` | 기록 파일 저장, 랭킹 조회 (`RANK_REQ`, `RANK`) | 채민우 |
| `client/GameClient`, `client` 화면 클래스 | Swing 화면 전체 (접속·로비·게임·레벨업·결과·랭킹) | 채민우 |
| `client/net` 패키지 | 클라이언트 통신 계층 (서버 접속, 송신, 수신 스레드, 메시지 파싱, 연결 끊김 감지) | 채민우 |
| `client/Assets` | 그림 파일 로딩과 보관 (아래 "그림 리소스" 규칙) | 채민우 |
| `assets/images/`, `assets/README.md` | 그림 파일, 필요한 파일 목록, 출처 표 | 채민우 |
| `common/Protocol` 등 | 메시지 종류 상수, 구분 문자, 코드 표 | 공동 |

담당이 다른 클래스끼리는 공개 메서드로만 호출한다(예: `UserService`가 `LobbyManager`의 메서드를 호출, 게임 종료 시 게임 루프가 `RankingStore`에 기록 저장). 이런 공개 메서드의 이름이나 인자를 바꿀 때는 상대 담당자에게 먼저 알린다.

### 서버 클래스 간 호출 규칙 (확정)

윤진영 코드(`GameServer`, 게임 루프)와 채민우 코드(`LobbyManager`)가 서로 부르는 메서드는 아래로 정한다. 바꿀 때는 상대에게 먼저 알린다.

| 메서드 | 위치 (담당) | 누가 부르나 | 언제 |
| --- | --- | --- | --- |
| `LobbyManager(GameServer server)` (생성자) | `LobbyManager` (채민우) | `GameServer` | 서버가 시작할 때 `new LobbyManager(this)`로 한 번 만든다. `LobbyManager`는 받은 `server`로 `startGame()`, `WriteAll()`을 부른다 |
| `onJoin(UserService user)` | `LobbyManager` (채민우) | `UserService` | `JOIN`을 받았을 때 |
| `onReady(UserService user, String data)` | `LobbyManager` (채민우) | `UserService` | `READY`를 받았을 때. `data`는 `\|` 뒤 부분 그대로 (예: `진영,C1,2,1`) |
| `onLeave(UserService user)` | `LobbyManager` (채민우) | `UserService` | `QUIT`를 받았거나 연결이 끊겼을 때 |
| `startGame()` | `GameServer` 쪽 (윤진영) | `LobbyManager` | 두 명 모두 준비됐을 때 (10주차 임시: 두 명 모두 `JOIN`했을 때). 게임 루프를 시작하고 `START` 메시지도 이 안에서 보낸다(맵 크기·제한 시간은 게임 쪽 값이므로) |
| `setPlayerId(int id)`, `getPlayerId()` | `UserService` (윤진영) | `LobbyManager`가 `set`, 게임 로직이 `get` | `JOIN_OK`를 보내기 전에 플레이어 ID(1 또는 2)를 넣는다 |
| `setUserName(String name)`, `getUserName()` | `UserService` (윤진영) | `LobbyManager`가 `set`, 서버 로그·랭킹 저장이 `get` | `READY`에서 닉네임이 확정되면 넣는다. 캐릭터(색)와 준비 여부는 `LobbyManager`가 보관한다 |
| `String getColor(int playerId)`, `int getWeapon(int playerId)` | `LobbyManager` (채민우) | 게임 쪽 (`startGame()` 안) | 게임을 시작할 때 각 플레이어의 색(`C1`~)과 시작 무기 종류 번호를 읽는다. `synchronized`이며, `startGame()`이 `onReady` 안에서 불리므로 같은 스레드에서 불러도 막히지 않는다 (`docs/game-design.md` 12장) |
| `onGameEnd()` | `LobbyManager` (채민우) | 게임 쪽 | 게임이 정상적으로 끝났을 때(클리어·게임 오버) `GAMEOVER`를 보낸 뒤 부른다. 두 명의 준비를 0으로 되돌리고 모두에게 `LOBBY`를 보낸다. 게임 중 한 명이 나간 경우는 `onLeave`가 준비 해제와 `LOBBY`를 맡으므로 부르지 않는다 (12주차) |
| `addRecord(String name1, String name2, String result, int timeSec, int kills, int level)` | `RankingStore` (채민우) | `GameServer.endGame()` (게임 루프 스레드) | `GAMEOVER`를 보내고 `onGameEnd()`를 부른 다음(저장이 느려도 준비가 남지 않게, 15주차). `name1`·`name2`는 플레이어 1·2의 닉네임, `result`는 `CLEAR`/`FAIL`. 게임 중 이탈로 끝난 게임은 저장하지 않는다. `topRanks()`와 다른 스레드에서 불리므로 둘 다 `synchronized` (13주차) |
| `String topRanks()` | `RankingStore` (채민우) | `UserService` (`RANK_REQ` 분기) | `RANK_REQ`를 받았을 때(참가 전 연결 포함). 상위 10개를 `RANK` 메시지의 데이터 부분(`RANK\|` 뒤) 형식으로 돌려주고, 기록이 없으면 빈 문자열 (13주차) |

- `UserService`는 메시지 종류만 보고 해당 메서드로 넘긴다. 데이터 부분을 나누는 일은 받는 쪽이 한다.
- 받는 쪽은 넘겨받은 `UserService`의 `WriteOne()`으로 답장하고, 모두에게 보낼 때는 `GameServer`의 `WriteAll()`을 쓴다.
- 이름 규칙: 수업 예제에서 온 이름(`UserVec`, `UserService`, `WriteOne`, `WriteAll`)은 그대로 두고, 새로 만드는 메서드는 Java 관례대로 소문자로 시작한다(`onJoin`, `startGame`).
- 각자 자기 쪽 메서드를 먼저 빈 메서드로 만들어 커밋해 두면, 상대가 내용을 만들기 전에도 컴파일하며 작업할 수 있다.
- `RankingStore`는 `LobbyManager`처럼 `GameServer`가 한 번 만들어(`new RankingStore()`) 들고 있다.

## 그림 리소스 (교체 가능하게 유지)

캐릭터 그림은 '별의 커비' 캐릭터를 비상업적 수업 목적으로 사용하며, 나중에 다른 그림으로 바꿀 수 있어야 한다. 그래서 그림은 코드와 분리한다.

- 그림 파일은 레포 루트의 `assets/images/`에 두고, 파일 이름 규칙과 출처는 `assets/README.md`를 따른다.
- 그림 파일 경로와 파일 이름 문자열은 `client/Assets` 한 클래스에만 둔다. 화면 코드는 `Assets`의 메서드로 캐릭터 코드(`C1`), 몬스터·무기 종류 번호로 그림을 받아서 그리기만 한다.
- `Assets`는 시작할 때 그림을 한 번 읽어 보관한다. 파일이 없거나 읽기에 실패하면 예외로 멈추지 않고 `null`을 돌려주며, 화면 코드는 그때 색깔 도형으로 대신 그린다. 걷기 프레임이 있으면 있는 장수만큼 돌리고, 하나도 없으면 기본 그림 한 장, 그것도 없으면 도형으로 그린다(`docs/game-design.md` 9-1).
- 화면에 그리는 크기에 그림 원본 크기를 쓰지 않는다. 플레이어·몬스터·경험치 보석은 `common`의 크기 상수로, 무기 오브젝트는 `STATE`의 `W` 항목에 담긴 크기(반지름)로 그린다(업그레이드로 크기가 바뀌기 때문). 충돌 판정은 서버가 정한 크기로만 하며 그림과 무관하다.
- 캐릭터 이름(예: 커비)을 코드, 상수, 프로토콜 값에 쓰지 않는다. 코드는 `C1`, `C2`, 몬스터 `1`~`4`처럼 번호로 정한다.
- 서버(`server`)와 `common`은 그림을 전혀 다루지 않는다.

## 게임 설계 (제안서 기준)

- 2인 협동 서바이벌(뱀파이어 서바이버즈 스타일). 두 플레이어가 같은 맵에서 몰려오는 몬스터를 막으며 제한 시간을 버틴다.
- **서버 권한 방식**: 게임 상태(위치, 몬스터, 충돌·피해, 경험치·레벨업)는 서버만 계산한다. 클라이언트는 키 입력을 보내고 서버가 보낸 상태를 그리기만 한다. 게임 로직을 클라이언트에 넣지 않는다.
- 서버 게임 루프는 약 30회/초로 상태를 갱신해 두 클라이언트에 전송한다.
- 플레이어·몬스터·보스·무기·업그레이드·맵의 수치와 행동, 화면 연출(걷기·그림자·피격 깜빡임)은 `docs/game-design.md`를 따른다. 수치를 바꿀 때는 코드와 이 문서를 같이 고친다.

## 통신 프로토콜

- TCP 소켓. 메시지 하나는 한 줄 텍스트(줄바꿈으로 구분)이며 형식은 `종류|데이터`.
- 수신 측은 `readLine()` 후 `split("\\|", 2)`로 종류와 데이터를 나눈다. 데이터 안에서는 레코드를 `;`, 필드를 `,`로 구분한다.
- 메시지 종류 문자열은 `common.Protocol`의 상수만 사용한다(문자열 직접 입력 금지).
- 포트는 `30000`이며 `common.Protocol.PORT`에 있다. 서버와 클라이언트 모두 이 값을 쓴다.
- 메시지 목록, 형식, 전송 시점, 수신 후 처리는 `docs/protocol.md`를 따른다.

## 작업 규칙

- JDK 표준 라이브러리(Swing, java.net 등)만 사용한다. 외부 라이브러리 추가나 인터넷 오픈소스 코드 복사는 금지한다(수업 규정상 복사가 확인되면 F).
- 담당은 위 "계획된 파일 구성과 담당" 표를 따른다. 요약하면 윤진영 = 서버 접속 관리·게임 로직, 채민우 = 클라이언트 전체(화면과 통신 계층) + 서버의 로비·랭킹, 공동 = `common`. 다른 사람 담당 파일을 수정해야 하면 수정 전에 사용자에게 먼저 확인한다.
- `common`(프로토콜)을 변경하면 커밋 메시지에 그 사실을 적고 `docs/protocol.md`도 함께 고친다.
- Swing 화면 갱신은 EDT에서 한다(`SwingUtilities.invokeLater`). 네트워크 수신은 별도 스레드에서 처리한다.
- 서버 코드는 수업 예제(ServerEx)와 같은 구조와 이름을 따른다: 접속자 목록 `UserVec`, 플레이어별 스레드 `UserService`, 한 명에게 전송 `WriteOne`, 전체 전송 `WriteAll`. 새 코드도 이 구조에 맞춰 추가하고, 주석은 한국어로 짧게 단다.

## 참고 문서

- 계획·설계 문서는 `docs/` 폴더에 모아 둔다. 기능을 구현하거나 설계를 바꾸기 전에 `docs/`에서 관련 문서를 먼저 확인한다.
- 계획이 바뀌면 관련 문서도 함께 수정한다.
- 현재 문서: `docs/proposal.md` (기능 우선순위, 역할 분담, 주차별 일정), `docs/protocol.md` (메시지 목록과 형식, 구현 메모), `docs/game-design.md` (플레이어·몬스터·무기·업그레이드·맵의 수치와 행동, 화면 연출, 필요한 그림), `assets/README.md` (그림 파일 목록과 출처)
