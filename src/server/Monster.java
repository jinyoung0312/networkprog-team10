// Monster.java (몬스터 한 마리)

package server;

import common.Protocol;

// 게임 루프 스레드에서만 만들고 바꾼다 (다른 스레드가 건드리지 않으므로 동기화가 필요 없다)
public class Monster {

	private final int type; // 종류 (Protocol.MONSTER_BASIC 등)
	private final int radius; // 충돌용 반지름(px). 클라이언트도 같은 값으로 그린다
	private final double speed; // 한 틱에 움직이는 거리(px)
	private final int damage; // 플레이어에게 닿았을 때 주는 피해
	private final int exp; // 죽을 때 떨어뜨리는 보석의 경험치
	private int hp; // 체력. 0이 되면 죽는다
	private double x, y; // 맵 위치(px)

	public Monster(int type, double x, double y) {
		this.type = type;
		this.x = x;
		this.y = y;
		radius = Protocol.monsterRadius(type);
		speed = speedOf(type);
		hp = maxHpOf(type);
		damage = damageOf(type);
		exp = expOf(type);
	}

	// 종류별 경험치 (docs/game-design.md 2-1)
	private static int expOf(int type) {
		switch (type) {
		case Protocol.MONSTER_TANK:
			return 3;
		case Protocol.MONSTER_DASH:
			return 2;
		default: // 기본, 빠름
			return 1;
		}
	}

	// 종류별 닿았을 때 피해
	private static int damageOf(int type) {
		switch (type) {
		case Protocol.MONSTER_FAST:
			return 4;
		case Protocol.MONSTER_TANK:
			return 10;
		default:
			return 5;
		}
	}

	// 종류별 이동 속도. 플레이어(4.0)보다 느려서 계속 움직이면 도망칠 수 있다
	private static double speedOf(int type) {
		switch (type) {
		case Protocol.MONSTER_FAST:
			return 3.0;
		case Protocol.MONSTER_TANK:
			return 1.3;
		default:
			return 2.0;
		}
	}

	// 종류별 최대 체력
	private static int maxHpOf(int type) {
		switch (type) {
		case Protocol.MONSTER_FAST:
			return 6;
		case Protocol.MONSTER_TANK:
			return 30;
		default:
			return 10;
		}
	}

	public double getX() {
		return x;
	}

	public double getY() {
		return y;
	}

	public int getRadius() {
		return radius;
	}

	public int getHp() {
		return hp;
	}

	public int getDamage() {
		return damage;
	}

	public int getExp() {
		return exp;
	}

	// 무기에 맞았을 때. 체력이 0 이하가 되면 true (죽음)
	public boolean takeDamage(int dmg) {
		hp -= dmg;
		return hp <= 0;
	}

	// 한 틱 동안 목표 위치(가장 가까운 플레이어) 쪽으로 움직인다
	public void moveToward(double tx, double ty) {
		double ddx = tx - x, ddy = ty - y;
		double dist = Math.sqrt(ddx * ddx + ddy * ddy);
		if (dist < 1) {
			return; // 이미 닿아 있음
		}
		double step = Math.min(speed, dist); // 목표를 지나치지 않게 한다
		x += ddx / dist * step; // 방향(단위 벡터) × 거리
		y += ddy / dist * step;
	}

	// STATE의 M 항목: M,종류,x,y
	public String toState() {
		String v = Protocol.SEP_VALUE;
		return Protocol.ITEM_MONSTER + v + type + v + Math.round(x) + v + Math.round(y);
	}
}
