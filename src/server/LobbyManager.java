// LobbyManager.java (로비 처리)

package server;

import java.util.ArrayList;
import java.util.List;

import common.Protocol;
import server.GameServer.UserService;

// 참가(JOIN), 닉네임·색·시작 무기 선택과 준비(READY), 퇴장을 처리하고 게임 시작 시점을 정한다
// 닉네임은 UserService(setUserName)에, 색·시작 무기·준비 여부는 여기(Slot)에 보관한다
//
// 여러 UserService 스레드가 동시에 부르므로 로비 정보는 synchronized 안에서만 읽고 바꾼다.
// LOBBY 등 메시지도 잠금 안에서 보낸다. 그래야 두 사람이 거의 동시에 바꿔도 바뀐 순서대로 LOBBY가 나간다.
// (예전에는 보내다 막히면 서로 기다릴 수 있어 잠금 밖에서 보냈지만, PR #18부터 WriteOne은 송신 대기열에 넣기만 하고
//  바로 돌아오므로 그 걱정이 없다.) startGame()만은 게임 쪽이 getColor/getWeapon으로 다시 잠금을 잡으므로 밖에서 부른다.
public class LobbyManager {

	// 고를 수 있는 색(캐릭터 코드)과 시작 무기. 로비 화면 client/LobbyPanel의 COLORS·WEAPONS와 같은 목록으로 둔다
	private static final String[] COLORS = { Protocol.CHAR_1, Protocol.CHAR_2, Protocol.CHAR_3, Protocol.CHAR_4 };
	// 파이어·아이스(5·6)는 P3. 게임 쪽은 5·6으로도 시작할 수 있다
	private static final int[] WEAPONS = { Protocol.WEAPON_SHOT, Protocol.WEAPON_BOOMERANG, Protocol.WEAPON_AREA,
			Protocol.WEAPON_SLASH, Protocol.WEAPON_FLAME, Protocol.WEAPON_FREEZE };
	// 닉네임 규칙: 1~8자, 한글·영문·숫자만 (구분 문자 | ; , + 와 공백이 섞이지 않게)
	private static final String NAME_RULE = "[가-힣A-Za-z0-9]{1,8}";

	// 참가자 한 명의 로비 정보
	private static class Slot {
		UserService user;
		String color; // 캐릭터 코드 C1~C4
		int weapon; // 시작 무기 종류 번호
		boolean ready;
	}

	private final GameServer server;
	private final List<Slot> slots = new ArrayList<>(); // 참가(JOIN_OK)한 플레이어. 최대 2명

	// 서버가 시작할 때 new LobbyManager(this)로 한 번 만든다
	public LobbyManager(GameServer server) {
		this.server = server;
	}

	// JOIN을 받았을 때: 플레이어 ID(1 또는 2)와 기본 색·시작 무기를 넣고 JOIN_OK, 이어서 모두에게 LOBBY
	// 인원 초과는 GameServer가 접속 단계에서 이미 거절하므로 여기서는 확인하지 않는다
	public void onJoin(UserService user) {
		int id;
		String lobbyMsg;
		synchronized (this) {
			if (findSlot(user) != null) {
				System.out.println("이미 참가한 플레이어의 JOIN 무시: ID " + user.getPlayerId());
				return;
			}
			id = emptyId();
			Slot s = new Slot();
			s.user = user;
			s.color = defaultColor(id);
			s.weapon = Protocol.WEAPON_SHOT; // 기본 시작 무기: 별 탄환
			s.ready = false;
			user.setPlayerId(id); // JOIN_OK를 보내기 전에 ID를 넣는다
			user.setUserName(""); // 닉네임은 준비할 때 확정
			slots.add(s);
			lobbyMsg = makeLobby();
			System.out.println("참가 승인: 플레이어 " + id + " (" + s.color + "). 현재 참가자 수 " + slots.size());
			// 보내기도 잠금 안에서 한다. WriteOne은 송신 대기열에 넣고 바로 돌아오므로(PR #18) 잠금을 오래 쥐지 않고,
			// 두 사람이 거의 동시에 바꿔도 LOBBY가 바뀐 순서대로 나간다
			user.WriteOne(Protocol.JOIN_OK + Protocol.SEP_TYPE + id);
			server.WriteAll(lobbyMsg);
		}
	}

