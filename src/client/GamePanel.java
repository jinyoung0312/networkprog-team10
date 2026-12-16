// GamePanel.java (게임 화면: STATE 그리기, 키 입력 전송, 카메라)

package client;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.swing.JPanel;
import javax.swing.Timer;

import client.GameState.BossInfo;
import client.GameState.MonsterInfo;
import client.GameState.PlayerInfo;
import client.GameState.WeaponInfo;
import client.net.ServerConnection;
import common.Protocol;

public class GamePanel extends JPanel {

	// 화면에 그리는 크기. 서버 충돌 판정과 같은 common 상수를 써서 화면과 판정이 맞게 한다
	private static final int PLAYER_SIZE = Protocol.PLAYER_RADIUS * 2;
	private static final int HIT_FLASH_MS = 250; // 내가 맞았을 때 화면 테두리를 빨갛게 하는 시간
	// 플레이어 피격 깜빡임 시간 (맞은 뒤 무적 0.5초와 같음, docs/game-design.md 9-3)
	private static final int PLAYER_FLASH_MS = 500;
	private static final int PLAYER_FLASH_STEP_MS = 100; // 하얀 실루엣과 원래 그림을 0.1초씩 번갈아 그린다
	// 브론토 버트(빠름)는 그림만 이만큼 띄우고 그림자는 바닥에 둔다 (docs/game-design.md 9-2)
	private static final int FLY_LIFT = 6;
	private static final int GEM_DRAW_SCALE = 2; // 보석 그림은 판정 크기의 2배로 그린다
	private static final int SLASH_FADE_MS = 200; // 소드 베기 효과가 흐려지는 시간
	private static final int CUTTER_SPIN_MS = 300; // 커터가 한 바퀴 도는 시간
	private static final int TILE = 64; // 바닥 그림이 없을 때 체크무늬 한 칸 크기
	private static final double SHOT_DRAW_SCALE = 1.5; // 별 탄환 그림을 판정 크기보다 크게 그리는 배율
	// 보스 (docs/game-design.md 3장, 9-2·9-3)
	// 체력이 줄었을 때 하얗게 보이는 시간 (docs/game-design.md 9-3: 0.1초)
	private static final int BOSS_FLASH_MS = 100;
	private static final int BOSS_FRAME_MS = 250; // 보스 걷기 프레임 한 장 시간 (크고 느려서 몬스터보다 천천히)
	private static final int BOSS_JUMP_MS = 1000; // 점프 시간 (서버 30틱 = 1초). 그림을 띄우는 높이 계산에만 쓴다
	private static final int BOSS_JUMP_HEIGHT = 80; // 점프 꼭대기에서 그림을 띄우는 높이(px)
	private static final int BOSS_SHOCK_MS = 300; // 착지 충격파가 퍼지며 흐려지는 시간 (서버의 상태 3과 같은 0.3초)
	// 보스 그림이 없을 때 쓰는 색 (종류 1, 2)
	private static final Color[] BOSS_COLORS = { new Color(55, 60, 130), new Color(200, 70, 60) };
	// 경과 5:00부터 밤 (docs/game-design.md 8-1. 서버 GameLoop.NIGHT_START_SEC와 같은 값으로 둔다)
	private static final int NIGHT_START_SEC = 300;
	private static final int NIGHT_FADE_SEC = 30; // 30초 동안 서서히 밤 바닥으로 바뀐다
	// 파이어·아이스 (docs/game-design.md 4-1, 9-4)
	// 그림(weapon_5)이 그려진 부채꼴 폭(도). 레벨업으로 폭이 넓어지면 위·아래 절반을 돌려서 넓힌다
	private static final int FLAME_BASE_WIDTH = 60;
	private static final int FREEZE_BASE_WIDTH = 90; // weapon_6의 부채꼴 폭(도)
	private static final int FLAME_FLICKER_MS = 120; // 불꽃이 일렁이는 주기
	private static final int BG_TILE = 256; // 바닥 그림(background.png) 한 칸을 깔 크기. 작게 깔면 풀·꽃이 점이 된다

	// 몬스터 그림이 없을 때 쓰는 색 (기본, 빠름, 튼튼함, 돌진)
	private static final Color[] MONSTER_COLORS = { new Color(240, 160, 90), new Color(240, 210, 70),
			new Color(150, 40, 40), new Color(120, 130, 150) };

	private ServerConnection conn;
	private int myId; // JOIN_OK로 받은 내 ID (카메라 기준)
	private int mapW, mapH; // START로 받은 맵 크기
	private int timeLimit = 600; // START로 받은 제한 시간(초). 경과 시간 = 제한 시간 - 남은 시간

	private volatile GameState state = null; // 가장 최근에 받은 STATE (수신 스레드가 통째로 바꿔 끼운다)
	// 플레이어 ID별 마지막으로 체력이 줄어든 시각 (피격 효과용). 인덱스 = ID (1, 2)
	private final long[] hitTime = new long[3];
	// 플레이어별로 마지막으로 위치가 바뀐 시각 (걷기 프레임을 돌릴지 정한다. 플레이어 ID 1, 2)
	private final long[] moveTime = new long[3];
	// 관전: 쓰러져 있는 동안 스페이스바를 누르고 있으면 카메라가 동료를 비춘다 (EDT에서 쓰고, 그릴 때 읽는다)
	private volatile boolean spectating = false;
	// 보스별(종류 1, 2) 시각: 체력이 줄어든 때, 점프를 시작한 때, 착지한 때
	private final long[] bossHitTime = new long[3];
	private final long[] bossJumpStart = new long[3];
	private final long[] bossLandStart = new long[3];
	private static final int WALK_FRAME_MS = 120; // 걷기 프레임 한 장을 보여 주는 시간
	private static final int MONSTER_FRAME_MS = 200; // 몬스터 걷기 프레임 한 장 시간
	private static final int FLY_FRAME_MS = 100; // 브론토 버트(빠름)는 날갯짓이라 더 빨리 넘긴다
	// 마지막으로 움직인 뒤 이 시간 안이면 걷는 중으로 본다 (STATE 몇 개 사이)
	private static final int WALK_HOLD_MS = 150;
	// 플레이어 ID별 색(캐릭터 코드). 인덱스 = ID (1, 2)
	private final String[] colorOf = { null, Protocol.CHAR_1, Protocol.CHAR_2 };
	private final String[] nameOf = { null, "", "" }; // 시작할 때 LOBBY의 닉네임 (결과 창 통계에 쓴다)

	// 지금 눌린 방향키
	private boolean up, down, left, right;
	private int lastDx = 0, lastDy = 0; // 마지막으로 보낸 INPUT

	private final Timer repaintTimer = new Timer(16, e -> repaint()); // 약 60fps로 다시 그리기

	// 소드 베기: 각도별로 처음 보인 시각 (그 뒤 0.2초 동안 흐려지게). 화면 스레드에서만 쓴다
	private final Map<String, Long> slashStart = new HashMap<>();

	// 결과 창 (GAMEOVER). null이면 닫혀 있음. 화면 스레드에서만 쓴다
	private String[] result = null; // GAMEOVER 값 {결과, 생존시간, 처치수, 레벨, (통계) ID, 처치수, 피해량, …}
	private Runnable onToLobby = () -> { };

	// 레벨업 선택 창 (화면 스레드에서만 읽고 쓴다)
	private String[] choices = null; // LEVELUP으로 받은 후보 3개. null이면 창이 닫혀 있음
	private int levelUpLevel = 0; // 새 레벨
	private int[] choiceLevels = null; // 후보별 지금 레벨 (LEVELUP 5~7번째 값. 없으면 null이고 표시 안 함)
	private boolean chest = false; // 보스를 잡아 나온 보물상자면 true (창 제목만 다르다)
	private long pickDeadline = 0; // 고를 수 있는 마지막 시각(ms). 0이면 제한 시간을 표시하지 않는다
	private long pickTotalMs = 0; // 고를 수 있는 전체 시간(ms). 막대 길이 계산용
	private static final int PICK_WARN_SEC = 5; // 남은 시간이 이만큼 이하면 빨갛게
	private boolean partnerLeft = false; // 결과 창을 보는 중에 상대가 나갔으면 true (결과 창 아래에 알림)
	private int chosen = 0; // 내가 고른 번호 1~3 (0이면 아직 안 고름)
	private int hover = 0; // 마우스가 올라가 있는 카드 번호 1~3

	public GamePanel() {
		setBackground(new Color(20, 22, 28));
		setFocusable(true);

		addKeyListener(new KeyAdapter() {
			@Override
			public void keyPressed(KeyEvent e) {
				setKey(e.getKeyCode(), true);
			}

			@Override
			public void keyReleased(KeyEvent e) {
				setKey(e.getKeyCode(), false);
			}
		});
		// 레벨업 카드: 마우스를 올리면 강조, 누르면 선택
		MouseAdapter mouse = new MouseAdapter() {
			@Override
			public void mouseMoved(MouseEvent e) {
				int h = cardAt(e.getX(), e.getY());
				if (h != hover) {
					hover = h;
					repaint();
				}
			}

			@Override
			public void mousePressed(MouseEvent e) {
				requestFocusInWindow();
				if (result != null) {
					if (lobbyButtonRect().contains(e.getX(), e.getY())) {
						onToLobby.run();
					}
					return;
				}
				int c = cardAt(e.getX(), e.getY());
				if (c > 0) {
					choose(c);
				}
			}
		};
		addMouseListener(mouse);
		addMouseMotionListener(mouse);
		// 다른 창을 누르면 키를 뗀 것으로 처리한다 (안 그러면 계속 움직인다)
		addFocusListener(new FocusAdapter() {
			@Override
			public void focusLost(FocusEvent e) {
				up = down = left = right = false;
				spectating = false; // 스페이스바도 뗀 것으로
				sendInputIfChanged();
			}
		});
	}

	// START를 받았을 때 GameClient가 부른다
	// lobby: 시작 직전 마지막으로 받은 LOBBY. 플레이어 색은 이것으로 정한다 (게임 중에는 바뀌지 않음)
	public void startGame(ServerConnection conn, int myId, int mapW, int mapH, int timeLimit, LobbyState lobby) {
		this.timeLimit = timeLimit;
		this.conn = conn;
		this.myId = myId;
		this.mapW = mapW;
		this.mapH = mapH;
		for (int id = 1; id < colorOf.length; id++) {
			LobbyState.Entry e = lobby.find(id);
			colorOf[id] = (e != null) ? e.color : (id == 2 ? Protocol.CHAR_2 : Protocol.CHAR_1);
			nameOf[id] = (e != null && e.name != null && !e.name.isEmpty()) ? e.name : "플레이어 " + id;
		}
		spectating = false; // 지난 판의 STATE는 GameClient가 START를 받을 때 clearState()로 이미 비웠다
		partnerLeft = false;
		result = null; // 지난 게임의 결과 창·레벨업 창이 새 게임에 남지 않게
		choices = null;
		chosen = 0;
		slashStart.clear();
		Arrays.fill(bossHitTime, 0);
		Arrays.fill(bossJumpStart, 0);
		Arrays.fill(bossLandStart, 0);
		up = down = left = right = false;
		lastDx = lastDy = 0;
		repaintTimer.start();
		requestFocusInWindow();
	}

