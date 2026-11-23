// GamePanel.java (게임 화면: STATE 그리기, 키 입력 전송, 카메라)

package client;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;

import javax.swing.JPanel;
import javax.swing.Timer;

import client.GameState.MonsterInfo;
import client.GameState.PlayerInfo;
import client.GameState.WeaponInfo;
import client.net.ServerConnection;
import common.Protocol;

public class GamePanel extends JPanel {

	// 화면에 그리는 크기. 서버 충돌 판정과 같은 common 상수를 써서 화면과 판정이 맞게 한다
	private static final int PLAYER_SIZE = Protocol.PLAYER_RADIUS * 2;
	private static final int HIT_FLASH_MS = 250; // 피격 효과 표시 시간
	private static final int GEM_DRAW_SCALE = 2; // 보석 그림은 판정 크기의 2배로 그린다
	private static final int TILE = 64; // 바닥 격자/타일 크기

	// 몬스터 그림이 없을 때 쓰는 색 (기본, 빠름, 튼튼함)
	// (기본, 빠름, 튼튼함, 돌진)
	private static final Color[] MONSTER_COLORS = { new Color(240, 160, 90), new Color(240, 210, 70), new Color(150, 40, 40),
			new Color(120, 130, 150) };

	private ServerConnection conn;
	private int myId; // JOIN_OK로 받은 내 ID (카메라 기준)
	private int mapW, mapH; // START로 받은 맵 크기

	private volatile GameState state = null; // 가장 최근에 받은 STATE (수신 스레드가 통째로 바꿔 끼운다)
	// 플레이어 ID별 마지막으로 체력이 줄어든 시각 (피격 효과용). 인덱스 = ID (1, 2)
	private final long[] hitTime = new long[3];
	// 플레이어 ID별 색(캐릭터 코드). 인덱스 = ID (1, 2)
	private final String[] colorOf = { null, Protocol.CHAR_1, Protocol.CHAR_2 };

	// 지금 눌린 방향키
	private boolean up, down, left, right;
	private int lastDx = 0, lastDy = 0; // 마지막으로 보낸 INPUT

	private final Timer repaintTimer = new Timer(16, e -> repaint()); // 약 60fps로 다시 그리기

