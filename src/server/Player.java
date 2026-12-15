// Player.java (플레이어 1명의 게임 상태)

package server;

import java.util.ArrayList;
import java.util.HashMap;

import common.Protocol;

// 위치·체력 등은 게임 루프 스레드만 바꾼다
// 이동 방향(dx, dy)만 수신 스레드가 INPUT을 받을 때 바꾸므로 volatile로 둔다
public class Player {

	// 충돌·맵 경계용 반지름(px). 클라이언트도 같은 값으로 그린다
	public static final int RADIUS = Protocol.PLAYER_RADIUS;
	public static final int MAX_HP = 100; // 최대 체력
	public static final double SPEED = 4.0; // 한 틱에 움직이는 거리(px). 30틱이면 초당 약 120px
	// 맞은 뒤 다시 맞을 수 있을 때까지(약 0.5초). 몬스터가 여러 마리 붙어도 한 번씩만(가장 큰 피해로) 맞는다
	public static final int HURT_COOLDOWN_TICKS = 15;
	public static final int PICKUP_RANGE = 40; // 보석 줍는 거리(px). 플레이어 중심에서 보석 중심까지

	// 부활 (docs/game-design.md 1-3)
	// 살아 있는 동료가 이 거리(px) 안에 있으면 부활 진행도가 오른다. 중심에서 중심까지
	public static final int REVIVE_RANGE = 60;
	public static final int REVIVE_TICKS = 90; // 부활에 걸리는 틱 (약 3초)
	public static final double REVIVE_DECAY = 20.0 / 30; // 동료가 벗어나면 한 틱에 줄어드는 진행도 (초당 약 20)
	public static final int REVIVE_HP = 50; // 부활했을 때 체력
	public static final int REVIVE_SAFE_TICKS = 60; // 부활 직후 무적 틱 (약 2초)

	// 업그레이드 (docs/game-design.md 5장)
	public static final int MAX_WEAPONS = 3; // 가질 수 있는 무기 수
	public static final int MAXHP_PER_UPGRADE = 20; // U_MAXHP: 최대 체력 +20, 체력도 20 회복
	public static final double SPEED_PER_UPGRADE = 0.10; // U_SPEED: 이동 속도 +10%
	public static final int MAGNET_PER_UPGRADE = 20; // U_MAGNET: 줍는 거리 +20px
	public static final int HEAL_AMOUNT = 30; // U_HEAL: 체력 30 회복
	// U_REVIVE: 동료를 부활시키는 시간 -25% (처음 시간 기준으로 횟수만큼 뺀다)
	public static final double REVIVE_PER_UPGRADE = 0.25;
	// 후보로 나올 수 있는 무기 업그레이드 (무기 6종 모두)
	private static final String[] WEAPON_CODES = { Protocol.W_SHOT, Protocol.W_BOOMERANG, Protocol.W_AREA,
			Protocol.W_SLASH, Protocol.W_FLAME, Protocol.W_FREEZE };
	// 무기가 아닌 업그레이드와 최대 횟수. U_HEAL은 후보가 모자랄 때만 채우므로 여기에 없다
	private static final String[] STAT_CODES = { Protocol.U_MAXHP, Protocol.U_SPEED, Protocol.U_POWER, Protocol.U_HASTE,
			Protocol.U_MAGNET, Protocol.U_REVIVE };
	private static final int[] STAT_MAX = { 5, 3, 5, 5, 3, 2 };

	private final int id; // 플레이어 ID (1 또는 2)
	private double x, y; // 맵 위치(px)
	private volatile int dx = 0, dy = 0; // 이동 방향 (-1, 0, 1)
	private int maxHp = MAX_HP; // 최대 체력 (U_MAXHP로 늘어남)
	private int hp = MAX_HP;
	private String dir = Protocol.DIR_RIGHT; // 보는 방향 (그림 좌우 반전용)
	private String state = Protocol.ALIVE; // 생존/쓰러짐
	private double revive = 0; // 부활 진행도 0~100 (쓰러져 있을 때만 쓴다)
	private final ArrayList<Weapon> weapons = new ArrayList<>(); // 가진 무기 (게임 루프 스레드에서만 쓴다)
	private int hurtTimer = 0; // 다시 맞을 수 있을 때까지 남은 틱
	private int pickupRange = PICKUP_RANGE; // 보석 줍는 거리 (U_MAGNET으로 늘어남)
	private final HashMap<String, Integer> upgradeCount = new HashMap<>(); // 업그레이드 코드별로 고른 횟수
	// 결과 화면 통계: 이 플레이어의 무기로 처치한 수와 몬스터에게 실제로 깎은 체력의 합
	private int kills = 0;
	private long damageDealt = 0;

