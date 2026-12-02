// UiFont.java (화면 글꼴)

package client;

import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

// 모든 화면이 같은 글꼴을 쓰도록 한곳에서 만든다
// Windows에서 Java 기본 글꼴(SansSerif)은 한글을 굴림으로 대신 그리는데, 작은 크기에서 '없', '얻' 같은
// 글자가 깨져 보였다. 그래서 설치되어 있으면 맑은 고딕을 쓰고, 없으면 기본 글꼴을 쓴다
public final class UiFont {

	// 앞에 있는 것부터 찾는다 (Windows, macOS, 리눅스 순)
	private static final String[] PREFERRED = { "Malgun Gothic", "맑은 고딕", "Apple SD Gothic Neo", "NanumGothic",
			"Noto Sans CJK KR" };
	private static final String FAMILY = pickFamily();

	private UiFont() {
	}

	// style: Font.PLAIN / Font.BOLD, size: 글자 크기(pt)
	public static Font of(int style, int size) {
		return new Font(FAMILY, style, size);
	}

	private static String pickFamily() {
		try {
			Set<String> installed = new HashSet<>(Arrays.asList(
					GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
			for (String name : PREFERRED) {
				if (installed.contains(name)) {
					return name;
				}
			}
		} catch (Exception e) {
			// 글꼴 목록을 못 읽으면 기본 글꼴로
		}
		return Font.SANS_SERIF;
	}
}
