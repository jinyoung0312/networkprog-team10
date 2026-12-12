// Boomerang.java (커터가 던진 부메랑 하나)

package server;

import java.util.ArrayList;

import common.Protocol;

// 던진 방향으로 사거리만큼 날아간 뒤, 던진 플레이어의 지금 위치를 향해 돌아온다 (docs/game-design.md 4-2)
// 관통하며, 같은 몬스터는 가는 길에 한 번, 오는 길에 한 번까지 맞힌다
// 플레이어에 닿거나 플레이어가 쓰러지면 사라지고, 무기(Weapon)에 알려 다시 던질 때까지 기다리게 한다
// 게임 루프 스레드에서만 만들고 바꾼다
public class Boomerang {

	private final Player owner; // 던진 플레이어
	private final Weapon weapon; // 던진 무기 (돌아오면 알린다)
	private double x, y; // 맵 위치(px)
	private final double dirX, dirY; // 가는 방향 (단위 벡터)
	private final double speed; // 한 틱에 가는 거리(px)
	private final double range; // 가는 거리(px). 이만큼 가면 돌아온다
	private final int radius; // 충돌용 반지름(px). 클라이언트도 이 값으로 그린다
	private final int damage;
	private double traveled = 0; // 가는 길에 간 거리
	private boolean returning = false; // 돌아오는 중이면 true
	private final ArrayList<Monster> hitOut = new ArrayList<>(); // 가는 길에 맞힌 몬스터
	private final ArrayList<Monster> hitBack = new ArrayList<>(); // 오는 길에 맞힌 몬스터

	public Boomerang(Player owner, Weapon weapon, double dirX, double dirY, double speed, double range, int radius,
			int damage) {
		this.owner = owner;
		this.weapon = weapon;
		this.x = owner.getX();
		this.y = owner.getY();
		this.dirX = dirX;
		this.dirY = dirY;
		this.speed = speed;
		this.range = range;
		this.radius = radius;
		this.damage = damage;
	}

	public Player getOwner() {
		return owner;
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

	// 지금 길(가는 길/오는 길)에서 아직 이 몬스터를 맞히지 않았으면 true
	public boolean canHit(Monster m) {
		return !(returning ? hitBack : hitOut).contains(m);
	}

	public void onHit(Monster m) {
		(returning ? hitBack : hitOut).add(m);
	}

	// 한 틱 움직인다. 플레이어에게 돌아왔거나 플레이어가 쓰러졌으면 true (목록에서 뺀다)
	// true를 돌려줄 때 무기에 돌아왔다고 알린다
	public boolean move() {
		if (!owner.isAlive()) { // 던진 플레이어가 쓰러지면 그 자리에서 사라진다
			weapon.onBoomerangBack();
			return true;
		}
		if (!returning) {
			x += dirX * speed;
			y += dirY * speed;
			traveled += speed;
			if (traveled >= range) {
				returning = true;
			}
			return false;
		}
		// 플레이어의 지금 위치를 향해 돌아온다
		double dx = owner.getX() - x, dy = owner.getY() - y;
		double dist = Math.sqrt(dx * dx + dy * dy);
		if (dist <= speed + Player.RADIUS + radius) { // 이번 틱 안에 플레이어에 닿는다
			weapon.onBoomerangBack();
			return true;
		}
		x += dx / dist * speed;
		y += dy / dist * speed;
		return false;
	}

	// STATE의 W 항목: W,2,x,y,반지름,0 (회전은 클라이언트가 시간에 따라 스스로 그린다)
	public String toState() {
		String v = Protocol.SEP_VALUE;
		return Protocol.ITEM_WEAPON + v + Protocol.WEAPON_BOOMERANG + v + Math.round(x) + v + Math.round(y) + v + radius
				+ v + 0;
	}
}
