// Player.java (플레이어 1명의 게임 상태)

package server;

import java.util.ArrayList;

import common.Protocol;

// 위치·체력 등은 게임 루프 스레드만 바꾼다
// 이동 방향(dx, dy)만 수신 스레드가 INPUT을 받을 때 바꾸므로 volatile로 둔다
public class Player {

	public static final int RADIUS = Protocol.PLAYER_RADIUS; // 충돌·맵 경계용 반지름(px). 클라이언트도 같은 값으로 그린다
	public static final int MAX_HP = 100; // 최대 체력
	public static final double SPEED = 4.0; // 한 틱에 움직이는 거리(px). 30틱이면 초당 약 120px
	public static final int HURT_COOLDOWN_TICKS = 15; // 맞은 뒤 다시 맞을 수 있을 때까지(약 0.5초). 몬스터가 여러 마리 붙어도 한 번씩만(가장 큰 피해로) 맞는다

	private final int id; // 플레이어 ID (1 또는 2)
	private double x, y; // 맵 위치(px)
	private volatile int dx = 0, dy = 0; // 이동 방향 (-1, 0, 1)
	private int hp = MAX_HP;
	private String dir = Protocol.DIR_RIGHT; // 보는 방향 (그림 좌우 반전용)
	private String state = Protocol.ALIVE; // 생존/쓰러짐
	private int revive = 0; // 부활 진행도 0~100 (13주차 부활에서 사용)
	private final ArrayList<Weapon> weapons = new ArrayList<>(); // 가진 무기 (게임 루프 스레드에서만 쓴다)
	private int hurtTimer = 0; // 다시 맞을 수 있을 때까지 남은 틱

	public Player(int id, double x, double y) {
		this.id = id;
		this.x = x;
		this.y = y;
		weapons.add(new Weapon(Protocol.WEAPON_SHOT)); // 처음에는 투사체 무기 하나로 시작한다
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

	// 몬스터는 살아 있는 플레이어만 쫓는다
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
			state = Protocol.DOWN; // 13주차 부활에서 다시 ALIVE로 바꾼다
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
		double step = (mx != 0 && my != 0) ? SPEED / Math.sqrt(2) : SPEED; // 대각선도 같은 속도로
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
		return Protocol.ITEM_PLAYER + v + id + v + Math.round(x) + v + Math.round(y) + v + hp + v + MAX_HP + v + dir
				+ v + state + v + revive;
	}
}
