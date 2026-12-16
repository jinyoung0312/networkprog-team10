// ConnectPanel.java (접속·메인 화면: 플레이, 랭킹, 나가기, 서버 주소)

package client;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JTextField;
import javax.swing.SwingConstants;

// 배경 그림(title_bg.png)에 버튼과 서버 주소 칸이 그려져 있어서, 그 위치에 실제 부품을 겹쳐 놓는다
// 그림이 없으면 같은 자리에 버튼을 직접 그린다
public class ConnectPanel extends BackgroundPanel {

	private final JTextField hostField = new JTextField("localhost");
	private final MenuButton playButton;
	private final MenuButton rankButton;
	private final MenuButton exitButton;
	private final MenuButton connectButton;
	private final JLabel statusLabel = new JLabel(" ", SwingConstants.CENTER);

	// onStart: 입력한 서버 주소로 접속 시작 (GameClient),
	// onRanking: 입력한 서버 주소에서 랭킹 받아 보기, onExit: 프로그램 종료
	public ConnectPanel(Consumer<String> onStart, Consumer<String> onRanking, Runnable onExit) {
		super(Assets.titleBg(), new Color(70, 60, 150), new Color(60, 140, 80));
		boolean img = hasImage();
		playButton = new MenuButton("플레이", new Color(250, 175, 200), img);
		rankButton = new MenuButton("랭킹", new Color(255, 225, 120), img);
		exitButton = new MenuButton("나가기", new Color(160, 180, 210), img);
		connectButton = new MenuButton("접속", new Color(190, 200, 230), img);

		// 그림 속 서버 주소 칸과 같은 색으로 겹쳐서, 그 위에 직접 입력하는 것처럼 보이게 한다
		hostField.setBackground(new Color(31, 37, 79));
		hostField.setForeground(Color.WHITE);
		hostField.setCaretColor(Color.WHITE);
		hostField.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 4));
		hostField.setFont(UiFont.of(Font.PLAIN, 15));

		statusLabel.setForeground(Color.WHITE);
		statusLabel.setFont(UiFont.of(Font.BOLD, 14));
		statusLabel.setOpaque(false);

		add(playButton);
		add(rankButton);
		add(exitButton);
		add(hostField);
		add(connectButton);
		add(statusLabel);

		Runnable start = () -> {
			String host = host();
			setWaiting(true);
			setStatus("서버에 접속하는 중...");
			onStart.accept(host);
		};
		playButton.addActionListener(e -> start.run());
		connectButton.addActionListener(e -> start.run()); // 접속 버튼 = 플레이와 같은 동작
		hostField.addActionListener(e -> start.run()); // 주소 입력 후 엔터
		rankButton.addActionListener(e -> onRanking.accept(host()));
		exitButton.addActionListener(e -> onExit.run());
	}

	// 그림 속 버튼 자리 (title_bg.png 1440×966 기준 좌표)
	@Override
	public void doLayout() {
		playButton.setBounds(area(542, 394, 893, 517));
		rankButton.setBounds(area(542, 549, 893, 672));
		exitButton.setBounds(area(542, 703, 893, 826));
		hostField.setBounds(area(1098, 869, 1286, 916));
		connectButton.setBounds(area(1303, 869, 1392, 916));
		statusLabel.setBounds(area(420, 846, 1020, 886));
		int fs = Math.max(12, (int) Math.round(22 * scale()));
		hostField.setFont(UiFont.of(Font.PLAIN, fs));
	}

	// 접속 시도~결과가 나올 때까지는 플레이·접속 버튼과 주소 칸을 잠근다
	public void setWaiting(boolean waiting) {
		playButton.setEnabled(!waiting);
		connectButton.setEnabled(!waiting);
		hostField.setEnabled(!waiting);
	}

	// 입력한 서버 주소 (비어 있으면 localhost로 채운다)
	private String host() {
		String host = hostField.getText().trim();
		if (host.isEmpty()) {
			host = "localhost";
			hostField.setText(host);
		}
		return host;
	}

	public void setStatus(String text) {
		statusLabel.setText(text == null || text.isBlank() ? " " : text);
		repaint();
	}

	@Override
	protected void paintComponent(Graphics g0) {
		super.paintComponent(g0);
		Graphics2D g = (Graphics2D) g0;
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		if (!hasImage()) { // 그림이 없을 때만 제목과 "서버 주소" 글자를 직접 쓴다
			g.setFont(UiFont.of(Font.BOLD, 40));
			FontMetrics fm = g.getFontMetrics();
			String title = "커비 서바이벌";
			Rectangle t = area(0, 120, IMG_W, 300);
			g.setColor(Color.WHITE);
			g.drawString(title, (getWidth() - fm.stringWidth(title)) / 2, t.y + t.height / 2);
			Rectangle box = area(1070, 810, 1410, 935);
			g.setColor(new Color(36, 38, 86, 220));
			g.fillRoundRect(box.x, box.y, box.width, box.height, 12, 12);
			g.setColor(Color.WHITE);
			g.setFont(UiFont.of(Font.PLAIN, 13));
			g.drawString("서버 주소", box.x + 10, box.y + 20);
		}
		// 안내 문구 뒤에 반투명 바탕을 깔아 풀밭 위에서도 잘 보이게 한다
		if (!statusLabel.getText().isBlank()) {
			Rectangle r = statusLabel.getBounds();
			g.setColor(new Color(20, 20, 50, 160));
			g.fillRoundRect(r.x, r.y, r.width, r.height, r.height, r.height);
		}
	}
}
