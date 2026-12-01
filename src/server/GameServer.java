// GameServer.java (2인 협동 서바이벌 게임 서버)

package server;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.Vector;

import common.Protocol;

public class GameServer {

	private static final int MAX_USER = 2; // 2인 협동 게임이므로 최대 접속자 수는 2명

	private ServerSocket listener; // 서버소켓
	private Vector<UserService> UserVec = new Vector<>(); // 접속한 플레이어(UserService)를 저장하는 벡터
	private LobbyManager lobby = new LobbyManager(this); // 로비 처리 (채민우)
	private volatile GameLoop game = null; // 진행 중인 게임 (게임 중이 아니면 null)

	public static void main(String[] args) {
		GameServer server = new GameServer();
		server.start();
	}

	// 서버소켓을 만들고 클라이언트 접속을 계속 받는다
	public void start() {
		try {
			listener = new ServerSocket(Protocol.PORT); // 서버 소켓 생성
		} catch (IOException e) {
			System.out.println("서버 시작 실패: " + e.getMessage());
			return;
		}
		System.out.println("Game Server Running.. (port " + Protocol.PORT + ")");

		while (true) {
			try {
				System.out.println("Waiting clients ...");
				Socket client_socket = listener.accept(); // accept가 일어나기 전까지는 무한 대기
				if (UserVec.size() >= MAX_USER) { // 이미 2명이 접속해 있으면 더 받지 않는다
					System.out.println("정원 초과로 접속 거부 " + client_socket);
					rejectFull(client_socket);
					continue;
				}
				System.out.println("새로운 참가자 from " + client_socket);
				UserService new_user = new UserService(client_socket); // 플레이어 1명당 스레드 1개
				UserVec.add(new_user);
				System.out.println("사용자 입장. 현재 참가자 수 " + UserVec.size());
				new_user.start();
			} catch (IOException e) {
				System.out.println("!!!! accept 에러 발생... !!!!");
				if (listener.isClosed()) {
					break; // 서버소켓이 닫혔으면 접속 받기 종료
				}
			}
		}
	}

	// 정원 초과 접속자: JOIN 한 줄을 받은 뒤 JOIN_FAIL|FULL을 보내고 연결을 끊는다
	// accept 루프가 멈추지 않도록 별도 스레드에서 처리한다
	private void rejectFull(Socket socket) {
		new Thread(() -> {
			try (socket) { // 끝나면 소켓을 닫는다
				socket.setSoTimeout(3000); // JOIN은 3초까지만 기다린다
				BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
				BufferedWriter out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
				try {
					in.readLine(); // 보통 JOIN|. 내용과 상관없이 거절한다
				} catch (SocketTimeoutException e) {
					// JOIN이 오지 않아도 거절 메시지는 보낸다
				}
				out.write(Protocol.JOIN_FAIL + Protocol.SEP_TYPE + Protocol.FAIL_FULL + "\n");
				out.flush();
			} catch (IOException e) {
				System.out.println("접속 거부 처리 중 오류: " + e.getMessage());
			}
		}).start();
	}

	// 게임 시작. LobbyManager가 두 명 모두 준비됐을 때 부른다 (10주차 임시: 두 명 모두 JOIN했을 때)
	// 참가한(ID가 있는) 플레이어로 게임 루프를 만들고, START를 보낸 뒤 루프를 시작한다
	public synchronized void startGame() {
		if (game != null && game.isRunning()) {
			System.out.println("이미 게임 중이라 startGame 무시");
			return;
		}
		UserService[] users = UserVec.toArray(new UserService[0]);
		int count = 0;
		int[] ids = new int[users.length];
		for (UserService u : users) {
			if (u.getPlayerId() > 0) { // JOIN_OK 전인 연결은 빼고
				ids[count++] = u.getPlayerId();
			}
		}
		if (count == 0) {
			System.out.println("참가한 플레이어가 없어 startGame 무시");
			return;
		}
		ids = java.util.Arrays.copyOf(ids, count);
		int[] weapons = new int[count]; // 플레이어별 시작 무기 (로비에서 고른 값)
		for (int i = 0; i < count; i++) {
			weapons[i] = lobby.getWeapon(ids[i]);
		}
		game = new GameLoop(this, ids, weapons);
		// START|맵너비,맵높이,제한시간
		WriteAll(Protocol.START + Protocol.SEP_TYPE + GameLoop.MAP_W + Protocol.SEP_VALUE + GameLoop.MAP_H
				+ Protocol.SEP_VALUE + GameLoop.TIME_LIMIT_SEC);
		game.start();
	}

