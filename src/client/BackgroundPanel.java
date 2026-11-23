// BackgroundPanel.java (배경 그림을 깔고, 그림 위 위치에 맞춰 부품을 놓는 화면의 공통 부모)

package client;

import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

import javax.swing.JPanel;

// 배경 그림(1440×966 기준)을 가로세로 비율을 유지한 채 화면을 꽉 채우게 그린다 (넘치는 부분은 잘림)
// 버튼 같은 부품은 "그림 좌표"로 위치를 정하고 area()로 화면 좌표로 바꿔서 놓는다
// 그래서 창 크기가 달라져도 그림에 그려진 버튼 자리와 실제 버튼 자리가 맞는다
public class BackgroundPanel extends JPanel {

	public static final double IMG_W = 1440; // 배경 그림 기준 크기
	public static final double IMG_H = 966;

	private final BufferedImage bg; // 없으면 null (그라데이션으로 대신 그림)
	private final Color top, bottom; // 그림이 없을 때 쓰는 색

	public BackgroundPanel(BufferedImage bg, Color top, Color bottom) {
		super(null); // 부품 위치는 하위 클래스의 doLayout()에서 직접 정한다
		this.bg = bg;
		this.top = top;
		this.bottom = bottom;
		setBackground(bottom);
	}

	protected boolean hasImage() {
		return bg != null;
	}

	// 그림 → 화면 배율
	protected double scale() {
		return Math.max(getWidth() / IMG_W, getHeight() / IMG_H);
	}

	// 그림 왼쪽 위가 화면의 어디에 오는지 (가운데 맞춤)
	private int offX() {
		return (int) Math.round((getWidth() - IMG_W * scale()) / 2);
	}

	private int offY() {
		return (int) Math.round((getHeight() - IMG_H * scale()) / 2);
	}

	// 그림 좌표의 사각형 (x1, y1) ~ (x2, y2) → 화면 좌표
	protected Rectangle area(double x1, double y1, double x2, double y2) {
		double s = scale();
		int x = offX() + (int) Math.round(x1 * s);
		int y = offY() + (int) Math.round(y1 * s);
		return new Rectangle(x, y, (int) Math.round((x2 - x1) * s), (int) Math.round((y2 - y1) * s));
	}

	@Override
	protected void paintComponent(Graphics g0) {
		super.paintComponent(g0);
		Graphics2D g = (Graphics2D) g0;
		if (bg != null) {
			g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			double s = scale();
			g.drawImage(bg, offX(), offY(), (int) Math.round(IMG_W * s), (int) Math.round(IMG_H * s), null);
		} else {
			g.setPaint(new GradientPaint(0, 0, top, 0, getHeight(), bottom));
			g.fillRect(0, 0, getWidth(), getHeight());
		}
	}
}
