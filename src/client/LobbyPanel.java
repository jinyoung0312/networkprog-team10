// LobbyPanel.java (로비 화면: 카드 두 장에 플레이어 1·2의 닉네임, 색, 능력(시작 무기), 준비 상태)

package client;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;

import client.LobbyState.Entry;
import client.net.ServerConnection;
import common.Protocol;

// 배경 그림(lobby_bg.png)의 왼쪽 카드는 플레이어 1, 오른쪽 카드는 플레이어 2다
// 내 카드에서는 닉네임·색·능력을 고를 수 있고, 상대 카드는 상대가 고른 것을 보여 주기만 한다
//
// 화면에 보이는 선택 값은 항상 서버가 보낸 마지막 LOBBY를 기준으로 다시 그린다 (서버 권한 방식)
// 버튼을 누르면 READY만 보내고, 서버가 저장한 뒤 보내 주는 LOBBY로 화면이 바뀐다
// 모든 메서드는 Swing 화면 스레드(EDT)에서 불린다
public class LobbyPanel extends BackgroundPanel {

	// 고를 수 있는 색과 시작 무기. 서버 LobbyManager.COLORS·WEAPONS와 같은 목록으로 둔다 (한쪽을 바꾸면 같이 바꾼다)
	private static final String[] COLORS = { Protocol.CHAR_1, Protocol.CHAR_2, Protocol.CHAR_3, Protocol.CHAR_4 };
	private static final int[] WEAPONS = { Protocol.WEAPON_SHOT, Protocol.WEAPON_BOOMERANG, Protocol.WEAPON_AREA,
			Protocol.WEAPON_SLASH, Protocol.WEAPON_FLAME, Protocol.WEAPON_FREEZE };

	// 카드 안쪽 (lobby_bg.png 1440×966 기준): 왼쪽 = 플레이어 1, 오른쪽 = 플레이어 2
	private static final int[] CARD_X = { 265, 779 };
	private static final int CARD_W = 398, CARD_Y1 = 215, CARD_Y2 = 752;

	private static final Color INK = new Color(70, 50, 60); // 카드 위 글자색
	private static final Color GOLD = new Color(230, 160, 40);

	private ServerConnection conn;
	private int myId;
	private LobbyState lobby = new LobbyState(); // 마지막으로 받은 LOBBY
	private String error = null; // READY_FAIL 안내 문구 (다음에 버튼을 누를 때까지 보여 준다)
	private String notice = null; // 상대가 나갔을 때 안내 문구 (새 상대가 들어오거나 버튼을 누를 때까지 보여 준다)

	private final JTextField nameField = new JTextField();
	private final Choice[][] colorButtons = new Choice[2][COLORS.length];
	private final Choice[][] weaponButtons = new Choice[2][WEAPONS.length];
	private final MenuButton readyButton = new MenuButton("준비", new Color(250, 175, 200), false);
	private final MenuButton rankButton = new MenuButton("랭킹", new Color(255, 225, 120), false);

	public LobbyPanel() {
		super(Assets.lobbyBg(), new Color(70, 60, 150), new Color(140, 200, 140));

		nameField.setBackground(Color.WHITE);
		nameField.setForeground(INK);
		nameField.setCaretColor(INK);
		nameField.setHorizontalAlignment(JTextField.CENTER);
		nameField.setBorder(BorderFactory.createLineBorder(GOLD, 2));
		nameField.addActionListener(e -> readyByEnter()); // 닉네임 입력 후 엔터 = 준비 (준비 해제는 하지 않음)
		add(nameField);

		for (int card = 0; card < 2; card++) {
			final int cardIdx = card;
			for (int i = 0; i < COLORS.length; i++) {
				String code = COLORS[i];
				Choice b = new Choice(Codes.colorName(code), Codes.colorOf(code));
				b.addActionListener(e -> {
					if (cardIdx == myCard() && !b.blocked) {
						chooseColor(code);
					}
				});
				colorButtons[card][i] = b;
				add(b);
			}
			for (int i = 0; i < WEAPONS.length; i++) {
				int w = WEAPONS[i];
				Choice b = new Choice(Codes.weaponName(w), null);
				b.setToolTipText(Codes.weaponDesc(w));
				b.addActionListener(e -> {
					if (cardIdx == myCard()) {
						chooseWeapon(w);
					}
				});
				weaponButtons[card][i] = b;
				add(b);
			}
		}

		readyButton.addActionListener(e -> toggleReady());
		add(readyButton);
		add(rankButton);
	}

