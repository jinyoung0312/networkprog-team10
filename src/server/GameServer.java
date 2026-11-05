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

	private static final int PORT = 30000; // 서버 포트번호
	private static final int MAX_USER = 2; // 2인 협동 게임이므로 최대 접속자 수는 2명

	private ServerSocket listener; // 서버소켓
	private Vector<UserService> UserVec = new Vector<>(); // 접속한 플레이어(UserService)를 저장하는 벡터

	public static void main(String[] args) {
		GameServer server = new GameServer();
		server.start();
	}

	// 서버소켓을 만들고 클라이언트 접속을 계속 받는다
	public void start() {
		try {
			listener = new ServerSocket(PORT); // 서버 소켓 생성
		} catch (IOException e) {
			System.out.println("서버 시작 실패: " + e.getMessage());
			return;
		}
		System.out.println("Game Server Running.. (port " + PORT + ")");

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

	// 접속한 모든 플레이어에게 메시지 전송 (나중에 게임 루프의 STATE 전송 등에서 사용)
	public void WriteAll(String msg) {
		// 전송 중 누가 퇴장해도 문제없도록 현재 접속자 목록을 복사해서 순회한다
		UserService[] users = UserVec.toArray(new UserService[0]);
		for (int i = 0; i < users.length; i++) {
			users[i].WriteOne(msg);
		}
	}

	// 플레이어 1명당 생성되는 스레드
	// run()의 readLine()에서 대기하다가 한 줄(메시지 1개)이 들어오면 처리한다
	class UserService extends Thread {
		private BufferedReader in;
		private BufferedWriter out;
		private Socket client_socket; // 클라이언트와 통신하는 소켓객체
		private String UserName = ""; // TODO: READY에서 닉네임이 확정되면 저장

		public UserService(Socket client_socket) throws IOException {
			this.client_socket = client_socket;
			in = new BufferedReader(new InputStreamReader(client_socket.getInputStream(), StandardCharsets.UTF_8)); // 소켓 입력 스트림
			out = new BufferedWriter(new OutputStreamWriter(client_socket.getOutputStream(), StandardCharsets.UTF_8)); // 소켓 출력 스트림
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
			// TODO: 남은 플레이어에게 PARTNER_LEFT, LOBBY 전송 (P2 연결 끊김 처리)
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

					// TODO: common.Protocol 상수가 확정되면 메시지 종류별로 처리
					// switch (type) {
					// case Protocol.JOIN: ...
					// case Protocol.READY: ...
					// case Protocol.INPUT: ...
					// }
				} catch (IOException e) {
					System.out.println("in.readLine() error");
					logout();
					break;
				}
			}
		}
	}
}
