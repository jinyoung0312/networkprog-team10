// Weapon.java (플레이어가 가진 무기 하나)

package server;

import common.Protocol;

// 무기의 성능(공격 간격, 피해, 크기 등)과 다음 공격까지 남은 시간을 담는다
// 레벨업으로 무기 레벨이, 업그레이드(U_POWER, U_HASTE)로 피해·공격 간격이 바뀐다. 게임 루프 스레드에서만 쓴다
// 수치는 docs/game-design.md 4-1(기본), 4-3(레벨별 강화)
public class Weapon {

	public static final int MAX_LEVEL = 5; // 무기 최대 레벨
	public static final double POWER_PER_UPGRADE = 0.10; // U_POWER 한 번에 피해 +10%
	public static final double HASTE_PER_UPGRADE = 0.08; // U_HASTE 한 번에 공격 간격 -8%

	private final int type; // 종류 (common.Protocol.WEAPON_SHOT 등)
	private int level = 1; // 무기 레벨 1~5
	private int baseInterval; // 공격 간격(틱). 업그레이드 보너스를 빼고 무기 레벨만 반영한 값
	private int baseDamage; // 한 번 맞힐 때 피해. 업그레이드 보너스를 빼고 무기 레벨만 반영한 값
	private int radius; // 크기(반지름, px). 투사체는 투사체 크기, 소드는 베는 범위. STATE의 W 항목으로 보낸다
	private int timer = 0; // 다음 공격까지 남은 틱. 0이면 공격할 수 있다
	private int powerCount = 0; // 플레이어의 U_POWER 횟수
	private int hasteCount = 0; // 플레이어의 U_HASTE 횟수

	// 투사체(별 탄환)만 쓰는 값
	private double speed; // 투사체가 한 틱에 가는 거리(px)
	private int lifeTicks; // 투사체가 사라지기까지의 틱 (사거리 = speed × lifeTicks)
	private int shots = 1; // 한 번에 쏘는 발 수 (가까운 몬스터부터 한 발씩)
	private int pierce = 1; // 한 발이 맞힐 수 있는 몬스터 수

	// 소드만 쓰는 값
	public static final int SLASH_FIND_RANGE = 160; // 이 안의 가장 가까운 몬스터 쪽으로 벤다
	private boolean fullCircle = false; // true면 뒤쪽 반원도 함께 벤다 (Lv5)

	public Weapon(int type) {
		this.type = type;
		switch (type) {
		case Protocol.WEAPON_SLASH:
			baseInterval = 36; // 1.2초마다
			baseDamage = 10;
			radius = 80; // 커비 중심에서 80px 안
			break;
		default: // 투사체 (부메랑·범위 공격은 아직 없다)
			baseInterval = 20; // 약 0.67초마다
			baseDamage = 5; // 기본 몬스터(체력 10)는 2번 맞으면 죽는다
			radius = 6;
			speed = 8.0;
			lifeTicks = 60; // 2초. 사거리 480px (화면 가로 절반 정도)
		}
	}

	public int getType() {
		return type;
	}

	public int getLevel() {
		return level;
	}

	public boolean isMaxLevel() {
		return level >= MAX_LEVEL;
	}

	// 무기 레벨을 1 올리고 레벨별 강화를 적용한다 (docs/game-design.md 4-3)
	public void levelUp() {
		if (isMaxLevel()) {
			return;
		}
		level++;
		if (type == Protocol.WEAPON_SLASH) {
			levelUpSlash();
			return;
		}
		switch (level) { // 투사체
		case 2:
			baseDamage += 2;
			break;
		case 3:
			shots = 2; // 가까운 두 마리에게 한 발씩
			break;
		case 4:
			baseInterval = (int) Math.round(baseInterval * 0.8); // 공격 간격 -20%
			break;
		case 5:
			baseDamage += 3;
			pierce = 2; // 한 발이 2마리까지 관통
			break;
		}
	}

	// 소드 레벨별 강화
	private void levelUpSlash() {
		switch (level) {
		case 2:
			baseDamage += 4;
			break;
		case 3:
			radius += 20; // 범위 80 → 100
			break;
		case 4:
			baseInterval = (int) Math.round(baseInterval * 0.8); // 공격 간격 -20%
			break;
		case 5:
			fullCircle = true; // 한 바퀴 베기
			break;
		}
	}

	// 플레이어의 업그레이드 횟수를 무기에 반영한다 (업그레이드를 고르거나 무기를 새로 얻었을 때)
	public void setBonus(int powerCount, int hasteCount) {
		this.powerCount = powerCount;
		this.hasteCount = hasteCount;
	}

	// 업그레이드 보너스를 넣은 피해
	public int getDamage() {
		return (int) Math.round(baseDamage * (1 + POWER_PER_UPGRADE * powerCount));
	}

	// 업그레이드 보너스를 넣은 공격 간격(틱). 1틱보다 짧아지지 않는다
	public int getInterval() {
		return Math.max(1, (int) Math.round(baseInterval * (1 - HASTE_PER_UPGRADE * hasteCount)));
	}

	public int getShots() {
		return shots;
	}

	// 투사체: 사거리(px). 이 안에 몬스터가 있을 때만 쏜다
	// 소드: 방향을 찾는 거리(px). 이 안에 몬스터가 없어도 바라보는 쪽으로 벤다
	public double getRange() {
		return type == Protocol.WEAPON_SLASH ? SLASH_FIND_RANGE : speed * lifeTicks;
	}

	public int getRadius() {
		return radius;
	}

	public boolean isFullCircle() {
		return fullCircle;
	}

	// 소드를 벨 때 부른다. 다음 공격까지 기다리게 한다 (피해 판정은 게임 루프가 한다)
	public void slash() {
		timer = getInterval();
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

	// (x, y)에서 목표 쪽으로 투사체 한 발을 만들고 다음 공격까지 기다리게 한다
	// 한 번에 여러 발을 쏠 때는 목표마다 부른다 (기다리는 시간은 같다)
	public Projectile fire(int ownerId, double x, double y, double tx, double ty) {
		timer = getInterval();
		double dx = tx - x, dy = ty - y;
		double dist = Math.sqrt(dx * dx + dy * dy);
		if (dist < 1) { // 목표가 바로 위에 있으면 오른쪽으로 쏜다
			dx = 1;
			dy = 0;
			dist = 1;
		}
		return new Projectile(type, ownerId, x, y, dx / dist * speed, dy / dist * speed, radius, getDamage(), lifeTicks,
				pierce);
	}

	// 업그레이드 코드 → 무기 종류 번호. 무기 업그레이드가 아니면 0
	public static int typeOf(String code) {
		switch (code) {
		case Protocol.W_SHOT:
			return Protocol.WEAPON_SHOT;
		case Protocol.W_BOOMERANG:
			return Protocol.WEAPON_BOOMERANG;
		case Protocol.W_AREA:
			return Protocol.WEAPON_AREA;
		case Protocol.W_SLASH:
			return Protocol.WEAPON_SLASH;
		default:
			return 0;
		}
	}
}
