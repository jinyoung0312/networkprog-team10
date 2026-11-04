# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## 프로젝트 개요

네트워크프로그래밍 10조의 **2인 협동 서바이벌 게임**. 순수 Java(JDK 21) 프로젝트이며, 빌드 도구(Maven/Gradle) 없이 Eclipse 프로젝트 설정(`.project`, `.classpath`)으로 관리된다. 외부 라이브러리 의존성은 없다.

현재는 뼈대만 생성된 초기 단계로, 각 클래스는 비어 있다.

## 빌드 및 실행

소스 루트는 `src/`, 컴파일 출력은 `bin/`(gitignore 대상)이다. Eclipse에서는 자동 빌드되며, CLI에서는 다음과 같이 빌드한다.

```bash
# 빌드 (Git Bash)
javac -encoding UTF-8 -d bin $(find src -name "*.java")

# 서버 실행 → 클라이언트는 별도 터미널에서 2개 실행 (2인 플레이)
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

## 게임 설계 (제안서 기준)

- 2인 협동 서바이벌(뱀파이어 서바이버즈 스타일). 두 플레이어가 같은 맵에서 몰려오는 몬스터를 막으며 제한 시간을 버틴다.
- **서버 권한 방식**: 게임 상태(위치, 몬스터, 충돌·피해, 경험치·레벨업)는 서버만 계산한다. 클라이언트는 키 입력을 보내고 서버가 보낸 상태를 그리기만 한다. 게임 로직을 클라이언트에 넣지 않는다.
- 서버 게임 루프는 약 30회/초로 상태를 갱신해 두 클라이언트에 전송한다.

## 통신 프로토콜

- TCP 소켓. 메시지 하나는 한 줄 텍스트(줄바꿈으로 구분)이며 형식은 `종류|데이터`.
- 수신 측은 `readLine()` 후 `split("\\|", 2)`로 종류와 데이터를 나눈다. 데이터 안에서는 레코드를 `;`, 필드를 `,`로 구분한다.
- 메시지 종류 문자열은 `common.Protocol`의 상수만 사용한다(문자열 직접 입력 금지).
- 예정 메시지: LOGIN, LOBBY, READY, START, INPUT, STATE, LEVELUP, SELECT, GAMEOVER, RANKING

## 작업 규칙

- JDK 표준 라이브러리(Swing, java.net 등)만 사용한다. 외부 라이브러리 추가나 인터넷 오픈소스 코드 복사는 금지한다(수업 규정상 복사가 확인되면 F).
- 담당: `server` = 윤진영(백엔드), `client` = 채민우(프론트엔드), `common` = 공동. 다른 사람 담당 패키지를 수정해야 하면 수정 전에 사용자에게 먼저 확인한다.
- `common`(프로토콜)을 변경하면 커밋 메시지에 그 사실을 적는다.
- Swing 화면 갱신은 EDT에서 한다(`SwingUtilities.invokeLater`). 네트워크 수신은 별도 스레드에서 처리한다.

## 참고 문서

- 계획·설계 문서는 `docs/` 폴더에 모아 둔다. 기능을 구현하거나 설계를 바꾸기 전에 `docs/`에서 관련 문서를 먼저 확인한다.
- 계획이 바뀌면 관련 문서도 함께 수정한다.
- 현재 문서: `docs/proposal.md` (기능 우선순위, 메시지 목록, 주차별 일정)