	// READY를 받았을 때. data 예: "진영,C1,2,1" (닉네임,색,무기,준비)
	// 순서: 형식 확인 → 색 중복(준비 0이어도) → 준비 1이면 닉네임 형식·중복 → 저장 → LOBBY → 둘 다 준비면 시작
	// 거절하면 아무것도 저장하지 않고, 요청자에게 READY_FAIL만 보낸다 (바뀐 게 없으니 LOBBY도 안 보냄)
	public void onReady(UserService user, String data) {
		String fail = null; // 거절 사유 (null이면 통과)
		String lobbyMsg = null;
		boolean allReady = false;
		synchronized (this) {
			Slot me = findSlot(user);
			if (me == null) {
				System.out.println("참가하지 않은 연결의 READY 무시: " + data);
				return;
			}
			String[] v = data.split(Protocol.SEP_VALUE, -1); // -1: 닉네임이 빈 값이어도 칸을 유지
			if (v.length > 4) {
				// 칸이 많으면 닉네임에 쉼표가 들어간 것이다 (나머지 값에는 쉼표가 없다). 조용히 무시하지 않고 알려 준다
				System.out.println("READY 거절 (" + Protocol.FAIL_BAD_NAME + ", 닉네임에 쉼표): " + data);
				user.WriteOne(Protocol.READY_FAIL + Protocol.SEP_TYPE + Protocol.FAIL_BAD_NAME);
				return;
			}
			if (v.length != 4) {
				System.out.println("잘못된 READY 무시: " + data);
				return;
			}
			String name = v[0].trim();
			String color = v[1].trim();
			int weapon;
			try {
				weapon = Integer.parseInt(v[2].trim());
			} catch (NumberFormatException e) {
				System.out.println("잘못된 READY 무시 (무기): " + data);
				return;
			}
			boolean ready = v[3].trim().equals("1");
			if (!isColor(color) || !isWeapon(weapon)) {
				System.out.println("잘못된 READY 무시 (색 또는 무기 값): " + data);
				return;
			}

			Slot other = otherSlot(me);
			if (other != null && other.color.equals(color)) {
				fail = Protocol.FAIL_COLOR_TAKEN;
			} else if (ready && !name.matches(NAME_RULE)) {
				fail = Protocol.FAIL_BAD_NAME;
			} else if (ready && other != null && name.equals(other.user.getUserName())) {
				fail = Protocol.FAIL_DUPLICATE;
			}

			if (fail == null) {
				// 통과: 준비 1은 닉네임까지, 준비 0은 색·무기·준비만 저장 (닉네임은 준비할 때 확정)
				if (ready) {
					user.setUserName(name);
				}
				me.color = color;
				me.weapon = weapon;
				me.ready = ready;
				lobbyMsg = makeLobby();
				allReady = slots.size() == 2 && slots.get(0).ready && slots.get(1).ready;
				server.WriteAll(lobbyMsg); // 잠금 안에서 보낸다 (onJoin 주석 참고)
			} else {
				System.out.println("READY 거절 (" + fail + "): 플레이어 " + user.getPlayerId() + " " + data);
				user.WriteOne(Protocol.READY_FAIL + Protocol.SEP_TYPE + fail);
			}
		}

		if (fail != null) {
			return;
		}
		// startGame()은 잠금 밖에서 부른다 (게임 쪽이 getColor/getWeapon으로 다시 잠금을 잡는다)
		if (allReady) {
			// startGame() 안에서 게임 쪽이 getColor/getWeapon으로 색과 시작 무기를 읽는다
			// 이미 게임 중이면 startGame()이 알아서 무시한다
			server.startGame();
		}
	}

	// QUIT를 받았거나 연결이 끊겼을 때: 참가자 목록에서 빼고, 남은 사람의 준비를 풀고 LOBBY를 보낸다
	// 게임 중이었다면 GameServer가 이걸 부르기 전에 게임 루프를 이미 멈춰 두므로, 여기서는 로비 쪽만 처리한다
	public void onLeave(UserService user) {
		String lobbyMsg;
		List<UserService> remaining = new ArrayList<>(); // PARTNER_LEFT를 받을 남은 참가자
		synchronized (this) {
			Slot me = findSlot(user);
			if (me == null) {
				return; // JOIN_OK 전에 나간 연결(랭킹만 보고 나간 연결 포함)은 참가자가 아니므로 할 일이 없다
			}
			slots.remove(me);
			for (Slot s : slots) {
				s.ready = false; // 상대가 나가면 남은 플레이어의 준비를 0으로 되돌린다
				remaining.add(s.user);
			}
			lobbyMsg = makeLobby();
			System.out.println("참가자 퇴장: 플레이어 " + user.getPlayerId() + ". 현재 참가자 수 " + slots.size());
			// PARTNER_LEFT → LOBBY 순서로 보낸다 (클라이언트는 안내를 띄우고 로비로 돌아간 뒤 새 로비 정보를 그린다)
			for (UserService u : remaining) {
				u.WriteOne(Protocol.PARTNER_LEFT + Protocol.SEP_TYPE);
			}
			server.WriteAll(lobbyMsg); // 나간 사람은 이미 목록에서 빠져 있어서 남은 사람에게만 간다
		}
	}

