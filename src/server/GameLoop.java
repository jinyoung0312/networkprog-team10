// GameLoop.java (게임 루프 스레드)

package server;

import java.util.ArrayList;
import java.util.Random;

import common.Protocol;

// TICK_MS마다 게임 상태를 갱신하고 STATE를 모든 플레이어에게 보낸다
// 위치 같은 게임 상태는 이 스레드에서만 바꾼다 (수신 스레드는 입력 방향만 저장)
public class GameLoop extends Thread {

	public static final int MAP_W = 2000; // 맵 너비(px)
	public static final int MAP_H = 2000; // 맵 높이(px)
	public static final int TIME_LIMIT_SEC = 600; // 제한 시간(초)

	// 몬스터 생성 (시간에 따라 늘어나는 난이도는 12주차)
	public static final int SPAWN_INTERVAL_TICKS = 30; // 30틱(약 1초)마다 한 마리
	public static final int MAX_MONSTERS = 150; // 동시에 있을 수 있는 최대 수 (STATE 크기 제한)
	public static final int SPAWN_DIST = 700; // 플레이어에게서 이만큼 떨어진 곳에 생성 (화면 960×640 밖. 다른 플레이어가 80px 옆에 있어도 밖이 되도록)

	private final GameServer server;
	private final Player[] players;
	private final ArrayList<Monster> monsters = new ArrayList<>(); // 게임 루프 스레드에서만 쓴다
	private final Random random = new Random();
	private int spawnTimer = 0; // 다음 생성까지 남은 틱
	private volatile boolean running = true;
	private long remainMs = TIME_LIMIT_SEC * 1000L; // 남은 시간. 틱마다 줄인다 (레벨업 일시정지 중에는 안 줄게 하기 위해)

	public GameLoop(GameServer server, int[] playerIds) {
		this.server = server;
		players = new Player[playerIds.length];
		for (int i = 0; i < playerIds.length; i++) {
			// 맵 가운데에서 조금씩 떨어뜨려 시작한다
			players[i] = new Player(playerIds[i], MAP_W / 2 + (i * 80 - 40), MAP_H / 2);
		}
	}

	public boolean isRunning() {
		return running;
	}

	// 게임 루프를 멈춘다 (모두 나갔을 때 등)
	public void stopLoop() {
		running = false;
		interrupt();
	}

	// 수신 스레드가 INPUT을 받았을 때 부른다. data 예: "1,-1"
	public void onInput(int playerId, String data) {
		String[] v = data.split(Protocol.SEP_VALUE);
		try {
			if (v.length != 2) {
				throw new NumberFormatException();
			}
			int dx = Integer.parseInt(v[0].trim());
			int dy = Integer.parseInt(v[1].trim());
			if (dx < -1 || dx > 1 || dy < -1 || dy > 1) {
				throw new NumberFormatException();
			}
			Player p = findPlayer(playerId);
			if (p == null) {
				System.out.println("게임에 없는 플레이어의 INPUT 무시: ID " + playerId);
				return;
			}
			p.setInput(dx, dy);
		} catch (NumberFormatException e) {
			System.out.println("잘못된 INPUT 무시: " + data);
		}
	}

	private Player findPlayer(int id) {
		for (Player p : players) {
			if (p.getId() == id) {
				return p;
			}
		}
		return null;
	}

	public void run() {
		System.out.println("게임 루프 시작 (플레이어 " + players.length + "명)");
		long next = System.currentTimeMillis();
		while (running) {
			update();
			server.WriteAll(makeState());
			if (remainMs <= 0) {
				// TODO: 12주차 승패 판정 - GAMEOVER 전송, 로비로 되돌리기
				running = false;
				break;
			}
			// 정해진 간격을 지키도록, 계산에 걸린 시간만큼 덜 기다린다
			next += Protocol.TICK_MS;
			long wait = next - System.currentTimeMillis();
			if (wait > 0) {
				try {
					Thread.sleep(wait);
				} catch (InterruptedException e) {
					break; // stopLoop()로 멈춤
				}
			} else {
				next = System.currentTimeMillis(); // 많이 밀렸으면 기준을 다시 잡는다
			}
		}
		System.out.println("게임 루프 종료");
	}

