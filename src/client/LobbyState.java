// LobbyState.java (LOBBY 메시지 하나를 파싱한 로비 정보)

package client;

import java.util.ArrayList;
import java.util.List;

import common.Protocol;

// 수신 스레드가 새로 만들어 통째로 바꿔 끼우고, 화면은 읽기만 한다 (GameState와 같은 방식)
// 마지막으로 받은 LOBBY는 COLOR_TAKEN 때 되돌리기와 게임 화면의 색에 쓴다
public class LobbyState {

	public static class Entry {
		public int id;
		public String name; // 준비 1로 확정되기 전이면 빈 값
		public String color; // 캐릭터 코드 C1~C4
		public int weapon; // 시작 무기 종류 번호
		public boolean ready;
	}

	public final List<Entry> players = new ArrayList<>();

	// LOBBY의 데이터 부분을 파싱한다. 예: "1,진영,C1,2,1;2,,C2,1,0"
	public static LobbyState parse(String data) {
		LobbyState s = new LobbyState();
		if (data.isEmpty()) {
			return s; // 참가자가 없을 때
		}
		for (String item : data.split(Protocol.SEP_ITEM)) {
			String[] v = item.split(Protocol.SEP_VALUE, -1); // 닉네임이 빈 값이어도 칸을 유지
			if (v.length < 5) {
				continue;
			}
			Entry e = new Entry();
			e.id = Integer.parseInt(v[0].trim());
			e.name = v[1];
			e.color = v[2];
			e.weapon = Integer.parseInt(v[3].trim());
			e.ready = v[4].trim().equals("1");
			s.players.add(e);
		}
		return s;
	}

	public Entry find(int id) {
		for (Entry e : players) {
			if (e.id == id) {
				return e;
			}
		}
		return null;
	}

	// 나 말고 다른 플레이어 (없으면 null)
	public Entry other(int myId) {
		for (Entry e : players) {
			if (e.id != myId) {
				return e;
			}
		}
		return null;
	}
}