	public void stopGame() {
		repaintTimer.stop();
		conn = null;
		state = null;
		choices = null;
		result = null;
		partnerLeft = false;
		slashStart.clear();
	}

	// START를 받았을 때 수신 스레드가 부른다: 지난 판의 STATE를 비운다 (새 판의 첫 STATE보다 먼저)
	public void clearState() {
		state = null;
	}

	// ----- 결과 창 (GAMEOVER) -----

	// 결과 창에서 "로비로"를 눌렀을 때 할 일 (GameClient가 정한다)
	public void setOnToLobby(Runnable r) {
		onToLobby = r;
	}

	// GAMEOVER를 받았을 때 (화면 스레드). data 예: "CLEAR,600,812,19,1,500,9000,2,312,6000" (5번째 값부터 통계)
	public void showResult(String data) {
		String[] v = data.split(Protocol.SEP_VALUE);
		if (v.length >= 4) {
			result = v;
			choices = null; // 혹시 열려 있던 레벨업 창은 닫는다
			// 키 상태만 지운다
			// 서버는 이미 게임을 끝냈으므로 INPUT은 보내지 않는다 (보내면 "게임 중이 아니라 무시"가 찍힌다)
			up = down = left = right = false;
			lastDx = lastDy = 0;
			repaint();
		}
	}

	// 결과 창이 떠 있는지 (상대가 나갔을 때 결과 창을 그대로 둘지 정한다)
	public boolean isShowingResult() {
		return result != null;
	}

	// 상대가 나갔을 때: 결과 창을 보고 있으면 창 아래에 알린다
	public void setPartnerLeft() {
		partnerLeft = true;
		repaint();
	}

	// 결과 창 통계: GAMEOVER 5번째 값부터 플레이어 ID 순서로 {ID, 처치 수, 피해량}. 통계 값이 없으면 빈 목록
	private List<int[]> resultStats() {
		List<int[]> list = new ArrayList<>();
		String[] v = result;
		if (v == null) {
			return list;
		}
		for (int i = 4; i + 2 < v.length; i += 3) {
			try {
				list.add(new int[] { Integer.parseInt(v[i].trim()), Integer.parseInt(v[i + 1].trim()),
						Integer.parseInt(v[i + 2].trim()) });
			} catch (NumberFormatException e) {
				break; // 형식이 다르면 통계는 보여 주지 않는다
			}
		}
		return list;
	}

	private Rectangle resultBox() {
		int w = 440, h = resultStats().isEmpty() ? 300 : 440; // 통계가 있으면 그만큼 길게
		return new Rectangle((getWidth() - w) / 2, (getHeight() - h) / 2, w, h);
	}

	private Rectangle lobbyButtonRect() {
		Rectangle b = resultBox();
		return new Rectangle(b.x + b.width / 2 - 90, b.y + b.height - 70, 180, 46);
	}

	private void drawResult(Graphics2D g) {
		String[] v = result;
		if (v == null) {
			return;
		}
		boolean clear = v[0].trim().equals(Protocol.RESULT_CLEAR);
		g.setColor(new Color(10, 10, 30, 180));
		g.fillRect(0, 0, getWidth(), getHeight());

		Rectangle b = resultBox();
		g.setColor(new Color(110, 70, 30));
		g.fillRoundRect(b.x, b.y, b.width, b.height, 26, 26);
		g.setColor(new Color(240, 185, 70));
		g.fillRoundRect(b.x + 4, b.y + 4, b.width - 8, b.height - 8, 24, 24);
		g.setColor(new Color(252, 248, 232));
		g.fillRoundRect(b.x + 11, b.y + 11, b.width - 22, b.height - 22, 18, 18);

		g.setFont(UiFont.of(Font.BOLD, 40));
		FontMetrics fm = g.getFontMetrics();
		String title = clear ? "클리어!" : "게임 오버";
		g.setColor(clear ? new Color(40, 150, 70) : new Color(200, 60, 60));
		g.drawString(title, b.x + (b.width - fm.stringWidth(title)) / 2, b.y + 72);
		g.setFont(UiFont.of(Font.PLAIN, 15));
		fm = g.getFontMetrics();
		String sub = clear ? limitText() + " 버텨 냈어요" : "두 명 모두 쓰러졌어요";
		g.setColor(new Color(120, 100, 100));
		g.drawString(sub, b.x + (b.width - fm.stringWidth(sub)) / 2, b.y + 98);

		String[][] rows = { { "생존 시간", timeText(v[1]) }, { "처치 수", v[2].trim() + "마리" },
				{ "도달 레벨", "Lv " + v[3].trim() } };
		g.setFont(UiFont.of(Font.BOLD, 19));
		fm = g.getFontMetrics();
		for (int i = 0; i < rows.length; i++) {
			int y = b.y + 140 + i * 30;
			g.setColor(new Color(110, 90, 90));
			g.drawString(rows[i][0], b.x + 110, y);
			g.setColor(new Color(70, 50, 60));
			g.drawString(rows[i][1], b.x + b.width - 110 - fm.stringWidth(rows[i][1]), y);
		}

		drawResultStats(g, b);

		if (partnerLeft) { // 결과를 보는 중에 상대가 나감 (로비로 가면 로비 안내 줄에도 보인다)
			g.setFont(UiFont.of(Font.BOLD, 14));
			fm = g.getFontMetrics();
			String left = "상대방이 연결을 종료하였습니다";
			g.setColor(new Color(200, 60, 60));
			g.drawString(left, b.x + (b.width - fm.stringWidth(left)) / 2, b.y + b.height - 82);
		}

		Rectangle r = lobbyButtonRect();
		g.setColor(new Color(60, 40, 70));
		g.fillRoundRect(r.x, r.y, r.width, r.height, 20, 20);
		g.setColor(new Color(245, 190, 70));
		g.fillRoundRect(r.x + 2, r.y + 2, r.width - 4, r.height - 4, 18, 18);
		g.setColor(new Color(250, 175, 200));
		g.fillRoundRect(r.x + 5, r.y + 5, r.width - 10, r.height - 10, 14, 14);
		g.setFont(UiFont.of(Font.BOLD, 18));
		fm = g.getFontMetrics();
		String t = "로비로";
		g.setColor(new Color(60, 30, 70));
		g.drawString(t, r.x + (r.width - fm.stringWidth(t)) / 2, r.y + (r.height + fm.getAscent()) / 2 - 3);
	}

	// 두 플레이어의 처치 수·가한 피해량을 나란히 (docs/game-design.md 6-1). 내 줄을 강조하고, 더 큰 값에 ★
	private void drawResultStats(Graphics2D g, Rectangle b) {
		List<int[]> stats = resultStats();
		if (stats.isEmpty()) {
			return;
		}
		int maxKills = 0, maxDamage = 0;
		for (int[] st : stats) {
			maxKills = Math.max(maxKills, st[1]);
			maxDamage = Math.max(maxDamage, st[2]);
		}
		int left = b.x + 34, right = b.x + b.width - 34;
		int colKills = b.x + 290, colDamage = right; // 오른쪽 맞춤 기준
		int y = b.y + 250;
		g.setColor(new Color(225, 200, 160));
		g.fillRect(left, y - 22, right - left, 2); // 위 통계와 나누는 선
		g.setFont(UiFont.of(Font.BOLD, 14));
		FontMetrics fm = g.getFontMetrics();
		g.setColor(new Color(140, 120, 110));
		g.drawString("처치", colKills - fm.stringWidth("처치"), y);
		g.drawString("가한 피해", colDamage - fm.stringWidth("가한 피해"), y);
		y += 10;
		for (int[] st : stats) {
			int id = st[0];
			boolean me = id == myId;
			if (me) { // 내 줄 강조
				g.setColor(new Color(255, 230, 150));
				g.fillRoundRect(left - 8, y, right - left + 16, 34, 12, 12);
			}
			String code = (id > 0 && id < colorOf.length) ? colorOf[id] : Protocol.CHAR_1;
			g.setColor(Codes.colorOf(code)); // 색 점
			g.fillOval(left + 2, y + 9, 16, 16);
			g.setColor(new Color(90, 60, 70));
			g.drawOval(left + 2, y + 9, 16, 16);
			String name = (id > 0 && id < nameOf.length) ? nameOf[id] : "플레이어 " + id;
			if (me) {
				name += " (나)";
			}
			boolean bestKills = st[1] == maxKills && stats.size() > 1 && st[1] > 0;
			// 이름이 쓸 수 있는 폭: 처치 수(★ 포함) 칸 왼쪽까지. 긴 닉네임(한글 8자 + "(나)")이면 글자를 줄이고,
			// 그래도 넘치면 뒤를 "…"로 줄인다 (처치 수·★과 겹치지 않게)
			int nameX = left + 26;
			int nameMax = colKills - statValueWidth(g, st[1] + "마리", bestKills) - 10 - nameX;
			drawFittedText(g, name, nameX, y + 23, nameMax, 17, 12, new Color(70, 50, 60));
			drawStatValue(g, st[1] + "마리", bestKills, colKills, y + 23);
			boolean bestDamage = st[2] == maxDamage && stats.size() > 1 && st[2] > 0;
			drawStatValue(g, String.format("%,d", st[2]), bestDamage, colDamage, y + 23);
			y += 40;
		}
	}

	// drawStatValue가 차지하는 폭 (★ 포함)
	private int statValueWidth(Graphics2D g, String text, boolean best) {
		FontMetrics fm = g.getFontMetrics(UiFont.of(Font.BOLD, 17));
		return fm.stringWidth(text) + (best ? fm.stringWidth("★") + 3 : 0);
	}

