// MenuButton.java (화면용 버튼: 배경 그림에 그려진 버튼 위에 겹치는 투명 버튼, 또는 직접 그리는 둥근 버튼)

package client;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

import javax.swing.JButton;

public class MenuButton extends JButton {

	private final Color fill; // 직접 그릴 때 바탕색
	private final boolean overImage; // true면 배경 그림에 이미 버튼이 그려져 있어서 글자·바탕을 그리지 않는다

	// fill: 직접 그릴 때 바탕색, overImage: 배경 그림의 버튼 위에 겹치는지
	public MenuButton(String text, Color fill, boolean overImage) {
		super(text);
		this.fill = fill;
		this.overImage = overImage;
		setContentAreaFilled(false);
		setBorderPainted(false);
		setFocusPainted(false);
		setOpaque(false);
		setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		setFont(new Font(Font.SANS_SERIF, Font.BOLD, 18));
		getModel().addChangeListener(e -> repaint()); // 마우스를 올리거나 누르면 다시 그림
	}

	@Override
	protected void paintComponent(Graphics g0) {
		Graphics2D g = (Graphics2D) g0.create();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		int w = getWidth(), h = getHeight();
		int arc = Math.min(h, 24);
		boolean hover = getModel().isRollover() && isEnabled();
		boolean pressed = getModel().isPressed() && isEnabled();

		if (overImage) {
			// 그림에 그려진 버튼 위: 마우스를 올리면 밝게, 누르면 어둡게, 못 누를 때는 흐리게만 덧칠
			if (!isEnabled()) {
				g.setColor(new Color(40, 40, 60, 120));
				g.fillRoundRect(0, 0, w, h, arc, arc);
			} else if (pressed) {
				g.setColor(new Color(0, 0, 0, 60));
				g.fillRoundRect(0, 0, w, h, arc, arc);
			} else if (hover) {
				g.setColor(new Color(255, 255, 255, 70));
				g.fillRoundRect(0, 0, w, h, arc, arc);
			}
			g.dispose();
			return;
		}

		// 직접 그리는 둥근 버튼 (타이틀 그림과 비슷하게: 진한 테두리 + 금색 테두리 + 바탕색)
		Color base = isEnabled() ? fill : new Color(170, 170, 180);
		if (pressed) {
			base = base.darker();
		} else if (hover) {
			base = base.brighter();
		}
		g.setColor(new Color(60, 40, 70));
		g.fillRoundRect(0, 0, w, h, arc, arc);
		g.setColor(new Color(245, 190, 70)); // 금색 테두리
		g.fillRoundRect(2, 2, w - 4, h - 4, arc, arc);
		g.setColor(base);
		g.fillRoundRect(5, 5, w - 10, h - 10, arc - 4, arc - 4);
		g.setColor(new Color(255, 255, 255, 70)); // 위쪽 반짝임
		g.fillRoundRect(8, 7, w - 16, (h - 14) / 2, arc - 8, arc - 8);

		g.setFont(getFont());
		FontMetrics fm = g.getFontMetrics();
		String t = getText();
		int tx = (w - fm.stringWidth(t)) / 2;
		int ty = (h - fm.getHeight()) / 2 + fm.getAscent();
		g.setColor(new Color(60, 30, 70));
		g.setStroke(new BasicStroke(1));
		g.drawString(t, tx, ty);
		g.dispose();
	}
}
