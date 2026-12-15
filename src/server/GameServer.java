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
import java.util.concurrent.LinkedBlockingQueue;

import common.Protocol;

public class GameServer {

	private static final int MAX_USER = 2; // 2인 협동 게임이므로 참가(JOIN_OK)할 수 있는 사람은 2명
	// 동시에 받을 수 있는 연결 수: 참가자 2명 + 타이틀에서 랭킹만 보는 연결 2개 (랭킹 연결은 3초 안에 끊긴다)
	// 랭킹만 보는 연결이 참가 자리를 차지하지 않게, 참가 인원은 JOIN을 받을 때 따로 센다
	private static final int MAX_CONN = MAX_USER + 2;
	private final Object joinLock = new Object(); // 두 연결이 동시에 JOIN해도 참가 인원을 넘지 않게
	// 한 연결에 보내지 못하고 쌓인 메시지가 이만큼(STATE 약 5초 분량)이면 받지 않는 연결로 보고 끊는다
	private static final int MAX_QUEUED = 150;
	private static final int SEND_DRAIN_MS = 500; // 퇴장할 때 남은 메시지(JOIN_FAIL 등)를 보내도록 기다리는 시간
	// 참가(JOIN_OK) 전 연결이 이만큼 아무것도 보내지 않으면 끊는다 (접속만 하고 멈춘 연결이 연결 칸을 계속 차지하지 않게)
	// 게임 클라이언트는 접속하자마자 JOIN을, 타이틀의 랭킹 연결은 RANK_REQ를 보내고 3초 안에 끊으므로 넉넉하다
	private static final int PRE_JOIN_TIMEOUT_MS = 10000;

	private ServerSocket listener; // 서버소켓
	private Vector<UserService> UserVec = new Vector<>(); // 접속한 플레이어(UserService)를 저장하는 벡터
	private LobbyManager lobby = new LobbyManager(this); // 로비 처리 (채민우)
	private RankingStore ranking = new RankingStore(); // 기록 저장·랭킹 조회 (채민우)
	private volatile GameLoop game = null; // 진행 중인 게임 (게임 중이 아니면 null)
	// 게임을 시작할 때의 닉네임 (인덱스 = 플레이어 ID 1, 2). 기록 저장에 쓴다
	// 끝나는 순간 한 명이 나가도 그 사람의 닉네임이 기록에서 빠지지 않게, 끝날 때가 아니라 시작할 때 읽어 둔다
	private volatile String[] gameNames = { "", "", "" };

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
				if (UserVec.size() >= MAX_CONN) { // 연결이 너무 많으면 더 받지 않는다 (참가 인원은 JOIN에서 센다)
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

	// 연결 수 초과 접속자: JOIN 한 줄을 받은 뒤 JOIN_FAIL|FULL을 보내고 연결을 끊는다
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

	// 게임 시작. LobbyManager가 두 명 모두 준비됐을 때 부른다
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
		if (count < MAX_USER) { // 시작하는 순간 한 명이 나갔으면 혼자 시작하지 않는다
			System.out.println("참가한 플레이어가 2명이 아니라 startGame 무시");
			return;
		}
		ids = java.util.Arrays.copyOf(ids, count);
		int[] weapons = new int[count]; // 플레이어별 시작 무기 (로비에서 고른 값)
		for (int i = 0; i < count; i++) {
			weapons[i] = lobby.getWeapon(ids[i]);
		}
		gameNames = new String[] { "", userName(1), userName(2) };
		game = new GameLoop(this, ids, weapons);
		// START|맵너비,맵높이,제한시간
		WriteAll(Protocol.START + Protocol.SEP_TYPE + GameLoop.MAP_W + Protocol.SEP_VALUE + GameLoop.MAP_H
				+ Protocol.SEP_VALUE + GameLoop.TIME_LIMIT_SEC);
		game.start();
	}

	// 게임이 정상적으로 끝났을 때(클리어·게임 오버) 게임 루프가 부른다
	// 게임 루프는 이것을 부르기 전에 isRunning()이 false가 되게 해 둔다 (로비에서 바로 다시 준비하면 startGame()이 받아들이도록)
	// result: CLEAR/FAIL, timeSec: 생존 시간(초), kills: 팀 처치 수, level: 도달 레벨
	// stats: 플레이어별 통계 "ID,처치수,피해량,ID,처치수,피해량" (결과 화면 통계, P3. 기록 파일에는 넣지 않는다)
	public void endGame(String result, int timeSec, int kills, int level, String stats) {
		String v = Protocol.SEP_VALUE;
		String msg = Protocol.GAMEOVER + Protocol.SEP_TYPE + result + v + timeSec + v + kills + v + level + v + stats;
		System.out.println("게임 종료: " + msg);
		WriteAll(msg); // GAMEOVER|결과,생존시간,처치수,레벨,ID,처치수,피해량,ID,처치수,피해량
		// 닉네임은 게임을 시작할 때 읽어 둔 값을 쓴다 (끝나는 순간 나갔거나, 로비로 돌아가 닉네임을 바꿨어도 그 판의 이름으로)
		String[] names = gameNames;
		String name1 = names[1];
		String name2 = names[2];
		// 준비 해제를 기록 저장보다 먼저: 저장이 느려도 준비가 1로 남아 한 명만 준비해서 시작되는 일이 없게
		lobby.onGameEnd(); // 두 명의 준비를 0으로 되돌리고 LOBBY 전송
		ranking.addRecord(name1, name2, result, timeSec, kills, level); // 기록 파일에 저장
	}