	public Player(int id, double x, double y, int startWeapon) {
		this.id = id;
		this.x = x;
		this.y = y;
		weapons.add(new Weapon(startWeapon)); // 로비에서 고른 시작 무기 하나로 시작한다
	}

	public ArrayList<Weapon> getWeapons() {
		return weapons;
	}

	public int getId() {
		return id;
	}

	public double getX() {
		return x;
	}

	public double getY() {
		return y;
	}

	public int getPickupRange() {
		return pickupRange;
	}

	// 보는 방향 (Protocol.DIR_LEFT / DIR_RIGHT). 소드가 근처에 몬스터가 없을 때 이쪽으로 벤다
	public String getDir() {
		return dir;
	}

	// 무기로 몬스터를 때렸을 때 게임 루프가 부른다. dealt: 실제로 깎은 체력, killed: 이 피해로 처치했으면 true
	public void addStats(int dealt, boolean killed) {
		damageDealt += dealt;
		if (killed) {
			kills++;
		}
	}

	public int getKills() {
		return kills;
	}

	public long getDamageDealt() {
		return damageDealt;
	}

	// 업그레이드 코드를 고른 횟수
	private int countOf(String code) {
		return upgradeCount.getOrDefault(code, 0);
	}

	// 가진 무기 중 이 종류. 없으면 null
	private Weapon findWeapon(int type) {
		for (Weapon w : weapons) {
			if (w.getType() == type) {
				return w;
			}
		}
		return null;
	}

	// 레벨업 선택 창에 보여 줄 지금 레벨 (고르기 전). 무기는 실제 무기 레벨(없으면 0), 나머지는 고른 횟수
	public int upgradeLevel(String code) {
		int type = Weapon.typeOf(code);
		if (type > 0) {
			Weapon w = findWeapon(type);
			return (w != null) ? w.getLevel() : 0;
		}
		return countOf(code);
	}

	// 레벨업 후보로 나올 수 있는 업그레이드 (최대에 도달한 것은 뺀다. U_HEAL은 넣지 않는다)
	public ArrayList<String> availableUpgrades() {
		ArrayList<String> list = new ArrayList<>();
		for (String code : WEAPON_CODES) {
			Weapon w = findWeapon(Weapon.typeOf(code));
			if (w != null ? !w.isMaxLevel() : weapons.size() < MAX_WEAPONS) {
				// 있으면 레벨 +1, 없으면 무기가 3개 미만일 때만 얻는다
				list.add(code);
			}
		}
		for (int i = 0; i < STAT_CODES.length; i++) {
			if (countOf(STAT_CODES[i]) < STAT_MAX[i]) {
				list.add(STAT_CODES[i]);
			}
		}
		return list;
	}

	// 고른 업그레이드를 적용한다 (게임 루프 스레드에서만 부른다)
	// 쓰러져 있으면 체력 회복은 하지 않는다 (최대 체력 증가 등은 적용)
	public void applyUpgrade(String code) {
		switch (code) {
		case Protocol.W_SHOT:
		case Protocol.W_BOOMERANG:
		case Protocol.W_AREA:
		case Protocol.W_SLASH:
		case Protocol.W_FLAME:
		case Protocol.W_FREEZE: {
			int type = Weapon.typeOf(code);
			Weapon w = findWeapon(type);
			if (w == null) {
				weapons.add(new Weapon(type)); // 없으면 레벨 1로 얻는다
			} else {
				w.levelUp();
			}
			break;
		}
		case Protocol.U_MAXHP:
			maxHp += MAXHP_PER_UPGRADE;
			if (isAlive()) {
				hp += MAXHP_PER_UPGRADE;
			}
			break;
		case Protocol.U_MAGNET:
			pickupRange += MAGNET_PER_UPGRADE;
			break;
		case Protocol.U_HEAL:
			if (isAlive()) {
				hp = Math.min(maxHp, hp + HEAL_AMOUNT);
			}
			break;
		case Protocol.U_SPEED: // 이동할 때 횟수로 계산한다
		case Protocol.U_POWER: // 아래에서 무기에 반영한다
		case Protocol.U_HASTE:
		case Protocol.U_REVIVE: // 동료를 부활시킬 때 횟수로 계산한다
			break;
		default:
			System.out.println("알 수 없는 업그레이드 무시: " + code);
			return;
		}
		upgradeCount.merge(code, 1, Integer::sum);
		for (Weapon w : weapons) { // 새로 얻은 무기에도 공격력·공격 속도 보너스를 넣는다
			w.setBonus(countOf(Protocol.U_POWER), countOf(Protocol.U_HASTE));
		}
	}

