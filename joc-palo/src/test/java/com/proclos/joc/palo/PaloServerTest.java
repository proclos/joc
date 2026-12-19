/*
 * Copyright (C) 2026 proclos flexco
 *
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */
package com.proclos.joc.palo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.proclos.joc.IConnection;
import com.proclos.joc.ICube;
import com.proclos.joc.IDatabase;
import com.proclos.joc.IDatabase.DatabaseType;
import com.proclos.joc.IDimension;
import com.proclos.joc.IElement;
import com.proclos.joc.IElement.ElementType;
import com.proclos.joc.ICube.SplashMode;
import com.proclos.joc.JocConnectionProperties;

/**
 * The driver against a real Palo server: {@code PALO_SERVER} is its {@code host:port} (user admin/admin), {@code PALO_SHARED} a
 * directory both see, as {@code local path:path on the server}. Skipped without them. It creates and deletes databases called
 * {@code JocTest…} only.
 */
class PaloServerTest {

	private static final String NAME = "JocTestRestore";
	private IConnection connection;
	private Path local;
	private String remote;

	static IConnection connect() {
		IConnection c = new PaloDriver().connect("joc:palo://" + System.getenv("PALO_SERVER"),
				JocConnectionProperties.empty().with(JocConnectionProperties.USER, "admin").with(JocConnectionProperties.PASSWORD, "admin"));
		c.open();
		return c;
	}

	@BeforeEach
	void start() {
		Assumptions.assumeTrue(System.getenv("PALO_SERVER") != null && System.getenv("PALO_SHARED") != null, "no PALO_SERVER and PALO_SHARED");
		String[] shared = System.getenv("PALO_SHARED").split(":");
		local = Path.of(shared[0]);
		remote = shared[1];
		connection = connect();
		clean();
	}

	@AfterEach
	void stop() {
		if (connection != null) {
			clean();
			connection.close();
		}
	}

	private void clean() {
		for (IDatabase d : connection.getDatabases()) {
			if (d.getName().startsWith("JocTest")) {
				connection.removeDatabase(d);
			}
		}
	}

	private static void write(IDatabase db, double value) {
		ICube cube = db.getCubeByName("Cube");
		cube.loadCells(new IElement[][] { path(db) }, new Object[] { value }, cube.getCellLoadContext(SplashMode.SPLASH_DEFAULT, 1000, false, false), null);
	}

	private static IElement[] path(IDatabase db) {
		return new IElement[] { db.getDimensionByName("Dim").getElementByName("A") };
	}

	private static Object read(IConnection c) {
		IDatabase db = c.getDatabaseByName(NAME);
		assertNotNull(db);
		return db.getCubeByName("Cube").getCell(path(db)).getValue();
	}

	private long count() {
		return Arrays.stream(connection.getDatabases()).filter(d -> d.getName().startsWith("JocTest")).count();
	}

	@Test
	void aRestoreReplacesTheDatabaseOnlyWithAGoodBackup() throws Exception {
		IDatabase db = connection.addDatabase(NAME);
		IDimension dim = db.addDimension("Dim");
		dim.addElements(new String[] { "A" }, new ElementType[] { ElementType.ELEMENT_NUMERIC });
		dim.addAttribute("Title", ElementType.ELEMENT_STRING);
		dim.addAttributeValues(dim.getAttributeByName("Title"), new IElement[] { dim.getElementByName("A") }, new Object[] { "Erster" });
		db.addCube("Cube", new IDimension[] { dim });
		write(db, 10);
		String zip = "joctest" + System.currentTimeMillis() + ".zip"; // the server doesn't overwrite a file
		db.backup(remote + "/" + zip);
		write(db, 99);

		Files.writeString(local.resolve("joctest-bad.zip"), "not a backup");
		assertThrows(RuntimeException.class, () -> connection.restoreDatabase(NAME, DatabaseType.DATABASE_NORMAL, remote + "/joctest-bad.zip"));
		assertEquals(99.0, read(connection), "still there");
		assertEquals(1, count());

		connection.restoreDatabase(NAME, DatabaseType.DATABASE_NORMAL, remote + "/" + zip);
		assertEquals(10.0, read(connection));
		assertEquals(1, count());
		write(connection.getDatabaseByName(NAME), 11);
		connection.save(true);
		IConnection second = connect();
		assertEquals(11.0, read(second), "another session");
		IDimension loaded = second.getDatabaseByName(NAME).getDimensionByName("Dim");
		assertEquals("Erster", loaded.getElementByName("A").getAttributeValue(loaded.getAttributeByName("Title")));
		second.close();
		Files.delete(local.resolve(zip));
		Files.delete(local.resolve("joctest-bad.zip"));
	}
}
