// Weapon.java (플레이어가 가진 무기 하나)

package server;

import common.Protocol;

// 무기의 성능(공격 간격, 피해, 크기 등)과 다음 공격까지 남은 시간을 담는다
// 레벨업으로 무기 레벨이, 업그레이드(U_POWER, U_HASTE)로 피해·공격 간격이 바뀐다. 게임 루프 스레드에서만 쓴다
// 수치는 docs/game-design.md 4-1(기본), 4-2(파이어·아이스 동작), 4-3(레벨별 강화)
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

	// 별 탄환·커터가 쓰는 값
	private double speed; // 투사체·부메랑이 한 틱에 가는 거리(px)
	private int shots = 1; // 한 번에 쏘는(던지는) 수 (가까운 몬스터부터 하나씩)

	// 별 탄환만 쓰는 값
	private int lifeTicks; // 투사체가 사라지기까지의 틱 (사거리 = speed × lifeTicks)
	private int pierce = 1; // 한 발이 맞힐 수 있는 몬스터 수

	// 커터만 쓰는 값
	private int reach; // 부메랑 사거리(px). 이 안에 몬스터가 있을 때만 던지고, 이만큼 날아간 뒤 돌아온다
	private int outCount = 0; // 아직 돌아오지 않은 부메랑 수. 0이 아니면 던지지 않는다

	// 소드만 쓰는 값
	public static final int SLASH_FIND_RANGE = 160; // 이 안의 가장 가까운 몬스터 쪽으로 벤다
	private boolean fullCircle = false; // true면 뒤쪽 반원도 함께 벤다 (Lv5)

	// 파이어·아이스가 쓰는 값 (앞쪽 부채꼴. 방향은 소드와 같은 규칙, 거리는 radius)
	public static final int FLAME_TICKS = 15; // 파이어: 한 번에 0.5초 동안 뿜는다
	public static final int FLAME_HIT_EVERY = 3; // 파이어: 뿜는 동안 3틱마다 피해
	public static final int BURN_TICKS = 60; // 화상: 2초 동안
	public static final int BURN_EVERY = 15; // 화상: 0.5초마다 피해
	public static final int FREEZE_SHOW_TICKS = 9; // 아이스: 입김을 0.3초 동안 보여 준다 (피해·얼림은 시작할 때 한 번)
	private int fanHalf; // 부채꼴 반각(도). 뿜는 방향의 좌우 이만큼
	private int burnDamage; // 파이어: 화상 피해 (0.5초마다)
	private int freezeTicks; // 아이스: 얼리는 시간(틱)

	public Weapon(int type) {
		this.type = type;
		switch (type) {
		case Protocol.WEAPON_BOOMERANG:
			baseInterval = 15; // 돌아온 뒤 0.5초 후 다시 던진다
			baseDamage = 6;
			radius = 12;
			speed = 9.0;
			reach = 220;
			break;
		case Protocol.WEAPON_AREA:
			baseInterval = 15; // 0.5초마다
			baseDamage = 3;
			radius = 60; // 플레이어 주변 원
			break;
		case Protocol.WEAPON_SLASH:
			baseInterval = 36; // 1.2초마다
			baseDamage = 10;
			radius = 80; // 플레이어 중심에서 80px 안
			break;
		case Protocol.WEAPON_FLAME:
			baseInterval = 60; // 뿜기 시작한 때부터 2초마다
			baseDamage = 2; // 3틱마다 (한 번 뿜을 때 5번)
			radius = 120; // 불이 닿는 거리
			fanHalf = 30; // 부채꼴 60°
			burnDamage = 1;
			break;
		case Protocol.WEAPON_FREEZE:
			baseInterval = 90; // 3초마다
			baseDamage = 3;
			radius = 100; // 입김이 닿는 거리
			fanHalf = 45; // 부채꼴 90°
			freezeTicks = 45; // 1.5초
			break;
		default: // 별 탄환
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
		switch (type) {
		case Protocol.WEAPON_BOOMERANG:
			levelUpBoomerang();
			return;
		case Protocol.WEAPON_AREA:
			levelUpArea();
			return;
		case Protocol.WEAPON_SLASH:
			levelUpSlash();
			return;
		case Protocol.WEAPON_FLAME:
			levelUpFlame();
			return;
		case Protocol.WEAPON_FREEZE:
			levelUpFreeze();
			return;
		}
		switch (level) { // 별 탄환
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

	// 커터 레벨별 강화
	private void levelUpBoomerang() {
		switch (level) {
		case 2:
			baseDamage += 2;
			break;
		case 3:
			reach += 60; // 사거리 220 → 280
			break;
		case 4:
			shots = 2; // 가까운 두 마리 쪽으로 하나씩
			break;
		case 5:
			radius += 6;
			baseDamage += 3;
			break;
		}
	}

	// 스파크 레벨별 강화
	private void levelUpArea() {
		switch (level) {
		case 2:
		case 4:
			radius += 10;
			break;
		case 3:
			baseDamage += 1;
			break;
		case 5:
			baseInterval = (int) Math.round(baseInterval * 0.7); // 공격 간격 -30% (15 → 11틱)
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

	// 파이어 레벨별 강화
	private void levelUpFlame() {
		switch (level) {
		case 2:
			baseDamage += 1;
			break;
		case 3:
			radius += 30; // 거리 120 → 150
			break;
		case 4:
			fanHalf += 10; // 부채꼴 60° → 80°
			break;
		case 5:
			baseInterval = (int) Math.round(baseInterval * 0.75); // 공격 간격 -25% (60 → 45틱)
			burnDamage += 1;
			break;
		}
	}

	// 아이스 레벨별 강화
	private void levelUpFreeze() {
		switch (level) {
		case 2:
			freezeTicks += 15; // 얼리는 시간 +0.5초
			break;
		case 3:
			radius += 30; // 거리 100 → 130
			break;
		case 4:
			fanHalf += 15; // 부채꼴 90° → 120°
			break;
		case 5:
			baseInterval = (int) Math.round(baseInterval * 0.7); // 공격 간격 -30% (90 → 63틱)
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
	// 파이어는 앞의 불이 끝나기 전에 다시 뿜지 않도록 뿜는 시간보다 짧아지지 않는다
	public int getInterval() {
		int t = (int) Math.round(baseInterval * (1 - HASTE_PER_UPGRADE * hasteCount));
		return Math.max(type == Protocol.WEAPON_FLAME ? FLAME_TICKS : 1, t);
	}

	public int getFanHalf() {
		return fanHalf;
	}

	public int getBurnDamage() {
		return burnDamage;
	}

	public int getFreezeTicks() {
		return freezeTicks;
	}

	public int getShots() {
		return shots;
	}

	// 별 탄환·커터: 사거리(px). 이 안에 몬스터가 있을 때만 쏜다(던진다)
	// 소드·파이어·아이스: 방향을 찾는 거리(px). 이 안에 몬스터가 없어도 바라보는 쪽으로 벤다(뿜는다)
	// 스파크: 원의 반지름
	public double getRange() {
		switch (type) {
		case Protocol.WEAPON_BOOMERANG:
			return reach;
		case Protocol.WEAPON_AREA:
			return radius;
		case Protocol.WEAPON_SLASH:
		case Protocol.WEAPON_FLAME:
		case Protocol.WEAPON_FREEZE:
			return SLASH_FIND_RANGE;
		default:
			return speed * lifeTicks;
		}
	}

	public int getRadius() {
		return radius;
	}

	public boolean isFullCircle() {
		return fullCircle;
	}

	// 소드·스파크·파이어·아이스가 공격할 때 부른다. 다음 공격까지 기다리게 한다 (피해 판정은 게임 루프가 한다)
	public void startCooldown() {
		timer = getInterval();
	}

	// 매 틱 부른다. 남은 시간을 줄인다
	public void tick() {
		if (timer > 0) {
			timer--;
		}
	}

	// 공격할 수 있는지. 커터는 던진 부메랑이 모두 돌아온 뒤 기다리는 시간까지 지나야 한다
	public boolean isReady() {
		return timer == 0 && outCount == 0;
	}

	// (x, y)에서 목표 쪽으로 부메랑 하나를 던진다. 한 번에 여러 개를 던질 때는 목표마다 부른다
	// 기다리는 시간은 모두 돌아왔을 때(onBoomerangBack) 시작한다
	public Boomerang throwBoomerang(Player owner, double tx, double ty) {
		double dx = tx - owner.getX(), dy = ty - owner.getY();
		double dist = Math.sqrt(dx * dx + dy * dy);
		if (dist < 1) { // 목표가 바로 위에 있으면 오른쪽으로 던진다
			dx = 1;
			dy = 0;
			dist = 1;
		}
		outCount++;
		return new Boomerang(owner, this, dx / dist, dy / dist, speed, reach, radius, getDamage());
	}

	// 부메랑이 돌아왔거나 사라졌을 때 Boomerang이 부른다. 모두 돌아오면 다시 던질 때까지 기다리기 시작한다
	public void onBoomerangBack() {
		if (outCount > 0) {
			outCount--;
		}
		if (outCount == 0) {
			timer = getInterval();
		}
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
		case Protocol.W_FLAME:
			return Protocol.WEAPON_FLAME;
		case Protocol.W_FREEZE:
			return Protocol.WEAPON_FREEZE;
		default:
			return 0;
		}
	}
}
