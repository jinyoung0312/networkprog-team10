// Protocol.java (서버와 클라이언트가 함께 쓰는 통신 규약)

package common;

// 메시지 종류, 구분 문자, 코드 값을 모아 둔다
// 형식과 전송 시점은 docs/protocol.md, 코드 값의 뜻과 수치는 docs/game-design.md를 따른다
// 서버와 클라이언트는 메시지 종류 문자열을 직접 쓰지 않고 여기 상수만 쓴다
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
	public static final String PARTNER_LEFT = "PARTNER_LEFT"; // 동료 이탈 알림 (서버 → 남은 클라이언트)

	// 메시지 종류 (로비)
	public static final String LOBBY = "LOBBY"; // 로비 정보 ID,닉네임,색,무기,준비;… (서버 → 모두)
	public static final String READY = "READY"; // 닉네임,색,무기,준비 (클라이언트 → 서버)
	public static final String READY_FAIL = "READY_FAIL"; // 준비 거절, 사유 (서버 → 요청자)

	// 메시지 종류 (게임)
	public static final String START = "START"; // 게임 시작 (서버 → 모두)
	public static final String INPUT = "INPUT"; // 이동 방향 (클라이언트 → 서버)
	public static final String STATE = "STATE"; // 게임 상태 (서버 → 모두)
	// 레벨업·보물상자, 레벨,후보1,후보2,후보3,레벨1,레벨2,레벨3,종류,제한시간(초) (서버 → 각 플레이어)
	public static final String LEVELUP = "LEVELUP";
	public static final String SELECT = "SELECT"; // 고른 후보 번호 1~3 (클라이언트 → 서버)
	public static final String RESUME = "RESUME"; // 게임 재개 (서버 → 모두)
	// 게임 종료, 결과,생존시간,처치수,레벨,ID,처치수,피해량,ID,처치수,피해량 (서버 → 모두)
	public static final String GAMEOVER = "GAMEOVER";

	// 메시지 종류 (랭킹)
	// 랭킹 요청 (클라이언트 → 서버, 로비 또는 타이틀. 타이틀은 JOIN 없이 보냄)
	public static final String RANK_REQ = "RANK_REQ";
	public static final String RANK = "RANK"; // 랭킹 목록 순위,팀,결과,생존시간,처치수;… (서버 → 요청자)

	// GAMEOVER 결과
	public static final String RESULT_CLEAR = "CLEAR"; // 제한 시간을 버팀
	public static final String RESULT_FAIL = "FAIL"; // 두 명 모두 쓰러짐

	// JOIN_FAIL 사유
	public static final String FAIL_FULL = "FULL"; // 참가 인원(2명) 또는 연결 수(참가 2 + 랭킹 2)가 꽉 참

	// READY_FAIL 사유
	public static final String FAIL_DUPLICATE = "DUPLICATE"; // 닉네임 중복
	public static final String FAIL_BAD_NAME = "BAD_NAME"; // 닉네임 형식 오류 (1~8자, 한글·영문·숫자만)
	public static final String FAIL_COLOR_TAKEN = "COLOR_TAKEN"; // 상대가 이미 고른 색

	// 캐릭터(색) 코드 (그림은 클라이언트가 이 코드로 찾는다. 캐릭터 이름이나 색 이름을 코드로 쓰지 않는다)
	public static final String CHAR_1 = "C1"; // 1번 플레이어 기본값
	public static final String CHAR_2 = "C2"; // 2번 플레이어 기본값
	public static final String CHAR_3 = "C3";
	public static final String CHAR_4 = "C4";

	// STATE 항목 종류 (항목 맨 앞 글자)
	public static final String ITEM_TEAM = "T"; // 팀 정보
	public static final String ITEM_PLAYER = "P"; // 플레이어
	// 몬스터: M,종류,x,y,피격,얼음,화상 (피격: 최근 3틱 안에 무기에 맞았으면 1, 얼음·화상: 그 상태면 1)
	public static final String ITEM_MONSTER = "M";
	// 무기 오브젝트: W,종류,x,y,반지름,각도[,폭] (방향이 없는 무기는 각도 0. 불 뿜기·냉기만 끝에 부채꼴 폭(도))
	public static final String ITEM_WEAPON = "W";
	public static final String ITEM_GEM = "G"; // 경험치 보석: G,x,y
	public static final String ITEM_BOSS = "B"; // 보스: B,종류,x,y,체력,최대체력,상태 (점프 중에만 끝에 도착점 x,y)

	// STATE의 P 항목 값
	public static final String DIR_LEFT = "L"; // 왼쪽을 봄
	public static final String DIR_RIGHT = "R"; // 오른쪽을 봄
	public static final String ALIVE = "A"; // 생존
	public static final String DOWN = "D"; // 쓰러짐

	// 몬스터 종류 번호 (STATE의 M 항목)
	public static final int MONSTER_BASIC = 1; // 기본
	public static final int MONSTER_FAST = 2; // 빠름
	public static final int MONSTER_TANK = 3; // 튼튼함
	public static final int MONSTER_DASH = 4; // 돌진 (멈칫한 뒤 짧게 돌진)

	// 보스 종류 번호 (STATE의 B 항목, docs/game-design.md 3장)
	public static final int BOSS_DASHER = 1; // 빠르게 쫓아오다 대시 베기 (경과 5:00)
	public static final int BOSS_JUMPER = 2; // 느리게 쫓아오다 점프해 내려찍기 (경과 8:00)

	// 보스 상태 (STATE의 B 항목 마지막 값)
	public static final int BOSS_STATE_NORMAL = 0; // 쫓아오는 중
	public static final int BOSS_STATE_DASH = 1; // 대시 베기 중 (보스 1)
	public static final int BOSS_STATE_JUMP = 2; // 점프 중, 닿아도 피해 없음 (보스 2)
	public static final int BOSS_STATE_LAND = 3; // 막 착지해 충격파를 낸 직후 (보스 2, 충격파 그리기용)
	// 보스 2 착지 충격파 범위(px). 서버 판정과 화면의 충격파 원이 같은 값을 쓴다
	public static final int BOSS_SHOCK_RANGE = 110;

	// LEVELUP의 마지막 값: 무엇 때문에 고르는지
	public static final int PICK_LEVELUP = 0; // 레벨업
	public static final int PICK_CHEST = 1; // 보스를 처치해 나온 보물상자 (레벨은 그대로)

	// 무기 종류 번호 (STATE의 W 항목, READY·LOBBY의 시작 무기)
	public static final int WEAPON_SHOT = 1; // 투사체 (가까운 적에게 발사)
	public static final int WEAPON_BOOMERANG = 2; // 부메랑 (던지면 날아갔다가 돌아옴)
	public static final int WEAPON_AREA = 3; // 범위 공격 (주변 지속 피해, 그림 없이 반투명 원)
	public static final int WEAPON_SLASH = 4; // 베기 (앞쪽 반원)
	public static final int WEAPON_FLAME = 5; // 불 뿜기 (앞쪽 부채꼴, 화상)
	public static final int WEAPON_FREEZE = 6; // 냉기 (앞쪽 부채꼴, 얼림)

	// 업그레이드 코드 (LEVELUP의 후보). 상수 이름은 코드 값과 같다. 효과와 최대 횟수는 docs/game-design.md 5장
	public static final String W_SHOT = "W_SHOT"; // 투사체 무기 얻기/레벨 +1
	public static final String W_BOOMERANG = "W_BOOMERANG"; // 부메랑 무기 얻기/레벨 +1
	public static final String W_AREA = "W_AREA"; // 범위 공격 무기 얻기/레벨 +1
	public static final String W_SLASH = "W_SLASH"; // 베기 무기 얻기/레벨 +1
	public static final String W_FLAME = "W_FLAME"; // 불 뿜기 무기 얻기/레벨 +1
	public static final String W_FREEZE = "W_FREEZE"; // 냉기 무기 얻기/레벨 +1
	public static final String U_MAXHP = "U_MAXHP"; // 최대 체력
	public static final String U_SPEED = "U_SPEED"; // 이동 속도
	public static final String U_POWER = "U_POWER"; // 공격력
	public static final String U_HASTE = "U_HASTE"; // 공격 속도
	public static final String U_MAGNET = "U_MAGNET"; // 보석 줍는 거리
	public static final String U_REVIVE = "U_REVIVE"; // 부활 시간 단축
	public static final String U_HEAL = "U_HEAL"; // 체력 회복

	// 크기 (반지름, px). 서버는 충돌 판정에, 클라이언트는 그리기에 쓴다 (지름 = 반지름×2)
	// 무기는 업그레이드로 크기가 바뀌므로 상수 없이 STATE의 W 항목에 담긴 반지름을 쓴다
	public static final int PLAYER_RADIUS = 16;
	public static final int GEM_RADIUS = 5; // 경험치 보석

	// 보스 종류별 반지름
	public static int bossRadius(int type) {
		return (type == BOSS_JUMPER) ? 40 : 28;
	}

	// 몬스터 종류별 반지름. 모르는 종류는 기본 크기
	public static int monsterRadius(int type) {
		switch (type) {
		case MONSTER_FAST:
			return 12;
		case MONSTER_TANK:
			return 22;
		default: // 기본, 돌진
			return 16;
		}
	}
}