	// 쓰러지지 않았으면 true. 몬스터는 살아 있는 플레이어만 쫓는다
	public boolean isAlive() {
		return state.equals(Protocol.ALIVE);
	}

	// 매 틱 부른다. 다시 맞을 수 있을 때까지 남은 시간을 줄인다
	public void tick() {
		if (hurtTimer > 0) {
			hurtTimer--;
		}
	}

	// 살아 있고, 방금 맞은 직후가 아니면 맞을 수 있다
	public boolean canBeHurt() {
		return isAlive() && hurtTimer == 0;
	}

	// 몬스터에 닿았을 때. 체력이 0이 되면 쓰러진다(DOWN)
	public void takeDamage(int dmg) {
		if (!canBeHurt()) {
			return;
		}
		hp = Math.max(0, hp - dmg);
		hurtTimer = HURT_COOLDOWN_TICKS;
		if (hp == 0) {
			state = Protocol.DOWN; // 동료가 곁에 머무르면 reviveTick()에서 다시 일어난다
			revive = 0;
		}
	}

	// 쓰러진 동료를 부활시킬 때 한 틱에 올리는 진행도. U_REVIVE를 고른 만큼 빠르다
	public double reviveSpeed() {
		return 100 / (REVIVE_TICKS * (1 - REVIVE_PER_UPGRADE * countOf(Protocol.U_REVIVE)));
	}

	// 쓰러져 있는 동안 매 틱 부른다. helper: 곁에 있는 살아 있는 동료 (없으면 null)
	// 동료가 있으면 진행도가 오르고 100이 되면 일어난다. 없으면 천천히 줄어든다
	public void reviveTick(Player helper) {
		if (helper == null) {
			revive = Math.max(0, revive - REVIVE_DECAY);
			return;
		}
		revive += helper.reviveSpeed();
		if (revive >= 100 - 1e-6) { // 소수 계산 오차 때문에 한 틱 늦어지지 않게
			state = Protocol.ALIVE;
			hp = Math.min(maxHp, REVIVE_HP);
			hurtTimer = REVIVE_SAFE_TICKS;
			revive = 0;
		}
	}

	// 수신 스레드가 INPUT을 받았을 때 부른다. 실제 이동은 다음 틱에 move()가 한다
	public void setInput(int dx, int dy) {
		this.dx = dx;
		this.dy = dy;
	}

	// 한 틱 동안 이동한다 (게임 루프 스레드에서만 부른다)
	public void move(int mapW, int mapH) {
		if (!isAlive()) {
			return; // 쓰러지면 움직일 수 없다
		}
		int mx = dx, my = dy; // 계산 도중 값이 바뀌지 않게 한 번만 읽는다
		if (mx == 0 && my == 0) {
			return;
		}
		double speed = SPEED * (1 + SPEED_PER_UPGRADE * countOf(Protocol.U_SPEED));
		double step = (mx != 0 && my != 0) ? speed / Math.sqrt(2) : speed; // 대각선도 같은 속도로
		x = clamp(x + mx * step, RADIUS, mapW - RADIUS); // 맵 밖으로 나가지 않게 한다
		y = clamp(y + my * step, RADIUS, mapH - RADIUS);
		if (mx < 0) {
			dir = Protocol.DIR_LEFT;
		} else if (mx > 0) {
			dir = Protocol.DIR_RIGHT;
		}
	}

	private static double clamp(double v, double min, double max) {
		return Math.max(min, Math.min(max, v));
	}

	// STATE의 P 항목: P,ID,x,y,체력,최대체력,방향,상태,부활진행
	public String toState() {
		String v = Protocol.SEP_VALUE;
		return Protocol.ITEM_PLAYER + v + id + v + Math.round(x) + v + Math.round(y) + v + hp + v + maxHp + v + dir
				+ v + state + v + (int) revive;
	}
}
