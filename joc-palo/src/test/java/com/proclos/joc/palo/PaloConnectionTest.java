/*
 * Copyright (C) 2026 proclos flexco
 *
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */
package com.proclos.joc.palo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;

import com.proclos.joc.IConnection;
import com.proclos.joc.IDatabase;
import com.proclos.joc.JocConnectionProperties;
import com.proclos.joc.JocException;
import com.proclos.joc.palo.http.CubeHandler;

/** Settings, reload, rules and the end of an export, against a stand-in for the server. */
class PaloConnectionTest {

	@Test
	void anEncryptedConnectionIsRefusedNotIgnored() {
		JocConnectionProperties p = JocConnectionProperties.empty().with(JocConnectionProperties.SSL_PREFERRED, "true");
		JocException e = assertThrows(JocException.class, () -> new PaloDriver().connect("joc:palo://127.0.0.1:1", p));
		assertTrue(e.getMessage().contains("sslPreferred"), e.getMessage());
	}

	@Test
	void aFailedReloadKeepsTheDatabases() throws IOException {
		AtomicBoolean broken = new AtomicBoolean();
		try (PaloStub server = new PaloStub((path, p) -> !path.equals("/server/databases") ? "" : broken.get() ? PaloStub.ERROR + "1;bad;broken;\n" : "1;Sales;0;0;1;0;1;\n")) {
			IConnection c = server.connect();
			assertEquals(1, c.getDatabases().length);
			broken.set(true);
			assertThrows(RuntimeException.class, ((Connection) c)::reload);
			assertEquals(1, c.getDatabases().length);
		}
	}

	@Test
	void aRulesIdentifierCantAddParameters() throws IOException {
		List<Map<String, String>> created = new CopyOnWriteArrayList<>();
		try (PaloStub server = new PaloStub((path, p) -> {
			if (path.startsWith("/rule/")) {
				created.add(Map.copyOf(p));
			}
			return LockOrderTest.salesDatabase(path, p);
		})) {
			IDatabase db = server.connect().getDatabaseByName("Sales");
			db.getCubeByName("#_Region_").addRule("['a']=1", true, "x&activate=0 y", "c");
			assertEquals("1", created.getFirst().get("activate"));
			assertEquals("x&activate=0 y", created.getFirst().get("externalIdentifier"));
		}
	}

	@Test
	void anExportEndsWithItsLastCell() {
		assertFalse(CubeHandler.isExportComplete(new String[] { "999999970000", "1000000000000" }), "30,000 cells to go");
		assertTrue(CubeHandler.isExportComplete(new String[] { "1000000000000", "1000000000000" }));
		assertTrue(CubeHandler.isExportComplete(new String[] { "0", "0" }));
	}
}
