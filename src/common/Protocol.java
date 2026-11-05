package common;

// 서버와 클라이언트가 함께 쓰는 통신 규약 (docs/protocol.md 기준)
// 지금은 필요한 상수만 있고, 나머지는 구현하면서 추가한다
public class Protocol {

	// 구분 문자
	public static final String SEP_TYPE = "|"; // 종류|데이터

	// 메시지 종류
	public static final String JOIN_FAIL = "JOIN_FAIL"; // 참가 거절 (서버 → 요청자)

	// JOIN_FAIL 사유
	public static final String FAIL_FULL = "FULL"; // 2명이 꽉 참
}