	// 로비의 랭킹 버튼을 눌렀을 때 할 일 (GameClient가 정한다)
	public void setOnRanking(Runnable r) {
		rankButton.addActionListener(e -> r.run());
	}

	// 내 카드 번호 (0 = 왼쪽, 1 = 오른쪽)
	private int myCard() {
		return myId == 2 ? 1 : 0;
	}

	// ----- 부품 위치 (그림 좌표) -----

	@Override
	public void doLayout() {
		double s = scale();
		Font small = UiFont.of(Font.BOLD, Math.max(11, (int) Math.round(19 * s)));
		for (int card = 0; card < 2; card++) {
			int x = CARD_X[card];
			// 색 4개: 한 줄
			int gap = 8, bw = (CARD_W - 40 - gap * 3) / 4;
			for (int i = 0; i < COLORS.length; i++) {
				int bx = x + 20 + i * (bw + gap);
				colorButtons[card][i].setBounds(area(bx, 478, bx + bw, 520));
				colorButtons[card][i].setFont(small);
			}
			// 능력 6개: 3×2 (카드 아래쪽 칸에 들어가게 한 줄에 3개)
			int ww = (CARD_W - 40 - gap * 2) / 3;
			for (int i = 0; i < WEAPONS.length; i++) {
				int bx = x + 20 + (i % 3) * (ww + gap);
				int by = 560 + (i / 3) * (46 + gap);
				weaponButtons[card][i].setBounds(area(bx, by, bx + ww, by + 46));
				weaponButtons[card][i].setFont(small);
			}
		}
		int mx = CARD_X[myCard()];
		nameField.setBounds(area(mx + 50, 402, mx + CARD_W - 50, 446));
		nameField.setFont(UiFont.of(Font.BOLD, Math.max(12, (int) Math.round(22 * s))));
		readyButton.setBounds(area(560, 846, 880, 914));
		readyButton.setFont(UiFont.of(Font.BOLD, Math.max(14, (int) Math.round(30 * s))));
		rankButton.setBounds(area(900, 853, 1040, 907));
		rankButton.setFont(UiFont.of(Font.BOLD, Math.max(12, (int) Math.round(22 * s))));
	}

	// ----- GameClient가 부르는 메서드 -----

	// JOIN_OK를 받았을 때: 로비를 처음 상태로
	public void start(ServerConnection conn, int myId) {
		this.conn = conn;
		this.myId = myId;
		this.lobby = new LobbyState();
		nameField.setText("");
		error = null;
		notice = null;
		revalidate(); // 내 카드 위치가 바뀌었을 수 있으므로 부품 위치를 다시 잡는다
		refresh();
		SwingUtilities.invokeLater(nameField::requestFocusInWindow); // 로비 화면이 보인 뒤에 닉네임 칸으로 커서
	}

	// LOBBY를 받았을 때
	public void update(LobbyState s) {
		lobby = s;
		if (notice != null && s.other(myId) != null) {
			notice = null; // 새 상대가 들어오면 "나갔다" 안내는 지운다
		}
		Entry me = s.find(myId);
		if (me != null && !me.name.isEmpty() && me.ready) {
			nameField.setText(me.name); // 서버가 확정한 닉네임
		}
		refresh();
	}

	// PARTNER_LEFT를 받았을 때: 로비 아래 안내 줄에 띄운다
	public void showNotice(String text) {
		notice = text;
		error = null;
		refresh();
	}

	// READY_FAIL을 받았을 때
	public void onReadyFail(String reason) {
		switch (reason) {
		case Protocol.FAIL_COLOR_TAKEN:
			error = "상대가 이미 고른 색입니다";
			break;
		case Protocol.FAIL_DUPLICATE:
			error = "상대와 같은 닉네임입니다. 다른 닉네임을 입력하세요";
			break;
		case Protocol.FAIL_BAD_NAME:
			error = "닉네임은 1~8자의 한글·영문·숫자만 쓸 수 있습니다";
			break;
		default:
			error = "준비할 수 없습니다 (" + reason + ")";
		}
		refresh(); // 서버가 저장하지 않았으므로 마지막 LOBBY의 내 값으로 다시 그림 = 되돌리기
		if (!reason.equals(Protocol.FAIL_COLOR_TAKEN)) {
			nameField.requestFocusInWindow();
			nameField.selectAll();
		}
	}

