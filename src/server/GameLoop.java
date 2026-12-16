// GameLoop.java (게임 루프 스레드)

package server;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.Random;
import java.util.function.Consumer;
import java.util.function.Predicate;

import common.Protocol;

// TICK_MS마다 게임 상태를 갱신하고 STATE를 모든 플레이어에게 보낸다
// 위치 같은 게임 상태는 이 스레드에서만 바꾼다 (수신 스레드는 입력 방향만 저장)
public class GameLoop extends Thread {

	public static final int MAP_W = 2000; // 맵 너비(px)
	public static final int MAP_H = 2000; // 맵 높이(px)
	public static final int TIME_LIMIT_SEC = 600; // 제한 시간(초)

	// 몬스터 생성: 경과 시간에 따라 단계가 오른다 (docs/game-design.md 7장)
	// 단계별 시작 시각(경과 초), 생성 간격(틱), 한 번에 만드는 수, 종류 비율(몬스터 1~4의 %)
	private static final int[] STAGE_START_SEC = { 0, 60, 180, 300, 480 }; // 0:00, 1:00, 3:00, 5:00, 8:00
	private static final int[] STAGE_INTERVAL_TICKS = { 30, 24, 18, 15, 12 }; // 1.0, 0.8, 0.6, 0.5, 0.4초
	private static final int[] STAGE_COUNT = { 1, 1, 2, 2, 3 };
	private static final int[][] STAGE_RATE = { //
			{ 100, 0, 0, 0 }, //
			{ 60, 40, 0, 0 }, //
			{ 45, 30, 15, 10 }, //
			{ 35, 30, 20, 15 }, //
			{ 30, 25, 25, 20 } };
	public static final int NIGHT_START_SEC = 300; // 경과 5:00부터 밤
	public static final double NIGHT_HP_SCALE = 1.5; // 밤에 새로 생기는 몬스터의 체력 배율
	public static final int MAX_MONSTERS = 150; // 동시에 있을 수 있는 최대 수 (STATE 크기 제한)
	// 보스: 경과 시간이 되면 한 번씩 나온다 (docs/game-design.md 3장). 일반 몬스터 생성은 그대로 이어진다
	private static final int[] BOSS_SPAWN_SEC = { 300, 480 }; // 5:00, 8:00
	private static final int[] BOSS_TYPES = { Protocol.BOSS_DASHER, Protocol.BOSS_JUMPER };
	// 플레이어에게서 이만큼 떨어진 곳에 생성 (화면 960×644 밖. 다른 플레이어가 80px 옆에 있어도 밖이 되도록)
	public static final int SPAWN_DIST = 700;
	private static final int SPAWN_TRIES = 20; // 생성 방향이 맵 밖이면 다시 뽑는 횟수 (모서리에서도 거의 다 찾는다)

	// 경험치
	// 맵에 있을 수 있는 최대 보석 수 (STATE 크기 제한). 꽉 차면 경험치가 바로 팀에 들어간다
	public static final int MAX_GEMS = 150;
	public static final int EXP_PER_LEVEL = 6; // 필요 경험치 = 현재 레벨 × 이 값

	private final GameServer server;
	private final Player[] players;
	private final ArrayList<Monster> monsters = new ArrayList<>(); // 게임 루프 스레드에서만 쓴다
	// 날아가는 투사체 (게임 루프 스레드에서만 쓴다)
	private final ArrayList<Projectile> projectiles = new ArrayList<>();
	// 날아가는 커터 부메랑 (게임 루프 스레드에서만 쓴다)
	private final ArrayList<Boomerang> boomerangs = new ArrayList<>();
	// 화면에 보여 줄 소드 베기 효과 (게임 루프 스레드에서만 쓴다)
	private final ArrayList<Slash> slashes = new ArrayList<>();
	// 뿜고 있는 파이어 불·아이스 입김 (게임 루프 스레드에서만 쓴다)
	private final ArrayList<Breath> breaths = new ArrayList<>();
	private final ArrayList<Gem> gems = new ArrayList<>(); // 바닥에 떨어진 경험치 보석 (게임 루프 스레드에서만 쓴다)
	private final Random random = new Random();
	private int spawnTimer = 0; // 다음 생성까지 남은 틱
	private final boolean[] bossSpawned = new boolean[BOSS_TYPES.length]; // 보스별로 이미 나왔는지
	private int chestPending = 0; // 보스를 처치해 아직 열지 않은 보물상자 수 (checkLevelUp이 하나씩 연다)
	private int kills = 0; // 팀 처치 수 (STATE의 T 항목)
	private int level = 1; // 팀 레벨 (두 플레이어가 함께 쓴다)
	private int exp = 0; // 지금 레벨에서 모은 경험치
	private boolean paused = false; // 레벨업 선택 중이면 true (게임 루프 스레드에서만 쓴다)
	// 레벨업 후보와 고른 번호. 수신 스레드(onSelect)와 함께 쓰므로 selectLock으로 동기화한다
	// 배열 칸은 players 배열 순서와 같다
	private final Object selectLock = new Object();
	private final String[][] candidates; // 플레이어별 이번 후보 3개. null이면 레벨업 중이 아님
	private final int[] selected; // 플레이어별 고른 번호 1~3. 0이면 아직 안 고름
	// 시간이 지나 서버가 대신 골라 준 플레이어가 마지막 순간에 누른 SELECT는 다음 LEVELUP이 열린 뒤에 올 수 있다.
	// SELECT에는 어느 창의 답인지 없으므로, 대신 골라 준 플레이어는 다음 LEVELUP을 보낸 뒤 잠깐 온 SELECT를 무시한다
	// (사람이 새 창을 보고 그 안에 고르기는 어렵다)
	private static final long LATE_SELECT_MS = 500;
	private final boolean[] autoPicked; // 지난 선택을 서버가 대신 골랐는지
	private final long[] lateUntil; // 이 시각(ms) 전에 온 SELECT는 지난 창의 늦은 답으로 보고 무시. 0이면 없음
	// 레벨업 선택 제한 시간: 한 명이 고르지 않고 자리를 비워도 게임이 계속 멈춰 있지 않게 한다
	// (docs/game-design.md 6장)
	// 시간이 지나면 아직 고르지 않은 사람의 후보 3개 중 하나를 무작위로 고른다 (TFT 증강 선택과 같은 방식)
	public static final int PICK_TIMEOUT_SEC = 30;
	private static final int PICK_TIMEOUT_TICKS = PICK_TIMEOUT_SEC * 1000 / Protocol.TICK_MS;
	private int pickTicks = 0; // 레벨업 창을 연 뒤 지난 틱 (게임 루프 스레드에서만 쓴다)
	private volatile boolean running = true;
	// 한 틱 계산 중 예상하지 못한 오류가 이만큼(1초) 연달아 나면 게임을 끝낸다
	// (멈춘 채로 남아 새 게임을 못 시작하는 일이 없게)
	private static final int MAX_ERROR_TICKS = 30;
	private int errorTicks = 0; // 연달아 오류가 난 틱 수
	// 남은 시간. 틱마다 줄인다 (레벨업 일시정지 중에는 안 줄게 하기 위해)
	private long remainMs = TIME_LIMIT_SEC * 1000L;