	// 한 틱 갱신
	private void update() {
		remainMs -= Protocol.TICK_MS;
		for (Player p : players) {
			p.move(MAP_W, MAP_H);
		}
		spawnMonsters();
		moveMonsters();
		// TODO: 11주차 무기·충돌, 12주차 경험치
	}

	// SPAWN_INTERVAL_TICKS마다 살아 있는 플레이어 한 명 주변(화면 밖)에 몬스터를 만든다
	private void spawnMonsters() {
		if (--spawnTimer > 0) {
			return;
		}
		spawnTimer = SPAWN_INTERVAL_TICKS;
		if (monsters.size() >= MAX_MONSTERS) {
			return;
		}
		Player target = randomAlivePlayer();
		if (target == null) {
			return; // 모두 쓰러졌으면 만들지 않는다
		}
		int type = randomMonsterType();
		int r = Protocol.monsterRadius(type);
		double angle = random.nextDouble() * Math.PI * 2; // 원 위의 아무 방향
		double x = target.getX() + Math.cos(angle) * SPAWN_DIST;
		double y = target.getY() + Math.sin(angle) * SPAWN_DIST;
		// 맵 밖이면 맵 가장자리로 당긴다 (가장자리에 붙어 있으면 화면 안에 생길 수도 있다)
		x = Math.max(r, Math.min(MAP_W - r, x));
		y = Math.max(r, Math.min(MAP_H - r, y));
		monsters.add(new Monster(type, x, y));
	}

	// 종류 비율: 기본 60%, 빠름 25%, 튼튼함 15%
	private int randomMonsterType() {
		int n = random.nextInt(100);
		if (n < 60) {
			return Protocol.MONSTER_BASIC;
		} else if (n < 85) {
			return Protocol.MONSTER_FAST;
		}
		return Protocol.MONSTER_TANK;
	}

	private Player randomAlivePlayer() {
		ArrayList<Player> alive = new ArrayList<>();
		for (Player p : players) {
			if (p.isAlive()) {
				alive.add(p);
			}
		}
		return alive.isEmpty() ? null : alive.get(random.nextInt(alive.size()));
	}

	// 몬스터마다 가장 가까운 살아 있는 플레이어 쪽으로 움직인다
	private void moveMonsters() {
		for (Monster m : monsters) {
			Player target = nearestAlivePlayer(m.getX(), m.getY());
			if (target != null) {
				m.moveToward(target.getX(), target.getY());
			}
		}
	}

	private Player nearestAlivePlayer(double x, double y) {
		Player best = null;
		double bestDist = Double.MAX_VALUE;
		for (Player p : players) {
			if (!p.isAlive()) {
				continue;
			}
			double dx = p.getX() - x, dy = p.getY() - y;
			double dist = dx * dx + dy * dy; // 크기 비교만 하므로 제곱근은 생략
			if (dist < bestDist) {
				bestDist = dist;
				best = p;
			}
		}
		return best;
	}

	// STATE|T,남은시간,레벨,경험치,필요경험치,처치수;P,…;P,…;M,…
	private String makeState() {
		String v = Protocol.SEP_VALUE;
		int remainSec = (int) ((Math.max(remainMs, 0) + 999) / 1000); // 올림
		StringBuilder sb = new StringBuilder();
		sb.append(Protocol.STATE).append(Protocol.SEP_TYPE);
		// 레벨·경험치·처치 수는 12주차에 구현. 지금은 고정값
		sb.append(Protocol.ITEM_TEAM).append(v).append(remainSec).append(v).append(1).append(v).append(0).append(v)
				.append(100).append(v).append(0);
		for (Player p : players) {
			sb.append(Protocol.SEP_ITEM).append(p.toState());
		}
		for (Monster m : monsters) {
			sb.append(Protocol.SEP_ITEM).append(m.toState());
		}
		return sb.toString();
	}
}