	// maxWidth 안에 들어가도록 글자 크기를 size부터 minSize까지 줄여 그리고, 그래도 넘치면 뒤를 "…"로 줄인다
	private void drawFittedText(Graphics2D g, String text, int x, int baseY, int maxWidth, int size, int minSize,
			Color color) {
		Font f = UiFont.of(Font.BOLD, size);
		while (size > minSize && g.getFontMetrics(f).stringWidth(text) > maxWidth) {
			f = UiFont.of(Font.BOLD, --size);
		}
		FontMetrics fm = g.getFontMetrics(f);
		String t = text;
		while (t.length() > 1 && fm.stringWidth(t) > maxWidth) {
			t = t.substring(0, t.length() - 2) + "…";
		}
		g.setFont(f);
		g.setColor(color);
		g.drawString(t, x, baseY);
	}

	// 오른쪽 맞춤 값. best면 금색 ★을 붙인다 (같으면 둘 다)
	private void drawStatValue(Graphics2D g, String text, boolean best, int rightX, int baseY) {
		g.setFont(UiFont.of(Font.BOLD, 17));
		FontMetrics fm = g.getFontMetrics();
		g.setColor(best ? new Color(200, 120, 20) : new Color(70, 50, 60));
		g.drawString(text, rightX - fm.stringWidth(text), baseY);
		if (best) {
			g.setColor(new Color(235, 170, 30));
			g.drawString("★", rightX - fm.stringWidth(text) - fm.stringWidth("★") - 3, baseY);
		}
	}

	// 초 → 분:초
	private static String timeText(String sec) {
		try {
			int t = Integer.parseInt(sec.trim());
			return String.format("%d:%02d", t / 60, t % 60);
		} catch (NumberFormatException e) {
			return sec;
		}
	}

	// 클리어 문구에 쓰는 제한 시간: 600 → "10분을", 330 → "5분 30초를" (START로 받은 값이라 서버 설정을 바꿔도 맞는다)
	private String limitText() {
		int m = timeLimit / 60, sec = timeLimit % 60;
		if (sec == 0) {
			return m + "분을";
		}
		return (m > 0 ? m + "분 " : "") + sec + "초를";
	}

	// ----- 레벨업 선택 창 -----

	// LEVELUP을 받았을 때 (화면 스레드에서 부른다). data 예: "4,W_BOOMERANG,U_SPEED,U_MAXHP"
	// 서버는 게임을 멈추고 STATE를 보내지 않으므로, 마지막 화면 위에 창을 띄운다 (쓰러져 있어도 띄운다)
	// levels: 후보별 지금 레벨 (없으면 null), isChest: 보물상자면 true
	// pickSec: 고를 수 있는 시간(초, LEVELUP 마지막 값). 0이면 표시하지 않는다
	// 시간이 지나면 서버가 무작위로 골라 RESUME을 보낸다
	public void showLevelUp(int level, String[] candidates, int[] levels, boolean isChest, int pickSec) {
		pickTotalMs = pickSec * 1000L;
		pickDeadline = pickSec > 0 ? System.currentTimeMillis() + pickTotalMs : 0;
		levelUpLevel = level;
		choiceLevels = levels;
		chest = isChest;
		choices = candidates;
		chosen = 0;
		hover = 0;
		repaint();
	}

	// RESUME을 받았을 때: 창을 닫는다
	public void hideLevelUp() {
		choices = null;
		chosen = 0;
		repaint();
	}

	// 카드를 고른다: SELECT|번호를 보내고 "동료 선택 대기 중"으로 바꾼다. 한 번만 고를 수 있다
	// 남은 시간이 0이면 고르지 않는다. 서버가 이미 무작위로 골랐으므로, 보내도 무시되는데 화면에는 "선택함"이 남는다
	private void choose(int n) {
		if (choices == null || chosen != 0 || n < 1 || n > choices.length || pickTimeUp()) {
			return;
		}
		chosen = n;
		ServerConnection c = conn;
		if (c != null) {
			c.send(Protocol.SELECT, String.valueOf(n));
		}
		repaint();
	}

	// 카드 i(0~2)의 화면 위치
	private Rectangle cardRect(int i) {
		int w = 220, h = 250, gap = 28;
		int x0 = (getWidth() - (w * 3 + gap * 2)) / 2;
		int y = getHeight() / 2 - h / 2 + 20;
		return new Rectangle(x0 + i * (w + gap), y, w, h);
	}

	// 고를 수 있는 시간이 지났는지 (제한 시간을 받지 않았으면 false)
	private boolean pickTimeUp() {
		return pickDeadline != 0 && System.currentTimeMillis() >= pickDeadline;
	}

	// (x, y)에 있는 카드 번호 1~3 (없거나 창이 닫혀 있으면 0)
	private int cardAt(int x, int y) {
		if (choices == null || chosen != 0 || pickTimeUp()) {
			return 0;
		}
		for (int i = 0; i < choices.length; i++) {
			if (cardRect(i).contains(x, y)) {
				return i + 1;
			}
		}
		return 0;
	}

	private void drawLevelUp(Graphics2D g) {
		String[] c = choices;
		if (c == null) {
			return;
		}
		g.setColor(new Color(10, 10, 30, 170)); // 게임 화면을 어둡게
		g.fillRect(0, 0, getWidth(), getHeight());

		g.setFont(UiFont.of(Font.BOLD, 34));
		String title = chest ? "보물상자!" : "레벨 업!  Lv " + levelUpLevel; // 보물상자는 레벨이 오르지 않는다
		FontMetrics fm = g.getFontMetrics();
		int ty = cardRect(0).y - 50;
		g.setColor(new Color(60, 30, 80));
		g.drawString(title, (getWidth() - fm.stringWidth(title)) / 2 + 2, ty + 2);
		g.setColor(new Color(255, 220, 100));
		g.drawString(title, (getWidth() - fm.stringWidth(title)) / 2, ty);
		g.setFont(UiFont.of(Font.PLAIN, 15));
		fm = g.getFontMetrics();
		String sub = chosen != 0 ? "동료 선택 대기 중..."
				: chest ? "보스를 쓰러뜨렸어요! 업그레이드를 하나 고르세요 (클릭 또는 1·2·3 키)"
						: "업그레이드를 하나 고르세요 (클릭 또는 1·2·3 키)";
		g.setColor(Color.WHITE);
		g.drawString(sub, (getWidth() - fm.stringWidth(sub)) / 2, ty + 28);

		for (int i = 0; i < c.length; i++) {
			drawCard(g, i, c[i]);
		}
		drawPickTimer(g);
	}

	// 카드 아래 남은 시간 (서버가 정한 제한 시간. 받은 순간부터 센다). 5초 이하면 빨갛게
	private void drawPickTimer(Graphics2D g) {
		if (pickDeadline == 0) {
			return;
		}
		long leftMs = Math.max(0, pickDeadline - System.currentTimeMillis());
		int sec = (int) ((leftMs + 999) / 1000); // 올림 (0.2초 남았으면 1초)
		String text = chosen != 0 ? "남은 시간 " + sec + "초"
				: leftMs == 0 ? "시간이 지나 무작위로 고르는 중..."
						: "남은 시간 " + sec + "초 · 시간이 지나면 무작위로 골라져요";
		Rectangle last = cardRect(0);
		int y = last.y + last.height + 34;
		g.setFont(UiFont.of(Font.BOLD, 16));
		FontMetrics fm = g.getFontMetrics();
		g.setColor(sec <= PICK_WARN_SEC ? new Color(255, 110, 110) : new Color(255, 230, 150));
		g.drawString(text, (getWidth() - fm.stringWidth(text)) / 2, y);
		// 줄어드는 막대
		int barW = 3 * 220 + 2 * 28, barX = (getWidth() - barW) / 2;
		long total = Math.max(1, pickTotalMs);
		drawBar(g, barX, y + 10, barW, 6, (int) leftMs, (int) total,
				sec <= PICK_WARN_SEC ? new Color(255, 110, 110) : new Color(255, 210, 90));
	}

	private void drawCard(Graphics2D g, int i, String code) {
		Rectangle r = cardRect(i);
		boolean picked = chosen == i + 1;
		boolean dim = chosen != 0 && !picked; // 고른 뒤 나머지 카드는 흐리게
		boolean hot = chosen == 0 && hover == i + 1 && !pickTimeUp();
		int lift = hot ? 6 : 0; // 마우스를 올리면 살짝 위로

		g.setColor(new Color(110, 70, 30));
		g.fillRoundRect(r.x, r.y - lift, r.width, r.height, 22, 22);
		g.setColor(picked || hot ? new Color(255, 205, 80) : new Color(225, 170, 60)); // 금색 테두리
		g.fillRoundRect(r.x + 3, r.y + 3 - lift, r.width - 6, r.height - 6, 20, 20);
		g.setColor(new Color(252, 248, 232)); // 카드 안쪽
		g.fillRoundRect(r.x + 9, r.y + 9 - lift, r.width - 18, r.height - 18, 14, 14);

		boolean weapon = Codes.isWeaponUpgrade(code);
		int top = r.y + 9 - lift;
		g.setColor(weapon ? new Color(240, 185, 70) : new Color(130, 170, 235)); // 위쪽 띠: 무기 / 강화
		g.fillRoundRect(r.x + 9, top, r.width - 18, 34, 14, 14);
		g.fillRect(r.x + 9, top + 20, r.width - 18, 14);
		g.setFont(UiFont.of(Font.BOLD, 15));
		FontMetrics fm = g.getFontMetrics();
		String tag = (i + 1) + ".  " + (weapon ? "무기" : "강화");
		g.setColor(Color.WHITE);
		g.drawString(tag, r.x + 20, top + 23);
		int[] lv = choiceLevels;
		if (lv != null && i < lv.length) {
			// 지금 레벨 (고르기 전). 무기는 무기 레벨, 나머지는 고른 횟수 (docs/game-design.md 5-1)
			String lvText = "Lv " + lv[i];
			g.drawString(lvText, r.x + r.width - 20 - fm.stringWidth(lvText), top + 23);
		}

		g.setColor(new Color(70, 50, 60));
		g.setFont(UiFont.of(Font.BOLD, 24));
		fm = g.getFontMetrics();
		String name = Codes.upgradeName(code);
		g.drawString(name, r.x + (r.width - fm.stringWidth(name)) / 2, top + 100);

		// 설명은 카드 폭에 맞춰 줄을 나눈다
		g.setFont(UiFont.of(Font.PLAIN, 14));
		fm = g.getFontMetrics();
		int y = top + 140;
		for (String line : wrap(Codes.upgradeDesc(code), fm, r.width - 44)) {
			g.drawString(line, r.x + (r.width - fm.stringWidth(line)) / 2, y);
			y += fm.getHeight() + 2;
		}
		if (picked) {
			g.setFont(UiFont.of(Font.BOLD, 16));
			fm = g.getFontMetrics();
			String t = "선택함";
			g.setColor(new Color(40, 150, 70));
			g.drawString(t, r.x + (r.width - fm.stringWidth(t)) / 2, r.y + r.height - 26 - lift);
		}
		if (dim) {
			g.setColor(new Color(20, 20, 40, 130));
			g.fillRoundRect(r.x, r.y, r.width, r.height, 22, 22);
		}
	}

