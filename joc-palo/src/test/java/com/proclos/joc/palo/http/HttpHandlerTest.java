/*
 * Copyright (C) 2026 proclos flexco
 *
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */
package com.proclos.joc.palo.http;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.zip.GZIPOutputStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.proclos.joc.OlapException;
import com.proclos.joc.core.ConnectionConfiguration;
import com.proclos.joc.palo.HttpHandlerInfo;

/** The Palo HTTP client against a server that answers as told: cut answers, errors, closed connections. */
class HttpHandlerTest {

	private ServerSocket server;
	private final Queue<byte[]> answers = new ArrayDeque<>();
	/** One entry per request: the connection's number and the request line. */
	private final List<String> requests = new CopyOnWriteArrayList<>();
	private HttpHandler handler;

	@BeforeEach
	void start() throws IOException {
		server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
		Thread.ofVirtual().start(() -> {
			for (int n = 1;; n++) {
				try {
					Socket s = server.accept();
					int number = n;
					Thread.ofVirtual().start(() -> serve(s, number));
				} catch (IOException e) {
					return;
				}
			}
		});
		ConnectionConfiguration config = new ConnectionConfiguration();
		config.setHost("127.0.0.1");
		config.setPort(String.valueOf(server.getLocalPort()));
		config.setUsername("admin");
		config.setPassword("admin");
		config.setTimeout(5000);
		handler = new HttpHandler(new HttpHandlerInfo(config));
	}

	@AfterEach
	void stop() throws IOException {
		server.close();
	}

	/** Answers the requests of one connection from the queue; an answer cut short, or none, closes it. */
	private void serve(Socket s, int number) {
		try (s) {
			while (true) {
				String line = new HttpParser().readHeaderLine(s.getInputStream());
				if (line.isEmpty()) {
					return;
				}
				requests.add(number + " " + line.split(" ")[1]);
				while (!new HttpParser().readHeaderLine(s.getInputStream()).isEmpty()) {
					// the request's headers
				}
				byte[] answer;
				synchronized (answers) {
					answer = answers.poll();
				}
				if (answer == null) {
					return;
				}
				boolean cut = answer[0] == '!';
				s.getOutputStream().write(answer, cut ? 1 : 0, answer.length - (cut ? 1 : 0));
				s.getOutputStream().flush();
				if (cut) {
					return;
				}
			}
		} catch (IOException e) {
			// the client closed the connection
		}
	}

	private static byte[] answer(int status, String body) {
		byte[] b = body.getBytes(StandardCharsets.UTF_8);
		return ("HTTP/1.1 " + status + " Text\r\nContent-Length: " + b.length + "\r\n\r\n" + body).getBytes(StandardCharsets.UTF_8);
	}

	/** An answer that announces more than it brings. */
	private static byte[] cut(String body) {
		return ("!HTTP/1.1 200 OK\r\nContent-Length: " + (body.length() + 10) + "\r\n\r\n" + body).getBytes(StandardCharsets.UTF_8);
	}

	private String[][] send(String request) {
		return handler.send(new StringBuilder(request), false, false);
	}

	@Test
	void readsAnAnswer() {
		answers.add(answer(200, "1;Österreich;\n2;b;\n"));
		String[][] rows = send("/dimension/elements?database=1");
		assertEquals(2, rows.length);
		assertEquals("Österreich", rows[0][1]);
	}

	@Test
	void readsACompressedAnswerWithUmlauts() throws IOException {
		ByteArrayOutputStream zipped = new ByteArrayOutputStream();
		try (GZIPOutputStream gz = new GZIPOutputStream(zipped)) {
			gz.write("1;Österreich;\n".getBytes(StandardCharsets.UTF_8));
		}
		ByteArrayOutputStream a = new ByteArrayOutputStream();
		a.write("HTTP/1.1 200 OK\r\nContent-Encoding: gzip\r\nTransfer-Encoding: chunked\r\n\r\n".getBytes(StandardCharsets.UTF_8));
		a.write((Integer.toHexString(zipped.size()) + "\r\n").getBytes(StandardCharsets.UTF_8));
		a.write(zipped.toByteArray());
		a.write("\r\n0\r\n\r\n".getBytes(StandardCharsets.UTF_8));
		answers.add(a.toByteArray());
		assertEquals("Österreich", send("/dimension/elements?database=1")[0][1]);
	}

	@Test
	void aReadCutShortIsSentAgainOnANewConnection() {
		answers.add(cut("1;a;\n"));
		answers.add(answer(200, "1;a;\n2;b;\n"));
		assertEquals(2, send("/dimension/elements?database=1").length);
		assertEquals(List.of("1 /dimension/elements?database=1", "2 /dimension/elements?database=1"), requests);
	}

	@Test
	void aReadCutShortTwiceIsAnError() {
		answers.add(cut("1;a;\n"));
		answers.add(cut("1;a;\n"));
		assertThrows(RuntimeException.class, () -> send("/dimension/elements?database=1"));
		assertEquals(2, requests.size());
	}

	@Test
	void aWriteWithoutAnAnswerIsNotSentAgain() {
		HttpHandlerInfo.setReuseSockets(false); // as colibri's OLAP connections set it
		try {
			assertThrows(RuntimeException.class, () -> send("/cell/replace_bulk?database=1&add=1"));
		} finally {
			HttpHandlerInfo.setReuseSockets(true);
		}
		assertEquals(1, requests.size(), "sent twice, the values would be added twice");
	}

	@Test
	void aWriteTakesNoPooledConnection() {
		answers.add(answer(200, "1;\n"));
		answers.add(answer(200, "1;\n"));
		answers.add(answer(200, "1;\n"));
		send("/cube/info?cube=1");
		send("/cube/info?cube=2");
		send("/cube/clear?cube=1");
		assertEquals(List.of("1 /cube/info?cube=1", "1 /cube/info?cube=2", "2 /cube/clear?cube=1"), requests);
	}

	@Test
	void anErrorStatusWithoutABodyIsAnError() {
		answers.add(answer(503, ""));
		OlapException e = assertThrows(OlapException.class, () -> send("/cell/replace_bulk?database=1"));
		assertEquals("503", e.getCode());
	}

	@Test
	void aPaloErrorKeepsItsCodeAndText() {
		answers.add(answer(500, "4004;\"element not found\";\"no such element\";\n"));
		OlapException e = assertThrows(OlapException.class, () -> send("/element/info?element=7"));
		assertEquals("4004", e.getCode());
		assertTrue(e.getMessage().startsWith("element not found"), e.getMessage());
	}

	@Test
	void anInterruptedReadIsAnErrorNotAnEmptyAnswer() {
		answers.add(answer(200, "1;a;\n"));
		answers.add(answer(200, "1;a;\n"));
		Thread.currentThread().interrupt();
		try {
			assertThrows(RuntimeException.class, () -> send("/dimension/elements?database=1"));
		} finally {
			Thread.interrupted();
		}
	}

	@Test
	void theLogHidesPasswordAndSession() {
		String logged = HttpHandler.forLog(new StringBuilder("/server/login?user=admin&password=21232f297a57a5a743894a0e4a801fc3&sid=abc"));
		assertFalse(logged.contains("21232f") || logged.contains("abc"), logged);
		assertArrayEquals(new boolean[] { true, false }, new boolean[] { logged.contains("user=admin"), logged.contains("sid=abc") });
	}
}
