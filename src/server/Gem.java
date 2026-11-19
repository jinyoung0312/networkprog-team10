// Gem.java (바닥에 떨어진 경험치 보석 하나)

package server;

import common.Protocol;

// 몬스터가 죽은 자리에 생기고, 살아 있는 플레이어가 가까이 오면 주워진다
// 게임 루프 스레드에서만 만들고 바꾼다
public class Gem {

	// 그리는 크기는 Protocol.GEM_RADIUS. 줍는 판정은 플레이어의 줍는 거리로 한다

	private final double x, y; // 맵 위치(px)
	private final int exp; // 주웠을 때 팀에 들어가는 경험치

	public Gem(double x, double y, int exp) {
		this.x = x;
		this.y = y;
		this.exp = exp;
	}

	public double getX() {
		return x;
	}

	public double getY() {
		return y;
	}

	public int getExp() {
		return exp;
	}

	// STATE의 G 항목: G,x,y
	public String toState() {
		String v = Protocol.SEP_VALUE;
		return Protocol.ITEM_GEM + v + Math.round(x) + v + Math.round(y);
	}
}
