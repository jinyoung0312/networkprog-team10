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
		default:
			return "무기 " + type;
		}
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
		default:
			return "";
		}
	}
}