	// ----- 버튼 처리: READY만 보내고 화면은 LOBBY가 오면 바뀐다 -----

	private void chooseColor(String code) {
		Entry me = lobby.find(myId);
		if (me == null || code.equals(me.color)) {
			return;
		}
		error = null;
		notice = null;
		sendReady(code, me.weapon, me.ready);
	}

	private void chooseWeapon(int w) {
		Entry me = lobby.find(myId);
		if (me == null || w == me.weapon) {
			return;
		}
		error = null;
		notice = null;
		sendReady(me.color, w, me.ready);
	}

	// 닉네임 칸에서 엔터: 아직 준비 전일 때만 준비한다 (준비 중에 엔터로 풀리지 않게)
	private void readyByEnter() {
		Entry me = lobby.find(myId);
		if (me != null && !me.ready) {
			toggleReady();
		}
	}

	private void toggleReady() {
		Entry me = lobby.find(myId);
		if (me == null) {
			return;
		}
		error = null;
		notice = null;
		sendReady(me.color, me.weapon, !me.ready);
	}

	// READY|닉네임,색,무기,준비
	private void sendReady(String color, int weapon, boolean ready) {
		if (conn == null) {
			return;
		}
		String v = Protocol.SEP_VALUE;
		String name = nameField.getText().trim();
		// 쉼표·세미콜론·| 는 메시지 구분 문자라 닉네임에 들어가면 서버가 값을 제대로 나눌 수 없다
		if (name.contains(Protocol.SEP_VALUE) || name.contains(Protocol.SEP_ITEM) || name.contains(Protocol.SEP_TYPE)) {
			if (ready) {
				onReadyFail(Protocol.FAIL_BAD_NAME); // 준비는 서버에 묻지 않고 바로 안내 (서버도 BAD_NAME으로 답한다)
				return;
			}
			// 색·무기만 바꿀 때는 닉네임을 저장하지 않으므로 구분 문자만 빼고 보낸다
			name = name.replace(Protocol.SEP_VALUE, "").replace(Protocol.SEP_ITEM, "").replace(Protocol.SEP_TYPE, "");
		}
		conn.send(Protocol.READY, name + v + color + v + weapon + v + (ready ? 1 : 0));
	}

	// ----- 마지막 LOBBY 기준으로 부품 상태 갱신 -----

	private void refresh() {
		Entry me = lobby.find(myId);
		Entry other = lobby.other(myId);
		for (int card = 0; card < 2; card++) {
			Entry e = lobby.find(card + 1);
			boolean mine = card == myCard();
			for (int i = 0; i < COLORS.length; i++) {
				Choice b = colorButtons[card][i];
				b.setVisible(e != null);
				b.selected = e != null && COLORS[i].equals(e.color);
				b.blocked = mine && other != null && COLORS[i].equals(other.color); // 상대가 고른 색은 못 고름
				b.readonly = !mine;
			}
			for (int i = 0; i < WEAPONS.length; i++) {
				Choice b = weaponButtons[card][i];
				b.setVisible(e != null);
				b.selected = e != null && WEAPONS[i] == e.weapon;
				b.blocked = false;
				b.readonly = !mine;
			}
		}
		boolean ready = me != null && me.ready;
		nameField.setVisible(me != null);
		nameField.setEditable(!ready); // 준비 1인 동안 닉네임 입력칸을 잠근다
		nameField.setBackground(ready ? new Color(245, 240, 225) : Color.WHITE);
		readyButton.setText(ready ? "준비 해제" : "준비");
		readyButton.setEnabled(me != null);
		repaint();
	}

	// ----- 그리기: 제목, 카드 안의 글자와 캐릭터, 안내 문구 -----

