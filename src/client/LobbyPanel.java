// LobbyPanel.java (로비 화면: 닉네임, 색, 시작 무기, 참가자 목록, 준비·랭킹 버튼)

package client;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

import client.LobbyState.Entry;
import client.net.ServerConnection;
import common.Protocol;

// 화면에 보이는 선택 값은 항상 서버가 보낸 마지막 LOBBY를 기준으로 다시 그린다 (서버 권한 방식)
// 버튼을 누르면 READY만 보내고, 서버가 저장한 뒤 보내 주는 LOBBY로 화면이 바뀐다
// 모든 메서드는 Swing 화면 스레드(EDT)에서 불린다
public class LobbyPanel extends JPanel {

	private static final String[] COLORS = { Protocol.CHAR_1, Protocol.CHAR_2, Protocol.CHAR_3, Protocol.CHAR_4 };
	private static final int[] WEAPONS = { Protocol.WEAPON_SHOT, Protocol.WEAPON_BOOMERANG, Protocol.WEAPON_AREA,
			Protocol.WEAPON_SLASH };

	private static final Color BG = new Color(30, 32, 40);
	private static final Color CARD = new Color(44, 47, 58);
	private static final Color SELECTED = new Color(255, 200, 90);

	private ServerConnection conn;
	private int myId;
	private LobbyState lobby = new LobbyState(); // 마지막으로 받은 LOBBY
	private String error = null; // READY_FAIL 안내 문구 (다음에 버튼을 누를 때까지 보여 준다)

	private final JTextField nameField = new JTextField(10);
	private final JButton[] colorButtons = new JButton[COLORS.length];
	private final JButton[] weaponButtons = new JButton[WEAPONS.length];
	private final JLabel[] slotLabels = { new JLabel(), new JLabel() }; // 참가자 1번, 2번
	private final JButton readyButton = new JButton("준비");
	private final JButton rankButton = new JButton("랭킹");
	private final JLabel statusLabel = new JLabel(" ", SwingConstants.CENTER);
	private final JLabel titleLabel = new JLabel("로비", SwingConstants.CENTER);

