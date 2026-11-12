// Projectile.java (날아가는 투사체 하나)

package server;

import common.Protocol;

// 쏜 방향으로 곧게 날아가다 수명이 다하거나 맵 밖으로 나가면 사라진다
// 게임 루프 스레드에서만 만들고 바꾼다
public class Projectile {

	private final int type; // 무기 종류 (STATE의 W 항목)
	private final int ownerId; // 쏜 플레이어 ID
	private double x, y; // 맵 위치(px)
	private final double vx, vy; // 한 틱에 움직이는 거리(px)
	private final int radius; // 충돌용 반지름(px). 클라이언트도 이 값으로 그린다
	private final int damage; // 몬스터를 맞힐 때 주는 피해
	private int life; // 남은 틱

	public Projectile(int type, int ownerId, double x, double y, double vx, double vy, int radius, int damage, int life) {
		this.type = type;
		this.ownerId = ownerId;
		this.x = x;
		this.y = y;
		this.vx = vx;
		this.vy = vy;
		this.radius = radius;
		this.damage = damage;
		this.life = life;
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

	public int getDamage() {
		return damage;
	}

	public int getOwnerId() {
		return ownerId;
	}

	// 한 틱 동안 움직이고 수명을 줄인다
	public void move() {
		x += vx;
		y += vy;
		life--;
	}

	// 수명이 다했거나 맵 밖으로 나갔으면 없앤다
	public boolean isExpired(int mapW, int mapH) {
		return life <= 0 || x < -radius || y < -radius || x > mapW + radius || y > mapH + radius;
	}

	// STATE의 W 항목: W,종류,x,y,반지름
	public String toState() {
		String v = Protocol.SEP_VALUE;
		return Protocol.ITEM_WEAPON + v + type + v + Math.round(x) + v + Math.round(y) + v + radius;
	}
}
