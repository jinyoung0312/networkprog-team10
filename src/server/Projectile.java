// Projectile.java (날아가는 투사체 하나)

package server;

import java.util.ArrayList;

import common.Protocol;

// 쏜 방향으로 곧게 날아가다 수명이 다하거나 맵 밖으로 나가면 사라진다
// 관통(pierce)이 2 이상이면 그 수만큼 다른 몬스터를 맞힌 뒤 사라진다
// 게임 루프 스레드에서만 만들고 바꾼다
public class Projectile {

	private final int type; // 무기 종류 (STATE의 W 항목)
	private final int ownerId; // 쏜 플레이어 ID
	private double x, y; // 맵 위치(px)
	private final double vx, vy; // 한 틱에 움직이는 거리(px)
	private final int radius; // 충돌용 반지름(px). 클라이언트도 이 값으로 그린다
	private final int damage; // 몬스터를 맞힐 때 주는 피해
	private int life; // 남은 틱
	private int pierceLeft; // 앞으로 더 맞힐 수 있는 몬스터 수. 0이 되면 사라진다
	// 이미 맞힌 몬스터 (관통할 때 같은 몬스터를 또 맞히지 않게)
	private final ArrayList<Monster> hit = new ArrayList<>();

	public Projectile(int type, int ownerId, double x, double y, double vx, double vy, int radius, int damage, int life,
			int pierce) {
		this.type = type;
		this.ownerId = ownerId;
		this.x = x;
		this.y = y;
		this.vx = vx;
		this.vy = vy;
		this.radius = radius;
		this.damage = damage;
		this.life = life;
		this.pierceLeft = pierce;
	}

	// 아직 이 몬스터를 맞히지 않았으면 true
	public boolean canHit(Monster m) {
		return !hit.contains(m);
	}

	// 몬스터를 맞혔을 때. 더 맞힐 수 없으면 true (투사체를 없앤다)
	public boolean onHit(Monster m) {
		hit.add(m);
		pierceLeft--;
		return pierceLeft <= 0;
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

	// STATE의 W 항목: W,종류,x,y,반지름,각도 (투사체는 방향을 그리지 않으므로 각도 0)
	public String toState() {
		String v = Protocol.SEP_VALUE;
		return Protocol.ITEM_WEAPON + v + type + v + Math.round(x) + v + Math.round(y) + v + radius + v + 0;
	}
}
