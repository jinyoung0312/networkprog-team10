// Boss.java (보스 한 마리)

package server;

import common.Protocol;

// 보스 (docs/game-design.md 3장). Monster를 이어받아서 무기에 맞는 판정과 처치는 일반 몬스터와 같은 코드로 처리한다
// 게임 루프 스레드에서만 만들고 바꾼다
public class Boss extends Monster {

	// 보스 1: 대시가 끝나고 3초 뒤 가장 가까운 플레이어 쪽으로 0.5초 동안 속도 10.0 대시
	public static final int DASH_INTERVAL_TICKS = 90;
	public static final int DASH_TICKS = 15;
	public static final double DASH_SPEED = 10.0;

	// 보스 2: 착지하고 5초 뒤 플레이어가 있던 곳으로 1초 동안 점프, 착지할 때 충격파
	public static final int JUMP_INTERVAL_TICKS = 150;
	public static final int JUMP_TICKS = 30;
	public static final int SHOCK_DAMAGE = 25; // 범위는 Protocol.BOSS_SHOCK_RANGE
	public static final int LAND_SHOW_TICKS = 9; // 착지 상태(충격파)를 STATE로 보여 주는 틱 (0.3초)

	// 아이스에 맞으면 얼지 않고 1초 동안 속도만 절반 (대시도 절반, 점프는 그대로)
	public static final int SLOW_TICKS = 30;

	private final int bossType; // Protocol.BOSS_DASHER 또는 BOSS_JUMPER
	private final int maxHp;
	private final double speed; // 평소 쫓아오는 속도

	private int waitTimer; // 다음 대시·점프까지 남은 틱
	private int actionTick = -1; // 대시·점프가 진행된 틱. -1이면 대시·점프 중이 아님
	private double dirX, dirY; // 대시 방향 (단위 벡터)
	private double fromX, fromY, toX, toY; // 점프 시작점과 도착점 (도착점은 맵 안으로 맞춘 값)
	private int landShow = 0; // 착지 상태가 남은 틱
	private boolean landed = false; // 이번 틱에 착지했으면 true (게임 루프가 takeLanding()으로 읽고 충격파를 준다)

	public Boss(int bossType, double x, double y) {
		super(bossType, x, y, maxHpOf(bossType), Protocol.bossRadius(bossType), speedOf(bossType), damageOf(bossType), 0);
		this.bossType = bossType;
		this.maxHp = maxHpOf(bossType);
		this.speed = speedOf(bossType);
		waitTimer = (bossType == Protocol.BOSS_JUMPER) ? JUMP_INTERVAL_TICKS : DASH_INTERVAL_TICKS;
	}

	// 종류별 수치 (docs/game-design.md 3장 표)
	private static int maxHpOf(int type) {
		return (type == Protocol.BOSS_JUMPER) ? 1500 : 600;
	}

	private static double speedOf(int type) {
		return (type == Protocol.BOSS_JUMPER) ? 1.2 : 3.0;
	}

	private static int damageOf(int type) {
		return (type == Protocol.BOSS_JUMPER) ? 20 : 15;
	}

	public int getBossType() {
		return bossType;
	}

	private boolean isJumping() {
		return bossType == Protocol.BOSS_JUMPER && actionTick >= 0;
	}

	// 닿았을 때 피해. 점프 중에는 닿아도 피해가 없다
	@Override
	public int getDamage() {
		return isJumping() ? 0 : super.getDamage();
	}

	// 보스는 얼지 않는다 (freezeTimer는 느려진 남은 틱으로 쓴다)
	@Override
	public boolean isFrozen() {
		return false;
	}

	@Override
	public void freeze(int ticks) {
		freezeTimer = Math.max(freezeTimer, SLOW_TICKS);
	}

	// 느려져 있으면 0.5, 아니면 1
	private double slowRate() {
		return freezeTimer > 0 ? 0.5 : 1.0;
	}

