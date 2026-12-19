/*
 * Copyright (C) 2026 proclos flexco
 *
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */
package com.proclos.joc.palo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.proclos.joc.IConnection;
import com.proclos.joc.IDatabase.DatabaseType;
import com.proclos.joc.JocConnectionProperties;
import com.proclos.joc.JocException;
import com.proclos.joc.OlapException;

/** {@link Connection#restoreDatabase} against a small stand-in for the server that knows database names only. */
class RestoreDatabaseTest {

	private ServerSocket server;
	private final Map<Integer, String> databases = new ConcurrentHashMap<>(new TreeMap<>(Map.of(1, "Sales", 2, "Other")));
	/** The requests that change something, as {@code destroy 1}. */
	private final List<String> changes = new CopyOnWriteArrayList<>();
	/** The command that fails. */
	private String failing = "";
	private IConnection connection;

	@BeforeEach
	void start() throws IOException {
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
		connection = new PaloDriver().connect(PaloDriver.url("127.0.0.1", String.valueOf(server.getLocalPort())),
				JocConnectionProperties.empty().with(JocConnectionProperties.USER, "admin").with(JocConnectionProperties.PASSWORD, "admin"));
		connection.open();
	}

	@AfterEach
	void stop() throws IOException {
		connection.close();
		server.close();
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

	private synchronized String answer(String request) {
		String path = request.split("\\?")[0];
		Map<String, String> p = new HashMap<>();
		for (String s : request.substring(path.length()).replace("?", "").split("&")) {
			if (s.contains("=")) {
				p.put(s.substring(0, s.indexOf('=')), URLDecoder.decode(s.substring(s.indexOf('=') + 1), StandardCharsets.UTF_8));
			}
		}
		String command = path.substring(path.lastIndexOf('/') + 1);
		int status = 200;
		String body = "1;\n";
		if (command.equals(failing)) {
			status = 400;
			body = "5006;\"it failed\";\"" + command + "\";\n";
		} else if (path.equals("/server/info")) {
			body = "5;1;4;0;0;0;\n";
		} else if (path.equals("/server/login")) {
			body = "sid1;3600;\n";
		} else if (path.equals("/server/databases")) {
			StringBuilder b = new StringBuilder();
			databases.forEach((id, name) -> b.append(id).append(";\"").append(name).append("\";0;0;1;0;1;\n"));
			body = b.toString();
		} else if (path.equals("/database/create")) {
			if (databases.containsValue(p.get("new_name"))) {
				status = 400;
				body = "2001;\"database name already in use\";\"\";\n";
			} else {
				databases.put(9, p.get("new_name"));
				changes.add("create " + p.get("external_identifier"));
				body = "9;\"" + p.get("new_name") + "\";0;0;1;0;1;\n";
			}
		} else if (path.equals("/database/destroy")) {
			databases.remove(Integer.valueOf(p.get("database")));
			changes.add("destroy " + p.get("database"));
		} else if (path.equals("/database/rename")) {
			databases.put(Integer.valueOf(p.get("database")), p.get("new_name"));
			changes.add("rename " + p.get("database"));
		}
		return "HTTP/1.1 " + status + " Text\r\nContent-Length: " + body.length() + "\r\n\r\n" + body;
	}

	private void restore(String name) {
		connection.restoreDatabase(name, DatabaseType.DATABASE_NORMAL, "/shared/a.zip");
	}

	private List<String> known() {
		return Arrays.stream(connection.getDatabases()).map(d -> d.getId() + " " + d.getName()).toList();
	}

	@Test
	void aBackupThatCantBeReadLeavesTheDatabase() {
		failing = "create";
		assertThrows(OlapException.class, () -> restore("Sales"));
		assertEquals(Map.of(1, "Sales", 2, "Other"), databases);
		assertEquals(List.of("2 Other", "1 Sales"), known());
	}

	@Test
	void theOldDatabaseGoesOnlyAfterTheImport() {
		restore("Sales");
		assertEquals(List.of("create /shared/a.zip", "destroy 1", "rename 9"), changes);
		assertEquals(Map.of(9, "Sales", 2, "Other"), databases);
		assertEquals(List.of("2 Other", "9 Sales"), known());
	}

	@Test
	void aNewNameIsImportedDirectly() {
		restore("New");
		assertEquals(List.of("create /shared/a.zip"), changes);
		assertEquals(List.of("9 New", "2 Other", "1 Sales"), known());
	}

	@Test
	void anOldDatabaseThatCantBeDeletedStays() {
		failing = "destroy";
		assertThrows(OlapException.class, () -> restore("Sales"));
		assertEquals("Sales", databases.get(1));
		assertTrue(known().contains("1 Sales"), known().toString());
	}

	@Test
	void aFailedRenameSaysWhereTheDataIs() {
		failing = "rename";
		JocException e = assertThrows(JocException.class, () -> restore("Sales"));
		assertTrue(e.getMessage().contains(databases.get(9)), e.getMessage());
		assertTrue(known().contains("9 " + databases.get(9)), known().toString());
		assertNull(databases.get(1));
	}
}
