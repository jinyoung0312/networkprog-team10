// GameState.java (STATE 메시지 하나를 파싱한 화면용 데이터)

package client;

import java.util.ArrayList;
import java.util.List;

import common.Protocol;

// 수신 스레드가 새로 만들어 통째로 바꿔 끼우고, 화면은 읽기만 한다
// 그래서 만든 뒤에는 값을 바꾸지 않는다
public class GameState {

	// T 항목: 팀 정보
	public int remainSec;
	public int level;
	public int exp;
	public int expNeed;
	public int kills;

	// P 항목: 플레이어, M 항목: 몬스터, W 항목: 무기 오브젝트
	public final List<PlayerInfo> players = new ArrayList<>();
	public final List<MonsterInfo> monsters = new ArrayList<>();
	public final List<WeaponInfo> weapons = new ArrayList<>();
	public final List<int[]> gems = new ArrayList<>(); // G 항목: 경험치 보석 위치 {x, y}

	public static class MonsterInfo {
		public int type; // 종류 번호 (Protocol.MONSTER_*)
		public int x, y;
		public boolean hit; // 최근에 맞았으면 true (12주차부터 오는 값. 없으면 false)
	}

	public static class WeaponInfo {
		public int type; // 종류 번호 (Protocol.WEAPON_*)
		public int x, y;
		public int radius; // 서버가 충돌 판정에 쓰는 반지름. 그릴 때 지름 = 반지름×2
		public int angle; // 방향(도). 소드 베기 등 (12주차부터 오는 값. 없으면 0)
	}

	public static class PlayerInfo {
		public int id;
		public int x, y;
		public int hp, maxHp;
		public boolean faceLeft; // 방향 L이면 true (그림 좌우 반전)
		public boolean down; // 상태 D(쓰러짐)이면 true
		public int revive; // 부활 진행도 0~100
	}

	// STATE의 데이터 부분을 파싱한다. 예: "T,540,3,7,18,25;P,1,1020,980,85,100,R,A,0;P,2,…;M,1,1300,900,1;W,1,1060,960,6,0;G,1150,990"
	// 모르는 항목(P3의 B 등 아직 안 만든 것)은 건너뛴다
	public static GameState parse(String data) {
		GameState s = new GameState();
		for (String item : data.split(Protocol.SEP_ITEM)) {
			String[] v = item.split(Protocol.SEP_VALUE);
			if (v.length == 0) {
				continue;
			}
			String kind = v[0];
			if (kind.equals(Protocol.ITEM_TEAM) && v.length >= 6) {
				s.remainSec = Integer.parseInt(v[1]);
				s.level = Integer.parseInt(v[2]);
				s.exp = Integer.parseInt(v[3]);
				s.expNeed = Integer.parseInt(v[4]);
				s.kills = Integer.parseInt(v[5]);
			} else if (kind.equals(Protocol.ITEM_PLAYER) && v.length >= 9) {
				PlayerInfo p = new PlayerInfo();
				p.id = Integer.parseInt(v[1]);
				p.x = Integer.parseInt(v[2]);
				p.y = Integer.parseInt(v[3]);
				p.hp = Integer.parseInt(v[4]);
				p.maxHp = Integer.parseInt(v[5]);
				p.faceLeft = v[6].equals(Protocol.DIR_LEFT);
				p.down = v[7].equals(Protocol.DOWN);
				p.revive = Integer.parseInt(v[8]);
				s.players.add(p);
			} else if (kind.equals(Protocol.ITEM_MONSTER) && v.length >= 4) {
				MonsterInfo m = new MonsterInfo();
				m.type = Integer.parseInt(v[1]);
				m.x = Integer.parseInt(v[2]);
				m.y = Integer.parseInt(v[3]);
				m.hit = v.length >= 5 && v[4].equals("1"); // 피격 값은 12주차부터
				s.monsters.add(m);
			} else if (kind.equals(Protocol.ITEM_WEAPON) && v.length >= 5) {
				WeaponInfo w = new WeaponInfo();
				w.type = Integer.parseInt(v[1]);
				w.x = Integer.parseInt(v[2]);
				w.y = Integer.parseInt(v[3]);
				w.radius = Integer.parseInt(v[4]);
				w.angle = (v.length >= 6) ? Integer.parseInt(v[5]) : 0; // 각도 값은 12주차부터
				s.weapons.add(w);
			} else if (kind.equals(Protocol.ITEM_GEM) && v.length >= 3) {
				s.gems.add(new int[] { Integer.parseInt(v[1]), Integer.parseInt(v[2]) });
			}
		}
		return s;
	}

	// ID로 플레이어 찾기 (카메라 기준이 되는 내 캐릭터 찾을 때)
	public PlayerInfo findPlayer(int id) {
		for (PlayerInfo p : players) {
			if (p.id == id) {
				return p;
			}
		}
		return null;
	}
}