	// 레벨업 선택 창 (화면 스레드에서만 읽고 쓴다)
	private String[] choices = null; // LEVELUP으로 받은 후보 3개. null이면 창이 닫혀 있음
	private int levelUpLevel = 0; // 새 레벨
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
				sendInputIfChanged();
			}
		});
	}

	// START를 받았을 때 GameClient가 부른다
	// lobby: 시작 직전 마지막으로 받은 LOBBY. 플레이어 색은 이것으로 정한다 (게임 중에는 바뀌지 않음)
	public void startGame(ServerConnection conn, int myId, int mapW, int mapH, LobbyState lobby) {
		this.conn = conn;
		this.myId = myId;
		this.mapW = mapW;
		this.mapH = mapH;
		for (int id = 1; id < colorOf.length; id++) {
			LobbyState.Entry e = lobby.find(id);
			colorOf[id] = (e != null) ? e.color : (id == 2 ? Protocol.CHAR_2 : Protocol.CHAR_1);
		}
		state = null;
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
	}

	// ----- 레벨업 선택 창 -----

	// LEVELUP을 받았을 때 (화면 스레드에서 부른다). data 예: "4,W_BOOMERANG,U_SPEED,U_MAXHP"
	// 서버는 게임을 멈추고 STATE를 보내지 않으므로, 마지막 화면 위에 창을 띄운다 (쓰러져 있어도 띄운다)
	public void showLevelUp(int level, String[] candidates) {
		levelUpLevel = level;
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
	private void choose(int n) {
		if (choices == null || chosen != 0 || n < 1 || n > choices.length) {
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

	// (x, y)에 있는 카드 번호 1~3 (없거나 창이 닫혀 있으면 0)
	private int cardAt(int x, int y) {
		if (choices == null || chosen != 0) {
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

		g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 34));
		String title = "레벨 업!  Lv " + levelUpLevel;
		FontMetrics fm = g.getFontMetrics();
		int ty = cardRect(0).y - 50;
		g.setColor(new Color(60, 30, 80));
		g.drawString(title, (getWidth() - fm.stringWidth(title)) / 2 + 2, ty + 2);
		g.setColor(new Color(255, 220, 100));
		g.drawString(title, (getWidth() - fm.stringWidth(title)) / 2, ty);
		g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 15));
		fm = g.getFontMetrics();
		String sub = chosen == 0 ? "업그레이드를 하나 고르세요 (클릭 또는 1·2·3 키)" : "동료 선택 대기 중...";
		g.setColor(Color.WHITE);
		g.drawString(sub, (getWidth() - fm.stringWidth(sub)) / 2, ty + 28);

		for (int i = 0; i < c.length; i++) {
			drawCard(g, i, c[i]);
		}
	}

	private void drawCard(Graphics2D g, int i, String code) {
		Rectangle r = cardRect(i);
		boolean picked = chosen == i + 1;
		boolean dim = chosen != 0 && !picked; // 고른 뒤 나머지 카드는 흐리게
		boolean hot = chosen == 0 && hover == i + 1;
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
		g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 15));
		FontMetrics fm = g.getFontMetrics();
		String tag = (i + 1) + ".  " + (weapon ? "무기" : "강화");
		g.setColor(Color.WHITE);
		g.drawString(tag, r.x + 20, top + 23);

		g.setColor(new Color(70, 50, 60));
		g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 24));
		fm = g.getFontMetrics();
		String name = Codes.upgradeName(code);
		g.drawString(name, r.x + (r.width - fm.stringWidth(name)) / 2, top + 100);

		// 설명은 카드 폭에 맞춰 줄을 나눈다
		g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
		fm = g.getFontMetrics();
		int y = top + 140;
		for (String line : wrap(Codes.upgradeDesc(code), fm, r.width - 44)) {
			g.drawString(line, r.x + (r.width - fm.stringWidth(line)) / 2, y);
			y += fm.getHeight() + 2;
		}
		if (picked) {
			g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 16));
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
	private static java.util.List<String> wrap(String text, FontMetrics fm, int width) {
		java.util.List<String> lines = new java.util.ArrayList<>();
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
			}
		}
		state = s;
	}

	// 이 플레이어가 방금 맞았는지 (피격 효과를 그릴지)
	private boolean isHit(int id) {
		return id > 0 && id < hitTime.length && System.currentTimeMillis() - hitTime[id] < HIT_FLASH_MS;
	}

	private void setKey(int code, boolean pressed) {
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

		GameState s = state; // 그리는 동안 바뀌지 않게 한 번만 읽는다
		if (s == null) {
			drawCenterText(g, "게임 시작 대기 중...", Color.LIGHT_GRAY);
			return;
		}

		// 카메라: 내 캐릭터를 화면 가운데에 둔다
		PlayerInfo me = s.findPlayer(myId);
		int camX = (me != null ? me.x : mapW / 2) - getWidth() / 2;
		int camY = (me != null ? me.y : mapH / 2) - getHeight() / 2;

		drawMap(g, camX, camY);

		// 그리는 순서: 바닥 → 범위 공격 → 몬스터 → 플레이어 → 투사체 (나중에 그린 것이 위에 보인다)
		for (WeaponInfo w : s.weapons) {
			if (w.type == Protocol.WEAPON_AREA) {
				drawWeapon(g, w, camX, camY);
			}
		}
		for (int[] gem : s.gems) {
			drawGem(g, gem[0] - camX, gem[1] - camY);
		}
		for (MonsterInfo m : s.monsters) {
			drawMonster(g, m, camX, camY);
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
		for (WeaponInfo w : s.weapons) {
			if (w.type != Protocol.WEAPON_AREA) {
				drawWeapon(g, w, camX, camY);
			}
		}

		// 내가 맞았으면 화면 테두리를 잠깐 빨갛게
		if (me != null && isHit(me.id)) {
			g.setColor(new Color(255, 0, 0, 90));
			g.setStroke(new BasicStroke(24));
			g.drawRect(0, 0, getWidth(), getHeight());
			g.setStroke(new BasicStroke(1));
		}
		drawHud(g, s, me);
		if (me != null && me.down) { // 화면 가운데는 내 캐릭터 자리라 조금 위에 쓴다
			g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 22));
			FontMetrics fm = g.getFontMetrics();
			String text = "쓰러졌습니다";
			int tx = (getWidth() - fm.stringWidth(text)) / 2;
			int ty = getHeight() / 3;
			g.setColor(new Color(0, 0, 0, 150));
			g.fillRoundRect(tx - 16, ty - fm.getAscent() - 8, fm.stringWidth(text) + 32, fm.getHeight() + 12, 12, 12);
			g.setColor(new Color(255, 120, 120));
			g.drawString(text, tx, ty);
		}
		drawLevelUp(g); // 레벨업 선택 창은 맨 위에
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

	// 화면 밖이면 그리지 않는다 (몬스터가 최대 150마리라 보이는 것만 그림)
	private boolean offScreen(int sx, int sy, int r) {
		return sx + r < 0 || sy + r < 0 || sx - r > getWidth() || sy - r > getHeight();
	}

	private void drawMonster(Graphics2D g, MonsterInfo m, int camX, int camY) {
		int r = Protocol.monsterRadius(m.type); // 그림 원본 크기가 아니라 서버 판정 크기로 그린다
		int sx = m.x - camX;
		int sy = m.y - camY;
		if (offScreen(sx, sy, r)) {
			return;
		}
		BufferedImage img = Assets.monster(m.type);
		if (img != null) {
			g.drawImage(img, sx - r, sy - r, r * 2, r * 2, null);
			return;
		}
		Color c = (m.type >= 1 && m.type <= MONSTER_COLORS.length) ? MONSTER_COLORS[m.type - 1] : MONSTER_COLORS[0];
		g.setColor(c);
		g.fillOval(sx - r, sy - r, r * 2, r * 2);
		g.setColor(c.darker());
		g.drawOval(sx - r, sy - r, r * 2, r * 2);
	}

	private void drawWeapon(Graphics2D g, WeaponInfo w, int camX, int camY) {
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
		if (w.type == Protocol.WEAPON_SLASH && Assets.weapon(w.type) == null) {
			// 소드: 그림이 없으면 각도 쪽을 향한 반투명 흰 반원 (화면 y가 아래로 커서 각도 부호를 뒤집는다)
			// TODO: 12주차 P1 - 그림을 각도만큼 돌려 그리고 0.2초 동안 점점 투명하게
			g.setColor(new Color(255, 255, 255, 110));
			g.fillArc(sx - r, sy - r, r * 2, r * 2, -w.angle - 90, 180);
			return;
		}
		BufferedImage img = Assets.weapon(w.type);
		if (img != null) {
			g.drawImage(img, sx - r, sy - r, r * 2, r * 2, null); // TODO: 커터 회전(P2), 소드 각도(P1)
			return;
		}
		g.setColor(w.type == Protocol.WEAPON_BOOMERANG ? new Color(200, 220, 235) : new Color(255, 245, 160));
		g.fillOval(sx - r, sy - r, r * 2, r * 2);
	}

	// 맵 바닥과 경계
	private void drawMap(Graphics2D g, int camX, int camY) {
		BufferedImage tile = Assets.background();
		// 화면에 보이는 타일 범위만 그린다
		int startX = Math.max(0, (camX / TILE) * TILE);
		int startY = Math.max(0, (camY / TILE) * TILE);
		int endX = Math.min(mapW, camX + getWidth());
		int endY = Math.min(mapH, camY + getHeight());
		for (int x = startX; x < endX; x += TILE) {
			for (int y = startY; y < endY; y += TILE) {
				int sx = x - camX;
				int sy = y - camY;
				if (tile != null) {
					g.drawImage(tile, sx, sy, TILE, TILE, null);
				} else {
					// 그림이 없으면 체크무늬로 대신 그린다 (움직이는 게 잘 보이게)
					boolean dark = ((x / TILE) + (y / TILE)) % 2 == 0;
					g.setColor(dark ? new Color(52, 82, 58) : new Color(58, 90, 64));
					g.fillRect(sx, sy, TILE, TILE);
				}
			}
		}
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
		BufferedImage img = p.down ? null : Assets.player(code);
		if (p.down) {
			// 무덤은 위에서 그렸다
		} else if (img != null) {
			if (p.faceLeft) { // 그림은 오른쪽을 보므로 왼쪽일 때 좌우 반전
				g.drawImage(img, sx + half, sy - half, -PLAYER_SIZE, PLAYER_SIZE, null);
			} else {
				g.drawImage(img, sx - half, sy - half, PLAYER_SIZE, PLAYER_SIZE, null);
			}
		} else {
			g.setColor(Codes.colorOf(code));
			g.fillOval(sx - half, sy - half, PLAYER_SIZE, PLAYER_SIZE);
			g.setColor(new Color(255, 255, 255, 120)); // 검정 커비도 바닥과 구분되게 테두리
			g.drawOval(sx - half, sy - half, PLAYER_SIZE, PLAYER_SIZE);
			// 보는 방향 표시 (눈)
			int eyeX = p.faceLeft ? sx - 8 : sx + 4;
			g.setColor(Color.WHITE);
			g.fillOval(eyeX, sy - 6, 5, 7);
		}
		if (!p.down && isHit(p.id)) { // 방금 맞았으면 빨갛게 덧칠
			g.setColor(new Color(255, 40, 40, 140));
			g.fillOval(sx - half, sy - half, PLAYER_SIZE, PLAYER_SIZE);
		}
		if (isMe) { // 내 캐릭터 표시
			g.setColor(Color.WHITE);
			g.setStroke(new BasicStroke(2));
			g.drawOval(sx - half - 3, sy - half - 3, PLAYER_SIZE + 6, PLAYER_SIZE + 6);
			g.setStroke(new BasicStroke(1));
		}

		// 머리 위 이름과 체력 바
		String name = isMe ? "나 (P" + p.id + ")" : "P" + p.id;
		if (p.down) {
			name += " - 쓰러짐";
		}
		g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
		FontMetrics fm = g.getFontMetrics();
		g.setColor(Color.WHITE);
		g.drawString(name, sx - fm.stringWidth(name) / 2, sy - half - 12);
		drawBar(g, sx - 20, sy - half - 9, 40, 5, p.hp, p.maxHp, new Color(230, 70, 70));
	}

	// 화면 위 HUD: 경험치 바, 레벨, 남은 시간, 내 체력
	private void drawHud(Graphics2D g, GameState s, PlayerInfo me) {
		int w = getWidth();
		drawBar(g, 0, 0, w, 10, s.exp, s.expNeed, new Color(80, 170, 255));

		g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 16));
		g.setColor(Color.WHITE);
		g.drawString("Lv " + s.level, 12, 32);

		String time = String.format("%02d:%02d", s.remainSec / 60, s.remainSec % 60);
		g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 22));
		FontMetrics fm = g.getFontMetrics();
		g.drawString(time, (w - fm.stringWidth(time)) / 2, 38);

		g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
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
		g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 20));
		FontMetrics fm = g.getFontMetrics();
		g.setColor(color);
		g.drawString(text, (getWidth() - fm.stringWidth(text)) / 2, getHeight() / 2);
	}
}