	// 게임 쪽이 startGame() 안에서 부른다: 그 플레이어의 색(C1~)
	public synchronized String getColor(int playerId) {
		Slot s = findSlot(playerId);
		return (s != null) ? s.color : defaultColor(playerId);
	}

	// 게임 쪽이 startGame() 안에서 부른다: 그 플레이어의 시작 무기 종류 번호
	public synchronized int getWeapon(int playerId) {
		Slot s = findSlot(playerId);
		return (s != null) ? s.weapon : Protocol.WEAPON_SHOT;
	}

	// 게임 쪽이 GAMEOVER를 보낸 다음 부른다: 두 명의 준비를 0으로 되돌리고 모두에게 LOBBY
	// (게임 중에 한 명이 나간 경우는 onLeave가 준비 해제와 LOBBY를 처리한다)
	public void onGameEnd() {
		String lobbyMsg;
		synchronized (this) {
			for (Slot s : slots) {
				s.ready = false;
			}
			lobbyMsg = makeLobby();
			System.out.println("게임 종료: 로비로 돌아감. 참가자 수 " + slots.size());
			server.WriteAll(lobbyMsg); // 잠금 안에서 보낸다 (onJoin 주석 참고)
		}
	}

	// ----- 아래는 synchronized 안에서만 부른다 -----

	// LOBBY|ID,닉네임,색,무기,준비;… (ID 순서)
	private String makeLobby() {
		String v = Protocol.SEP_VALUE;
		StringBuilder sb = new StringBuilder(Protocol.LOBBY + Protocol.SEP_TYPE);
		boolean first = true;
		for (int id = 1; id <= 2; id++) {
			Slot s = findSlot(id);
			if (s == null) {
				continue;
			}
			if (!first) {
				sb.append(Protocol.SEP_ITEM);
			}
			first = false;
			sb.append(id).append(v).append(s.user.getUserName()).append(v).append(s.color).append(v).append(s.weapon)
					.append(v).append(s.ready ? 1 : 0);
		}
		return sb.toString();
	}

	// 기본 색: 1번 C1, 2번 C2. 상대가 이미 그 색이면 비어 있는 색 중 번호가 가장 작은 색
	private String defaultColor(int id) {
		String wanted = (id == 2) ? Protocol.CHAR_2 : Protocol.CHAR_1;
		if (!colorUsed(wanted)) {
			return wanted;
		}
		for (String c : COLORS) {
			if (!colorUsed(c)) {
				return c;
			}
		}
		return wanted; // 색이 4개라 여기까지 올 일은 없다
	}

	private boolean colorUsed(String color) {
		for (Slot s : slots) {
			if (s.color.equals(color)) {
				return true;
			}
		}
		return false;
	}

	private static boolean isColor(String c) {
		for (String x : COLORS) {
			if (x.equals(c)) {
				return true;
			}
		}
		return false;
	}

	private static boolean isWeapon(int w) {
		for (int x : WEAPONS) {
			if (x == w) {
				return true;
			}
		}
		return false;
	}

	private Slot findSlot(UserService user) {
		for (Slot s : slots) {
			if (s.user == user) {
				return s;
			}
		}
		return null;
	}

	private Slot findSlot(int playerId) {
		for (Slot s : slots) {
			if (s.user.getPlayerId() == playerId) {
				return s;
			}
		}
		return null;
	}

	private Slot otherSlot(Slot me) {
		for (Slot s : slots) {
			if (s != me) {
				return s;
			}
		}
		return null;
	}

	// 비어 있는 플레이어 번호를 찾는다 (1번이 나갔다가 다시 들어오면 다시 1번을 준다)
	private int emptyId() {
		for (int id = 1; id <= 2; id++) {
			if (findSlot(id) == null) {
				return id;
			}
		}
		return slots.size() + 1; // 여기까지 올 일은 없다 (최대 2명)
	}
}
