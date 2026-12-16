// RankingStore.java (기록 파일 저장과 랭킹 조회)

package server;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

import common.Protocol;

// 끝난 게임의 기록을 파일에 한 줄씩 쌓고, RANK_REQ가 오면 상위 10개를 RANK 형식으로 돌려준다
// GameServer가 한 번 만들어 들고 있는다. addRecord는 게임 루프 스레드, topRanks는 UserService 스레드에서
// 불리므로 둘 다 synchronized
public class RankingStore {

	public static final int TOP_N = 10; // 랭킹에 보여 줄 개수
	private static final String FILE_NAME = "ranking.txt"; // 서버를 실행한 폴더에 만든다

	// 기록 하나: 플레이어 1·2 닉네임, 결과(CLEAR/FAIL), 생존 시간(초), 처치 수, 도달 레벨
	private static class Record {
		final String name1, name2, result;
		final int timeSec, kills, level;

		Record(String name1, String name2, String result, int timeSec, int kills, int level) {
			this.name1 = name1;
			this.name2 = name2;
			this.result = result;
			this.timeSec = timeSec;
			this.kills = kills;
			this.level = level;
		}

		// 파일 한 줄: 민우,진영,CLEAR,600,812,19 (닉네임에는 , ; | 가 들어갈 수 없다 - LobbyManager가 막음)
		String toLine() {
			String v = Protocol.SEP_VALUE;
			return name1 + v + name2 + v + result + v + timeSec + v + kills + v + level;
		}

		// 파일 한 줄 → 기록. 형식이 틀린 줄은 null
		static Record parse(String line) {
			String[] v = line.split(Protocol.SEP_VALUE, -1);
			if (v.length < 6) {
				return null;
			}
			try {
				return new Record(v[0], v[1], v[2], Integer.parseInt(v[3].trim()), Integer.parseInt(v[4].trim()),
						Integer.parseInt(v[5].trim()));
			} catch (NumberFormatException e) {
				return null;
			}
		}

		// 팀 이름: 두 닉네임을 +로 잇는다 (한 명이면 그 닉네임만)
		String team() {
			if (name1.isEmpty()) {
				return name2;
			}
			if (name2.isEmpty()) {
				return name1;
			}
			return name1 + "+" + name2;
		}
	}

	private final Path file;
	private final List<Record> records = new ArrayList<>(); // 생존 시간 → 처치 수 순으로 내림차순 정렬된 상태 유지

	public RankingStore() {
		this(Paths.get(FILE_NAME));
	}

	// 테스트할 때 다른 파일을 쓰도록 경로를 받는 생성자
	public RankingStore(Path file) {
		this.file = file;
		load();
	}

	// 서버가 시작할 때 파일에 있던 기록을 읽어 온다. 파일이 없으면 기록 0개로 시작
	private void load() {
		if (!Files.exists(file)) {
			System.out.println("랭킹 파일 없음, 새로 시작: " + file.toAbsolutePath());
			return;
		}
		try (BufferedReader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			String line;
			int bad = 0;
			while ((line = in.readLine()) != null) {
				if (line.isBlank()) {
					continue;
				}
				Record r = Record.parse(line);
				if (r == null) {
					bad++;
				} else {
					insertSorted(r);
				}
			}
			String skipped = bad > 0 ? " (형식이 틀린 줄 " + bad + "개 건너뜀)" : "";
			System.out.println("랭킹 기록 " + records.size() + "개 읽음" + skipped);
		} catch (IOException e) {
			System.out.println("랭킹 파일 읽기 실패: " + e.getMessage());
		}
	}

	// 게임이 정상적으로 끝났을 때 GameServer.endGame()이 부른다 (GAMEOVER를 보낸 직후, 게임 루프 스레드)
	// 파일 끝에 한 줄 덧붙이고, 메모리의 목록에도 정렬된 자리에 넣는다
	public synchronized void addRecord(String name1, String name2, String result, int timeSec, int kills, int level) {
		Record r = new Record(clean(name1), clean(name2), result, timeSec, kills, level);
		insertSorted(r);
		try (BufferedWriter out = Files.newBufferedWriter(file, StandardCharsets.UTF_8, StandardOpenOption.CREATE,
				StandardOpenOption.APPEND)) {
			out.write(r.toLine());
			out.newLine();
		} catch (IOException e) {
			// 파일에 못 써도 이번 서버 실행 동안은 메모리 목록으로 랭킹을 보여 준다
			System.out.println("랭킹 파일 저장 실패: " + e.getMessage());
		}
		System.out.println("랭킹 기록 저장: " + r.toLine());
	}

	// RANK_REQ를 받았을 때 UserService가 부른다. 상위 10개를 RANK의 데이터 부분 형식으로 돌려준다
	// 예: "1,민우+진영,CLEAR,600,812;2,민우+진영,FAIL,431,520" (기록이 없으면 빈 문자열)
	public synchronized String topRanks() {
		StringBuilder sb = new StringBuilder();
		String v = Protocol.SEP_VALUE;
		for (int i = 0; i < records.size() && i < TOP_N; i++) {
			Record r = records.get(i);
			if (i > 0) {
				sb.append(Protocol.SEP_ITEM);
			}
			sb.append(i + 1).append(v).append(r.team()).append(v).append(r.result).append(v).append(r.timeSec)
					.append(v).append(r.kills);
		}
		return sb.toString();
	}

	// 정렬된 목록의 알맞은 자리에 넣는다: 생존 시간이 길수록, 같으면 처치 수가 많을수록 앞
	// 둘 다 같으면 먼저 들어온 기록이 앞에 남는다
	private void insertSorted(Record r) {
		int i = 0;
		while (i < records.size() && !isBetter(r, records.get(i))) {
			i++;
		}
		records.add(i, r);
	}

	private static boolean isBetter(Record a, Record b) {
		if (a.timeSec != b.timeSec) {
			return a.timeSec > b.timeSec;
		}
		return a.kills > b.kills;
	}

	// 혹시 구분 문자가 섞여 들어와도 파일 형식이 깨지지 않게 지운다 (닉네임 검사를 통과했다면 바뀌는 것 없음)
	private static String clean(String name) {
		if (name == null) {
			return "";
		}
		return name.replace(Protocol.SEP_VALUE, "").replace(Protocol.SEP_ITEM, "").replace(Protocol.SEP_TYPE, "")
				.replace("+", "").trim();
	}
}
