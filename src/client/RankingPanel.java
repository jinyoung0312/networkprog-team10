// RankingPanel.java (랭킹 화면: 별 테두리 액자 안에 상위 10개 기록)

package client;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.util.ArrayList;
import java.util.List;

import common.Protocol;

// 표는 부품 없이 paintComponent()에서 직접 그린다. 뒤로 버튼만 부품이다
// 기록은 RANK 메시지(RANK|순위,팀,결과,생존시간,처치수;…)의 데이터 부분을 setRanks()로 받는다
public class RankingPanel extends BackgroundPanel {

	// 액자 안쪽 (ranking_bg.png 1440×966 기준)
	private static final int IN_X1 = 322, IN_Y1 = 246, IN_X2 = 1118, IN_Y2 = 714;
	// 열: 순위, 팀, 결과, 생존 시간, 처치 수 (그림 좌표의 x 시작 위치)
	private static final String[] HEADERS = { "순위", "팀", "결과", "생존 시간", "처치 수" };
	private static final int[] COL_X = { 375, 460, 800, 895, 1005 };

	private final MenuButton backButton = new MenuButton("뒤로", new Color(160, 180, 210), false);
	private final List<String[]> rows = new ArrayList<>();
	private String message = "아직 기록이 없어요";
	private String subMessage = "";

	public RankingPanel() {
		super(Assets.rankingBg(), new Color(40, 30, 100), new Color(70, 60, 150));
		add(backButton);
	}

	// 뒤로 버튼을 눌렀을 때 할 일 (타이틀에서 왔는지 로비에서 왔는지에 따라 GameClient가 정한다)
	public void setOnBack(Runnable r) {
		for (var l : backButton.getActionListeners()) {
			backButton.removeActionListener(l);
		}
		backButton.addActionListener(e -> r.run());
	}

	// 기록이 없을 때 보여 줄 안내
	public void setMessage(String main, String sub) {
		rows.clear();
		message = main;
		subMessage = sub == null ? "" : sub;
		repaint();
	}

	// RANK의 데이터 부분. 예: "1,진영+민우,CLEAR,600,812;2,진영+민우,FAIL,431,520" (기록이 없으면 빈 문자열)
	public void setRanks(String data) {
		rows.clear();
		if (!data.isEmpty()) {
			for (String item : data.split(Protocol.SEP_ITEM)) {
				String[] v = item.split(Protocol.SEP_VALUE, -1);
				if (v.length >= 5) {
					rows.add(v);
				}
			}
		}
		message = "아직 기록이 없어요";
		subMessage = "";
		repaint();
	}

	@Override
	public void doLayout() {
		backButton.setBounds(area(620, 790, 820, 852));
		backButton.setFont(new Font(Font.SANS_SERIF, Font.BOLD, Math.max(13, (int) Math.round(26 * scale()))));
	}

	@Override
	protected void paintComponent(Graphics g0) {
		super.paintComponent(g0);
		Graphics2D g = (Graphics2D) g0;
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		double s = scale();

		// 제목 (액자 위 밤하늘)
		g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, (int) Math.round(56 * s)));
		Rectangle tr = area(0, 90, IMG_W, 172);
		drawOutlined(g, "랭킹", (getWidth() - g.getFontMetrics().stringWidth("랭킹")) / 2, tr.y + tr.height - (int) (14 * s),
				new Color(255, 225, 110), new Color(60, 30, 80));

		if (!hasImage()) { // 그림이 없으면 액자 안쪽만 어둡게
			Rectangle in = area(IN_X1, IN_Y1, IN_X2, IN_Y2);
			g.setColor(new Color(30, 26, 75));
			g.fillRoundRect(in.x, in.y, in.width, in.height, 16, 16);
		}

		// 머리줄
		int headY = IN_Y1 + 55;
		g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, (int) Math.round(24 * s)));
		g.setColor(new Color(255, 215, 110));
		for (int c = 0; c < HEADERS.length; c++) {
			g.drawString(HEADERS[c], area(COL_X[c], 0, 0, 0).x, area(0, headY, 0, 0).y);
		}
		Rectangle line = area(IN_X1 + 25, headY + 14, IN_X2 - 25, headY + 16);
		g.setColor(new Color(255, 215, 110, 120));
		g.fillRect(line.x, line.y, line.width, Math.max(1, line.height));

		if (rows.isEmpty()) {
			g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, (int) Math.round(28 * s)));
			FontMetrics fm = g.getFontMetrics();
			Rectangle mid = area(IN_X1, IN_Y1, IN_X2, IN_Y2);
			g.setColor(Color.WHITE);
			g.drawString(message, mid.x + (mid.width - fm.stringWidth(message)) / 2, mid.y + mid.height / 2 + 10);
			if (!subMessage.isEmpty()) {
				g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, (int) Math.round(20 * s)));
				fm = g.getFontMetrics();
				g.setColor(new Color(200, 200, 230));
				g.drawString(subMessage, mid.x + (mid.width - fm.stringWidth(subMessage)) / 2,
						mid.y + mid.height / 2 + 10 + (int) (40 * s));
			}
			return;
		}

		// 기록 (최대 10줄)
		g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, (int) Math.round(23 * s)));
		int rowH = 36;
		for (int i = 0; i < rows.size() && i < 10; i++) {
			String[] v = rows.get(i);
			int y = area(0, headY + 50 + i * rowH, 0, 0).y;
			boolean clear = v[2].equals("CLEAR");
			String[] cells = { v[0], v[1], clear ? "클리어" : "실패", timeText(v[3]), v[4] };
			for (int c = 0; c < cells.length; c++) {
				g.setColor(c == 2 ? (clear ? new Color(140, 230, 150) : new Color(255, 150, 150)) : Color.WHITE);
				if (c == 0 && i < 3) {
					g.setColor(new Color(255, 215, 110)); // 1~3위는 금색
				}
				g.drawString(cells[c], area(COL_X[c], 0, 0, 0).x, y);
			}
		}
	}

	// 생존 시간(초) → 분:초
	private static String timeText(String sec) {
		try {
			int t = Integer.parseInt(sec.trim());
			return String.format("%d:%02d", t / 60, t % 60);
		} catch (NumberFormatException e) {
			return sec;
		}
	}

	// 테두리가 있는 글자 (밤하늘 위에서도 잘 보이게)
	private static void drawOutlined(Graphics2D g, String text, int x, int y, Color fill, Color outline) {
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
}
