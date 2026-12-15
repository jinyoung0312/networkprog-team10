// ServerConnection.java (클라이언트 통신 계층: 접속, 송신, 수신 스레드)

package client.net;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

import common.Protocol;

public class ServerConnection {

	private static final int CONNECT_TIMEOUT_MS = 3000; // 접속 대기 시간

	private Socket socket;
	private BufferedReader in;
	private BufferedWriter out;
	private MessageListener listener;
	private volatile boolean closing = false; // 내가 끊는 중이면 true (끊김 알림을 보내지 않기 위해)

	// 서버에 접속하고 수신 스레드를 시작한다. 실패하면 IOException
	public void connect(String host, MessageListener listener) throws IOException {
		this.listener = listener;
		socket = new Socket();
		socket.connect(new InetSocketAddress(host, Protocol.PORT), CONNECT_TIMEOUT_MS);
		in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
		out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
		Thread receiver = new Thread(this::receiveLoop, "receiver");
		receiver.setDaemon(true); // 창을 닫으면 같이 끝나게 한다
		receiver.start();
	}

	// 메시지 한 줄 전송: 종류|데이터
	// 화면 스레드(키 입력)와 다른 스레드가 동시에 보낼 수 있으므로 synchronized
	public synchronized void send(String type, String data) {
		if (out == null) {
			return;
		}
		String msg = type + Protocol.SEP_TYPE + data;
		try {
			out.write(msg + "\n"); // newLine()은 Windows에서 \r\n이라 쓰지 않는다
			out.flush();
			System.out.println("보냄: " + msg);
		} catch (IOException e) {
			System.out.println("전송 실패: " + e.getMessage());
			// 끊김 처리는 수신 스레드가 readLine 실패로 알아서 한다
		}
	}

	// 접속 종료. QUIT를 보내고 소켓을 닫는다
	public void close() {
		if (socket == null || closing) {
			return;
		}
		closing = true; // QUIT보다 먼저 켠다. 보내는 사이 서버가 먼저 끊어도 "연결이 끊겼습니다"를 띄우지 않게
		send(Protocol.QUIT, "");
		try {
			socket.close();
		} catch (IOException e) {
			// 닫는 중 오류는 무시
		}
	}

	// 수신 스레드: 한 줄씩 읽어 종류와 데이터로 나눈 뒤 listener에 넘긴다
	private void receiveLoop() {
		try {
			while (true) {
				String line = in.readLine();
				if (line == null) {
					break; // 서버가 연결을 끊음
				}
				line = line.trim();
				if (line.isEmpty()) {
					continue;
				}
				String[] args = line.split("\\|", 2);
				String type = args[0];
				String data = (args.length > 1) ? args[1] : "";
				if (!type.equals(Protocol.STATE)) { // STATE는 초당 30번이라 출력하지 않는다
					System.out.println("받음: " + line);
				}
				try {
					listener.onMessage(type, data);
				} catch (RuntimeException e) {
					// 메시지 하나 처리하다 오류가 나도 수신은 계속한다
					System.out.println("메시지 처리 오류 (" + line + "): " + e);
				}
			}
		} catch (IOException e) {
			if (!closing) {
				System.out.println("수신 오류: " + e.getMessage());
			}
		}
		if (!closing) {
			closing = true;
			listener.onDisconnected();
		}
	}
}
