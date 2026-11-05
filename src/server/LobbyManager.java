// LobbyManager.java (로비 처리)

package server;

import java.util.Vector;

import common.Protocol;
import server.GameServer.UserService;

// 참가(JOIN), 준비(READY), 퇴장을 처리하고 게임 시작 시점을 정한다
// 여러 UserService 스레드가 동시에 부르므로 메서드를 synchronized로 둔다
public class LobbyManager {

	private final GameServer server;
	private final Vector<UserService> players = new Vector<>(); // 참가(JOIN_OK)한 플레이어

	// 서버가 시작할 때 new LobbyManager(this)로 한 번 만든다
	public LobbyManager(GameServer server) {
		this.server = server;
	}

	// JOIN을 받았을 때: 플레이어 ID(1 또는 2)를 배정해 JOIN_OK를 보낸다
	// 인원 초과는 GameServer가 접속 단계에서 이미 거절하므로 여기서는 확인하지 않는다
	public synchronized void onJoin(UserService user) {
		if (players.contains(user)) {
			System.out.println("이미 참가한 플레이어의 JOIN 무시: ID " + user.getPlayerId());
			return;
		}
		int id = emptyId();
		user.setPlayerId(id); // JOIN_OK를 보내기 전에 ID를 넣는다
		players.add(user);
		user.WriteOne(Protocol.JOIN_OK + Protocol.SEP_TYPE + id);
		System.out.println("참가 승인: 플레이어 " + id + ". 현재 참가자 수 " + players.size());

		// 10주차 임시: 로비 없이 두 명이 모이면 바로 시작한다
		// TODO: 11주차 로비가 생기면 LOBBY 전송으로 바꾸고, 시작은 onReady에서 두 명 모두 준비됐을 때 한다
		if (players.size() == 2) {
			server.startGame();
		}
	}

	// READY를 받았을 때. data 예: "진영,C1,1"
	public synchronized void onReady(UserService user, String data) {
		// TODO: 11주차 - 닉네임 확인(READY_FAIL), 캐릭터·준비 저장, LOBBY 전송, 두 명 모두 준비면 startGame()
	}

	// QUIT를 받았거나 연결이 끊겼을 때
	public synchronized void onLeave(UserService user) {
		if (!players.removeElement(user)) {
			return; // JOIN_OK 전에 나간 연결은 참가자가 아니므로 할 일이 없다
		}
		System.out.println("참가자 퇴장: 플레이어 " + user.getPlayerId() + ". 현재 참가자 수 " + players.size());
		// TODO: 13주차 - 남은 플레이어에게 PARTNER_LEFT, 이어서 LOBBY 전송
	}

	// 비어 있는 플레이어 번호를 찾는다 (1번이 나갔다가 다시 들어오면 다시 1번을 준다)
	private int emptyId() {
		for (int id = 1; id <= 2; id++) {
			boolean used = false;
			for (UserService u : players) {
				if (u.getPlayerId() == id) {
					used = true;
				}
			}
			if (!used) {
				return id;
			}
		}
		return players.size() + 1; // 여기까지 올 일은 없다 (최대 2명)
	}
}
