// ConnectPanel.java (접속 화면: 서버 주소 입력, 게임 시작 버튼)

package client;

import java.awt.Color;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.function.Consumer;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;

public class ConnectPanel extends JPanel {

	private final JTextField hostField = new JTextField("localhost", 16);
	private final JButton startButton = new JButton("게임 시작");
	private final JLabel statusLabel = new JLabel(" ");

	// onStart: 게임 시작을 눌렀을 때 입력한 서버 주소를 받아 접속을 시작하는 쪽 (GameClient)
	public ConnectPanel(Consumer<String> onStart) {
		setLayout(new GridBagLayout());
		setBackground(new Color(30, 32, 40));

		JLabel title = new JLabel("2인 협동 서바이벌");
		title.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 32));
		title.setForeground(Color.WHITE);

		JLabel hostLabel = new JLabel("서버 주소");
		hostLabel.setForeground(Color.LIGHT_GRAY);

		statusLabel.setForeground(new Color(255, 200, 120));

		GridBagConstraints c = new GridBagConstraints();
		c.gridx = 0;
		c.gridy = 0;
		c.gridwidth = 2;
		c.insets = new Insets(0, 0, 30, 0);
		add(title, c);

		c.gridy = 1;
		c.gridwidth = 1;
		c.insets = new Insets(5, 5, 5, 5);
		add(hostLabel, c);
		c.gridx = 1;
		add(hostField, c);

		c.gridx = 0;
		c.gridy = 2;
		c.gridwidth = 2;
		c.insets = new Insets(15, 5, 5, 5);
		add(startButton, c);

		c.gridy = 3;
		add(statusLabel, c);

		startButton.addActionListener(e -> {
			String host = hostField.getText().trim();
			if (host.isEmpty()) {
				host = "localhost";
				hostField.setText(host);
			}
			setWaiting(true);
			setStatus("서버에 접속하는 중...");
			onStart.accept(host);
		});
		hostField.addActionListener(e -> startButton.doClick()); // 엔터로도 시작
	}

	// 접속 시도~게임 시작 전까지는 버튼과 입력칸을 잠근다
	public void setWaiting(boolean waiting) {
		startButton.setEnabled(!waiting);
		hostField.setEnabled(!waiting);
	}

	public void setStatus(String text) {
		statusLabel.setText(text);
	}
}