	// 게임이 정상적으로 끝났을 때(클리어·게임 오버) 게임 루프가 부른다
	// 게임 루프는 이것을 부르기 전에 isRunning()이 false가 되게 해 둔다 (로비에서 바로 다시 준비하면 startGame()이 받아들이도록)
	// result: CLEAR/FAIL, timeSec: 생존 시간(초), kills: 팀 처치 수, level: 도달 레벨
	public void endGame(String result, int timeSec, int kills, int level) {
		String v = Protocol.SEP_VALUE;
		String msg = Protocol.GAMEOVER + Protocol.SEP_TYPE + result + v + timeSec + v + kills + v + level;
		System.out.println("게임 종료: " + msg);
		WriteAll(msg); // GAMEOVER|결과,생존시간,처치수,레벨
		// TODO: 13주차 RankingStore에 기록 저장 (채민우가 RankingStore를 만들면 주석을 푼다)
		// ranking.addRecord(userName(1), userName(2), result, timeSec, kills, level);
		lobby.onGameEnd(); // 두 명의 준비를 0으로 되돌리고 LOBBY 전송
	}

	// 이 플레이어 ID의 닉네임 (접속해 있지 않으면 빈 문자열). 기록 저장에 쓴다
	private String userName(int playerId) {
		UserService[] users = UserVec.toArray(new UserService[0]);
		for (UserService u : users) {
			if (u.getPlayerId() == playerId) {
				return u.getUserName();
			}
		}
		return "";
	}

	// 접속한 모든 플레이어에게 메시지 전송 (게임 루프의 STATE 전송 등에서 사용)
	public void WriteAll(String msg) {
		// 전송 중 누가 퇴장해도 문제없도록 현재 접속자 목록을 복사해서 순회한다
		UserService[] users = UserVec.toArray(new UserService[0]);
		for (int i = 0; i < users.length; i++) {
			users[i].WriteOne(msg);
		}
	}

	// 이 플레이어 ID의 플레이어에게만 메시지 전송 (게임 루프의 LEVELUP 전송 등에서 사용)
	public void writeToPlayer(int playerId, String msg) {
		UserService[] users = UserVec.toArray(new UserService[0]);
		for (UserService u : users) {
			if (u.getPlayerId() == playerId) {
				u.WriteOne(msg);
				return;
			}
		}
		System.out.println("보낼 플레이어가 없음: ID " + playerId);
	}

	// 플레이어 1명당 생성되는 스레드
	// run()의 readLine()에서 대기하다가 한 줄(메시지 1개)이 들어오면 처리한다
	class UserService extends Thread {
		private BufferedReader in;
		private BufferedWriter out;
		private Socket client_socket; // 클라이언트와 통신하는 소켓객체
		private String UserName = ""; // 닉네임. READY에서 확정되면 LobbyManager가 넣는다
		private int playerId = 0; // 플레이어 ID (1 또는 2). 0이면 아직 참가(JOIN_OK) 전

		public UserService(Socket client_socket) throws IOException {
			this.client_socket = client_socket;
			in = new BufferedReader(new InputStreamReader(client_socket.getInputStream(), StandardCharsets.UTF_8)); // 소켓 입력 스트림
			out = new BufferedWriter(new OutputStreamWriter(client_socket.getOutputStream(), StandardCharsets.UTF_8)); // 소켓 출력 스트림
		}

		// 플레이어 ID는 로비 처리(LobbyManager)가 JOIN_OK를 보내기 전에 넣고, 게임 로직이 읽는다
		public void setPlayerId(int id) {
			playerId = id;
		}

		public int getPlayerId() {
			return playerId;
		}

		// 닉네임은 로비 처리(LobbyManager)가 READY에서 확정되면 넣고, 퇴장 로그·랭킹 저장에서 읽는다
		public void setUserName(String name) {
			UserName = name;
		}

		public String getUserName() {
			return UserName;
		}

