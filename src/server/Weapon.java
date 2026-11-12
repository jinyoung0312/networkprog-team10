// Weapon.java (플레이어가 가진 무기 하나)

package server;

// 무기의 성능(공격 간격, 피해, 투사체 속도·크기·수명)과 다음 공격까지 남은 시간을 담는다
// 12주차 업그레이드에서 이 값들을 바꾼다. 게임 루프 스레드에서만 쓴다
public class Weapon {

	private final int type; // 종류 (common.Protocol.WEAPON_SHOT 등)
	private int interval; // 공격 간격(틱)
	private int damage; // 한 번 맞힐 때 피해
	private double speed; // 투사체가 한 틱에 가는 거리(px)
	private int radius; // 투사체 반지름(px). STATE의 W 항목으로 클라이언트에 보낸다
	private int lifeTicks; // 투사체가 사라지기까지의 틱 (사거리 = speed × lifeTicks)
	private int timer = 0; // 다음 공격까지 남은 틱. 0이면 공격할 수 있다

	public Weapon(int type) {
		this.type = type;
		// 지금은 투사체만 있다. 회전체·범위 공격은 12주차에 종류별 값을 추가한다
		interval = 20; // 약 0.67초마다
		damage = 5; // 기본 몬스터(체력 10)는 2번 맞으면 죽는다
		speed = 8.0;
		radius = 6;
		lifeTicks = 60; // 2초. 사거리 480px (화면 가로 절반 정도)
	}

	public int getType() {
		return type;
	}

	// 사거리(px). 이 안에 몬스터가 있을 때만 쏜다
	public double getRange() {
		return speed * lifeTicks;
	}

	// 매 틱 부른다. 남은 시간을 줄인다
	public void tick() {
		if (timer > 0) {
			timer--;
		}
	}

	public boolean isReady() {
		return timer == 0;
	}

	// (x, y)에서 목표 쪽으로 투사체를 만들고 다음 공격까지 기다리게 한다
	public Projectile fire(int ownerId, double x, double y, double tx, double ty) {
		timer = interval;
		double dx = tx - x, dy = ty - y;
		double dist = Math.sqrt(dx * dx + dy * dy);
		if (dist < 1) { // 목표가 바로 위에 있으면 오른쪽으로 쏜다
			dx = 1;
			dy = 0;
			dist = 1;
		}
		return new Projectile(type, ownerId, x, y, dx / dist * speed, dy / dist * speed, radius, damage, lifeTicks);
	}
}