	@Override
	protected void paintComponent(Graphics g0) {
		super.paintComponent(g0);
		Graphics2D g = (Graphics2D) g0;
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		double s = scale();

		// 제목
		g.setFont(UiFont.of(Font.BOLD, (int) Math.round(54 * s)));
		String title = "로비";
		Rectangle tr = area(0, 80, IMG_W, 150);
		outlined(g, title, (getWidth() - g.getFontMetrics().stringWidth(title)) / 2, tr.y + tr.height,
				Color.WHITE, new Color(60, 40, 110));

		for (int card = 0; card < 2; card++) {
			drawCard(g, card, lobby.find(card + 1), s);
		}

		// 아래 안내 문구 (거절 사유가 있으면 그것을, 없으면 지금 상태에 맞는 안내)
		Entry me = lobby.find(myId);
		Entry other = lobby.other(myId);
		String status;
		if (error != null) {
			status = error;
		} else if (notice != null) {
			status = notice;
		} else if (me == null) {
			status = " ";
		} else if (other == null) {
			status = "상대를 기다리는 중...";
		} else {
			status = me.ready ? "상대가 준비하면 게임이 시작됩니다" : "두 명 모두 준비하면 게임이 시작됩니다";
		}
		if (!status.isBlank()) {
			g.setFont(UiFont.of(Font.BOLD, (int) Math.round(22 * s)));
			FontMetrics fm = g.getFontMetrics();
			int w = fm.stringWidth(status) + (int) (40 * s);
			Rectangle r = area(0, 800, IMG_W, 834);
			int x = (getWidth() - w) / 2;
			g.setColor(new Color(30, 30, 60, 170));
			g.fillRoundRect(x, r.y, w, r.height, r.height, r.height);
			g.setColor(error != null ? new Color(255, 150, 150)
					: notice != null ? new Color(255, 225, 120) : Color.WHITE);
			g.drawString(status, (getWidth() - fm.stringWidth(status)) / 2, r.y + (r.height + fm.getAscent()) / 2 - 2);
		}
	}

	private void drawCard(Graphics2D g, int card, Entry e, double s) {
		int x = CARD_X[card];
		int cx = x + CARD_W / 2;
		boolean mine = card == myCard() && e != null && e.id == myId;
		if (!hasImage()) { // 그림이 없으면 카드 바탕을 직접 그린다
			Rectangle r = area(x - 12, CARD_Y1 - 12, x + CARD_W + 12, CARD_Y2 + 12);
			g.setColor(new Color(250, 248, 236));
			g.fillRoundRect(r.x, r.y, r.width, r.height, 20, 20);
			g.setColor(GOLD);
			g.setStroke(new BasicStroke(3));
			g.drawRoundRect(r.x, r.y, r.width, r.height, 20, 20);
		}

		// 카드 머리: 플레이어 번호 (나)
		g.setFont(UiFont.of(Font.BOLD, (int) Math.round(26 * s)));
		String head = "플레이어 " + (card + 1) + (mine ? " (나)" : "");
		centered(g, head, cx, 278, mine ? new Color(200, 110, 30) : INK);

		if (e == null) {
			g.setFont(UiFont.of(Font.BOLD, (int) Math.round(24 * s)));
			centered(g, "상대를 기다리는 중...", cx, 500, new Color(150, 140, 140));
			return;
		}

		// 캐릭터 미리보기 (그림이 있으면 그림, 없으면 색 동그라미)
		Rectangle pv = area(cx - 50, 292, cx + 50, 392);
		BufferedImage img = Assets.player(e.color);
		if (img != null) {
			g.drawImage(img, pv.x, pv.y, pv.width, pv.height, null);
		} else {
			g.setColor(Codes.colorOf(e.color));
			g.fillOval(pv.x, pv.y, pv.width, pv.height);
			g.setColor(new Color(90, 60, 70));
			g.setStroke(new BasicStroke(2));
			g.drawOval(pv.x, pv.y, pv.width, pv.height); // 검정도 카드 위에서 보이게 테두리
			g.setColor(Color.WHITE);
			int ew = Math.max(4, pv.width / 9), eh = Math.max(6, pv.height / 5);
			g.fillOval(pv.x + pv.width / 2 + pv.width / 12, pv.y + pv.height / 3, ew, eh); // 눈
		}

		// 닉네임 (내 카드는 입력칸, 상대 카드는 글자)
		if (!mine) {
			g.setFont(UiFont.of(Font.BOLD, (int) Math.round(24 * s)));
			boolean noName = e.name.isEmpty();
			centered(g, noName ? "(닉네임 미정)" : e.name, cx, 434, noName ? new Color(160, 150, 150) : INK);
		}

		g.setFont(UiFont.of(Font.BOLD, (int) Math.round(19 * s)));
		left(g, "색 · " + Codes.colorName(e.color), x + 22, 470, INK);
		left(g, "능력 · " + Codes.weaponName(e.weapon), x + 22, 552, INK);

		// 준비 상태
		g.setFont(UiFont.of(Font.BOLD, (int) Math.round(26 * s)));
		centered(g, e.ready ? "준비 완료!" : "준비 중", cx, 708,
				e.ready ? new Color(40, 150, 70) : new Color(150, 140, 140));
	}

