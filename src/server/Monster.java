// Monster.java (몬스터 한 마리)

package server;

import common.Protocol;

// 게임 루프 스레드에서만 만들고 바꾼다 (다른 스레드가 건드리지 않으므로 동기화가 필요 없다)
// 수치는 docs/game-design.md 2-1, 행동은 2-2
public class Monster {

	// 피격 표시: 맞은 뒤 이만큼의 틱 동안 STATE의 피격 값이 1 (docs/game-design.md 9-3)
	public static final int HIT_SHOW_TICKS = 3;

	// 브론토 버트 물결 이동: 진행 방향의 옆으로 최대 24px, 한 번 왕복 1초(30틱)
	public static final double WAVE_AMPLITUDE = 24;
	public static final int WAVE_PERIOD_TICKS = 30;

	// 블레이드 나이트 돌진: 120px 안에 들어오면 0.5초 멈춘 뒤, 0.33초 동안 속도 8.0으로 돌진, 그 뒤 1초는 다시 돌진하지 않음
	public static final double DASH_TRIGGER_DIST = 120;
	public static final int DASH_WINDUP_TICKS = 15;
	public static final int DASH_TICKS = 10;
	public static final double DASH_SPEED = 8.0;
	public static final int DASH_COOLDOWN_TICKS = 30;

	// 블레이드 나이트의 상태
	private static final int CHASE = 0; // 평소처럼 쫓아옴
	private static final int WINDUP = 1; // 멈칫 (예고)
	private static final int DASH = 2; // 돌진

	private final int type; // 종류 (Protocol.MONSTER_BASIC 등)
	private final int radius; // 충돌용 반지름(px). 클라이언트도 같은 값으로 그린다
	private final double speed; // 한 틱에 움직이는 거리(px)
	private final int damage; // 플레이어에게 닿았을 때 주는 피해
	private final int exp; // 죽을 때 떨어뜨리는 보석의 경험치
	private int hp; // 체력. 0이 되면 죽는다
	protected double x, y; // 맵 위치(px). 충돌 판정과 STATE에 쓰는 실제 위치 (보스가 움직일 때도 쓴다)
	private int hitTimer = 0; // 피격 표시가 남은 틱

	// 아이스·파이어 (P3, docs/game-design.md 4-2). 얼음과 화상은 서로 영향을 주지 않는다
	protected int freezeTimer = 0; // 얼어 있는 남은 틱. 0보다 크면 움직이지 않고 닿아도 피해가 없다 (보스는 느려진 남은 틱)
	private int burnTimer = 0; // 화상이 남은 틱
	private int burnDamage = 0; // 화상 피해 (Weapon.BURN_EVERY틱마다)
	private Player burnOwner = null; // 화상을 입힌 플레이어 (결과 화면 통계에서 화상 피해를 이 사람 몫으로 센다)

	// 브론토 버트: 흔들리기 전 위치(이 점이 플레이어 쪽으로 곧장 간다)와 물결 진행 틱
	private double baseX, baseY;
	private int waveTick;

	// 블레이드 나이트
	private int dashState = CHASE;
	private int dashTimer = 0; // 지금 상태가 끝날 때까지 남은 틱 (CHASE면 다시 돌진할 수 있을 때까지)
	private double dashDirX, dashDirY; // 돌진 방향 (단위 벡터)

	// hpScale: 체력 배율 (밤에 새로 생기면 1.5. docs/game-design.md 7장)
	// waveStart: 물결이 시작되는 위치(틱). 여러 마리가 똑같이 흔들리지 않게 생성할 때 무작위로 준다
	public Monster(int type, double x, double y, double hpScale, int waveStart) {
		this.type = type;
		this.x = x;
		this.y = y;
		baseX = x;
		baseY = y;
		waveTick = waveStart;
		radius = Protocol.monsterRadius(type);
		speed = speedOf(type);
		hp = (int) Math.round(maxHpOf(type) * hpScale);
		damage = damageOf(type);
		exp = expOf(type);
	}