	// 글자를 폭에 맞게 여러 줄로 (띄어쓰기 기준)
	private static List<String> wrap(String text, FontMetrics fm, int width) {
		List<String> lines = new ArrayList<>();
		String line = "";
		for (String word : text.split(" ")) {
			String t = line.isEmpty() ? word : line + " " + word;
			if (fm.stringWidth(t) > width && !line.isEmpty()) {
				lines.add(line);
				line = word;
			} else {
				line = t;
			}
		}
		if (!line.isEmpty()) {
			lines.add(line);
		}
		return lines;
	}

	// 수신 스레드에서 부른다
	// 서버는 피격 메시지를 따로 보내지 않으므로, 직전 STATE보다 체력이 줄었으면 맞은 것으로 본다
	public void setState(GameState s) {
		GameState old = state;
		if (old != null) {
			long now = System.currentTimeMillis();
			for (PlayerInfo p : s.players) {
				PlayerInfo before = old.findPlayer(p.id);
				if (before != null && p.hp < before.hp && p.id > 0 && p.id < hitTime.length) {
					hitTime[p.id] = now;
				}
				// 서버는 걷는지 따로 알려 주지 않으므로, 직전 STATE와 위치가 다르면 걷는 중으로 본다
				if (before != null && (p.x != before.x || p.y != before.y) && p.id > 0 && p.id < moveTime.length) {
					moveTime[p.id] = now;
				}
			}
		}
		if (old != null) {
			trackBosses(old, s);
			PlayerInfo meBefore = old.findPlayer(myId), meNow = s.findPlayer(myId);
			if (meBefore != null && meBefore.down && meNow != null && !meNow.down) {
				spectating = false; // 부활하면 스페이스바를 뗀 것으로 (계속 누르고 있어도 내 캐릭터로 돌아온다)
			}
		}
		state = s;
	}

	// 보스는 피격 값이 없어서 직전 STATE보다 체력이 줄었으면 맞은 것으로 본다 (docs/game-design.md 9-3)
	// 점프·착지 상태로 바뀐 순간도 기록해 두고, 그 뒤 지난 시간으로 높이와 충격파 크기를 정한다
	private void trackBosses(GameState old, GameState s) {
		long now = System.currentTimeMillis();
		for (BossInfo b : s.bosses) {
			if (b.type < 1 || b.type >= bossHitTime.length) {
				continue;
			}
			BossInfo before = old.findBoss(b.type);
			if (before == null) {
				continue;
			}
			if (b.hp < before.hp) {
				bossHitTime[b.type] = now;
			}
			if (b.state == Protocol.BOSS_STATE_JUMP && before.state != Protocol.BOSS_STATE_JUMP) {
				bossJumpStart[b.type] = now;
			}
			if (b.state == Protocol.BOSS_STATE_LAND && before.state != Protocol.BOSS_STATE_LAND) {
				bossLandStart[b.type] = now;
			}
		}
	}

	// 지금 그릴 몬스터 그림: 몬스터는 늘 움직이므로 걷기 프레임이 있으면 계속 돌린다
	// 모두 같은 박자로 걸으면 어색해서 몇 번째 몬스터인지에 따라 시작 프레임을 어긋나게 한다
	private BufferedImage monsterImage(MonsterInfo m, int index) {
		BufferedImage[] walk = Assets.monsterWalk(m.type);
		if (walk == null) {
			return Assets.monster(m.type);
		}
		if (m.frozen) { // 얼어 있으면 걷기 프레임을 멈춘다 (docs/game-design.md 9-4)
			return walk[index % walk.length];
		}
		int ms = (m.type == Protocol.MONSTER_FAST) ? FLY_FRAME_MS : MONSTER_FRAME_MS;
		return walk[(int) ((System.currentTimeMillis() / ms + index) % walk.length)];
	}

	// 지금 그릴 캐릭터 그림: 걷는 중이고 걷기 프레임이 있으면 시간에 따라 프레임을 돌리고, 아니면 서 있는 그림
	private BufferedImage playerImage(PlayerInfo p, String code) {
		BufferedImage[] walk = Assets.playerWalk(code);
		long now = System.currentTimeMillis();
		boolean walking = p.id > 0 && p.id < moveTime.length && now - moveTime[p.id] < WALK_HOLD_MS;
		if (walking && walk != null) {
			return walk[(int) ((now / WALK_FRAME_MS) % walk.length)];
		}
		return Assets.player(code);
	}

	// 맞은 뒤 PLAYER_FLASH_MS 동안, 지금이 하얀 실루엣을 그릴 차례인지 (0.1초씩 번갈아)
	private boolean flashWhite(int id) {
		if (id <= 0 || id >= hitTime.length) {
			return false;
		}
		long t = System.currentTimeMillis() - hitTime[id];
		return t < PLAYER_FLASH_MS && (t / PLAYER_FLASH_STEP_MS) % 2 == 0;
	}

	// 내가 방금 맞았는지 (화면 테두리를 빨갛게 할지)
	private boolean isHit(int id) {
		return id > 0 && id < hitTime.length && System.currentTimeMillis() - hitTime[id] < HIT_FLASH_MS;
	}

	private void setKey(int code, boolean pressed) {
		if (result != null) { // 결과 창이 떠 있으면 엔터로 로비, 이동 키는 무시
			if (pressed && code == KeyEvent.VK_ENTER) {
				onToLobby.run();
			}
			return;
		}
		if (pressed && choices != null) { // 레벨업 창이 떠 있으면 1·2·3 키로 고른다
			if (code == KeyEvent.VK_1 || code == KeyEvent.VK_NUMPAD1) {
				choose(1);
			} else if (code == KeyEvent.VK_2 || code == KeyEvent.VK_NUMPAD2) {
				choose(2);
			} else if (code == KeyEvent.VK_3 || code == KeyEvent.VK_NUMPAD3) {
				choose(3);
			}
		}
		switch (code) {
		case KeyEvent.VK_SPACE: // 관전 키: 누르고 있는 동안만. 쓰러져 있지 않으면 그릴 때 무시된다
			spectating = pressed;
			repaint();
			return; // 이동이 아니라 INPUT은 보내지 않는다
		case KeyEvent.VK_W:
		case KeyEvent.VK_UP:
			up = pressed;
			break;
		case KeyEvent.VK_S:
		case KeyEvent.VK_DOWN:
			down = pressed;
			break;
		case KeyEvent.VK_A:
		case KeyEvent.VK_LEFT:
			left = pressed;
			break;
		case KeyEvent.VK_D:
		case KeyEvent.VK_RIGHT:
			right = pressed;
			break;
		default:
			return;
		}
		sendInputIfChanged();
	}

	// 방향이 바뀌었을 때만 INPUT|dx,dy를 보낸다 (TCP라 바뀔 때만 보내도 서버는 최신 값을 안다)
	private void sendInputIfChanged() {
		int dx = (right ? 1 : 0) - (left ? 1 : 0);
		int dy = (down ? 1 : 0) - (up ? 1 : 0); // 화면 아래쪽이 y+
		if (dx == lastDx && dy == lastDy) {
			return;
		}
		lastDx = dx;
		lastDy = dy;
		ServerConnection c = conn;
		if (c != null) {
			c.send(Protocol.INPUT, dx + Protocol.SEP_VALUE + dy);
		}
	}

	@Override
	protected void paintComponent(Graphics g0) {
		super.paintComponent(g0);
		Graphics2D g = (Graphics2D) g0;
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		// 글자도 부드럽게 그린다. 끄면 Windows에서 '없', '얻' 같은 몇몇 한글이 깨져 보였다 (다른 화면은 이미 켜져 있음)
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);

		GameState s = state; // 그리는 동안 바뀌지 않게 한 번만 읽는다
		if (s == null) {
			drawCenterText(g, "게임 시작 대기 중...", Color.LIGHT_GRAY);
			return;
		}

		// 카메라: 내 캐릭터를 화면 가운데에 둔다. 쓰러져서 스페이스바를 누르고 있으면 동료를 가운데에 (관전)
		PlayerInfo me = s.findPlayer(myId);
		PlayerInfo partner = partnerOf(s);
		boolean watching = spectating && me != null && me.down && partner != null;
		PlayerInfo center = watching ? partner : me;
		int camX = (center != null ? center.x : mapW / 2) - getWidth() / 2;
		int camY = (center != null ? center.y : mapH / 2) - getHeight() / 2;

		drawMap(g, camX, camY, nightLevel(s));

		// 그리는 순서: 바닥 → 범위 공격 → 몬스터 → 파이어·아이스 부채꼴 → 플레이어 → 투사체
		// (나중에 그린 것이 위에 보인다. 부채꼴은 몬스터는 덮되 플레이어는 가리지 않는다)
		for (WeaponInfo w : s.weapons) {
			if (w.type == Protocol.WEAPON_AREA) {
				drawWeapon(g, w, camX, camY, s);
			}
		}
		for (int[] gem : s.gems) {
			drawGem(g, gem[0] - camX, gem[1] - camY);
		}
		updateSlashTimes(s);
		for (BossInfo b : s.bosses) { // 바닥에 그리는 것: 점프 도착 표시, 착지 충격파
			drawBossGround(g, b, camX, camY);
		}
		for (int i = 0; i < s.monsters.size(); i++) {
			drawMonster(g, s.monsters.get(i), i, camX, camY, s);
		}
		for (BossInfo b : s.bosses) {
			drawBoss(g, b, camX, camY, s);
		}
		for (WeaponInfo w : s.weapons) {
			if (isBreath(w)) {
				drawWeapon(g, w, camX, camY, s);
			}
		}

		// 내 캐릭터가 위에 보이도록 상대를 먼저 그린다
		for (PlayerInfo p : s.players) {
			if (p.id != myId) {
				drawPlayer(g, p, camX, camY, false);
			}
		}
		if (me != null) {
			drawPlayer(g, me, camX, camY, true);
		}
		drawLabels(g, s, camX, camY); // 이름표는 두 몸통을 다 그린 뒤에 (서로 가리지 않게)
		for (WeaponInfo w : s.weapons) {
			if (w.type != Protocol.WEAPON_AREA && !isBreath(w)) {
				drawWeapon(g, w, camX, camY, s);
			}
		}

