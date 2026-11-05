// Assets.java (그림 파일 로딩과 보관)

package client;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

import javax.imageio.ImageIO;

// 그림 파일 경로와 파일 이름은 이 클래스에만 둔다 (assets/README.md 규칙)
// 시작할 때 한 번 읽어 보관하고, 파일이 없으면 null을 돌려준다 (화면은 그때 도형으로 그린다)
public class Assets {

	private static final String DIR = "assets/images/"; // 레포 루트에서 실행하는 기준의 상대 경로

	private static final Map<String, BufferedImage> images = new HashMap<>();

	// 프로그램 시작 시 한 번 부른다
	public static void load() {
		loadOne("player_C1.png");
		loadOne("player_C2.png");
		loadOne("background.png");
		// TODO: 11주차 monster_1~3, weapon_1~2, 12주차 gem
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

	// 캐릭터 그림. code는 C1, C2 (없으면 null)
	public static BufferedImage player(String code) {
		return images.get("player_" + code + ".png");
	}

	// 맵 바닥 타일 (없으면 null)
	public static BufferedImage background() {
		return images.get("background.png");
	}
}