	// 참가한 플레이어가 나갔을 때: 게임 중이면 GAMEOVER·기록 없이 게임 루프를 멈춘다
	// 마지막 틱이 끝날 때까지 기다려서, 게임 메시지(STATE, LEVELUP 등)가 PARTNER_LEFT보다 늦게 가지 않게 한다
	private void stopGame() {
		GameLoop g;
		synchronized (this) { // startGame()과 겹치지 않게
			g = game;
			if (g != null) {
				g.stopLoop();
			}
		}
		if (g != null) {
			try {
				g.join(1000); // 전송이 막혀 있어도 퇴장 처리는 계속되도록 1초까지만 기다린다
			} catch (InterruptedException e) {
				System.out.println("게임 루프 종료 대기 중단");
			}
		}
	}

	// 참가(JOIN_OK)한 플레이어 수. 랭킹만 보는 연결(ID 0)은 세지 않는다
	private int joinedCount() {
		int n = 0;
		for (UserService u : UserVec.toArray(new UserService[0])) {
			if (u.getPlayerId() > 0) {
				n++;
			}
		}
		return n;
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

	// 참가(JOIN_OK)한 모든 플레이어에게 메시지 전송 (LOBBY, START, STATE, GAMEOVER 등)
	// 랭킹만 보는 연결과 아직 JOIN을 처리하기 전인 연결(ID 0)에는 보내지 않는다
	// (게임 중 타이틀에서 랭킹을 열면 그 연결에 STATE가 가거나, 막 접속한 세 번째 클라이언트가 START를 받지 않게)
	public void WriteAll(String msg) {
		// 전송 중 누가 퇴장해도 문제없도록 현재 접속자 목록을 복사해서 순회한다
		UserService[] users = UserVec.toArray(new UserService[0]);
		for (int i = 0; i < users.length; i++) {
			if (users[i].getPlayerId() > 0) {
				users[i].WriteOne(msg);
			}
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

		// 보내기는 플레이어마다 따로 둔 송신 스레드가 한다. WriteOne은 대기열에 넣기만 하고 바로 돌아온다
		// (게임 루프가 직접 쓰면, 받지 않는 클라이언트 때문에 TCP 버퍼가 찼을 때 write에서 멈춰 동료의 게임까지 멈춘다)
		private final LinkedBlockingQueue<String> sendQueue = new LinkedBlockingQueue<>();
		private final String closeMark = new String("송신 끝"); // 대기열에 넣으면 송신 스레드가 끝난다 (== 비교용)
		private final Thread sender;
		private volatile boolean closed = false; // 연결을 닫았으면 true (더 넣지 않는다)

		public UserService(Socket client_socket) throws IOException {
			this.client_socket = client_socket;
			in = new BufferedReader(new InputStreamReader(client_socket.getInputStream(), StandardCharsets.UTF_8)); // 소켓 입력 스트림
			out = new BufferedWriter(new OutputStreamWriter(client_socket.getOutputStream(), StandardCharsets.UTF_8)); // 소켓 출력 스트림
			client_socket.setSoTimeout(PRE_JOIN_TIMEOUT_MS); // 참가하면 JOIN 분기에서 0(제한 없음)으로 되돌린다
			sender = new Thread(this::sendLoop, "sender");
			sender.setDaemon(true);
			sender.start();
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

		// 퇴장 처리. 이 플레이어의 수신 스레드(run)에서만 부른다
		// joinLock: 접속 목록에서 빠진 뒤 로비에서 빠지기 전(게임을 멈추느라 최대 1초)에 새 JOIN이 들어오면
		// 빈자리로 잘못 세어 ID 3을 받을 수 있으므로, 퇴장 처리가 끝날 때까지 JOIN을 기다리게 한다
		public void logout() {
			synchronized (joinLock) {
				if (!UserVec.removeElement(this)) {
					return; // 이미 퇴장 처리됨
				}
				// 대기열에 남은 메시지(예: JOIN_FAIL)를 보낸 뒤 닫는다. 보내기가 막혀 있으면 오래 기다리지 않는다
				sendQueue.offer(closeMark);
				try {
					sender.join(SEND_DRAIN_MS);
				} catch (InterruptedException e) {
					// 기다리지 않고 닫는다
				}
				closeSocket(); // 소켓을 닫으면 in, out 스트림도 함께 닫히고, 막혀 있던 송신 스레드도 끝난다
				System.out.println("사용자 퇴장 " + UserName + ". 현재 접속 수 " + UserVec.size());
				// 참가(JOIN_OK)한 플레이어가 나가면 게임을 먼저 멈춘다. 랭킹만 보고 나간 연결(ID 0)은 게임과 상관없다
				if (getPlayerId() > 0) {
					stopGame();
				}
				// QUIT와 연결 끊김 모두 여기를 지나므로, 로비 처리에 알리는 것도 여기서 한 번만 한다
				// (남은 플레이어에게 PARTNER_LEFT, LOBBY를 보내는 일은 LobbyManager가 한다)
				lobby.onLeave(this);
			}
		}

		// 이 플레이어에게 메시지 한 줄 전송: 대기열에 넣기만 한다 (실제로 보내는 일은 sendLoop)
		// 여러 스레드(게임 루프, 수신 스레드들)가 불러도 넣은 순서대로 간다
		// 너무 많이 쌓였으면 받지 않는 연결(잠자기, 네트워크 끊김 등)로 보고 소켓을 닫는다
		// 그러면 이 플레이어의 수신 스레드가 readLine 오류로 logout()을 불러 보통 퇴장처럼 처리된다
		public void WriteOne(String msg) {
			if (closed) {
				return;
			}
			if (sendQueue.size() >= MAX_QUEUED) {
				System.out.println("보내지 못한 메시지가 " + MAX_QUEUED + "개 쌓여 연결을 끊음 " + client_socket);
				closeSocket();
				return;
			}
			sendQueue.offer(msg);
		}

		// 송신 스레드: 대기열에서 하나씩 꺼내 보낸다. 받지 않는 클라이언트 때문에 write에서 멈춰도 이 스레드만 멈춘다
		private void sendLoop() {
			try {
				while (true) {
					String msg = sendQueue.take();
					if (msg == closeMark) {
						return; // 퇴장 처리: 남은 메시지를 다 보냈다
					}
					out.write(msg + "\n");
					out.flush();
				}
			} catch (IOException e) {
				if (!closed) {
					System.out.println("out.write() error");
				}
				// 여기서 바로 퇴장 처리하지 않고 소켓만 닫는다. 수신 스레드가 readLine 오류로 logout()을 부른다
				closeSocket();
			} catch (InterruptedException e) {
				// 끝낸다
			}
		}

		// 소켓을 닫는다 (여러 번 불러도 된다)
		private void closeSocket() {
			closed = true;
			try {
				client_socket.close();
			} catch (IOException e) {
				// 닫는 중 오류는 무시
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
					case Protocol.JOIN: { // 참가 요청 → 로비 처리. 이미 2명이 참가해 있으면 거절하고 끊는다
						boolean full;
						synchronized (joinLock) { // onJoin이 ID를 넣을 때까지 다른 JOIN이 끼어들지 않게
							full = getPlayerId() == 0 && joinedCount() >= MAX_USER;
							if (!full) {
								lobby.onJoin(this);
							}
						}
						if (full) {
							System.out.println("참가 인원 초과로 JOIN 거절 " + client_socket);
							WriteOne(Protocol.JOIN_FAIL + Protocol.SEP_TYPE + Protocol.FAIL_FULL);
							logout();
							return; // 소켓을 닫았으므로 수신 스레드 종료
						}
						if (getPlayerId() > 0) {
							client_socket.setSoTimeout(0); // 참가했으면 로비·게임에서 오래 조용해도 끊지 않는다
						}
						break;
					}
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
					case Protocol.RANK_REQ: // 랭킹 요청 → 요청한 연결에 RANK로 답장 (타이틀에서는 JOIN 없이 보내므로 참가 전에도 답한다)
						WriteOne(Protocol.RANK + Protocol.SEP_TYPE + ranking.topRanks()); // 기록이 없으면 RANK|
						break;
					case Protocol.QUIT: // 나가기
						logout();
						return; // 소켓을 닫았으므로 수신 스레드 종료
					default: // 모르는 종류는 무시하고 로그만 남긴다
						System.out.println("알 수 없는 메시지 무시: " + msg);
					}
				} catch (SocketTimeoutException e) {
					// 참가 전 연결만 시간 제한이 있다 (참가하면 0으로 되돌림)
					System.out.println("참가 전 연결이 " + PRE_JOIN_TIMEOUT_MS / 1000 + "초 동안 조용해서 끊음 " + client_socket);
					logout();
					break;
				} catch (IOException e) {
					System.out.println("in.readLine() error");
					logout();
					break;
				} catch (RuntimeException e) {
					// 메시지 하나를 처리하다 예상하지 못한 오류가 나도 이 플레이어의 수신은 계속한다
					System.out.println("메시지 처리 오류: " + e);
					e.printStackTrace();
				}
			}
		}
	}
}