		// 퇴장 처리. 수신 오류와 송신 오류 양쪽에서 호출될 수 있으므로 한 번만 처리되게 한다
		public void logout() {
			if (!UserVec.removeElement(this)) {
				return; // 이미 퇴장 처리됨
			}
			try {
				client_socket.close(); // 소켓을 닫으면 in, out 스트림도 함께 닫힌다
			} catch (IOException e) {
				e.printStackTrace();
			}
			System.out.println("사용자 퇴장 " + UserName + ". 현재 참가자 수 " + UserVec.size());
			// QUIT와 연결 끊김 모두 여기를 지나므로, 로비 처리에 알리는 것도 여기서 한 번만 한다
			// (남은 플레이어에게 PARTNER_LEFT, LOBBY를 보내는 일은 LobbyManager가 한다)
			lobby.onLeave(this);
			// TODO: 게임 중에 한 명이 나가면 게임 종료 후 로비로 (13주차, 연결 끊김 처리)
			GameLoop g = game;
			if (UserVec.isEmpty() && g != null && g.isRunning()) {
				g.stopLoop(); // 모두 나갔으면 게임 루프도 멈춘다
			}
		}

		// 이 플레이어에게 메시지 한 줄 전송
		// 게임 루프 스레드와 UserService 스레드가 동시에 보낼 수 있으므로 out 단위로 동기화한다
		public void WriteOne(String msg) {
			synchronized (out) {
				try {
					out.write(msg + "\n");
					out.flush();
				} catch (IOException e) {
					System.out.println("out.write() error");
					logout();
				}
			}
		}

		public void run() {
			while (true) {
				try {
					String msg = in.readLine(); // 클라이언트로부터 한 줄 읽기
					if (msg == null) { // 클라이언트가 연결을 끊음
						System.out.println("클라이언트 연결 종료 " + client_socket);
						logout();
						break;
					}
					msg = msg.trim();
					if (msg.isEmpty()) {
						continue;
					}

					// 메시지 형식: 종류|데이터
					String[] args = msg.split("\\|", 2);
					String type = args[0];
					String data = (args.length > 1) ? args[1] : "";
					System.out.println("[" + type + "] " + data); // 받은 메시지를 화면에 출력

					// 메시지 종류만 보고 담당 처리로 넘긴다. 데이터를 나누는 일은 받는 쪽이 한다
					switch (type) {
					case Protocol.JOIN: // 참가 요청 → 로비 처리
						lobby.onJoin(this);
						break;
					case Protocol.READY: // 닉네임·캐릭터·준비 → 로비 처리
						lobby.onReady(this, data);
						break;
					case Protocol.INPUT: { // 이동 방향 → 게임 로직 (방향만 저장, 이동은 게임 루프가 계산)
						GameLoop g = game;
						if (g != null && g.isRunning()) {
							g.onInput(getPlayerId(), data);
						} else {
							System.out.println("게임 중이 아니라 INPUT 무시");
						}
						break;
					}
					case Protocol.SELECT: { // 레벨업 후보 선택 → 게임 로직 (번호만 저장, 적용은 게임 루프가 한다)
						GameLoop g = game;
						if (g != null && g.isRunning()) {
							g.onSelect(getPlayerId(), data);
						} else {
							System.out.println("게임 중이 아니라 SELECT 무시");
						}
						break;
					}
					case Protocol.RANK_REQ: // 랭킹 요청 → 참가(JOIN_OK)한 플레이어에게만 RANK로 답장
						if (getPlayerId() > 0) {
							// TODO: 13주차 RankingStore를 만들면 ranking.topRanks()로 바꾼다. 지금은 기록 없음(RANK|)
							WriteOne(Protocol.RANK + Protocol.SEP_TYPE + "");
						} else {
							System.out.println("참가 전이라 RANK_REQ 무시");
						}
						break;
					case Protocol.QUIT: // 나가기
						logout();
						return; // 소켓을 닫았으므로 수신 스레드 종료
					default: // 모르는 종류는 무시하고 로그만 남긴다
						System.out.println("알 수 없는 메시지 무시: " + msg);
					}
				} catch (IOException e) {
					System.out.println("in.readLine() error");
					logout();
					break;
				}
			}
		}
	}
}
