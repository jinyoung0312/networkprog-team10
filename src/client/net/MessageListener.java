// MessageListener.java (서버 메시지를 받을 쪽이 구현하는 인터페이스)

package client.net;

// ServerConnection의 수신 스레드가 부른다 (Swing EDT가 아니므로 화면을 바꿀 때는 invokeLater를 쓴다)
public interface MessageListener {

	// 서버에서 메시지 한 줄을 받았을 때. type은 종류, data는 | 뒤 부분
	void onMessage(String type, String data);

	// 서버와 연결이 끊겼을 때 (내가 끊은 경우는 부르지 않는다)
	void onDisconnected();
}
