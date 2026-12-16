// GameClient.java (클라이언트 진입점: 창, 화면 전환, 서버 메시지 처리)

package client;

import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;

import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import client.net.MessageListener;
import client.net.ServerConnection;
import common.Protocol;

public class GameClient extends JFrame implements MessageListener {

	// 창 안쪽(화면) 크기. 배경 그림(1440×966)과 가로세로 비율을 맞췄다
	private static final int WIDTH = 960;
	private static final int HEIGHT = 644;

	// 화면 이름 (CardLayout)
	private static final String SCREEN_CONNECT = "connect";
	private static final String SCREEN_LOBBY = "lobby";
	private static final String SCREEN_GAME = "game";
	private static final String SCREEN_RANKING = "ranking";

	private final CardLayout cards = new CardLayout();
	private final JPanel root = new JPanel(cards);
	private final ConnectPanel connectPanel;
	private final LobbyPanel lobbyPanel = new LobbyPanel();
	private final GamePanel gamePanel = new GamePanel();
	private final RankingPanel rankingPanel = new RankingPanel();

	private volatile ServerConnection conn = null; // 접속 중이 아니면 null
	private int myId = 0; // JOIN_OK로 받은 내 플레이어 ID
	private volatile LobbyState lastLobby = new LobbyState(); // 마지막으로 받은 LOBBY (게임 화면의 색에 씀)

	public static void main(String[] args) {
		Assets.load(); // 그림은 시작할 때 한 번 읽는다
		SwingUtilities.invokeLater(() -> new GameClient().setVisible(true));
	}