	// 이번 틱에 착지했는지 읽고 지운다 (착지 한 번에 충격파 한 번)
	public boolean takeLanding() {
		boolean b = landed;
		landed = false;
		return b;
	}

	// 한 틱 동안 움직인다. 목표는 가장 가까운 살아 있는 플레이어
	@Override
	public void moveToward(double tx, double ty) {
		if (bossType == Protocol.BOSS_JUMPER) {
			moveJumper(tx, ty);
		} else {
			moveDasher(tx, ty);
		}
		// 대시·점프로 맵 밖에 나가지 않게
		x = clamp(x, GameLoop.MAP_W);
		y = clamp(y, GameLoop.MAP_H);
	}

	// 보스 몸이 맵 밖으로 나가지 않는 좌표로 맞춘다
	private double clamp(double v, int mapSize) {
		int r = getRadius();
		return Math.max(r, Math.min(mapSize - r, v));
	}

	// 보스 1: 쫓아오다가 대시. 대시 방향은 대시를 시작한 순간의 플레이어 쪽
	private void moveDasher(double tx, double ty) {
		if (actionTick >= 0) { // 대시 중
			x += dirX * DASH_SPEED * slowRate();
			y += dirY * DASH_SPEED * slowRate();
			if (++actionTick >= DASH_TICKS) {
				actionTick = -1;
				waitTimer = DASH_INTERVAL_TICKS;
			}
			return;
		}
		double ddx = tx - x, ddy = ty - y;
		double dist = Math.sqrt(ddx * ddx + ddy * ddy);
		if (--waitTimer <= 0 && dist >= 1) {
			dirX = ddx / dist;
			dirY = ddy / dist;
			actionTick = 0; // 다음 틱부터 대시
			return;
		}
		moveStraight(tx, ty, speed * slowRate());
	}

	// 보스 2: 쫓아오다가 플레이어가 있던 곳으로 점프. 점프하는 동안 시작점에서 도착점으로 곧게 옮겨 간다
	private void moveJumper(double tx, double ty) {
		if (landShow > 0) {
			landShow--;
		}
		if (actionTick >= 0) { // 점프 중
			actionTick++;
			double t = (double) actionTick / JUMP_TICKS;
			x = fromX + (toX - fromX) * t;
			y = fromY + (toY - fromY) * t;
			if (actionTick >= JUMP_TICKS) {
				actionTick = -1;
				waitTimer = JUMP_INTERVAL_TICKS;
				landShow = LAND_SHOW_TICKS;
				landed = true;
			}
			return;
		}
		if (--waitTimer <= 0) {
			fromX = x;
			fromY = y;
			toX = clamp(tx, GameLoop.MAP_W); // 화면에 미리 보여 주는 곳과 실제 착지점이 같게
			toY = clamp(ty, GameLoop.MAP_H);
			actionTick = 0;
			return;
		}
		moveStraight(tx, ty, speed * slowRate());
	}

	private int state() {
		if (actionTick >= 0) {
			return (bossType == Protocol.BOSS_JUMPER) ? Protocol.BOSS_STATE_JUMP : Protocol.BOSS_STATE_DASH;
		}
		return landShow > 0 ? Protocol.BOSS_STATE_LAND : Protocol.BOSS_STATE_NORMAL;
	}

	// STATE의 B 항목: B,종류,x,y,체력,최대체력,상태. 점프 중에만 끝에 도착점 x,y를 붙인다 (피격 깜빡임은 클라이언트가 체력이 줄었는지로 판단한다)
	@Override
	public String toState() {
		String v = Protocol.SEP_VALUE;
		String s = Protocol.ITEM_BOSS + v + bossType + v + Math.round(x) + v + Math.round(y) + v + Math.max(getHp(), 0) + v
				+ maxHp + v + state();
		if (isJumping()) {
			s += v + Math.round(toX) + v + Math.round(toY);
		}
		return s;
	}
}
