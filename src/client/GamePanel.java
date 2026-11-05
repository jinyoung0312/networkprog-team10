// GamePanel.java (게임 화면: STATE 그리기, 키 입력 전송, 카메라)

package client;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;

import javax.swing.JPanel;
import javax.swing.Timer;

import client.GameState.PlayerInfo;
import client.net.ServerConnection;
import common.Protocol;

public class GamePanel extends JPanel {

	// 화면에 그리는 크기 (충돌 판정과 무관)
	// TODO: common에 크기 상수가 생기면 그 값으로 바꾼다
	private static final int PLAYER_SIZE = 32;
	private static final int TILE = 64; // 바닥 격자/타일 크기

	private static final Color[] PLAYER_COLORS = { new Color(90, 160, 255), new Color(255, 140, 90) }; // 1번, 2번

	private ServerConnection conn;
	private int myId; // JOIN_OK로 받은 내 ID (카메라 기준)
	private int mapW, mapH; // START로 받은 맵 크기

	private volatile GameState state = null; // 가장 최근에 받은 STATE (수신 스레드가 통째로 바꿔 끼운다)

	// 지금 눌린 방향키
	private boolean up, down, left, right;
	private int lastDx = 0, lastDy = 0; // 마지막으로 보낸 INPUT

	private final Timer repaintTimer = new Timer(16, e -> repaint()); // 약 60fps로 다시 그리기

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
	public void startGame(ServerConnection conn, int myId, int mapW, int mapH) {
		this.conn = conn;
		this.myId = myId;
		this.mapW = mapW;
		this.mapH = mapH;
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
	}

	// 수신 스레드에서 부른다
	public void setState(GameState s) {
		state = s;
	}

	private void setKey(int code, boolean pressed) {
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

		// 내 캐릭터가 위에 보이도록 상대를 먼저 그린다
		for (PlayerInfo p : s.players) {
			if (p.id != myId) {
				drawPlayer(g, p, camX, camY, false);
			}
		}
		if (me != null) {
			drawPlayer(g, me, camX, camY, true);
		}

		drawHud(g, s, me);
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

		// TODO: 11주차 로비에서 고른 캐릭터 코드로 바꾼다. 지금은 1번 = C1, 2번 = C2
		BufferedImage img = Assets.player("C" + p.id);
		if (img != null) {
			if (p.faceLeft) { // 그림은 오른쪽을 보므로 왼쪽일 때 좌우 반전
				g.drawImage(img, sx + half, sy - half, -PLAYER_SIZE, PLAYER_SIZE, null);
			} else {
				g.drawImage(img, sx - half, sy - half, PLAYER_SIZE, PLAYER_SIZE, null);
			}
		} else {
			Color c = PLAYER_COLORS[(p.id - 1 + PLAYER_COLORS.length) % PLAYER_COLORS.length];
			g.setColor(p.down ? Color.GRAY : c);
			g.fillOval(sx - half, sy - half, PLAYER_SIZE, PLAYER_SIZE);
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

		// 머리 위 이름과 체력 바
		String name = isMe ? "나 (P" + p.id + ")" : "P" + p.id;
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
