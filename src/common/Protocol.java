package common;

// 서버와 클라이언트가 함께 쓰는 통신 규약 (docs/protocol.md 기준)
// 지금은 10주차에 필요한 상수만 있고, 나머지는 구현하면서 추가한다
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

	// 메시지 종류 (게임)
	public static final String START = "START"; // 게임 시작 (서버 → 모두)
	public static final String INPUT = "INPUT"; // 이동 방향 (클라이언트 → 서버)
	public static final String STATE = "STATE"; // 게임 상태 (서버 → 모두)

	// JOIN_FAIL 사유
	public static final String FAIL_FULL = "FULL"; // 2명이 꽉 참

	// STATE 항목 종류 (항목 맨 앞 글자)
	public static final String ITEM_TEAM = "T"; // 팀 정보
	public static final String ITEM_PLAYER = "P"; // 플레이어

	// STATE의 P 항목 값
	public static final String DIR_LEFT = "L"; // 왼쪽을 봄
	public static final String DIR_RIGHT = "R"; // 오른쪽을 봄
	public static final String ALIVE = "A"; // 생존
	public static final String DOWN = "D"; // 쓰러짐
}
