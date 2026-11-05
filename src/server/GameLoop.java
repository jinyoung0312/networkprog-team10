// GameLoop.java (게임 루프 스레드)

package server;

import common.Protocol;

// TICK_MS마다 게임 상태를 갱신하고 STATE를 모든 플레이어에게 보낸다
// 위치 같은 게임 상태는 이 스레드에서만 바꾼다 (수신 스레드는 입력 방향만 저장)
public class GameLoop extends Thread {

	public static final int MAP_W = 2000; // 맵 너비(px)
	public static final int MAP_H = 2000; // 맵 높이(px)
	public static final int TIME_LIMIT_SEC = 600; // 제한 시간(초)

	private final GameServer server;
	private final Player[] players;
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
		// TODO: 11주차 몬스터·무기, 12주차 경험치
	}

	// STATE|T,남은시간,레벨,경험치,필요경험치,처치수;P,…;P,…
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
		return sb.toString();
	}
}
