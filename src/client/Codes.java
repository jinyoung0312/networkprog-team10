// Codes.java (코드 → 화면에 보일 이름·색 표)

package client;

import java.awt.Color;

import common.Protocol;

// 프로토콜에는 C1, 2 같은 코드만 오고, 화면에 보일 이름과 도형 색은 클라이언트가 이 표에서 찾는다
// (docs/protocol.md 5장 ⑤, docs/game-design.md 1-1·4장)
public class Codes {

	// 색(캐릭터 코드) 이름
	public static String colorName(String code) {
		switch (code) {
		case Protocol.CHAR_1:
			return "분홍";
		case Protocol.CHAR_2:
			return "검정";
		case Protocol.CHAR_3:
			return "빨강";
		case Protocol.CHAR_4:
			return "보라";
		default:
			return code;
		}
	}

	// 그림이 없을 때 도형으로 그릴 색, 로비의 색 견본
	public static Color colorOf(String code) {
		switch (code) {
		case Protocol.CHAR_1:
			return new Color(255, 150, 190);
		case Protocol.CHAR_2:
			return new Color(45, 45, 55);
		case Protocol.CHAR_3:
			return new Color(220, 50, 50);
		case Protocol.CHAR_4:
			return new Color(150, 80, 210);
		default:
			return Color.GRAY;
		}
	}

	// 보스 이름 (화면 위 체력 바에 쓴다)
	// 코드·프로토콜 값은 번호(1, 2)이고 이름은 화면 글자에만 쓴다 (docs/game-design.md 3장)
	public static String bossName(int type) {
		switch (type) {
		case Protocol.BOSS_DASHER:
			return "메타 나이트";
		case Protocol.BOSS_JUMPER:
			return "디디디 대왕";
		default:
			return "보스";
		}
	}

	// 시작 무기 이름
	public static String weaponName(int type) {
		switch (type) {
		case Protocol.WEAPON_SHOT:
			return "별 탄환";
		case Protocol.WEAPON_BOOMERANG:
			return "커터";
		case Protocol.WEAPON_AREA:
			return "스파크";
		case Protocol.WEAPON_SLASH:
			return "소드";
		case Protocol.WEAPON_FLAME:
			return "파이어";
		case Protocol.WEAPON_FREEZE:
			return "아이스";
		default:
			return "무기 " + type;
		}
	}

	// 레벨업 후보(업그레이드 코드) 이름. 무기는 무기 이름을 그대로 쓴다 (docs/game-design.md 5장)
	public static String upgradeName(String code) {
		switch (code) {
		case Protocol.W_SHOT:
			return weaponName(Protocol.WEAPON_SHOT);
		case Protocol.W_BOOMERANG:
			return weaponName(Protocol.WEAPON_BOOMERANG);
		case Protocol.W_AREA:
			return weaponName(Protocol.WEAPON_AREA);
		case Protocol.W_SLASH:
			return weaponName(Protocol.WEAPON_SLASH);
		case Protocol.W_FLAME:
			return weaponName(Protocol.WEAPON_FLAME);
		case Protocol.W_FREEZE:
			return weaponName(Protocol.WEAPON_FREEZE);
		case Protocol.U_MAXHP:
			return "최대 체력";
		case Protocol.U_SPEED:
			return "이동 속도";
		case Protocol.U_POWER:
			return "공격력";
		case Protocol.U_HASTE:
			return "공격 속도";
		case Protocol.U_MAGNET:
			return "자석";
		case Protocol.U_REVIVE:
			return "구조";
		case Protocol.U_HEAL:
			return "회복";
		default:
			return code; // 모르는 코드는 그대로 보여 준다
		}
	}

	// 레벨업 후보 설명 (한두 줄)
	public static String upgradeDesc(String code) {
		switch (code) {
		case Protocol.W_SHOT:
		case Protocol.W_BOOMERANG:
		case Protocol.W_AREA:
		case Protocol.W_SLASH:
		case Protocol.W_FLAME:
		case Protocol.W_FREEZE:
			return "없으면 새로 얻고, 있으면 무기 레벨 +1";
		case Protocol.U_MAXHP:
			return "최대 체력 +20, 체력도 20 회복";
		case Protocol.U_SPEED:
			return "이동 속도 +10%";
		case Protocol.U_POWER:
			return "모든 무기 피해 +10%";
		case Protocol.U_HASTE:
			return "모든 무기 공격 간격 -8%";
		case Protocol.U_MAGNET:
			return "보석 줍는 거리 +20px";
		case Protocol.U_REVIVE:
			return "동료 부활 시간 -25%";
		case Protocol.U_HEAL:
			return "체력 30 회복";
		default:
			return "";
		}
	}

	// 무기 업그레이드인지 (카드 위쪽 표시를 "무기"/"강화"로 나눌 때)
	public static boolean isWeaponUpgrade(String code) {
		return code.startsWith("W_");
	}

	// 시작 무기 한 줄 설명 (로비)
	public static String weaponDesc(int type) {
		switch (type) {
		case Protocol.WEAPON_SHOT:
			return "가장 가까운 적에게 별을 쏜다";
		case Protocol.WEAPON_BOOMERANG:
			return "날아갔다 돌아오는 부메랑, 관통";
		case Protocol.WEAPON_AREA:
			return "주변 원 안의 적에게 계속 피해";
		case Protocol.WEAPON_SLASH:
			return "앞쪽 반원을 칼로 벤다";
		case Protocol.WEAPON_FLAME:
			return "앞쪽 부채꼴로 불을 뿜어 화상";
		case Protocol.WEAPON_FREEZE:
			return "앞쪽 입김으로 적을 얼린다";
		default:
			return "";
		}
	}
}
