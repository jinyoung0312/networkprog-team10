package common;

// 서버와 클라이언트가 함께 쓰는 통신 규약 (docs/protocol.md 기준)
// 지금은 11주차까지 필요한 상수만 있고, 나머지는 구현하면서 추가한다
public class Protocol {

	// 접속
	public static final int PORT = 30000; // 서버 포트번호

	// 게임 루프
	public static final int TICK_MS = 33; // 상태 갱신 간격 (약 30회/초)

	// 구분 문자
	public static final String SEP_TYPE = "|"; // 종류|데이터
	public static final String SEP_ITEM = ";"; // 항목;항목
	public static final String SEP_VALUE = ","; // 값,값

	// 메시지 종류 (접속)
	public static final String JOIN = "JOIN"; // 참가 요청 (클라이언트 → 서버)
	public static final String JOIN_OK = "JOIN_OK"; // 참가 승인, 플레이어 ID (서버 → 요청자)
	public static final String JOIN_FAIL = "JOIN_FAIL"; // 참가 거절 (서버 → 요청자)
	public static final String QUIT = "QUIT"; // 나가기 (클라이언트 → 서버)

	// 메시지 종류 (로비)
	public static final String LOBBY = "LOBBY"; // 로비 정보 ID,닉네임,캐릭터,준비;… (서버 → 모두)
	public static final String READY = "READY"; // 닉네임,캐릭터,준비 (클라이언트 → 서버)
	public static final String READY_FAIL = "READY_FAIL"; // 준비 거절, 사유 (서버 → 요청자)

	// 메시지 종류 (게임)
	public static final String START = "START"; // 게임 시작 (서버 → 모두)
	public static final String INPUT = "INPUT"; // 이동 방향 (클라이언트 → 서버)
	public static final String STATE = "STATE"; // 게임 상태 (서버 → 모두)

	// JOIN_FAIL 사유
	public static final String FAIL_FULL = "FULL"; // 2명이 꽉 참

	// READY_FAIL 사유
	public static final String FAIL_DUPLICATE = "DUPLICATE"; // 닉네임 중복
	public static final String FAIL_BAD_NAME = "BAD_NAME"; // 닉네임 형식 오류 (1~8자, 한글·영문·숫자만)

	// 캐릭터 코드 (그림은 클라이언트가 이 코드로 찾는다. 캐릭터 이름을 코드로 쓰지 않는다)
	public static final String CHAR_1 = "C1";
	public static final String CHAR_2 = "C2";

	// STATE 항목 종류 (항목 맨 앞 글자)
	public static final String ITEM_TEAM = "T"; // 팀 정보
	public static final String ITEM_PLAYER = "P"; // 플레이어
	public static final String ITEM_MONSTER = "M"; // 몬스터: M,종류,x,y
	public static final String ITEM_WEAPON = "W"; // 무기 오브젝트: W,종류,x,y,반지름

	// STATE의 P 항목 값
	public static final String DIR_LEFT = "L"; // 왼쪽을 봄
	public static final String DIR_RIGHT = "R"; // 오른쪽을 봄
	public static final String ALIVE = "A"; // 생존
	public static final String DOWN = "D"; // 쓰러짐

	// 몬스터 종류 번호 (STATE의 M 항목)
	public static final int MONSTER_BASIC = 1; // 기본
	public static final int MONSTER_FAST = 2; // 빠름
	public static final int MONSTER_TANK = 3; // 튼튼함

	// 무기 종류 번호 (STATE의 W 항목)
	public static final int WEAPON_SHOT = 1; // 투사체 (가까운 적에게 발사)
	public static final int WEAPON_ORBIT = 2; // 회전체 (캐릭터 주위를 돎)
	public static final int WEAPON_AREA = 3; // 범위 공격 (주변 지속 피해, 그림 없이 반투명 원)

	// 크기 (반지름, px). 서버는 충돌 판정에, 클라이언트는 그리기에 쓴다 (지름 = 반지름×2)
	// 무기는 업그레이드로 크기가 바뀌므로 상수 없이 STATE의 W 항목에 담긴 반지름을 쓴다
	public static final int PLAYER_RADIUS = 16;

	// 몬스터 종류별 반지름. 모르는 종류는 기본 크기
	public static int monsterRadius(int type) {
		switch (type) {
		case MONSTER_FAST:
			return 12;
		case MONSTER_TANK:
			return 22;
		default:
			return 16;
		}
	}
}