	// startWeapons[i]는 playerIds[i] 플레이어의 시작 무기 종류 번호
	public GameLoop(GameServer server, int[] playerIds, int[] startWeapons) {
		this.server = server;
		players = new Player[playerIds.length];
		for (int i = 0; i < playerIds.length; i++) {
			// 맵 가운데에서 조금씩 떨어뜨려 시작한다
			players[i] = new Player(playerIds[i], MAP_W / 2 + (i * 80 - 40), MAP_H / 2, startWeapons[i]);
		}
		candidates = new String[players.length][];
		selected = new int[players.length];
		autoPicked = new boolean[players.length];
		lateUntil = new long[players.length];
	}

	public boolean isRunning() {
		return running;
	}

	// 게임 루프를 멈춘다 (참가한 플레이어가 나갔을 때). 이미 정상 종료(finish) 중이면 아무것도 하지 않는다
	public synchronized void stopLoop() {
		if (!running) {
			return;
		}
		running = false;
		interrupt();
	}

	// 정상 종료를 시작한다. 이탈로 먼저 멈췄으면 false (정상 종료와 이탈 중 먼저 온 하나만 처리되게)
	private synchronized boolean beginFinish() {
		if (!running) {
			return false;
		}
		running = false;
		return true;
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

	// 수신 스레드가 SELECT를 받았을 때 부른다. data 예: "2" (고른 후보 번호 1~3)
	// 고른 번호만 저장하고, 적용과 재개는 게임 루프 스레드가 한다 (resumeIfAllSelected)
	public void onSelect(int playerId, String data) {
		int n;
		try {
			n = Integer.parseInt(data.trim());
		} catch (NumberFormatException e) {
			n = 0;
		}
		if (n < 1 || n > 3) {
			System.out.println("잘못된 SELECT 무시: " + data);
			return;
		}
		int i = indexOf(playerId);
		if (i < 0) {
			System.out.println("게임에 없는 플레이어의 SELECT 무시: ID " + playerId);
			return;
		}
		synchronized (selectLock) {
			if (candidates[i] == null) {
				autoPicked[i] = false; // 늦은 SELECT가 다음 창이 열리기 전에 왔으면 더 거를 것이 없다
				System.out.println("레벨업 중이 아니라 SELECT 무시: ID " + playerId);
				return;
			}
			if (lateUntil[i] != 0) {
				boolean late = System.currentTimeMillis() < lateUntil[i];
				lateUntil[i] = 0; // 늦은 SELECT는 하나뿐이므로 한 번만 거른다
				if (late) {
					System.out.println("지난 레벨업 창의 늦은 SELECT 무시: ID " + playerId);
					return;
				}
			}
			if (selected[i] != 0) {
				System.out.println("이미 고른 플레이어의 SELECT 무시: ID " + playerId);
				return;
			}
			selected[i] = n;
		}
	}

	private Player findPlayer(int id) {
		int i = indexOf(id);
		return i < 0 ? null : players[i];
	}

	// players 배열에서 이 ID의 위치. 없으면 -1
	private int indexOf(int id) {
		for (int i = 0; i < players.length; i++) {
			if (players[i].getId() == id) {
				return i;
			}
		}
		return -1;
	}

	public void run() {
		System.out.println("게임 루프 시작 (플레이어 " + players.length + "명)");
		long next = System.currentTimeMillis();
		while (running) {
			try {
				if (paused) {
					// 레벨업 선택 중: 게임을 갱신하지 않고(남은 시간도 그대로) 두 명이 다 골랐는지만 본다
					resumeIfAllSelected();
				} else {
					update();
					if (!running) {
						break; // 계산하는 동안 stopLoop()로 멈췄으면 더 보내지 않는다
					}
					server.WriteAll(makeState());
					String result = checkResult(); // 이번 틱의 STATE를 보낸 뒤 승패를 본다 (레벨업보다 먼저)
					if (result != null) {
						finish(result);
						break;
					}
					checkLevelUp(); // 이번 틱의 STATE를 보낸 뒤 레벨업하면 멈추고 LEVELUP을 보낸다
				}
				errorTicks = 0;
			} catch (RuntimeException e) {
				// 예상하지 못한 오류: 로그를 남기고 다음 틱에 다시 해 본다. 계속 나면 게임 오버로 끝낸다
				errorTicks++;
				System.out.println("게임 루프 오류 (" + errorTicks + "틱 연속): " + e);
				e.printStackTrace();
				if (errorTicks >= MAX_ERROR_TICKS) {
					System.out.println("오류가 계속되어 게임을 끝냄");
					finish(Protocol.RESULT_FAIL);
					break;
				}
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

	// 승패 판정. 제한 시간을 버텼으면 CLEAR, 살아 있는 플레이어가 없으면 FAIL, 아직 진행 중이면 null
	private String checkResult() {
		if (remainMs <= 0) {
			return Protocol.RESULT_CLEAR;
		}
		for (Player p : players) {
			if (p.isAlive()) {
				return null;
			}
		}
		return Protocol.RESULT_FAIL;
	}

	// 게임을 끝낸다: 결과·생존시간·처치수·레벨을 서버에 넘기면 GAMEOVER 전송, 기록 저장, 로비 복귀를 한다
	private void finish(String result) {
		// 먼저 멈춘 상태로 만든다. 로비에서 바로 다시 준비해도 startGame()이 "이미 게임 중"으로 막지 않도록
		if (!beginFinish()) {
			return; // 그사이 동료가 나가서 멈췄으면 GAMEOVER도 기록도 없다
		}
		long elapsedMs = TIME_LIMIT_SEC * 1000L - Math.max(remainMs, 0);
		int survived = (int) Math.min(TIME_LIMIT_SEC, elapsedMs / 1000); // 생존 시간(초)
		server.endGame(result, survived, kills, level, playerStats());
	}

	// 결과 화면 통계: ID,처치수,피해량,ID,처치수,피해량 (ID 순서. GAMEOVER 끝에 붙는다)
	private String playerStats() {
		String v = Protocol.SEP_VALUE;
		Player[] sorted = players.clone();
		Arrays.sort(sorted, (a, b) -> Integer.compare(a.getId(), b.getId()));
		StringBuilder sb = new StringBuilder();
		for (Player p : sorted) {
			if (sb.length() > 0) {
				sb.append(v);
			}
			sb.append(p.getId()).append(v).append(p.getKills()).append(v).append(p.getDamageDealt());
		}
		return sb.toString();
	}

	// 한 틱 갱신
	private void update() {
		remainMs -= Protocol.TICK_MS;
		for (Player p : players) {
			p.tick();
			p.move(MAP_W, MAP_H);
		}
		spawnMonsters();
		spawnBosses();
		moveMonsters();
		burnMonsters();
		checkMonsterContacts();
		updateRevives();
		tickSlashes();
		tickBreaths();
		fireWeapons();
		moveProjectiles();
		checkProjectileHits();
		moveBoomerangs();
		checkBoomerangHits();
		collectGems();
	}

	// 다 보여 준 베기 효과를 뺀다
	private void tickSlashes() {
		slashes.removeIf(Slash::tick);
	}

	// 뿜고 있는 불·입김을 한 틱 진행한다. 다 뿜었거나 뿜은 플레이어가 쓰러졌으면 뺀다
	// 파이어는 피해를 줄 차례(3틱마다)면 부채꼴 안의 몬스터에게 피해를 준다
	private void tickBreaths() {
		Iterator<Breath> it = breaths.iterator();
		while (it.hasNext()) {
			Breath b = it.next();
			if (!b.getOwner().isAlive() || b.tick()) {
				it.remove();
			} else if (b.isHitTick()) {
				hitBreath(b);
			}
		}
	}

	// 화상 입은 몬스터에게 화상 피해 (0.5초마다). 얼어 있어도 받는다
	private void burnMonsters() {
		Iterator<Monster> it = monsters.iterator();
		while (it.hasNext()) {
			Monster m = it.next();
			int dmg = m.takeBurnDamage();
			if (dmg > 0 && hit(m, dmg, m.getBurnOwner())) {
				it.remove();
				onMonsterKilled(m);
			}
		}
	}

	// 몬스터를 처치했을 때. 처치 수를 올리고 죽은 자리에 보석을 떨어뜨린다 (monsters에서 빼는 일은 부른 쪽이 한다)
	// 보스는 보석 대신 보물상자: 이번 틱의 STATE를 보낸 뒤 checkLevelUp이 업그레이드 선택을 연다
	private void onMonsterKilled(Monster m) {
		kills++;
		if (m instanceof Boss) {
			chestPending++;
			System.out.println("보스 처치: 종류 " + ((Boss) m).getBossType() + " (보물상자)");
			return;
		}
		if (gems.size() < MAX_GEMS) {
			gems.add(new Gem(m.getX(), m.getY(), m.getExp()));
		} else {
			addExp(m.getExp()); // 보석이 꽉 찼으면 바로 팀에 넣는다
		}
	}

	// 살아 있는 플레이어의 줍는 거리 안에 들어온 보석을 줍는다
	private void collectGems() {
		Iterator<Gem> it = gems.iterator();
		while (it.hasNext()) {
			Gem g = it.next();
			for (Player p : players) {
				if (!p.isAlive()) {
					continue; // 쓰러진 플레이어는 줍지 못한다
				}
				double dx = p.getX() - g.getX(), dy = p.getY() - g.getY();
				int r = p.getPickupRange();
				if (dx * dx + dy * dy < r * r) {
					it.remove();
					addExp(g.getExp());
					break; // 한 개는 한 번만 줍는다
				}
			}
		}
	}

	// 팀 경험치를 더한다. 레벨업은 checkLevelUp()이 한다
	private void addExp(int amount) {
		exp += amount;
	}

	// 열지 않은 보물상자가 있거나 경험치가 필요량에 도달했으면,
	// 게임을 멈추고 플레이어마다 후보 3개를 LEVELUP으로 보낸다
	// 보물상자가 먼저이고 레벨은 그대로다. 레벨업은 한 레벨만 올린다
	// 한 번에 여러 개가 쌓였으면 재개한 다음 틱에 또 연다 (하나씩 차례로 고르도록)
	private void checkLevelUp() {
		if (!running) {
			return;
		}
		int pick;
		if (chestPending > 0) {
			chestPending--;
			pick = Protocol.PICK_CHEST;
		} else if (exp >= expNeed()) {
			exp -= expNeed();
			level++;
			pick = Protocol.PICK_LEVELUP;
		} else {
			return;
		}
		paused = true;
		pickTicks = 0;
		String[][] sent = new String[players.length][];
		long now = System.currentTimeMillis();
		synchronized (selectLock) {
			for (int i = 0; i < players.length; i++) {
				candidates[i] = rollCandidates(players[i]); // 쓰러진 플레이어도 고른다
				selected[i] = 0;
				sent[i] = candidates[i];
				// 지난번에 대신 골라 줬으면 그 사이 늦게 오는 SELECT를 이번 창의 답으로 받지 않는다
				lateUntil[i] = autoPicked[i] ? now + LATE_SELECT_MS : 0;
				autoPicked[i] = false;
			}
		}
		System.out.println((pick == Protocol.PICK_CHEST ? "보물상자: Lv " : "레벨업: ") + level + " (게임 일시정지)");
		String v = Protocol.SEP_VALUE;
		for (int i = 0; i < players.length; i++) {
			// LEVELUP|레벨,후보1,후보2,후보3,레벨1,레벨2,레벨3,종류,제한시간
			// 레벨1~3: 후보별 지금 레벨 (docs/game-design.md 5-1)
			// 종류: 레벨업/보물상자, 제한시간: 고를 수 있는 시간(초)
			StringBuilder msg = new StringBuilder(Protocol.LEVELUP + Protocol.SEP_TYPE + level);
			for (String c : sent[i]) {
				msg.append(v).append(c);
			}
			for (String c : sent[i]) {
				// Player는 게임 루프 스레드에서만 바뀌므로 여기서 읽어도 된다
				msg.append(v).append(players[i].upgradeLevel(c));
			}
			msg.append(v).append(pick).append(v).append(PICK_TIMEOUT_SEC);
			server.writeToPlayer(players[i].getId(), msg.toString());
		}
	}

	// 후보 3개를 뽑는다. 최대에 도달한 것은 빼고 서로 다른 것으로 고르며, 3개가 안 되면 U_HEAL로 채운다
	private String[] rollCandidates(Player p) {
		ArrayList<String> pool = p.availableUpgrades();
		Collections.shuffle(pool, random);
		String[] c = new String[3];
		for (int k = 0; k < c.length; k++) {
			c[k] = (k < pool.size()) ? pool.get(k) : Protocol.U_HEAL;
		}
		return c;
	}

	// 레벨업 선택 중에 매 틱 부른다. 두 명 모두 골랐으면 업그레이드를 적용하고 RESUME을 보낸 뒤 게임을 재개한다
	// 제한 시간이 지나면 아직 고르지 않은 사람 대신 후보 하나를 무작위로 고른다
	private void resumeIfAllSelected() {
		String[] chosen = new String[players.length];
		boolean timeUp = ++pickTicks >= PICK_TIMEOUT_TICKS;
		synchronized (selectLock) {
			for (int i = 0; i < players.length; i++) {
				if (selected[i] != 0) {
					continue;
				}
				if (!timeUp) {
					return; // 아직 안 고른 사람이 있다
				}
				selected[i] = random.nextInt(candidates[i].length) + 1;
				autoPicked[i] = true;
				System.out.println("선택 시간 초과: ID " + players[i].getId() + " 후보 " + selected[i]
						+ "번 자동 선택");
			}
			for (int i = 0; i < players.length; i++) {
				chosen[i] = candidates[i][selected[i] - 1];
				candidates[i] = null; // 레벨업 끝 (이후 SELECT는 무시)
				selected[i] = 0;
			}
		}
		for (int i = 0; i < players.length; i++) {
			players[i].applyUpgrade(chosen[i]); // 게임 상태는 게임 루프 스레드에서만 바꾼다
			System.out.println("업그레이드: ID " + players[i].getId() + " " + chosen[i]);
		}
		paused = false;
		server.WriteAll(Protocol.RESUME + Protocol.SEP_TYPE);
	}

	// 다음 레벨까지 필요한 경험치
	private int expNeed() {
		return level * EXP_PER_LEVEL;
	}

	// 무기로 몬스터에게 피해를 준다. 처치하면 true (목록에서 빼고 onMonsterKilled를 부르는 일은 부른 쪽이 한다)
	// 결과 화면 통계: 피해를 준 플레이어(by)에게 실제로 깎은 체력만큼 피해량을, 처치했으면 처치 수를 더한다
	// (남은 체력보다 큰 피해는 남은 체력까지만 센다. by가 null이면 세지 않는다)
	private boolean hit(Monster m, int dmg, Player by) {
		int dealt = Math.min(dmg, Math.max(m.getHp(), 0));
		boolean dead = m.takeDamage(dmg);
		if (by != null) {
			by.addStats(dealt, dead);
		}
		return dead;
	}

	// 반지름 r인 몸이 맵(0~mapSize) 밖으로 나가지 않는 좌표로 맞춘다. 몬스터·보스 이동과 생성 위치에 쓴다
	public static double clampToMap(double v, int r, int mapSize) {
		return Math.max(r, Math.min(mapSize - r, v));
	}

	// 두 원(중심, 반지름)이 겹치는지. 충돌 판정은 모두 이것으로 한다
	private static boolean touching(double x1, double y1, int r1, double x2, double y2, int r2) {
		double dx = x1 - x2, dy = y1 - y2;
		int r = r1 + r2;
		return dx * dx + dy * dy < r * r; // 제곱끼리 비교
	}

	// 살아 있는 플레이어에 닿은 몬스터가 있으면 피해를 준다 (맞은 직후 HURT_COOLDOWN_TICKS 동안은 안 맞는다)
	// 여러 마리가 닿아 있으면 그중 가장 큰 피해 하나만 준다 (목록 순서와 상관없이 결과가 같도록)
	private void checkMonsterContacts() {
		for (Player p : players) {
			if (!p.canBeHurt()) {
				continue;
			}
			int maxDamage = 0;
			for (Monster m : monsters) {
				if (touching(p.getX(), p.getY(), Player.RADIUS, m.getX(), m.getY(), m.getRadius())) {
					maxDamage = Math.max(maxDamage, m.getDamage());
				}
			}
			if (maxDamage > 0) {
				p.takeDamage(maxDamage);
			}
		}
	}

	// 쓰러진 플레이어마다 곁에 살아 있는 동료가 있으면 부활을 진행하고, 없으면 진행도를 줄인다
	private void updateRevives() {
		for (Player p : players) {
			if (p.isAlive()) {
				continue;
			}
			Player helper = null;
			for (Player q : players) {
				double dx = p.getX() - q.getX(), dy = p.getY() - q.getY();
				if (q.isAlive() && dx * dx + dy * dy < Player.REVIVE_RANGE * Player.REVIVE_RANGE) {
					helper = q;
				}
			}
			p.reviveTick(helper);
			if (p.isAlive()) {
				System.out.println("부활: ID " + p.getId());
			}
		}
	}

	// 투사체가 몬스터에 닿으면 몬스터 체력이 준다. 체력이 0 이하면 몬스터를 없앤다
	// 투사체는 관통 수만큼 서로 다른 몬스터를 맞히면 사라진다 (기본은 한 마리)
	private void checkProjectileHits() {
		Iterator<Projectile> it = projectiles.iterator();
		while (it.hasNext()) {
			Projectile pr = it.next();
			Iterator<Monster> mit = monsters.iterator();
			while (mit.hasNext()) {
				Monster m = mit.next();
				if (!pr.canHit(m)
						|| !touching(pr.getX(), pr.getY(), pr.getRadius(), m.getX(), m.getY(), m.getRadius())) {
					continue;
				}
				if (hit(m, pr.getDamage(), findPlayer(pr.getOwnerId()))) {
					mit.remove();
					onMonsterKilled(m);
				}
				if (pr.onHit(m)) {
					it.remove();
					break; // 더 맞힐 수 없다
				}
			}
		}
	}

	// 살아 있는 플레이어의 무기가 준비되면 공격한다
	// 별 탄환: 사거리 안의 가까운 몬스터부터 발 수만큼 한 발씩 쏜다. 커터: 같은 방식으로 부메랑을 던진다
	// 스파크: spark(), 소드: slash(), 파이어·아이스: breathe()
	private void fireWeapons() {
		for (Player p : players) {
			for (Weapon w : p.getWeapons()) {
				w.tick();
				if (!p.isAlive() || !w.isReady()) {
					continue;
				}
				switch (w.getType()) {
				case Protocol.WEAPON_SLASH:
					slash(p, w);
					break;
				case Protocol.WEAPON_AREA:
					spark(p, w);
					break;
				case Protocol.WEAPON_FLAME:
				case Protocol.WEAPON_FREEZE:
					breathe(p, w);
					break;
				case Protocol.WEAPON_BOOMERANG:
					// 목표가 없으면 던지지 않고 준비 상태로 기다린다
					for (Monster target : nearestMonsters(p.getX(), p.getY(), w.getRange(), w.getShots())) {
						boomerangs.add(w.throwBoomerang(p, target.getX(), target.getY()));
					}
					break;
				default:
					// 목표가 없으면 쏘지 않고 준비 상태로 기다린다
					for (Monster target : nearestMonsters(p.getX(), p.getY(), w.getRange(), w.getShots())) {
						projectiles.add(w.fire(p.getId(), p.getX(), p.getY(), target.getX(), target.getY()));
					}
				}
			}
		}
	}

	// 스파크: 플레이어 주변 원에 닿은 몬스터 모두에게 피해. 몬스터가 없어도 간격마다 돈다
	private void spark(Player p, Weapon w) {
		w.startCooldown();
		int r = w.getRadius();
		hitAll(m -> touching(p.getX(), p.getY(), r, m.getX(), m.getY(), m.getRadius()), w.getDamage(), p, null);
	}

	// target에 해당하는 몬스터 모두에게 피해를 준다. 처치한 몬스터는 목록에서 빼고 처치 처리(보석·보물상자)를 한다
	// beforeHit: 피해를 주기 직전에 몬스터마다 할 일 (화상·얼림, 부메랑이 맞힌 몬스터 기억 등. 없으면 null)
	private void hitAll(Predicate<Monster> target, int damage, Player by, Consumer<Monster> beforeHit) {
		Iterator<Monster> it = monsters.iterator();
		while (it.hasNext()) {
			Monster m = it.next();
			if (!target.test(m)) {
				continue;
			}
			if (beforeHit != null) {
				beforeHit.accept(m);
			}
			if (hit(m, damage, by)) {
				it.remove();
				onMonsterKilled(m);
			}
		}
	}

	// 부메랑을 움직이고, 돌아왔거나 던진 플레이어가 쓰러진 것은 없앤다
	private void moveBoomerangs() {
		boomerangs.removeIf(Boomerang::move);
	}

	// 부메랑은 관통한다. 닿은 몬스터 모두에게 피해를 주되, 같은 몬스터는 가는 길·오는 길에 한 번씩만
	private void checkBoomerangHits() {
		for (Boomerang b : boomerangs) {
			hitAll(m -> b.canHit(m) && touching(b.getX(), b.getY(), b.getRadius(), m.getX(), m.getY(), m.getRadius()),
					b.getDamage(), b.getOwner(), b::onHit);
		}
	}

	// 소드로 벤다 (docs/game-design.md 4-2)
	// 방향: 방향을 찾는 거리 안의 가장 가까운 몬스터 쪽, 없으면 보는 쪽. 몬스터가 없어도 벤다
	// 범위 원에 닿으면서 벤 방향의 좌우 90° 안(앞쪽 반원)에 중심이 있는 몬스터 모두에게 한 번 피해. Lv5는 한 바퀴 전체
	private void slash(Player p, Weapon w) {
		double px = p.getX(), py = p.getY();
		double[] dir = aim(p, w);
		double dirX = dir[0], dirY = dir[1]; // 벤 방향
		w.startCooldown();
		int r = w.getRadius();
		boolean full = w.isFullCircle();
		// 앞쪽 반원: 몬스터 쪽 벡터와 벤 방향의 내적이 0 이상이면 좌우 90° 안
		hitAll(m -> touching(px, py, r, m.getX(), m.getY(), m.getRadius())
				&& (full || (m.getX() - px) * dirX + (m.getY() - py) * dirY >= 0), w.getDamage(), p, null);
		slashes.add(new Slash(p, r, angleOf(dirX, dirY), full));
	}

	// 소드·파이어·아이스의 방향: 방향을 찾는 거리 안의 가장 가까운 몬스터 쪽, 없으면 보는 쪽 (단위 벡터 {x, y})
	private double[] aim(Player p, Weapon w) {
		double dirX, dirY;
		ArrayList<Monster> near = nearestMonsters(p.getX(), p.getY(), w.getRange(), 1);
		if (!near.isEmpty()) {
			dirX = near.get(0).getX() - p.getX();
			dirY = near.get(0).getY() - p.getY();
		} else {
			dirX = p.getDir().equals(Protocol.DIR_LEFT) ? -1 : 1;
			dirY = 0;
		}
		double len = Math.sqrt(dirX * dirX + dirY * dirY);
		if (len < 1e-9) { // 몬스터가 바로 위에 있으면 오른쪽으로
			return new double[] { 1, 0 };
		}
		return new double[] { dirX / len, dirY / len };
	}

	// 방향 → STATE의 각도. 화면 좌표(y가 아래로 커짐) 그대로 atan2를 쓰면 0 = 오른쪽, 90 = 아래쪽 (시계 방향). 0~359
	private static int angleOf(double dirX, double dirY) {
		int angle = (int) Math.round(Math.toDegrees(Math.atan2(dirY, dirX)));
		return ((angle % 360) + 360) % 360;
	}

	// 파이어·아이스: 앞쪽 부채꼴로 뿜기 시작한다 (docs/game-design.md 4-2). 몬스터가 없어도 뿜는다
	// 시작한 틱에 바로 한 번 피해를 준다. 파이어는 그 뒤 tickBreaths가 3틱마다 이어서 준다
	private void breathe(Player p, Weapon w) {
		w.startCooldown();
		double[] dir = aim(p, w);
		Breath b = new Breath(p, w, dir[0], dir[1], angleOf(dir[0], dir[1]));
		breaths.add(b);
		hitBreath(b);
	}

	// 부채꼴 안의 몬스터 모두에게 피해. 파이어는 화상, 아이스는 얼림(보스는 느려짐)도 함께
	private void hitBreath(Breath b) {
		hitAll(b::covers, b.getDamage(), b.getOwner(), m -> {
			if (b.isFlame()) {
				m.burn(b.getBurnDamage(), b.getOwner());
			} else {
				m.freeze(b.getFreezeTicks());
			}
		});
	}

	// (x, y)에서 range 안에 있는 몬스터를 가까운 순서로 최대 count마리. 없으면 빈 목록
	private ArrayList<Monster> nearestMonsters(double x, double y, double range, int count) {
		ArrayList<Monster> inRange = new ArrayList<>();
		double r2 = range * range; // 제곱끼리 비교
		for (Monster m : monsters) {
			if (dist2(m, x, y) <= r2) {
				inRange.add(m);
			}
		}
		inRange.sort((a, b) -> Double.compare(dist2(a, x, y), dist2(b, x, y)));
		while (inRange.size() > count) {
			inRange.remove(inRange.size() - 1);
		}
		return inRange;
	}

	// 몬스터와 (x, y) 사이 거리의 제곱
	private static double dist2(Monster m, double x, double y) {
		double dx = m.getX() - x, dy = m.getY() - y;
		return dx * dx + dy * dy;
	}

	// 투사체를 움직이고, 수명이 다했거나 맵 밖으로 나간 것은 없앤다
	private void moveProjectiles() {
		Iterator<Projectile> it = projectiles.iterator();
		while (it.hasNext()) {
			Projectile pr = it.next();
			pr.move();
			if (pr.isExpired(MAP_W, MAP_H)) {
				it.remove();
			}
		}
	}

	// 경과 시간(초)
	private long elapsedSec() {
		return (TIME_LIMIT_SEC * 1000L - remainMs) / 1000;
	}

	// 경과 시간에 맞는 난이도 단계 (STAGE_START_SEC의 칸 번호)
	private int stage() {
		long elapsedSec = elapsedSec();
		int s = 0;
		for (int i = 0; i < STAGE_START_SEC.length; i++) {
			if (elapsedSec >= STAGE_START_SEC[i]) {
				s = i;
			}
		}
		return s;
	}

	// 생성 간격마다 지금 단계의 마릿수만큼, 살아 있는 플레이어 한 명 주변(화면 밖)에 몬스터를 만든다
	private void spawnMonsters() {
		if (--spawnTimer > 0) {
			return;
		}
		int s = stage();
		spawnTimer = STAGE_INTERVAL_TICKS[s];
		double hpScale = STAGE_START_SEC[s] >= NIGHT_START_SEC ? NIGHT_HP_SCALE : 1.0;
		for (int k = 0; k < STAGE_COUNT[s]; k++) {
			if (monsters.size() >= MAX_MONSTERS) {
				return;
			}
			Player target = randomAlivePlayer(); // 한 마리마다 따로 고른다
			if (target == null) {
				return; // 모두 쓰러졌으면 만들지 않는다
			}
			int type = randomMonsterType(STAGE_RATE[s]);
			double[] p = spawnPoint(target, Protocol.monsterRadius(type));
			monsters.add(new Monster(type, p[0], p[1], hpScale, random.nextInt(Monster.WAVE_PERIOD_TICKS)));
		}
	}

	// 보스가 나올 시간이 되면 살아 있는 플레이어 한 명 주변(화면 밖)에 만든다. 보스는 MAX_MONSTERS와 상관없이 나온다
	private void spawnBosses() {
		for (int i = 0; i < BOSS_TYPES.length; i++) {
			if (bossSpawned[i] || elapsedSec() < BOSS_SPAWN_SEC[i]) {
				continue;
			}
			Player target = randomAlivePlayer();
			if (target == null) {
				return; // 모두 쓰러졌으면 만들지 않는다 (곧 게임 오버)
			}
			bossSpawned[i] = true;
			double[] p = spawnPoint(target, Protocol.bossRadius(BOSS_TYPES[i]));
			monsters.add(new Boss(BOSS_TYPES[i], p[0], p[1]));
			System.out.println("보스 등장: 종류 " + BOSS_TYPES[i]);
		}
	}

	// 플레이어에게서 SPAWN_DIST 떨어진 곳 중 반지름 r인 몸이 맵 안에 들어가는 점을 고른다
	// 맵 밖 점을 가장자리로 당기면 가장자리에 선 플레이어 바로 위에 생기므로, 맵 밖이면 방향을 다시 뽑는다
	private double[] spawnPoint(Player target, int r) {
		for (int k = 0; k < SPAWN_TRIES; k++) {
			double angle = random.nextDouble() * Math.PI * 2; // 원 위의 아무 방향
			double x = target.getX() + Math.cos(angle) * SPAWN_DIST;
			double y = target.getY() + Math.sin(angle) * SPAWN_DIST;
			if (x >= r && x <= MAP_W - r && y >= r && y <= MAP_H - r) {
				return new double[] { x, y };
			}
		}
		// 계속 맵 밖이면 맵 가운데 쪽으로 정한다 (맵이 SPAWN_DIST의 2배보다 커서 이 방향은 맵 안이다)
		double angle = Math.atan2(MAP_H / 2.0 - target.getY(), MAP_W / 2.0 - target.getX());
		return new double[] {
				clampToMap(target.getX() + Math.cos(angle) * SPAWN_DIST, r, MAP_W),
				clampToMap(target.getY() + Math.sin(angle) * SPAWN_DIST, r, MAP_H) };
	}

	// 보스 2가 착지하면 충격파 범위 안의 살아 있는 플레이어에게 피해 (맞은 직후 무적이면 안 맞는다)
	private void shockwave(Boss b) {
		double r2 = (double) Protocol.BOSS_SHOCK_RANGE * Protocol.BOSS_SHOCK_RANGE;
		for (Player p : players) {
			double dx = p.getX() - b.getX(), dy = p.getY() - b.getY();
			if (p.canBeHurt() && dx * dx + dy * dy < r2) {
				p.takeDamage(Boss.SHOCK_DAMAGE);
			}
		}
	}

	// 비율 표(몬스터 1~4의 %, 합 100)대로 종류를 고른다
	private int randomMonsterType(int[] rate) {
		int n = random.nextInt(100);
		for (int i = 0; i < rate.length; i++) {
			n -= rate[i];
			if (n < 0) {
				return i + 1; // 몬스터 종류 번호는 1부터 (Protocol.MONSTER_BASIC = 1)
			}
		}
		return Protocol.MONSTER_BASIC;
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

	// 몬스터마다 가장 가까운 살아 있는 플레이어 쪽으로 움직인다 (피격 표시·얼음 시간도 여기서 줄인다)
	// 보스 2의 착지 충격파도 여기서
	// 얼어 있는 몬스터는 움직이지 않는다
	private void moveMonsters() {
		for (Monster m : monsters) {
			m.tick();
			Player target = nearestAlivePlayer(m.getX(), m.getY());
			if (target != null && !m.isFrozen()) {
				m.moveToward(target.getX(), target.getY());
			}
			if (m instanceof Boss && ((Boss) m).takeLanding()) {
				shockwave((Boss) m);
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

	// STATE|T,남은시간,레벨,경험치,필요경험치,처치수;P,…;P,…;M,…;B,…;W,…;G,…
	// (보스는 monsters 안에 있고 toState가 B 항목을 만든다)
	private String makeState() {
		String v = Protocol.SEP_VALUE;
		int remainSec = (int) ((Math.max(remainMs, 0) + 999) / 1000); // 올림
		StringBuilder sb = new StringBuilder();
		sb.append(Protocol.STATE).append(Protocol.SEP_TYPE);
		sb.append(Protocol.ITEM_TEAM).append(v).append(remainSec).append(v).append(level).append(v).append(exp)
				.append(v).append(expNeed()).append(v).append(kills);
		for (Player p : players) {
			sb.append(Protocol.SEP_ITEM).append(p.toState());
		}
		for (Monster m : monsters) {
			sb.append(Protocol.SEP_ITEM).append(m.toState());
		}
		for (Projectile pr : projectiles) {
			sb.append(Protocol.SEP_ITEM).append(pr.toState());
		}
		for (Boomerang b : boomerangs) {
			sb.append(Protocol.SEP_ITEM).append(b.toState());
		}
		for (Slash s : slashes) {
			sb.append(Protocol.SEP_ITEM).append(s.toState());
		}
		for (Breath b : breaths) {
			sb.append(Protocol.SEP_ITEM).append(b.toState());
		}
		// 스파크: 살아 있는 동안 매 틱 플레이어 위치에 원을 보낸다 (W,3,x,y,반지름,0)
		for (Player p : players) {
			if (!p.isAlive()) {
				continue;
			}
			for (Weapon w : p.getWeapons()) {
				if (w.getType() == Protocol.WEAPON_AREA) {
					sb.append(Protocol.SEP_ITEM).append(Protocol.ITEM_WEAPON).append(v).append(Protocol.WEAPON_AREA)
							.append(v).append(Math.round(p.getX())).append(v).append(Math.round(p.getY()))
							.append(v).append(w.getRadius()).append(v).append(0);
				}
			}
		}
		for (Gem g : gems) {
			sb.append(Protocol.SEP_ITEM).append(g.toState());
		}
		return sb.toString();
	}
}
