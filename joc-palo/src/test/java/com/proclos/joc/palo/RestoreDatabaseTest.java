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

import java.io.IOException;
import java.util.Arrays;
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
import com.proclos.joc.JocException;
import com.proclos.joc.OlapException;

/** {@link Connection#restoreDatabase} against a small stand-in for the server that knows database names only. */
class RestoreDatabaseTest {

	private PaloStub server;
	private final Map<Integer, String> databases = new ConcurrentHashMap<>(new TreeMap<>(Map.of(1, "Sales", 2, "Other")));
	/** The requests that change something, as {@code destroy 1}. */
	private final List<String> changes = new CopyOnWriteArrayList<>();
	/** The command that fails. */
	private String failing = "";
	private IConnection connection;

	@BeforeEach
	void start() throws IOException {
		server = new PaloStub(this::answer);
		connection = server.connect();
	}

	@AfterEach
	void stop() throws IOException {
		connection.close();
		server.close();
	}

	private synchronized String answer(String path, Map<String, String> p) {
		String command = path.substring(path.lastIndexOf('/') + 1);
		if (command.equals(failing)) {
			return PaloStub.ERROR + "5006;\"it failed\";\"" + command + "\";\n";
		}
		switch (path) {
			case "/server/databases" -> {
				StringBuilder b = new StringBuilder();
				databases.forEach((id, name) -> b.append(id).append(";\"").append(name).append("\";0;0;1;0;1;\n"));
				return b.toString();
			}
			case "/database/create" -> {
				if (databases.containsValue(p.get("new_name"))) {
					return PaloStub.ERROR + "2001;\"database name already in use\";\"\";\n";
				}
				databases.put(9, p.get("new_name"));
				changes.add("create " + p.get("external_identifier"));
				return "9;\"" + p.get("new_name") + "\";0;0;1;0;1;\n";
			}
			case "/database/destroy" -> {
				databases.remove(Integer.valueOf(p.get("database")));
				changes.add("destroy " + p.get("database"));
			}
			case "/database/rename" -> {
				databases.put(Integer.valueOf(p.get("database")), p.get("new_name"));
				changes.add("rename " + p.get("database"));
			}
			default -> {
			}
		}
		return "1;\n";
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