	public GameClient() {
		super("네트워크프로그래밍 10조");
		// 랭킹은 서버에 기록이 있다
		// 타이틀에서는 잠깐 접속해 RANK만 받아 오고(rankingFromTitle), 로비에서는 지금 연결로 받는다
		connectPanel = new ConnectPanel(this::connect, this::rankingFromTitle, this::dispose);
		gamePanel.setOnToLobby(this::backToLobby);
		lobbyPanel.setOnRanking(() -> showRanking(SCREEN_LOBBY));
		root.add(connectPanel, SCREEN_CONNECT);
		root.add(lobbyPanel, SCREEN_LOBBY);
		root.add(gamePanel, SCREEN_GAME);
		root.add(rankingPanel, SCREEN_RANKING);
		setContentPane(root);

		root.setPreferredSize(new Dimension(WIDTH, HEIGHT));
		pack(); // 창 테두리를 뺀 안쪽이 WIDTH×HEIGHT가 되게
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

	// 타이틀의 랭킹 버튼: 게임 참가(JOIN) 없이 서버에 잠깐 접속해 RANK_REQ만 보내고, RANK를 받으면 끊는다
	// 게임용 연결(conn)과는 따로 만든다. 답이 RANK_WAIT_MS 안에 없으면 못 불러온 것으로 본다
	private static final int RANK_WAIT_MS = 3000;
	private int rankTicket = 0; // 랭킹을 다시 열면 늘린다. 이전 요청의 늦은 답은 무시하기 위해 (EDT에서만 읽고 씀)

	private void rankingFromTitle(String host) {
		int ticket = ++rankTicket;
		rankingPanel.setMessage("불러오는 중...", "");
		rankingPanel.setOnBack(() -> {
			rankTicket++; // 뒤로 가면 진행 중이던 요청의 답은 버린다
			cards.show(root, SCREEN_CONNECT);
		});
		cards.show(root, SCREEN_RANKING);

		new Thread(() -> {
			ServerConnection c = new ServerConnection();
			AtomicBoolean done = new AtomicBoolean(false);
			// 결과를 화면에 한 번만 반영하고 연결을 닫는다
			BiConsumer<String, String> finish = (title, sub) -> {
				if (!done.compareAndSet(false, true)) {
					return;
				}
				c.close();
				SwingUtilities.invokeLater(() -> {
					if (ticket == rankTicket) {
						rankingPanel.setMessage(title, sub);
					}
				});
			};
			try {
				c.connect(host, new MessageListener() {
					@Override
					public void onMessage(String type, String data) {
						if (type.equals(Protocol.RANK)) {
							if (done.compareAndSet(false, true)) {
								c.close();
								SwingUtilities.invokeLater(() -> {
									if (ticket == rankTicket) {
										rankingPanel.setRanks(data.trim());
									}
								});
							}
						} else if (type.equals(Protocol.JOIN_FAIL)) {
							// 연결이 너무 많으면(참가 2 + 랭킹 2를 넘으면) 서버가 접속 단계에서 거절한다
							finish.accept("서버에 자리가 없어요", "접속한 사람이 많아요. 잠시 뒤 다시 눌러 주세요");
						}
					}

					@Override
					public void onDisconnected() {
						finish.accept("랭킹을 불러오지 못했어요", "서버와 연결이 끊겼어요");
					}
				});
			} catch (IOException e) {
				finish.accept("서버에 접속할 수 없어요", "서버 주소를 확인해 주세요");
				return;
			}
			c.send(Protocol.RANK_REQ, "");
			try {
				Thread.sleep(RANK_WAIT_MS);
			} catch (InterruptedException e) {
				// 무시
			}
			finish.accept("랭킹을 불러오지 못했어요", "서버가 답하지 않아요");
		}, "title-ranking").start();
	}

	// 랭킹 화면 보여 주기 (로비에서). back: 뒤로 버튼을 누르면 돌아갈 화면
	// RANK_REQ를 보내고 화면을 먼저 연다. RANK가 오면 표를 채운다
	private void showRanking(String back) {
		ServerConnection c = conn;
		if (c == null) {
			return;
		}
		rankingPanel.setMessage("불러오는 중...", "");
		rankingPanel.setOnBack(() -> cards.show(root, back));
		cards.show(root, SCREEN_RANKING);
		c.send(Protocol.RANK_REQ, "");
	}

	// 접속 화면에서 플레이(또는 접속)를 눌렀을 때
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
		case Protocol.JOIN_OK: { // 참가 승인 → 로비 화면으로
			myId = Integer.parseInt(data.trim());
			ServerConnection c = conn;
			SwingUtilities.invokeLater(() -> {
				setTitle("네트워크프로그래밍 10조 - 플레이어 " + myId);
				lobbyPanel.start(c, myId);
				cards.show(root, SCREEN_LOBBY);
			});
			break;
		}
		case Protocol.LOBBY: { // 로비 정보 → 다 만든 뒤 통째로 바꿔 끼우고 로비 화면 갱신
			LobbyState ls = LobbyState.parse(data);
			lastLobby = ls;
			// 게임 중에 오는 LOBBY는 보관만 된다 (로비로 돌아갈 때 이 값으로 그린다: 결과 창의 "로비로", PARTNER_LEFT)
			SwingUtilities.invokeLater(() -> lobbyPanel.update(ls));
			break;
		}
		case Protocol.PARTNER_LEFT:
			// 상대가 나감 → 안내를 띄우고 로비로 (서버는 게임을 이미 멈췄고, 이어서 LOBBY를 보낸다)
			SwingUtilities.invokeLater(() -> {
				// 게임 중(레벨업 창 포함)이었으면 로비로. 로비·랭킹 화면이면 그대로
				// 결과 창을 보고 있었으면 결과는 끝까지 볼 수 있게 그대로 둔다 (서버는 GAMEOVER 때 이미 로비 상태)
				// "로비로"를 누르면 로비 아래 안내 줄에 같은 안내가 보인다
				if (gamePanel.isShowing() && !gamePanel.isShowingResult()) {
					backToLobby();
				}
				if (gamePanel.isShowingResult()) {
					gamePanel.setPartnerLeft(); // 결과 창 아래에도 알린다
				}
				// 안내는 로비로 돌린 뒤에 띄운다
				// backToLobby가 게임 전에 받은(상대가 아직 있는) LOBBY로 화면을 갱신하면서
				// "새 상대가 들어왔다"고 보고 안내를 지우는 일이 없게
				lobbyPanel.showNotice("상대방이 연결을 종료하였습니다");
			});
			break;
		case Protocol.READY_FAIL:
			SwingUtilities.invokeLater(() -> lobbyPanel.onReadyFail(data.trim()));
			break;
		case Protocol.JOIN_FAIL: {
			String msg = data.equals(Protocol.FAIL_FULL) ? "이미 두 명이 접속해 있습니다"
					: "참가할 수 없습니다 (" + data + ")";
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
			int timeLimit = (v.length >= 3) ? Integer.parseInt(v[2].trim()) : 600;
			ServerConnection c = conn;
			LobbyState ls = lastLobby; // STATE에는 색이 없어서, 시작 직전 마지막 LOBBY의 색으로 그린다
			// 지난 판의 화면 상태는 여기(수신 스레드)에서 비운다. 바로 뒤에 오는 STATE도 이 스레드가 넣으므로
			// 화면 스레드의 startGame()이 늦게 돌아도 새 판의 첫 STATE를 지우지 않는다
			gamePanel.clearState();
			SwingUtilities.invokeLater(() -> {
				cards.show(root, SCREEN_GAME);
				gamePanel.startGame(c, myId, mapW, mapH, timeLimit, ls);
			});
			break;
		}
		case Protocol.LEVELUP: {
			// LEVELUP|레벨,후보1,후보2,후보3[,레벨1,레벨2,레벨3[,종류[,제한시간]]] → 레벨업(보물상자) 선택 창
			String[] v = data.split(Protocol.SEP_VALUE);
			if (v.length >= 4) {
				int level = Integer.parseInt(v[0].trim());
				String[] cands = { v[1].trim(), v[2].trim(), v[3].trim() };
				int[] levels = null; // 후보별 지금 레벨 (없으면 카드에 표시 안 함)
				if (v.length >= 7) {
					levels = new int[] { Integer.parseInt(v[4].trim()), Integer.parseInt(v[5].trim()),
							Integer.parseInt(v[6].trim()) };
				}
				boolean isChest = v.length >= 8 && Integer.parseInt(v[7].trim()) == Protocol.PICK_CHEST;
				// 고를 수 있는 시간(초). 없으면 0 = 표시 안 함
				int pickSec = (v.length >= 9) ? Integer.parseInt(v[8].trim()) : 0;
				int[] lv = levels;
				SwingUtilities.invokeLater(() -> gamePanel.showLevelUp(level, cands, lv, isChest, pickSec));
			}
			break;
		}
		case Protocol.RESUME: // 두 명 모두 골랐음 → 창 닫기
			SwingUtilities.invokeLater(gamePanel::hideLevelUp);
			break;
		case Protocol.GAMEOVER:
			// GAMEOVER|결과,생존시간,처치수,레벨,ID,처치,피해,ID,처치,피해 → 결과 창
			// (뒤의 통계는 docs/game-design.md 6-1. 바로 뒤에 LOBBY가 와서 로비는 미리 갱신된다)
			SwingUtilities.invokeLater(() -> gamePanel.showResult(data));
			break;
		case Protocol.RANK: // RANK|순위,팀,결과,생존시간,처치수;… (기록이 없으면 RANK|)
			SwingUtilities.invokeLater(() -> rankingPanel.setRanks(data.trim()));
			break;
		case Protocol.STATE:
			gamePanel.setState(GameState.parse(data)); // 다 만든 뒤 통째로 바꿔 끼운다
			break;
		default:
			System.out.println("처리하지 않는 메시지: " + type);
		}
	}

	// 결과 창에서 "로비로"를 눌렀을 때 (화면 스레드). 서버는 이미 로비 상태이고, 마지막 LOBBY로 로비 화면이 갱신돼 있다
	private void backToLobby() {
		gamePanel.stopGame();
		lobbyPanel.update(lastLobby);
		cards.show(root, SCREEN_LOBBY);
	}

	// 서버와 연결이 끊겼을 때 (수신 스레드에서 불린다)
	@Override
	public void onDisconnected() {
		conn = null;
		lastLobby = new LobbyState();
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