		// 내가 맞았으면 화면 테두리를 잠깐 빨갛게
		if (me != null && isHit(me.id)) {
			g.setColor(new Color(255, 0, 0, 90));
			g.setStroke(new BasicStroke(24));
			g.drawRect(0, 0, getWidth(), getHeight());
			g.setStroke(new BasicStroke(1));
		}
		// 화면 밖에 있는 사람 쪽 화살표: 평소엔 동료, 관전 중엔 내 무덤
		PlayerInfo away = watching ? me : partner;
		if (away != null) {
			drawEdgeArrow(g, away, camX, camY);
		}
		drawHud(g, s, me);
		drawBossBars(g, s);
		if (me != null && me.down) { // 화면 가운데는 캐릭터 자리라 조금 위에 쓴다
			g.setFont(UiFont.of(Font.BOLD, 22));
			FontMetrics fm = g.getFontMetrics();
			String text = me.revive > 0 ? "부활 중... " + me.revive + "%" : "쓰러졌습니다 - 동료가 곁에 오면 부활해요";
			String hint = watching ? "동료를 보는 중 · 스페이스바를 떼면 돌아가요"
					: "스페이스바(누르고 있기): 동료 보기";
			if (partner == null) {
				hint = null; // 동료가 없으면 볼 사람이 없다
			}
			int tx = (getWidth() - fm.stringWidth(text)) / 2;
			int ty = getHeight() / 3;
			int boxH = fm.getHeight() + 12 + (hint != null ? 22 : 0);
			int lineW = fm.stringWidth(text);
			if (hint != null) { // 아랫줄이 더 길 때도 상자 안에 들어오게 ("부활 중... 40%"는 윗줄이 짧다)
				lineW = Math.max(lineW, g.getFontMetrics(UiFont.of(Font.PLAIN, 14)).stringWidth(hint));
			}
			int boxW = lineW + 32;
			g.setColor(new Color(0, 0, 0, 150));
			g.fillRoundRect((getWidth() - boxW) / 2, ty - fm.getAscent() - 8, boxW, boxH, 12, 12);
			g.setColor(new Color(255, 120, 120));
			g.drawString(text, tx, ty);
			if (hint != null) {
				g.setFont(UiFont.of(Font.PLAIN, 14));
				FontMetrics hm = g.getFontMetrics();
				g.setColor(watching ? new Color(255, 230, 140) : new Color(230, 230, 230));
				g.drawString(hint, (getWidth() - hm.stringWidth(hint)) / 2, ty + 24);
			}
		}
		drawLevelUp(g); // 레벨업 선택 창은 맨 위에
		drawResult(g); // 결과 창은 그보다 위에
	}

	// 나 아닌 플레이어 (없으면 null)
	private PlayerInfo partnerOf(GameState s) {
		for (PlayerInfo p : s.players) {
			if (p.id != myId) {
				return p;
			}
		}
		return null;
	}

	// 화면 밖에 있는 플레이어 쪽으로 화면 가장자리에 그 사람 색의 화살표를 그린다
	// 쓰러져 있으면 빨강·흰색으로 깜빡이고 "부활 필요"를 붙여 찾기 쉽게 한다
	private static final int ARROW_MARGIN = 34; // 화면 왼쪽·오른쪽 가장자리에서 화살표 중심까지
	private static final int ARROW_MARGIN_TOP = 64; // 위쪽: 레벨·남은 시간·처치 수 줄 아래
	private static final int ARROW_MARGIN_BOTTOM = 70; // 아래쪽: 내 체력 바 위
	private static final int ARROW_BLINK_MS = 350;

	private void drawEdgeArrow(Graphics2D g, PlayerInfo p, int camX, int camY) {
		int sx = p.x - camX, sy = p.y - camY;
		int half = PLAYER_SIZE / 2;
		if (sx >= -half && sx <= getWidth() + half && sy >= -half && sy <= getHeight() + half) {
			return; // 화면 안에 보이면 화살표 없음
		}
		double cx = getWidth() / 2.0, cy = getHeight() / 2.0;
		double dx = sx - cx, dy = sy - cy;
		// 화면 가운데에서 그 사람 쪽으로 그은 선이 (가장자리 - 여백) 사각형과 만나는 점
		// 위·아래는 HUD(레벨·시간·처치 수, 체력 바)를 가리지 않게 여백을 더 둔다
		double kx = dx > 0 ? (getWidth() - ARROW_MARGIN - cx) / dx
				: dx < 0 ? (ARROW_MARGIN - cx) / dx : Double.MAX_VALUE;
		double ky = dy > 0 ? (getHeight() - ARROW_MARGIN_BOTTOM - cy) / dy
				: dy < 0 ? (ARROW_MARGIN_TOP - cy) / dy : Double.MAX_VALUE;
		double k = Math.min(kx, ky);
		int ax = (int) (cx + dx * k), ay = (int) (cy + dy * k);
		double angle = Math.atan2(dy, dx);

		String code = (p.id > 0 && p.id < colorOf.length) ? colorOf[p.id] : Protocol.CHAR_1;
		Color fill = Codes.colorOf(code);
		boolean blinkOn = (System.currentTimeMillis() / ARROW_BLINK_MS) % 2 == 0;
		if (p.down) {
			fill = blinkOn ? new Color(235, 60, 60) : Color.WHITE;
		}
		Graphics2D g2 = (Graphics2D) g.create();
		g2.translate(ax, ay);
		g2.rotate(angle);
		Polygon tri = new Polygon(new int[] { 18, -10, -4, -10 }, new int[] { 0, -13, 0, 13 }, 4);
		g2.setColor(new Color(0, 0, 0, 110)); // 그림자
		g2.translate(2, 2);
		g2.fillPolygon(tri);
		g2.translate(-2, -2);
		g2.setColor(fill);
		g2.fillPolygon(tri);
		g2.setColor(new Color(40, 30, 40));
		g2.setStroke(new BasicStroke(2));
		g2.drawPolygon(tri);
		g2.dispose();

		// 화살표 옆 글자: 동료는 "P2"(쓰러졌으면 "P2 · 부활 필요"), 관전 중 내 무덤은 "내 무덤"
		String label = p.id == myId ? "내 무덤" : "P" + p.id + (p.down ? " · 부활 필요" : "");
		g.setFont(UiFont.of(Font.BOLD, 12));
		FontMetrics fm = g.getFontMetrics();
		int tw = fm.stringWidth(label), boxW = tw + 10, boxH = fm.getHeight() + 2;
		// 글자 상자를 화살표보다 화면 안쪽에 둔다. 상자가 길어질수록 그 방향으로 더 떨어뜨려
		// 화살표(중심에서 약 20px)와 겹치지 않게 한다
		double ux = -Math.cos(angle), uy = -Math.sin(angle);
		double d = 22 + Math.abs(ux) * boxW / 2.0 + Math.abs(uy) * boxH / 2.0;
		int boxX = (int) (ax + ux * d - boxW / 2.0), boxY = (int) (ay + uy * d - boxH / 2.0);
		boxX = Math.max(4, Math.min(getWidth() - boxW - 4, boxX));
		int lx = boxX + 5, ly = boxY + 2 + fm.getAscent();
		g.setColor(new Color(0, 0, 0, 140));
		g.fillRoundRect(boxX, boxY, boxW, boxH, 8, 8);
		g.setColor(p.down && p.id != myId ? new Color(255, 150, 150) : Color.WHITE);
		g.drawString(label, lx, ly);
	}

	// 소드 베기(W,4)가 처음 보인 시각을 각도별로 기록하고, 사라진 것은 지운다
	private void updateSlashTimes(GameState s) {
		long now = System.currentTimeMillis();
		Set<String> seen = new HashSet<>();
		for (WeaponInfo w : s.weapons) {
			if (w.type == Protocol.WEAPON_SLASH) {
				String key = slashKey(w, s);
				seen.add(key);
				slashStart.putIfAbsent(key, now);
			}
		}
		slashStart.keySet().retainAll(seen);
	}

	// 베기 하나를 구분하는 이름: "벤 플레이어 ID:각도"
	// 베기 W의 x, y는 벤 플레이어 위치이므로 가장 가까운 플레이어가 벤 사람이다
	// 각도만 쓰면 두 명이 같은 방향으로 거의 동시에 벨 때 하나로 묶여, 나중 베기가 처음부터 흐리게 보였다
	private static String slashKey(WeaponInfo w, GameState s) {
		int owner = 0;
		long best = Long.MAX_VALUE;
		for (PlayerInfo p : s.players) {
			long dx = p.x - w.x, dy = p.y - w.y;
			if (dx * dx + dy * dy < best) {
				best = dx * dx + dy * dy;
				owner = p.id;
			}
		}
		return owner + ":" + w.angle;
	}

	// 경험치 보석: 판정 크기(GEM_RADIUS, 지름 10px)대로 그리면 모양이 안 보여서 2배(20×20)로 그린다
	// 줍는 판정은 서버가 정하므로 그림 크기와 무관하다 (docs/game-design.md 6장). 그림이 없으면 하늘색 마름모
	private void drawGem(Graphics2D g, int sx, int sy) {
		int r = Protocol.GEM_RADIUS * GEM_DRAW_SCALE;
		if (offScreen(sx, sy, r)) {
			return;
		}
		BufferedImage img = Assets.gem();
		if (img != null) {
			g.drawImage(img, sx - r, sy - r, r * 2, r * 2, null);
			return;
		}
		int d = r; // 마름모 (꼭짓점까지 r)
		int[] xs = { sx, sx + d, sx, sx - d };
		int[] ys = { sy - d, sy, sy + d, sy };
		g.setColor(new Color(110, 220, 255));
		g.fillPolygon(xs, ys, 4);
		g.setColor(new Color(230, 250, 255));
		g.drawPolygon(xs, ys, 4);
	}

	// 소드 베기: W 항목의 각도(0 = 오른쪽, 90 = 아래, 시계 방향)로 돌려 그리고, 처음 보인 뒤 0.2초 동안 흐려지게 한다
	// 그림(weapon_4.png)은 오른쪽(0°)을 향한 반원이다. 그림이 없으면 반투명 흰 반원
	private void drawSlash(Graphics2D g, WeaponInfo w, int sx, int sy, int r, GameState s) {
		long start = slashStart.getOrDefault(slashKey(w, s), System.currentTimeMillis());
		float alpha = 1f - (System.currentTimeMillis() - start) / (float) SLASH_FADE_MS;
		alpha = Math.max(0.15f, Math.min(1f, alpha));
		Graphics2D g2 = (Graphics2D) g.create();
		g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
		BufferedImage img = Assets.weapon(Protocol.WEAPON_SLASH);
		if (img != null) {
			g2.rotate(Math.toRadians(w.angle), sx, sy); // 화면은 y가 아래로 커서 양수 회전이 시계 방향
			g2.drawImage(img, sx - r, sy - r, r * 2, r * 2, null);
		} else {
			// fillArc의 각도는 반시계 방향이라 부호를 뒤집는다. 벤 방향 좌우 90°
			g2.setColor(new Color(255, 255, 255, 150));
			g2.fillArc(sx - r, sy - r, r * 2, r * 2, -w.angle - 90, 180);
			g2.setColor(new Color(255, 255, 255, 230));
			g2.setStroke(new BasicStroke(3));
			g2.drawArc(sx - r, sy - r, r * 2, r * 2, -w.angle - 90, 180);
		}
		g2.dispose();
	}

	// 파이어·아이스: 플레이어 위치에서 '각도' 방향으로 반지름 '거리'(r), 폭 '폭'(도)인 부채꼴 (docs/game-design.md 9-4)
	// 그림은 가운데가 플레이어 자리이고 오른쪽(0°)으로 퍼지게 그려져 있어서, 각도만큼 돌린다
	// 폭이 그림보다 넓으면 위·아래 절반을 바깥으로 돌려 채운다 (breathLayer)
	private void drawBreath(Graphics2D g, WeaponInfo w, int sx, int sy, int r) {
		boolean flame = w.type == Protocol.WEAPON_FLAME;
		int baseWidth = flame ? FLAME_BASE_WIDTH : FREEZE_BASE_WIDTH;
		int width = (w.width > 0) ? w.width : baseWidth; // 폭 값이 없으면 기본 폭
		BufferedImage img = Assets.weapon(w.type);
		Graphics2D g2 = (Graphics2D) g.create();
		if (img != null) {
			double flicker = 1.0;
			if (flame) { // 불은 크기를 조금씩 바꿔 일렁이게
				flicker = 1.0 + 0.06 * Math.sin(System.currentTimeMillis() * 2 * Math.PI / FLAME_FLICKER_MS);
			}
			BufferedImage layer = breathLayer(img, w.type, r, width, baseWidth);
			g2.translate(sx, sy);
			g2.rotate(Math.toRadians(w.angle)); // 화면 좌표는 y가 아래라 양수 회전이 시계 방향 = 서버 각도와 같다
			g2.scale(flicker, flicker); // 일렁임은 가로세로 같은 비율로만 (모양이 찌그러지지 않게)
			// 반투명은 다 만든 부채꼴에 한 번만 준다 (조각마다 주면 겹친 곳이 더 진해진다)
			g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.85f));
			g2.drawImage(layer, -r, -r, null);
		} else {
			// 그림이 없으면 반투명 부채꼴. fillArc는 반시계 방향이 기준이라 각도의 부호를 뒤집는다
			g2.setColor(flame ? new Color(255, 140, 40, 120) : new Color(150, 220, 255, 120));
			g2.fillArc(sx - r, sy - r, r * 2, r * 2, -w.angle - width / 2, width);
			g2.setColor(flame ? new Color(255, 90, 20, 200) : new Color(120, 200, 255, 200));
			g2.drawArc(sx - r, sy - r, r * 2, r * 2, -w.angle - width / 2, width);
		}
		g2.dispose();
	}

	// 0° 방향 부채꼴 그림 한 장 (불투명하게 만든 뒤 화면에 그릴 때 한 번만 반투명하게)
	// 실제 판정 범위(반지름 r, 폭 width)와 같은 부채꼴로 자르고, 폭이 그림의 기본 폭보다 넓으면
	// 그림의 위쪽·아래쪽 절반을 (폭 - 기본 폭) / 2만큼 바깥으로 더 돌려 그려 넓힌다
	// 같은 종류·거리·폭이면 다시 만들지 않는다
	private final Map<String, BufferedImage> breathLayers = new HashMap<>();

	private BufferedImage breathLayer(BufferedImage img, int type, int r, int width, int baseWidth) {
		String key = type + "," + r + "," + width;
		BufferedImage layer = breathLayers.get(key);
		if (layer != null) {
			return layer;
		}
		layer = new BufferedImage(r * 2, r * 2, BufferedImage.TYPE_INT_ARGB);
		Graphics2D lg = layer.createGraphics();
		lg.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		lg.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		lg.translate(r, r); // 그림 가운데 = 플레이어 자리
		lg.clip(new java.awt.geom.Arc2D.Double(-r, -r, r * 2, r * 2, -width / 2.0, width, java.awt.geom.Arc2D.PIE));
		lg.drawImage(img, -r, -r, r * 2, r * 2, null);
		double extra = (width - baseWidth) / 2.0;
		if (extra > 0) {
			for (int side = -1; side <= 1; side += 2) { // -1: 위쪽 절반, +1: 아래쪽 절반
				Graphics2D g3 = (Graphics2D) lg.create();
				g3.rotate(Math.toRadians(side * extra));
				g3.clip(new Rectangle(-r * 2, side < 0 ? -r * 2 : 0, r * 4, r * 2));
				g3.drawImage(img, -r, -r, r * 2, r * 2, null);
				g3.dispose();
			}
		}
		lg.dispose();
		if (breathLayers.size() > 32) { // 폭·거리 조합은 몇 개뿐이지만 혹시 많아지면 비운다
			breathLayers.clear();
		}
		breathLayers.put(key, layer);
		return layer;
	}

	// 발밑 그림자: 가로 = 지름 × 0.8, 세로 = 지름 × 0.25,
	// 그림 아래쪽 끝에 걸치게 (docs/game-design.md 9-2. 보스는 drawBoss가 따로 그린다)
	private static void drawShadow(Graphics2D g, int sx, int sy, int r) {
		int w = (int) (r * 2 * 0.8), h = Math.max(3, (int) (r * 2 * 0.25));
		g.setColor(new Color(0, 0, 0, 90));
		g.fillOval(sx - w / 2, sy + r - h / 2 - 2, w, h);
	}

	// 화면 밖이면 그리지 않는다 (몬스터가 최대 150마리라 보이는 것만 그림)
	private boolean offScreen(int sx, int sy, int r) {
		return sx + r < 0 || sy + r < 0 || sx - r > getWidth() || sy - r > getHeight();
	}

	// ----- 보스 -----

	// 보스 아래 바닥에 그리는 것. 몬스터보다 먼저 그려서 몬스터·보스가 그 위에 보인다
	private void drawBossGround(Graphics2D g, BossInfo b, int camX, int camY) {
		long now = System.currentTimeMillis();
		int range = Protocol.BOSS_SHOCK_RANGE;
		Graphics2D g2 = (Graphics2D) g.create();
		// 점프 중: 떨어질 곳에 충격파 범위를 미리 표시한다 (서버가 도착점을 보내 줄 때만)
		if (b.state == Protocol.BOSS_STATE_JUMP && b.hasTarget) {
			int tx = b.targetX - camX, ty = b.targetY - camY;
			float pulse = (float) (0.5 + 0.5 * Math.sin(now / 90.0));
			g2.setColor(new Color(255, 60, 40, (int) (40 + 40 * pulse)));
			g2.fillOval(tx - range, ty - range, range * 2, range * 2);
			g2.setColor(new Color(255, 60, 40, 200));
			g2.setStroke(new BasicStroke(3, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1, new float[] { 12, 8 },
					now / 40 % 20));
			g2.drawOval(tx - range, ty - range, range * 2, range * 2);
		}
		// 막 착지: 보스 둘레에서 충격파 범위까지 원이 퍼지며 흐려진다 (범위 = 서버 판정과 같은 BOSS_SHOCK_RANGE)
		if (b.type >= 1 && b.type < bossLandStart.length) {
			long t = now - bossLandStart[b.type];
			if (bossLandStart[b.type] > 0 && t < BOSS_SHOCK_MS) {
				int r0 = Protocol.bossRadius(b.type);
				float k = t / (float) BOSS_SHOCK_MS;
				int rr = (int) (r0 + (range - r0) * Math.min(1f, k * 1.6f)); // 앞부분에서 빠르게 퍼진다
				int sx = b.x - camX, sy = b.y - camY;
				g2.setColor(new Color(255, 230, 160, (int) (110 * (1 - k))));
				g2.fillOval(sx - rr, sy - rr, rr * 2, rr * 2);
				g2.setColor(new Color(255, 170, 60, (int) (230 * (1 - k))));
				g2.setStroke(new BasicStroke(5));
				g2.drawOval(sx - rr, sy - rr, rr * 2, rr * 2);
			}
		}
		g2.dispose();
	}

	private void drawBoss(Graphics2D g, BossInfo b, int camX, int camY, GameState s) {
		int r = Protocol.bossRadius(b.type); // 그림 원본 크기가 아니라 서버 판정 크기로 그린다
		int sx = b.x - camX;
		int sy = b.y - camY;
		long now = System.currentTimeMillis();
		int lift = 0; // 점프 중이면 그림만 띄우고 그림자는 바닥(B의 x, y)에 둔다 (docs/game-design.md 9-2)
		if (b.state == Protocol.BOSS_STATE_JUMP && b.type >= 1 && b.type < bossJumpStart.length) {
			double k = Math.min(1.0, (now - bossJumpStart[b.type]) / (double) BOSS_JUMP_MS);
			lift = (int) (Math.sin(Math.PI * k) * BOSS_JUMP_HEIGHT);
		}
		if (offScreen(sx, sy - lift, r + 20)) {
			return;
		}
		// 그림자: 가로 = 지름 × 0.8, 세로 = 지름 × 0.25, 그림 아래쪽 끝 (뛰어오를수록 작아진다)
		double shrink = 1.0 - 0.4 * lift / (double) BOSS_JUMP_HEIGHT;
		int shW = (int) (r * 2 * 0.8 * shrink), shH = (int) (r * 2 * 0.25 * shrink);
		g.setColor(new Color(0, 0, 0, 90));
		g.fillOval(sx - shW / 2, sy + r - shH / 2 - 2, shW, shH);

		boolean flash = b.type >= 1 && b.type < bossHitTime.length && now - bossHitTime[b.type] < BOSS_FLASH_MS;
		int dy = sy - lift;
		if (b.state == Protocol.BOSS_STATE_DASH) { // 대시 중: 붉은 기운
			g.setColor(new Color(255, 60, 60, 90));
			g.fillOval(sx - r - 8, dy - r - 8, (r + 8) * 2, (r + 8) * 2);
		}
		BufferedImage[] walk = Assets.bossWalk(b.type);
		if (walk != null) {
			// 점프하는 동안은 걷기 1번 그림으로 멈춰 둔다 (docs/game-design.md 9-1)
			BufferedImage img = (b.state == Protocol.BOSS_STATE_JUMP) ? walk[0]
					: walk[(int) ((now / BOSS_FRAME_MS) % walk.length)];
			if (flash) {
				img = Assets.white(img);
			}
			if (facesLeft(b.x, b.y, s)) {
				g.drawImage(img, sx + r, dy - r, -r * 2, r * 2, null);
			} else {
				g.drawImage(img, sx - r, dy - r, r * 2, r * 2, null);
			}
		} else {
			Color c = BOSS_COLORS[(b.type == Protocol.BOSS_JUMPER) ? 1 : 0];
			g.setColor(flash ? Color.WHITE : c);
			g.fillOval(sx - r, dy - r, r * 2, r * 2);
			g.setColor(c.darker().darker());
			g.setStroke(new BasicStroke(3));
			g.drawOval(sx - r, dy - r, r * 2, r * 2);
			g.setStroke(new BasicStroke(1));
			// 바라보는 쪽에 눈 두 개 (방향을 알 수 있게)
			int ex = facesLeft(b.x, b.y, s) ? -r / 3 : r / 3;
			g.setColor(new Color(255, 230, 90));
			g.fillOval(sx + ex - r / 4 - 3, dy - r / 4, r / 5, r / 3);
			g.fillOval(sx + ex + r / 4 - 3, dy - r / 4, r / 5, r / 3);
		}
		// 머리 위 체력 바
		int bw = r * 2 + 16;
		drawBar(g, sx - bw / 2, dy - r - 12, bw, 6, b.hp, b.maxHp, new Color(190, 60, 220));
	}

	// 화면 위쪽 가운데 큰 체력 바 (보스가 화면 밖에 있어도 남은 체력을 알 수 있게)
	private void drawBossBars(Graphics2D g, GameState s) {
		int w = Math.min(420, getWidth() - 160);
		int y = 52;
		for (BossInfo b : s.bosses) {
			int x = (getWidth() - w) / 2;
			g.setFont(UiFont.of(Font.BOLD, 13));
			FontMetrics fm = g.getFontMetrics();
			String name = Codes.bossName(b.type);
			g.setColor(new Color(0, 0, 0, 140));
			g.fillRoundRect(x - 6, y - 2, w + 12, 30, 10, 10);
			g.setColor(Color.WHITE);
			g.drawString(name, x + (w - fm.stringWidth(name)) / 2, y + 12);
			drawBar(g, x, y + 16, w, 8, b.hp, b.maxHp, new Color(190, 60, 220));
			y += 36;
		}
	}

	// index: STATE 안에서 몇 번째 몬스터인지 (걷기 프레임을 몬스터마다 조금씩 어긋나게 돌리는 데 쓴다)
	private void drawMonster(Graphics2D g, MonsterInfo m, int index, int camX, int camY, GameState s) {
		int r = Protocol.monsterRadius(m.type); // 그림 원본 크기가 아니라 서버 판정 크기로 그린다
		int sx = m.x - camX;
		int sy = m.y - camY;
		if (offScreen(sx, sy, r)) {
			return;
		}
		drawShadow(g, sx, sy, r); // 발밑 그림자 (docs/game-design.md 9-2)
		if (m.type == Protocol.MONSTER_FAST) {
			sy -= FLY_LIFT; // 날아다니는 브론토 버트는 그림만 띄워서 떠 있는 느낌을 낸다
		}
		BufferedImage img = monsterImage(m, index);
		if (img != null) {
			// M 항목에는 방향이 없어서,
			// 가장 가까운 살아 있는 플레이어 쪽을 보게 한다 (서버 추적 규칙과 같음, docs/game-design.md 2-3)
			// 방금 맞았으면 하얀 실루엣이 먼저 (화상 피해 때도 깜빡인다),
			// 아니면 얼음 → 화상 순서로 덧칠 (docs/game-design.md 9-4)
			if (m.hit) {
				img = Assets.white(img); // 피격 값은 3틱 동안 1
			} else if (m.frozen) {
				img = Assets.frozen(img);
			} else if (m.burned) {
				img = Assets.burned(img);
			}
			if (facesLeft(m, s)) {
				g.drawImage(img, sx + r, sy - r, -r * 2, r * 2, null);
			} else {
				g.drawImage(img, sx - r, sy - r, r * 2, r * 2, null);
			}
			return;
		}
		Color c = (m.type >= 1 && m.type <= MONSTER_COLORS.length) ? MONSTER_COLORS[m.type - 1] : MONSTER_COLORS[0];
		if (m.hit) {
			c = Color.WHITE; // 그림이 없으면 흰 도형으로 깜빡임
		} else if (m.frozen) {
			c = new Color(150, 220, 255);
		} else if (m.burned) {
			c = new Color(255, 130, 40);
		}
		g.setColor(c);
		g.fillOval(sx - r, sy - r, r * 2, r * 2);
		g.setColor(c.darker());
		g.drawOval(sx - r, sy - r, r * 2, r * 2);
	}

	// 이 몬스터에서 가장 가까운 살아 있는 플레이어가 왼쪽에 있으면 true (그림은 오른쪽을 봄)
	private static boolean facesLeft(MonsterInfo m, GameState s) {
		return facesLeft(m.x, m.y, s);
	}

	// (x, y)에서 가장 가까운 살아 있는 플레이어가 왼쪽에 있으면 true (보스도 같이 쓴다)
	private static boolean facesLeft(int x, int y, GameState s) {
		PlayerInfo near = null;
		long best = Long.MAX_VALUE;
		for (PlayerInfo p : s.players) {
			if (p.down) {
				continue;
			}
			long dx = p.x - x, dy = p.y - y;
			if (dx * dx + dy * dy < best) {
				best = dx * dx + dy * dy;
				near = p;
			}
		}
		return near != null && near.x < x;
	}

	private static boolean isBreath(WeaponInfo w) { // 파이어·아이스 부채꼴
		return w.type == Protocol.WEAPON_FLAME || w.type == Protocol.WEAPON_FREEZE;
	}

	private void drawWeapon(Graphics2D g, WeaponInfo w, int camX, int camY, GameState s) {
		int r = w.radius; // 업그레이드로 바뀔 수 있어서 상수가 아니라 STATE의 값으로 그린다
		int sx = w.x - camX;
		int sy = w.y - camY;
		if (offScreen(sx, sy, r)) {
			return;
		}
		if (w.type == Protocol.WEAPON_AREA) { // 스파크: 그림 없이 노란 반투명 원
			g.setColor(new Color(255, 230, 80, 55));
			g.fillOval(sx - r, sy - r, r * 2, r * 2);
			g.setColor(new Color(255, 230, 80, 150));
			g.drawOval(sx - r, sy - r, r * 2, r * 2);
			return;
		}
		if (w.type == Protocol.WEAPON_SLASH) {
			drawSlash(g, w, sx, sy, r, s);
			return;
		}
		if (w.type == Protocol.WEAPON_FLAME || w.type == Protocol.WEAPON_FREEZE) {
			drawBreath(g, w, sx, sy, r);
			return;
		}
		BufferedImage img = Assets.weapon(w.type);
		if (w.type == Protocol.WEAPON_BOOMERANG) { // 커터: 날아가는 동안 빙글빙글 돈다 (한 바퀴 0.3초)
			double spin = (System.currentTimeMillis() % CUTTER_SPIN_MS) * 2 * Math.PI / CUTTER_SPIN_MS;
			Graphics2D g2 = (Graphics2D) g.create();
			g2.rotate(spin, sx, sy);
			if (img != null) {
				g2.drawImage(img, sx - r, sy - r, r * 2, r * 2, null);
			} else { // 그림이 없으면 십자 모양 칼날 (돌아가는 게 보이게)
				g2.setColor(new Color(200, 220, 235));
				g2.fillRoundRect(sx - r, sy - r / 3, r * 2, r * 2 / 3, 6, 6);
				g2.fillRoundRect(sx - r / 3, sy - r, r * 2 / 3, r * 2, 6, 6);
				g2.setColor(new Color(120, 140, 160));
				g2.drawRoundRect(sx - r, sy - r / 3, r * 2, r * 2 / 3, 6, 6);
			}
			g2.dispose();
			return;
		}
		if (img != null) { // 별 탄환: 판정 크기(지름 12px)대로 그리면 작아 보여서 1.5배로 그린다 (판정은 서버가 정함)
			int d = (int) Math.round(r * 2 * SHOT_DRAW_SCALE);
			g.drawImage(img, sx - d / 2, sy - d / 2, d, d, null);
			return;
		}
		g.setColor(w.type == Protocol.WEAPON_BOOMERANG ? new Color(200, 220, 235) : new Color(255, 245, 160));
		g.fillOval(sx - r, sy - r, r * 2, r * 2);
	}

	// 맵 바닥과 경계
	// 밤이 된 정도 0~1: 경과 5:00까지 0, 5:30부터 1. 남은 시간(T 항목)으로 정해서 프로토콜을 바꿀 필요가 없다
	private float nightLevel(GameState s) {
		int elapsed = timeLimit - s.remainSec;
		return Math.max(0f, Math.min(1f, (elapsed - NIGHT_START_SEC) / (float) NIGHT_FADE_SEC));
	}

	// night: 밤 바닥을 낮 바닥 위에 얼마나 진하게 겹칠지 (0이면 낮만, 1이면 밤만)
	private void drawMap(Graphics2D g, int camX, int camY, float night) {
		BufferedImage tile = Assets.background();
		BufferedImage nightTile = Assets.backgroundNight();
		if (night >= 1f && nightTile != null) {
			tile = nightTile; // 완전히 밤이면 밤 바닥만 그린다
			night = 0f;
		}
		int step = (tile != null) ? BG_TILE : TILE;
		// 화면에 보이는 타일 범위만 그린다
		int startX = Math.max(0, (camX / step) * step);
		int startY = Math.max(0, (camY / step) * step);
		int endX = Math.min(mapW, camX + getWidth());
		int endY = Math.min(mapH, camY + getHeight());
		Shape oldClip = g.getClip();
		// 마지막 칸(256px)이 맵 끝을 넘는 부분은 잘라서, 경계선 밖에는 바닥을 그리지 않는다
		g.clipRect(-camX, -camY, mapW, mapH);
		for (int x = startX; x < endX; x += step) {
			for (int y = startY; y < endY; y += step) {
				int sx = x - camX;
				int sy = y - camY;
				if (tile != null) {
					g.drawImage(tile, sx, sy, step, step, null);
					if (night > 0f && nightTile != null) { // 바뀌는 30초 동안은 밤 바닥을 점점 진하게 겹친다
						Composite old = g.getComposite();
						g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, night));
						g.drawImage(nightTile, sx, sy, step, step, null);
						g.setComposite(old);
					}
				} else {
					// 그림이 없으면 체크무늬로 대신 그린다 (움직이는 게 잘 보이게)
					boolean dark = ((x / TILE) + (y / TILE)) % 2 == 0;
					g.setColor(dark ? new Color(52, 82, 58) : new Color(58, 90, 64));
					g.fillRect(sx, sy, TILE, TILE);
				}
			}
		}
		g.setClip(oldClip);
		// 맵 경계선
		g.setColor(new Color(200, 60, 60));
		g.setStroke(new BasicStroke(3));
		g.drawRect(-camX, -camY, mapW, mapH);
		g.setStroke(new BasicStroke(1));
	}

	private void drawPlayer(Graphics2D g, PlayerInfo p, int camX, int camY, boolean isMe) {
		int sx = p.x - camX; // 화면 좌표 (캐릭터 중심)
		int sy = p.y - camY;
		int half = PLAYER_SIZE / 2;

		String code = (p.id > 0 && p.id < colorOf.length) ? colorOf[p.id] : Protocol.CHAR_1; // 로비에서 고른 색
		if (p.down) { // 쓰러진 동안은 무덤 그림 (그림이 없으면 회색 도형)
			BufferedImage grave = Assets.grave();
			if (grave != null) {
				g.drawImage(grave, sx - half, sy - half, PLAYER_SIZE, PLAYER_SIZE, null);
			} else {
				g.setColor(new Color(150, 150, 155));
				g.fillRoundRect(sx - 11, sy - 14, 22, 28, 18, 18);
				g.setColor(new Color(90, 90, 95));
				g.fillRect(sx - 1, sy - 8, 3, 13); // 십자 모양
				g.fillRect(sx - 5, sy - 4, 11, 3);
			}
		}
		if (!p.down) {
			drawShadow(g, sx, sy, half); // 발밑 그림자 (무덤에는 그리지 않는다)
		}
		// 맞은 뒤 0.5초 동안 하얀 실루엣과 번갈아 (docs/game-design.md 9-3)
		boolean white = !p.down && flashWhite(p.id);
		BufferedImage img = p.down ? null : playerImage(p, code);
		if (img != null && white) {
			img = Assets.white(img);
		}
		if (p.down) {
			// 무덤은 위에서 그렸다
		} else if (img != null) {
			if (p.faceLeft) { // 그림은 오른쪽을 보므로 왼쪽일 때 좌우 반전
				g.drawImage(img, sx + half, sy - half, -PLAYER_SIZE, PLAYER_SIZE, null);
			} else {
				g.drawImage(img, sx - half, sy - half, PLAYER_SIZE, PLAYER_SIZE, null);
			}
		} else {
			g.setColor(white ? Color.WHITE : Codes.colorOf(code)); // 그림이 없으면 흰 도형으로 깜빡임
			g.fillOval(sx - half, sy - half, PLAYER_SIZE, PLAYER_SIZE);
			g.setColor(new Color(255, 255, 255, 120)); // 검정 커비도 바닥과 구분되게 테두리
			g.drawOval(sx - half, sy - half, PLAYER_SIZE, PLAYER_SIZE);
			// 보는 방향 표시 (눈)
			int eyeX = p.faceLeft ? sx - 8 : sx + 4;
			g.setColor(Color.WHITE);
			g.fillOval(eyeX, sy - 6, 5, 7);
		}
		if (isMe) { // 내 캐릭터 표시
			g.setColor(Color.WHITE);
			g.setStroke(new BasicStroke(2));
			g.drawOval(sx - half - 3, sy - half - 3, PLAYER_SIZE + 6, PLAYER_SIZE + 6);
			g.setStroke(new BasicStroke(1));
		}

		if (p.down) {
			drawReviveRing(g, p, sx, sy, half); // 이름표와 바는 drawLabels에서 (겹치지 않게 자리를 정한 뒤)
		}
	}

	// ----- 머리 위 이름표 -----
	// 부활시키려고 붙어 서면 두 사람의 이름·바·부활 원호가 겹쳐 보였다
	// 그래서 쓰러진 사람의 이름표는 무덤 아래에 두고, 그래도 두 이름표가 겹치면 상대 것을 한 줄 더 밀어 낸다
	private static final int LABEL_W = 70, LABEL_H = 22; // 이름 + 바 한 덩어리 크기 (겹침 판단용)

	private void drawLabels(Graphics2D g, GameState s, int camX, int camY) {
		int half = PLAYER_SIZE / 2;
		List<PlayerInfo> order = new ArrayList<>();
		PlayerInfo me = s.findPlayer(myId);
		if (me != null) {
			order.add(me); // 내 이름표 자리를 먼저 정하고, 상대가 비켜 간다
		}
		for (PlayerInfo p : s.players) {
			if (p.id != myId) {
				order.add(p);
			}
		}
		List<Rectangle> placed = new ArrayList<>();
		for (PlayerInfo p : s.players) { // 캐릭터 몸통 위에도 이름표를 올리지 않는다
			placed.add(new Rectangle(p.x - camX - half, p.y - camY - half, PLAYER_SIZE, PLAYER_SIZE));
		}
		for (PlayerInfo p : order) {
			int sx = p.x - camX, sy = p.y - camY;
			// 이름 글자의 바닥선 y: 살아 있으면 머리 위, 쓰러졌으면 무덤 아래(부활 원호 바깥)
			int nameY = p.down ? sy + half + 20 : sy - half - 12;
			int step = p.down ? LABEL_H : -LABEL_H; // 겹치면 밀어 낼 방향 (쓰러진 사람은 아래로, 아니면 위로)
			Rectangle r = new Rectangle(sx - LABEL_W / 2, nameY - 12, LABEL_W, LABEL_H);
			for (int tries = 0; tries < 4 && overlapsAny(r, placed); tries++) {
				nameY += step;
				r.y += step;
			}
			placed.add(r);
			drawLabel(g, p, sx, nameY, p.id == myId);
		}
	}

	private static boolean overlapsAny(Rectangle r, List<Rectangle> list) {
		for (Rectangle o : list) {
			if (o.intersects(r)) {
				return true;
			}
		}
		return false;
	}

	// 이름(바닥선 nameY)과 그 바로 아래 바: 살아 있으면 체력, 쓰러졌으면 부활 진행도
	private void drawLabel(Graphics2D g, PlayerInfo p, int sx, int nameY, boolean isMe) {
		String name = isMe ? "나 (P" + p.id + ")" : "P" + p.id;
		if (p.down) {
			name += p.revive > 0 ? " - 부활 중" : " - 쓰러짐";
		}
		g.setFont(UiFont.of(Font.BOLD, 12));
		FontMetrics fm = g.getFontMetrics();
		g.setColor(new Color(0, 0, 0, 120)); // 바닥이 밝아도 읽히게 그림자
		g.drawString(name, sx - fm.stringWidth(name) / 2 + 1, nameY + 1);
		g.setColor(Color.WHITE);
		g.drawString(name, sx - fm.stringWidth(name) / 2, nameY);
		if (p.down) {
			drawBar(g, sx - 20, nameY + 3, 40, 5, p.revive, 100, p.revive > 0 ? new Color(120, 230, 120) : Color.GRAY);
		} else {
			drawBar(g, sx - 20, nameY + 3, 40, 5, p.hp, p.maxHp, new Color(230, 70, 70));
		}
	}

	// 부활 게이지: 쓰러진 플레이어의 부활 진행도(P의 마지막 값, 0~100)가 0보다 크면 무덤 위에 그린다
	// (docs/protocol.md 3장). 진행도는 서버가 계산하고 화면은 받은 값만 그린다
	private void drawReviveRing(Graphics2D g, PlayerInfo p, int sx, int sy, int half) {
		if (p.revive <= 0) {
			return;
		}
		Color c = new Color(120, 230, 120);
		// 무덤 둘레에 진행도만큼 원호 (12시 방향부터 시계 방향)
		int r = half + 6;
		Graphics2D g2 = (Graphics2D) g.create();
		g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g2.setStroke(new BasicStroke(3));
		g2.setColor(new Color(0, 0, 0, 120));
		g2.drawOval(sx - r, sy - r, r * 2, r * 2);
		g2.setColor(c);
		g2.drawArc(sx - r, sy - r, r * 2, r * 2, 90, -360 * Math.min(p.revive, 100) / 100);
		g2.dispose();
	}

	// 화면 위 HUD: 경험치 바, 레벨, 남은 시간, 내 체력
	private void drawHud(Graphics2D g, GameState s, PlayerInfo me) {
		int w = getWidth();
		drawBar(g, 0, 0, w, 10, s.exp, s.expNeed, new Color(80, 170, 255));

		g.setFont(UiFont.of(Font.BOLD, 16));
		g.setColor(Color.WHITE);
		g.drawString("Lv " + s.level, 12, 32);

		String time = String.format("%02d:%02d", s.remainSec / 60, s.remainSec % 60);
		g.setFont(UiFont.of(Font.BOLD, 22));
		FontMetrics fm = g.getFontMetrics();
		g.drawString(time, (w - fm.stringWidth(time)) / 2, 38);

		g.setFont(UiFont.of(Font.PLAIN, 14));
		fm = g.getFontMetrics();
		String killText = "처치 " + s.kills;
		g.drawString(killText, w - fm.stringWidth(killText) - 12, 32);

		if (me != null) {
			g.drawString("HP " + me.hp + " / " + me.maxHp, 12, getHeight() - 30);
			drawBar(g, 12, getHeight() - 24, 200, 12, me.hp, me.maxHp, new Color(230, 70, 70));
		}
	}

	private void drawBar(Graphics2D g, int x, int y, int w, int h, int value, int max, Color fill) {
		g.setColor(new Color(0, 0, 0, 160));
		g.fillRect(x, y, w, h);
		if (max > 0) {
			int fw = (int) ((long) w * Math.max(0, Math.min(value, max)) / max);
			g.setColor(fill);
			g.fillRect(x, y, fw, h);
		}
		g.setColor(new Color(255, 255, 255, 120));
		g.drawRect(x, y, w - 1, h - 1);
	}

	private void drawCenterText(Graphics2D g, String text, Color color) {
		g.setFont(UiFont.of(Font.BOLD, 20));
		FontMetrics fm = g.getFontMetrics();
		g.setColor(color);
		g.drawString(text, (getWidth() - fm.stringWidth(text)) / 2, getHeight() / 2);
	}
}
