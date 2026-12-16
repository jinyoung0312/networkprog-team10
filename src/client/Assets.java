// Assets.java (그림 파일 로딩과 보관)

package client;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.imageio.ImageIO;

// 그림 파일 경로와 파일 이름은 이 클래스에만 둔다 (assets/README.md 규칙)
// 시작할 때 한 번 읽어 보관하고, 파일이 없으면 null을 돌려준다 (화면은 그때 도형으로 그린다)
public class Assets {

	private static final String DIR = "assets/images/"; // 레포 루트에서 실행하는 기준의 상대 경로

	private static final Map<String, BufferedImage> images = new HashMap<>();
	private static final Map<BufferedImage, BufferedImage> whites = new HashMap<>(); // 그림 → 하얀 실루엣
	private static final Map<String, BufferedImage[]> walks = new HashMap<>(); // "player_C1" → 걷기 프레임들
	private static final int MAX_WALK_FRAMES = 4;

	// 프로그램 시작 시 한 번 부른다
	public static void load() {
		loadOne("player_C1.png");
		loadOne("player_C2.png");
		loadOne("player_C3.png");
		loadOne("player_C4.png");
		loadOne("grave.png");
		loadOne("background.png");
		loadOne("background_night.png"); // 밤 바닥 (없으면 밤에도 낮 바닥)
		loadOne("title_bg.png"); // 화면 배경 (접속·메인, 로비, 랭킹)
		loadOne("lobby_bg.png");
		loadOne("ranking_bg.png");
		loadOne("monster_1.png");
		loadOne("monster_2.png");
		loadOne("monster_3.png");
		loadOne("monster_4.png");
		loadOne("weapon_1.png");
		loadOne("weapon_2.png");
		loadOne("weapon_4.png");
		loadOne("weapon_5.png"); // 파이어 불꽃
		loadOne("weapon_6.png"); // 아이스 입김
		loadOne("gem.png");
		for (int n = 1; n <= 4; n++) { // 캐릭터·몬스터 걷기 프레임 (있는 장수만큼)
			loadWalk("player_C" + n);
			loadWalk("monster_" + n);
		}
		loadWalk("boss_1"); // 보스 걷기 프레임 (없으면 도형으로 그림)
		loadWalk("boss_2");
	}

	// 걷기 프레임: 이름_walk1.png부터 차례로 읽고, 처음으로 없는 번호에서 멈춘다 (assets/README.md 규칙 6)
	// 걷기 프레임은 없어도 되는 그림이라 없을 때 로그를 남기지 않는다
	private static void loadWalk(String base) {
		List<BufferedImage> frames = new ArrayList<>();
		for (int k = 1; k <= MAX_WALK_FRAMES; k++) {
			File f = new File(DIR + base + "_walk" + k + ".png");
			if (!f.exists()) {
				break;
			}
			try {
				BufferedImage img = ImageIO.read(f);
				if (img == null) {
					break;
				}
				frames.add(img);
			} catch (IOException e) {
				System.out.println("그림 읽기 실패: " + f.getPath());
				break;
			}
		}
		if (!frames.isEmpty()) {
			walks.put(base, frames.toArray(new BufferedImage[0]));
		}
	}

	// 몬스터 걷기 프레임. type은 종류 번호 1~4 (없으면 null, 그때는 기본 그림을 쓴다)
	public static BufferedImage[] monsterWalk(int type) {
		return walks.get("monster_" + type);
	}

	// 보스 걷기 프레임. type은 Protocol.BOSS_DASHER(1) / BOSS_JUMPER(2). 없으면 null
	public static BufferedImage[] bossWalk(int type) {
		return walks.get("boss_" + type);
	}

	// 캐릭터 걷기 프레임. 없으면 null (그때는 서 있는 그림을 쓴다)
	public static BufferedImage[] playerWalk(String code) {
		return walks.get("player_" + code);
	}

	private static void loadOne(String fileName) {
		File f = new File(DIR + fileName);
		if (!f.exists()) {
			System.out.println("그림 없음 (도형으로 대신 그림): " + f.getPath());
			return;
		}
		try {
			BufferedImage img = ImageIO.read(f);
			if (img != null) {
				images.put(fileName, img);
			}
		} catch (IOException e) {
			System.out.println("그림 읽기 실패 (도형으로 대신 그림): " + f.getPath());
		}
	}

