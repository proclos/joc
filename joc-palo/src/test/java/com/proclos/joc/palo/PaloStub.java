/*
 * Copyright (C) 2026 proclos flexco
 *
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */
package com.proclos.joc.palo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BiFunction;

import com.proclos.joc.IConnection;
import com.proclos.joc.JocConnectionProperties;

/** A stand-in for a Palo server: logs in, and answers everything else with what the test returns for path and parameters. */
class PaloStub implements AutoCloseable {

	/** An error answer begins with this. */
	static final String ERROR = "!";

	private final ServerSocket server;
	private final BiFunction<String, Map<String, String>, String> answers;

	PaloStub(BiFunction<String, Map<String, String>, String> answers) throws IOException {
		this.answers = answers;
		server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
		Thread.ofVirtual().start(() -> {
			while (true) {
				try {
					Socket s = server.accept();
					Thread.ofVirtual().start(() -> serve(s));
				} catch (IOException e) {
					return; // closed
				}
			}
		});
	}

	/** An open connection to it. */
	IConnection connect() {
		IConnection c = new PaloDriver().connect(PaloDriver.url("127.0.0.1", String.valueOf(server.getLocalPort())),
				JocConnectionProperties.empty().with(JocConnectionProperties.USER, "admin").with(JocConnectionProperties.PASSWORD, "admin"));
		c.open();
		return c;
	}

	private void serve(Socket s) {
		try (s; BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.US_ASCII))) {
			for (String line; (line = in.readLine()) != null;) {
				for (String header; (header = in.readLine()) != null && !header.isEmpty();) {
					// the request's headers
				}
				s.getOutputStream().write(answer(line.split(" ")[1]).getBytes(StandardCharsets.US_ASCII));
			}
		} catch (IOException e) {
			// the client closed the connection
		}
	}

	private String answer(String request) {
		String path = request.split("\\?")[0];
		Map<String, String> p = new HashMap<>();
		for (String s : request.substring(path.length()).replace("?", "").split("&")) {
			if (s.contains("=")) {
				p.put(s.substring(0, s.indexOf('=')), URLDecoder.decode(s.substring(s.indexOf('=') + 1), StandardCharsets.UTF_8));
			}
		}
		String body = switch (path) {
			case "/server/info" -> "5;1;4;0;0;0;\n";
			case "/server/login" -> "sid1;3600;\n";
			default -> answers.apply(path, p);
		};
		boolean error = body.startsWith(ERROR);
		body = error ? body.substring(1) : body;
		return "HTTP/1.1 " + (error ? "400" : "200") + " Text\r\nContent-Length: " + body.length() + "\r\n\r\n" + body;
	}

	@Override
	public void close() throws IOException {
		server.close();
	}
}
