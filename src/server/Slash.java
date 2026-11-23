// Slash.java (소드 베기 효과 하나)

package server;

import common.Protocol;

// 피해는 베는 순간 게임 루프가 한 번에 준다. 이 객체는 화면에 베기 효과를 보여 주기 위해
// 베는 순간부터 SHOW_TICKS 동안 STATE에 W 항목을 넣는 일만 한다 (docs/game-design.md 4-2)
// 효과는 벤 플레이어를 따라다닌다. 게임 루프 스레드에서만 만들고 바꾼다
public class Slash {

	public static final int SHOW_TICKS = 6; // 0.2초 동안 보여 준다

	private final Player owner; // 벤 플레이어 (효과 위치)
	private final int radius; // 베는 범위(px)
	private final int angle; // 벤 방향 (도, 0 = 오른쪽, 90 = 아래쪽)
	private final boolean fullCircle; // 뒤쪽 반원도 함께 벴는지 (소드 Lv5)
	private int life = SHOW_TICKS; // 남은 틱

	public Slash(Player owner, int radius, int angle, boolean fullCircle) {
		this.owner = owner;
		this.radius = radius;
		this.angle = angle;
		this.fullCircle = fullCircle;
	}

	// 한 틱 지남. 다 보여 줬으면 true (목록에서 뺀다)
	public boolean tick() {
		return --life <= 0;
	}

	// STATE의 W 항목: W,4,x,y,범위,각도. 한 바퀴 베기면 반대쪽 반원까지 2개
	public String toState() {
		String item = item(angle);
		if (fullCircle) {
			item += Protocol.SEP_ITEM + item((angle + 180) % 360);
		}
		return item;
	}

	private String item(int a) {
		String v = Protocol.SEP_VALUE;
		return Protocol.ITEM_WEAPON + v + Protocol.WEAPON_SLASH + v + Math.round(owner.getX()) + v
				+ Math.round(owner.getY()) + v + radius + v + a;
	}
}