	public LobbyPanel() {
		setLayout(new BorderLayout(0, 12));
		setBackground(BG);
		setBorder(BorderFactory.createEmptyBorder(20, 30, 20, 30));

		titleLabel.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 26));
		titleLabel.setForeground(Color.WHITE);
		add(titleLabel, BorderLayout.NORTH);

		JPanel center = new JPanel(new GridLayout(1, 2, 20, 0));
		center.setOpaque(false);
		center.add(makeSettingsCard());
		center.add(makePlayersCard());
		add(center, BorderLayout.CENTER);

		add(makeBottom(), BorderLayout.SOUTH);
	}

	// ----- 화면 구성 -----

	private JPanel makeSettingsCard() {
		JPanel card = card("내 설정");

		card.add(label("닉네임 (1~8자, 한글·영문·숫자)"));
		nameField.setMaximumSize(new Dimension(260, 32));
		nameField.setAlignmentX(Component.LEFT_ALIGNMENT);
		nameField.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 15));
		card.add(nameField);
		card.add(Box.createVerticalStrut(14));

		card.add(label("커비 색"));
		JPanel colorRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
		colorRow.setOpaque(false);
		colorRow.setAlignmentX(Component.LEFT_ALIGNMENT);
		for (int i = 0; i < COLORS.length; i++) {
			String code = COLORS[i];
			JButton b = new JButton(Codes.colorName(code), new Swatch(Codes.colorOf(code)));
			b.setFocusPainted(false);
			b.addActionListener(e -> chooseColor(code));
			colorButtons[i] = b;
			colorRow.add(b);
		}
		colorRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, colorRow.getPreferredSize().height)); // 세로로 늘어나지 않게
		card.add(colorRow);
		card.add(Box.createVerticalStrut(14));

		card.add(label("시작 무기"));
		JPanel weaponGrid = new JPanel(new GridLayout(2, 2, 6, 6));
		weaponGrid.setOpaque(false);
		weaponGrid.setAlignmentX(Component.LEFT_ALIGNMENT);
		weaponGrid.setMaximumSize(new Dimension(420, 110));
		for (int i = 0; i < WEAPONS.length; i++) {
			int w = WEAPONS[i];
			JButton b = new JButton("<html><b>" + Codes.weaponName(w) + "</b><br><small>" + Codes.weaponDesc(w)
					+ "</small></html>");
			b.setFocusPainted(false);
			b.addActionListener(e -> chooseWeapon(w));
			weaponButtons[i] = b;
			weaponGrid.add(b);
		}
		card.add(weaponGrid);
		card.add(Box.createVerticalGlue());
		return card;
	}

	private JPanel makePlayersCard() {
		JPanel card = card("참가자");
		for (JLabel l : slotLabels) {
			l.setForeground(Color.WHITE);
			l.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 15));
			l.setAlignmentX(Component.LEFT_ALIGNMENT);
			l.setBorder(BorderFactory.createEmptyBorder(8, 4, 8, 4));
			card.add(l);
		}
		card.add(Box.createVerticalGlue());
		return card;
	}

	private JPanel makeBottom() {
		JPanel bottom = new JPanel(new BorderLayout(0, 8));
		bottom.setOpaque(false);
		statusLabel.setForeground(new Color(255, 200, 120));
		statusLabel.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
		bottom.add(statusLabel, BorderLayout.NORTH);

		JPanel buttons = new JPanel(new FlowLayout(FlowLayout.CENTER, 12, 0));
		buttons.setOpaque(false);
		readyButton.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 18));
		readyButton.setPreferredSize(new Dimension(180, 44));
		readyButton.addActionListener(e -> toggleReady());
		rankButton.setPreferredSize(new Dimension(110, 44));
		rankButton.setEnabled(false); // TODO: 13주차 랭킹 (RANK_REQ)
		rankButton.setToolTipText("13주차에 추가 예정");
		buttons.add(readyButton);
		buttons.add(rankButton);
		bottom.add(buttons, BorderLayout.CENTER);
		nameField.addActionListener(e -> toggleReady()); // 닉네임 입력 후 엔터 = 준비
		return bottom;
	}

	private JPanel card(String title) {
		JPanel card = new JPanel();
		card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
		card.setBackground(CARD);
		card.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));
		JLabel t = new JLabel(title);
		t.setForeground(Color.WHITE);
		t.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 17));
		t.setAlignmentX(Component.LEFT_ALIGNMENT);
		card.add(t);
		card.add(Box.createVerticalStrut(10));
		return card;
	}

	private JLabel label(String text) {
		JLabel l = new JLabel(text);
		l.setForeground(Color.LIGHT_GRAY);
		l.setAlignmentX(Component.LEFT_ALIGNMENT);
		l.setBorder(BorderFactory.createEmptyBorder(0, 0, 4, 0));
		return l;
	}

	// ----- GameClient가 부르는 메서드 -----

	// JOIN_OK를 받았을 때: 로비를 처음 상태로
	public void start(ServerConnection conn, int myId) {
		this.conn = conn;
		this.myId = myId;
		this.lobby = new LobbyState();
		titleLabel.setText("로비 (나: 플레이어 " + myId + ")");
		nameField.setText("");
		error = null;
		refresh();
		SwingUtilities.invokeLater(nameField::requestFocusInWindow); // 로비 화면이 보인 뒤에 닉네임 칸으로 커서
	}

	// LOBBY를 받았을 때
	public void update(LobbyState s) {
		lobby = s;
		Entry me = s.find(myId);
		if (me != null && !me.name.isEmpty() && me.ready) {
			nameField.setText(me.name); // 서버가 확정한 닉네임
		}
		refresh();
	}

	// READY_FAIL을 받았을 때
	public void onReadyFail(String reason) {
		switch (reason) {
		case Protocol.FAIL_COLOR_TAKEN:
			error = "상대가 이미 고른 색입니다";
			refresh(); // 마지막 LOBBY의 내 값(색·무기·준비)으로 되돌린다
			break;
		case Protocol.FAIL_DUPLICATE:
			error = "상대와 같은 닉네임입니다. 다른 닉네임을 입력하세요";
			refresh(); // 서버가 저장하지 않았으므로 준비 해제 상태 그대로
			nameField.requestFocusInWindow();
			nameField.selectAll();
			break;
		case Protocol.FAIL_BAD_NAME:
			error = "닉네임은 1~8자의 한글·영문·숫자만 쓸 수 있습니다";
			refresh();
			nameField.requestFocusInWindow();
			nameField.selectAll();
			break;
		default:
			error = "준비할 수 없습니다 (" + reason + ")";
			refresh();
		}
	}

	// ----- 버튼 처리: READY만 보내고 화면은 LOBBY가 오면 바뀐다 -----

	private void chooseColor(String code) {
		Entry me = lobby.find(myId);
		if (me == null || code.equals(me.color)) {
			return;
		}
		error = null;
		sendReady(code, me.weapon, me.ready);
	}

	private void chooseWeapon(int w) {
		Entry me = lobby.find(myId);
		if (me == null || w == me.weapon) {
			return;
		}
		error = null;
		sendReady(me.color, w, me.ready);
	}

	private void toggleReady() {
		Entry me = lobby.find(myId);
		if (me == null) {
			return;
		}
		error = null;
		sendReady(me.color, me.weapon, !me.ready);
	}

	// READY|닉네임,색,무기,준비
	private void sendReady(String color, int weapon, boolean ready) {
		if (conn == null) {
			return;
		}
		String v = Protocol.SEP_VALUE;
		conn.send(Protocol.READY, nameField.getText().trim() + v + color + v + weapon + v + (ready ? 1 : 0));
	}

	// ----- 마지막 LOBBY 기준으로 화면 표시 갱신 -----

	private void refresh() {
		Entry me = lobby.find(myId);
		Entry other = lobby.other(myId);

		for (int i = 0; i < COLORS.length; i++) {
			JButton b = colorButtons[i];
			boolean takenByOther = other != null && COLORS[i].equals(other.color);
			boolean mine = me != null && COLORS[i].equals(me.color);
			b.setEnabled(me != null && !takenByOther); // 상대가 고른 색은 고를 수 없다
			b.setText(Codes.colorName(COLORS[i]) + (takenByOther ? " (상대)" : ""));
			b.setBorder(mine ? BorderFactory.createLineBorder(SELECTED, 3) : BorderFactory.createEmptyBorder(3, 3, 3, 3));
		}
		for (int i = 0; i < WEAPONS.length; i++) {
			JButton b = weaponButtons[i];
			boolean mine = me != null && WEAPONS[i] == me.weapon;
			b.setEnabled(me != null);
			b.setBorder(mine ? BorderFactory.createLineBorder(SELECTED, 3) : BorderFactory.createEmptyBorder(3, 3, 3, 3));
		}

		boolean ready = me != null && me.ready;
		nameField.setEditable(!ready); // 준비 1인 동안 닉네임 입력칸을 잠근다
		readyButton.setText(ready ? "준비 해제" : "준비");
		readyButton.setEnabled(me != null);

		for (int id = 1; id <= 2; id++) {
			slotLabels[id - 1].setText(slotText(lobby.find(id), id));
		}
		// 아래 안내 문구: 거절 사유가 있으면 그것을, 없으면 지금 상태에 맞는 안내를 보여 준다
		statusLabel.setForeground(error != null ? new Color(255, 120, 120) : new Color(255, 200, 120));
		if (error != null) {
			statusLabel.setText(error);
		} else if (me == null) {
			statusLabel.setText(" ");
		} else if (other == null) {
			statusLabel.setText("상대를 기다리는 중...");
		} else {
			statusLabel.setText(ready ? "상대가 준비하면 게임이 시작됩니다" : "두 명 모두 준비하면 게임이 시작됩니다");
		}
	}

	private String slotText(Entry e, int id) {
		if (e == null) {
			return "<html><font color='#888888'>플레이어 " + id + " — 비어 있음</font></html>";
		}
		String name = e.name.isEmpty() ? "<font color='#999999'>(닉네임 미정)</font>" : e.name;
		String me = (e.id == myId) ? " <font color='#ffc85a'>(나)</font>" : "";
		String ready = e.ready ? "<font color='#7fe07f'>준비 완료</font>" : "<font color='#bbbbbb'>준비 중</font>";
		String hex = String.format("#%06x", Codes.colorOf(e.color).getRGB() & 0xffffff);
		return "<html><b>플레이어 " + e.id + "</b>" + me + "<br>" + name + " &nbsp; <font color='" + hex + "'>●</font> "
				+ Codes.colorName(e.color) + " · " + Codes.weaponName(e.weapon) + "<br>" + ready + "</html>";
	}

	// 색 견본 아이콘 (동그라미)
	private static class Swatch implements Icon {
		private final Color color;

		Swatch(Color color) {
			this.color = color;
		}

		@Override
		public void paintIcon(Component c, Graphics g0, int x, int y) {
			Graphics2D g = (Graphics2D) g0;
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g.setColor(c.isEnabled() ? color : color.darker().darker());
			g.fillOval(x, y, 16, 16);
			g.setColor(Color.WHITE);
			g.setStroke(new BasicStroke(1));
			g.drawOval(x, y, 16, 16);
		}

		@Override
		public int getIconWidth() {
			return 16;
		}

		@Override
		public int getIconHeight() {
			return 16;
		}
	}
}