	public Monster(int type, double x, double y) {
		this(type, x, y, 1.0, 0);
	}

	// 보스용: 수치를 직접 받는다 (Boss가 부른다)
	protected Monster(int type, double x, double y, int hp, int radius, double speed, int damage, int exp) {
		this.type = type;
		this.x = x;
		this.y = y;
		baseX = x;
		baseY = y;
		this.hp = hp;
		this.radius = radius;
		this.speed = speed;
		this.damage = damage;
		this.exp = exp;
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
		case Protocol.MONSTER_DASH:
			return 8;
		default:
			return 5;
		}
	}

	// 종류별 이동 속도. 플레이어(4.0)보다 느려서 계속 움직이면 도망칠 수 있다 (블레이드 나이트의 돌진만 예외)
	private static double speedOf(int type) {
		switch (type) {
		case Protocol.MONSTER_FAST:
			return 3.0;
		case Protocol.MONSTER_TANK:
			return 1.3;
		case Protocol.MONSTER_DASH:
			return 1.6;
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
		case Protocol.MONSTER_DASH:
			return 20;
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

	// 닿았을 때 피해. 얼어 있으면 0
	public int getDamage() {
		return isFrozen() ? 0 : damage;
	}

	// 얼어 있는지 (보스는 얼지 않으므로 Boss가 false로 바꾼다)
	public boolean isFrozen() {
		return freezeTimer > 0;
	}

	// 아이스에 맞았을 때: ticks 동안 얼린다. 이미 얼어 있으면 더 긴 쪽으로 (보스는 Boss가 느려지게 바꾼다)
	public void freeze(int ticks) {
		freezeTimer = Math.max(freezeTimer, ticks);
	}

	// 파이어에 맞았을 때: 화상. 이미 화상 중이면 피해는 겹치지 않고 남은 시간만 다시 채운다 (피해는 더 큰 쪽)
	// owner: 불을 뿜은 플레이어. 마지막으로 불을 맞힌 사람의 몫으로 센다
	public void burn(int dmg, Player owner) {
		burnOwner = owner;
		if (burnTimer == 0) {
			burnDamage = dmg;
		} else {
			burnDamage = Math.max(burnDamage, dmg);
		}
		burnTimer = Weapon.BURN_TICKS;
	}

	public Player getBurnOwner() {
		return burnOwner;
	}

	// 매 틱 부른다. 이번 틱에 받을 화상 피해를 돌려준다 (없으면 0). 피해 주기·처치는 게임 루프가 한다
	// 화상 시간 2초 동안 0.5초마다: 남은 틱이 45·30·15·0이 되는 틱에 피해 (총 4번)
	public int takeBurnDamage() {
		if (burnTimer == 0) {
			return 0;
		}
		burnTimer--;
		return (burnTimer % Weapon.BURN_EVERY == 0) ? burnDamage : 0;
	}

	public int getExp() {
		return exp;
	}

	// 무기에 맞았을 때. 체력이 0 이하가 되면 true (죽음)
	public boolean takeDamage(int dmg) {
		hp -= dmg;
		hitTimer = HIT_SHOW_TICKS;
		return hp <= 0;
	}

	// 매 틱 부른다 (쫓아갈 플레이어가 없어도). 피격 표시·얼음 시간을 줄인다
	public void tick() {
		if (hitTimer > 0) {
			hitTimer--;
		}
		if (freezeTimer > 0) {
			freezeTimer--;
		}
	}

	// 한 틱 동안 목표 위치(가장 가까운 살아 있는 플레이어) 쪽으로 움직인다. 종류별 행동은 docs/game-design.md 2-2
	public void moveToward(double tx, double ty) {
		switch (type) {
		case Protocol.MONSTER_FAST:
			moveWave(tx, ty);
			break;
		case Protocol.MONSTER_DASH:
			moveDash(tx, ty);
			break;
		default:
			moveStraight(tx, ty, speed);
		}
		keepInMap(); // 블레이드 나이트의 돌진, 브론토 버트의 물결은 맵 밖으로 나갈 수 있다
	}

	// 몸이 맵 밖으로 나가지 않게 위치를 맞춘다 (보스는 Boss.moveToward가 따로 맞춘다)
	private void keepInMap() {
		x = Math.max(radius, Math.min(GameLoop.MAP_W - radius, x));
		y = Math.max(radius, Math.min(GameLoop.MAP_H - radius, y));
	}

	// 목표 쪽으로 곧장 step만큼 (목표를 지나치지 않게)
	protected void moveStraight(double tx, double ty, double step) {
		double ddx = tx - x, ddy = ty - y;
		double dist = Math.sqrt(ddx * ddx + ddy * ddy);
		if (dist < 1) {
			return; // 이미 닿아 있음
		}
		step = Math.min(step, dist);
		x += ddx / dist * step; // 방향(단위 벡터) × 거리
		y += ddy / dist * step;
	}

	// 브론토 버트: 흔들리기 전 위치는 목표 쪽으로 곧장 가고, 실제 위치는 진행 방향의 옆으로 사인 곡선만큼 비켜 있다
	private void moveWave(double tx, double ty) {
		double ddx = tx - baseX, ddy = ty - baseY;
		double dist = Math.sqrt(ddx * ddx + ddy * ddy);
		if (dist >= 1) {
			double step = Math.min(speed, dist);
			double ux = ddx / dist, uy = ddy / dist; // 진행 방향
			baseX += ux * step;
			baseY += uy * step;
			waveTick = (waveTick + 1) % WAVE_PERIOD_TICKS;
			double side = WAVE_AMPLITUDE * Math.sin(2 * Math.PI * waveTick / WAVE_PERIOD_TICKS);
			x = baseX - uy * side; // 진행 방향에 수직인 방향 (-uy, ux)
			y = baseY + ux * side;
		}
	}

	// 블레이드 나이트: 쫓아오다 120px 안이면 멈칫 → 그 순간의 플레이어 방향으로 돌진 → 1초 동안은 다시 돌진하지 않음
	private void moveDash(double tx, double ty) {
		switch (dashState) {
		case WINDUP:
			// 멈추기 시작한 틱을 포함해 DASH_WINDUP_TICKS 동안 멈춰 있고, 그다음 틱부터 돌진한다
			if (--dashTimer > 0) {
				return; // 멈춰 있다
			}
			dashState = DASH;
			dashTimer = DASH_TICKS;
			// 이번 틱부터 바로 돌진 (아래로 이어짐)
		case DASH:
			x += dashDirX * DASH_SPEED;
			y += dashDirY * DASH_SPEED;
			if (--dashTimer <= 0) {
				dashState = CHASE;
				dashTimer = DASH_COOLDOWN_TICKS;
			}
			return;
		default: // CHASE
			if (dashTimer > 0) {
				dashTimer--;
			}
			double ddx = tx - x, ddy = ty - y;
			double dist = Math.sqrt(ddx * ddx + ddy * ddy);
			if (dashTimer == 0 && dist < DASH_TRIGGER_DIST && dist >= 1) {
				// 멈추는 순간의 플레이어 방향을 기억해 두고 그쪽으로 돌진한다 (멈춘 동안 피할 수 있다)
				dashState = WINDUP;
				dashTimer = DASH_WINDUP_TICKS;
				dashDirX = ddx / dist;
				dashDirY = ddy / dist;
				return;
			}
			moveStraight(tx, ty, speed);
		}
	}

	// STATE의 M 항목: M,종류,x,y,피격,얼음,화상 (피격: 최근 HIT_SHOW_TICKS 안에 무기에 맞았으면 1. 얼음·화상: 그 상태면 1)
	public String toState() {
		String v = Protocol.SEP_VALUE;
		return Protocol.ITEM_MONSTER + v + type + v + Math.round(x) + v + Math.round(y) + v + (hitTimer > 0 ? 1 : 0) + v
				+ (isFrozen() ? 1 : 0) + v + (burnTimer > 0 ? 1 : 0);
	}
}