	// 캐릭터 그림. code는 색 코드 C1~C4 (없으면 null)
	public static BufferedImage player(String code) {
		return images.get("player_" + code + ".png");
	}

	// 몬스터 그림. type은 종류 번호 1~4 (없으면 null)
	public static BufferedImage monster(int type) {
		return images.get("monster_" + type + ".png");
	}

	// 무기 오브젝트 그림. type은 종류 번호 1, 2, 4, 5, 6 (스파크 3은 그림 없이 원으로 그린다. 없으면 null)
	public static BufferedImage weapon(int type) {
		return images.get("weapon_" + type + ".png");
	}

	// 경험치 보석 (없으면 null)
	public static BufferedImage gem() {
		return images.get("gem.png");
	}

	// 쓰러진 플레이어 자리에 그리는 무덤 (두 플레이어 같이 씀. 없으면 null)
	public static BufferedImage grave() {
		return images.get("grave.png");
	}

	// 화면 배경 그림 (없으면 null. 그 화면은 그라데이션과 직접 그린 버튼으로 대신한다)
	public static BufferedImage titleBg() {
		return images.get("title_bg.png");
	}

	public static BufferedImage lobbyBg() {
		return images.get("lobby_bg.png");
	}

	public static BufferedImage rankingBg() {
		return images.get("ranking_bg.png");
	}

	// 얼음·화상 덧칠 그림: 원래 그림 위에 색을 반쯤 섞는다 (투명도는 그대로). 그림마다·색마다 한 번만 만든다
	// (docs/game-design.md 9-4: 그림 파일을 따로 두지 않고 Assets가 만든다)
	private static final Map<BufferedImage, BufferedImage> icy = new HashMap<>();
	private static final Map<BufferedImage, BufferedImage> fiery = new HashMap<>();

	public static BufferedImage frozen(BufferedImage img) {
		return tinted(img, icy, 140, 220, 255, 0.55);
	}

	public static BufferedImage burned(BufferedImage img) {
		return tinted(img, fiery, 255, 120, 30, 0.45);
	}

	private static BufferedImage tinted(BufferedImage img, Map<BufferedImage, BufferedImage> cache,
			int tr, int tg, int tb, double k) {
		BufferedImage t = cache.get(img);
		if (t == null) {
			t = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_ARGB);
			for (int y = 0; y < img.getHeight(); y++) {
				for (int x = 0; x < img.getWidth(); x++) {
					int p = img.getRGB(x, y);
					int a = (p >>> 24) & 0xff;
					int r = (int) (((p >> 16) & 0xff) * (1 - k) + tr * k);
					int g = (int) (((p >> 8) & 0xff) * (1 - k) + tg * k);
					int b = (int) ((p & 0xff) * (1 - k) + tb * k);
					t.setRGB(x, y, (a << 24) | (r << 16) | (g << 8) | b);
				}
			}
			cache.put(img, t);
		}
		return t;
	}

	// 피격 깜빡임용 하얀 실루엣: 같은 모양을 흰색으로 칠한 그림 (그림 파일을 따로 두지 않는다, docs/game-design.md 9-3)
	// 처음 부를 때 한 번 만들어 보관한다. 화면 스레드에서만 부른다
	public static BufferedImage white(BufferedImage img) {
		BufferedImage w = whites.get(img);
		if (w == null) {
			w = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_ARGB);
			for (int y = 0; y < img.getHeight(); y++) {
				for (int x = 0; x < img.getWidth(); x++) {
					int a = (img.getRGB(x, y) >>> 24) & 0xff; // 투명도는 그대로, 색만 흰색
					w.setRGB(x, y, (a << 24) | 0xffffff);
				}
			}
			whites.put(img, w);
		}
		return w;
	}

	// 맵 바닥 타일 (없으면 null)
	public static BufferedImage background() {
		return images.get("background.png");
	}

	public static BufferedImage backgroundNight() {
		return images.get("background_night.png");
	}
}
