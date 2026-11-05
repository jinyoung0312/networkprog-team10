// GameClient.java (클라이언트 진입점: 창, 화면 전환, 서버 메시지 처리)

package client;

import java.awt.CardLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;

import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import client.net.MessageListener;
import client.net.ServerConnection;
import common.Protocol;

public class GameClient extends JFrame implements MessageListener {

	private static final int WIDTH = 960;
	private static final int HEIGHT = 640;

	// 화면 이름 (CardLayout)
	private static final String SCREEN_CONNECT = "connect";
	private static final String SCREEN_GAME = "game";
	// TODO: 11주차 로비 화면, 12주차 레벨업 선택 창·결과 화면, 13주차 랭킹 화면

	private final CardLayout cards = new CardLayout();
	private final JPanel root = new JPanel(cards);
	private final ConnectPanel connectPanel;
	private final GamePanel gamePanel = new GamePanel();

	private volatile ServerConnection conn = null; // 접속 중이 아니면 null
	private int myId = 0; // JOIN_OK로 받은 내 플레이어 ID

	public static void main(String[] args) {
		Assets.load(); // 그림은 시작할 때 한 번 읽는다
		SwingUtilities.invokeLater(() -> new GameClient().setVisible(true));
	}

	public GameClient() {
		super("네트워크프로그래밍 10조");
		connectPanel = new ConnectPanel(this::connect);
		root.add(connectPanel, SCREEN_CONNECT);
		root.add(gamePanel, SCREEN_GAME);
		setContentPane(root);

		setSize(WIDTH, HEIGHT);
		setLocationByPlatform(true); // 두 개를 띄워도 겹치지 않게
		setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
		addWindowListener(new WindowAdapter() {
			@Override
			public void windowClosing(WindowEvent e) {
				ServerConnection c = conn;
				if (c != null) {
					c.close(); // QUIT를 보내고 끊는다
				}
			}

			@Override
			public void windowClosed(WindowEvent e) {
				System.exit(0);
			}
		});
	}

	// 접속 화면에서 게임 시작을 눌렀을 때
	// 접속은 시간이 걸릴 수 있어서 화면이 멈추지 않도록 별도 스레드에서 한다
	private void connect(String host) {
		new Thread(() -> {
			ServerConnection c = new ServerConnection();
			try {
				c.connect(host, this);
			} catch (IOException e) {
				System.out.println("접속 실패: " + e.getMessage());
				SwingUtilities.invokeLater(() -> {
					connectPanel.setStatus("서버에 접속할 수 없습니다");
					connectPanel.setWaiting(false);
				});
				return;
			}
			conn = c;
			c.send(Protocol.JOIN, "");
		}).start();
	}

	// 서버 메시지 처리 (수신 스레드에서 불린다)
	@Override
	public void onMessage(String type, String data) {
		switch (type) {
		case Protocol.JOIN_OK:
			myId = Integer.parseInt(data.trim());
			SwingUtilities.invokeLater(() -> {
				setTitle("네트워크프로그래밍 10조 - 플레이어 " + myId);
				// 10주차 임시: 로비 없이 상대가 들어오면 바로 START가 온다
				connectPanel.setStatus("접속 완료 (플레이어 " + myId + "). 상대를 기다리는 중...");
			});
			break;
		case Protocol.JOIN_FAIL: {
			String msg = data.equals(Protocol.FAIL_FULL) ? "이미 두 명이 접속해 있습니다" : "참가할 수 없습니다 (" + data + ")";
			disconnect();
			SwingUtilities.invokeLater(() -> {
				connectPanel.setStatus(msg);
				connectPanel.setWaiting(false);
			});
			break;
		}
		case Protocol.START: { // START|맵너비,맵높이,제한시간
			String[] v = data.split(Protocol.SEP_VALUE);
			int mapW = Integer.parseInt(v[0].trim());
			int mapH = Integer.parseInt(v[1].trim());
			ServerConnection c = conn;
			SwingUtilities.invokeLater(() -> {
				cards.show(root, SCREEN_GAME);
				gamePanel.startGame(c, myId, mapW, mapH);
			});
			break;
		}
		case Protocol.STATE:
			gamePanel.setState(GameState.parse(data)); // 다 만든 뒤 통째로 바꿔 끼운다
			break;
		default:
			System.out.println("처리하지 않는 메시지: " + type);
		}
	}

	// 서버와 연결이 끊겼을 때 (수신 스레드에서 불린다)
	@Override
	public void onDisconnected() {
		conn = null;
		SwingUtilities.invokeLater(() -> {
			gamePanel.stopGame();
			cards.show(root, SCREEN_CONNECT);
			connectPanel.setWaiting(false);
			connectPanel.setStatus("서버와 연결이 끊겼습니다");
			JOptionPane.showMessageDialog(this, "서버와 연결이 끊겼습니다", "연결 종료", JOptionPane.WARNING_MESSAGE);
		});
	}

	// 내가 접속을 끊는다
	private void disconnect() {
		ServerConnection c = conn;
		conn = null;
		if (c != null) {
			c.close();
		}
	}
}