	// 그림 좌표 (cx, baseY)를 기준으로 가운데 맞춤 글자
	private void centered(Graphics2D g, String text, int cx, int baseY, Color c) {
		Rectangle p = area(cx, baseY, cx, baseY);
		g.setColor(c);
		g.drawString(text, p.x - g.getFontMetrics().stringWidth(text) / 2, p.y);
	}

	private void left(Graphics2D g, String text, int x, int baseY, Color c) {
		Rectangle p = area(x, baseY, x, baseY);
		g.setColor(c);
		g.drawString(text, p.x, p.y);
	}

	private static void outlined(Graphics2D g, String text, int x, int y, Color fill, Color outline) {
		g.setColor(outline);
		for (int dx = -2; dx <= 2; dx++) {
			for (int dy = -2; dy <= 2; dy++) {
				if (dx != 0 || dy != 0) {
					g.drawString(text, x + dx, y + dy);
				}
			}
		}
		g.setColor(fill);
		g.drawString(text, x, y);
	}

	// 카드 안의 선택 버튼 (색 또는 능력)
	private static class Choice extends JButton {
		final Color swatch; // 색 버튼이면 견본 색, 능력 버튼이면 null
		boolean selected; // 이 카드의 플레이어가 고른 것
		boolean blocked; // 상대가 고른 색이라 못 고름 (내 카드에서만)
		boolean readonly; // 상대 카드라 보기만 함

		Choice(String text, Color swatch) {
			super(text);
			this.swatch = swatch;
			setContentAreaFilled(false);
			setBorderPainted(false);
			setFocusPainted(false);
			setOpaque(false);
			getModel().addChangeListener(e -> repaint());
		}

		@Override
		protected void paintComponent(Graphics g0) {
			Graphics2D g = (Graphics2D) g0.create();
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
			setCursor(Cursor.getPredefinedCursor(readonly || blocked ? Cursor.DEFAULT_CURSOR : Cursor.HAND_CURSOR));
			int w = getWidth(), h = getHeight(), arc = 12;
			boolean hover = getModel().isRollover() && !readonly && !blocked;

			g.setColor(selected ? new Color(255, 236, 170) : hover ? new Color(255, 250, 235) : Color.WHITE);
			g.fillRoundRect(1, 1, w - 2, h - 2, arc, arc);
			g.setColor(selected ? GOLD : new Color(215, 200, 180));
			g.setStroke(new BasicStroke(selected ? 3 : 1));
			g.drawRoundRect(1, 1, w - 3, h - 3, arc, arc);

			g.setFont(getFont());
			FontMetrics fm = g.getFontMetrics();
			String t = blocked ? "상대" : getText(); // 상대가 고른 색이면 이름 대신 "상대"
			int dot = swatch != null ? Math.max(8, h / 2) : 0;
			int total = fm.stringWidth(t) + (dot > 0 ? dot + 4 : 0);
			int tx = (w - total) / 2;
			if (swatch != null) {
				g.setColor(swatch);
				g.fillOval(tx, (h - dot) / 2, dot, dot);
				g.setColor(new Color(90, 60, 70));
				g.setStroke(new BasicStroke(1));
				g.drawOval(tx, (h - dot) / 2, dot, dot);
				tx += dot + 4;
			}
			g.setColor(INK);
			g.drawString(t, tx, (h - fm.getHeight()) / 2 + fm.getAscent());

			if (blocked) { // 상대가 고른 색: 전체를 흐리게
				g.setColor(new Color(120, 110, 110, 110));
				g.fillRoundRect(1, 1, w - 2, h - 2, arc, arc);
			}
			g.dispose();
		}
	}
}
