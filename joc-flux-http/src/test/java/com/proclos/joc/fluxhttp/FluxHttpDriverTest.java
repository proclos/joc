/*
 * JOC (Java OLAP Connectivity) -- fluxolap-server driver
 * Copyright (C) 2026 proclos flexco, Wien, Austria
 *
 * Licensed under either of the MIT License (LICENSE-MIT) or the Apache License, Version 2.0 (LICENSE-APACHE), at your
 * option.
 *
 * SPDX-License-Identifier: MIT OR Apache-2.0
 */

package com.proclos.joc.fluxhttp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.proclos.joc.IAttribute;
import com.proclos.joc.ICell;
import com.proclos.joc.ICellsExporter;
import com.proclos.joc.IConnection;
import com.proclos.joc.ICube;
import com.proclos.joc.IDatabase;
import com.proclos.joc.IDimension;
import com.proclos.joc.IDimension.DimensionType;
import com.proclos.joc.IElement;
import com.proclos.joc.IElement.ElementType;
import com.proclos.joc.JocCapability;
import com.proclos.joc.JocConnectionProperties;
import com.proclos.joc.JocDriverManager;
import com.proclos.joc.JocUnsupportedException;
import com.proclos.joc.OlapException;
import com.proclos.joc.StaleElementException;
import com.proclos.joc.VirtualElement;
import com.proclos.joc.core.CellExportContext;
import com.proclos.joc.core.CellLoadContext;
import com.proclos.joc.ICube.CellsExportType;
import com.proclos.joc.ICube.SplashMode;

/**
 * The driver end to end against a real fluxolap server: the binary named by {@code FLUXOLAP_SERVER} (e.g.
 * {@code native/fluxolap/target/release/fluxolap}), started on 127.0.0.1 with a data directory of its own. Skipped without
 * it.
 */
class FluxHttpDriverTest {

	private static Process server;
	private static Path dataDir;
	private static int port;
	private static String serverBinary;

	private IConnection connection;
	private IDatabase db;

	@BeforeAll
	static void startServer() throws Exception {
		serverBinary = System.getenv("FLUXOLAP_SERVER");
		Assumptions.assumeTrue(serverBinary != null && Files.isExecutable(Path.of(serverBinary)), "FLUXOLAP_SERVER names no fluxolap binary");
		dataDir = Files.createTempDirectory("flux-http-test");
		start();
	}

	private static void start() throws Exception {
		try (ServerSocket s = new ServerSocket(0)) {
			port = s.getLocalPort();
		}
		ProcessBuilder pb = new ProcessBuilder(serverBinary);
		pb.environment().put("FLUXOLAP_HOST", "127.0.0.1");
		pb.environment().put("FLUXOLAP_PORT", String.valueOf(port));
		pb.environment().put("FLUXOLAP_DATA_DIR", dataDir.toString());
		pb.environment().put("FLUXOLAP_UI_DIR", "");
		pb.redirectErrorStream(true).redirectOutput(dataDir.resolveSibling(dataDir.getFileName() + ".log").toFile());
		server = pb.start();
		long until = System.currentTimeMillis() + 20_000;
		while (true) {
			try (Socket ignored = new Socket("127.0.0.1", port)) {
				return;
			} catch (IOException e) {
				if (System.currentTimeMillis() > until || !server.isAlive()) {
					throw new IllegalStateException("fluxolap did not start", e);
				}
				Thread.sleep(50);
			}
		}
	}

	private static void stop() throws InterruptedException {
		if (server != null) {
			server.destroy(); // SIGTERM: the server saves and stops
			if (!server.waitFor(30, TimeUnit.SECONDS)) {
				server.destroyForcibly();
			}
		}
	}

	@AfterAll
	static void stopServer() throws Exception {
		stop();
		if (dataDir != null) {
			try (Stream<Path> files = Files.walk(dataDir)) {
				files.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
			}
		}
	}

	private static IConnection connect() {
		IConnection c = JocDriverManager.getConnection(FluxHttpDriver.url("127.0.0.1", port), JocConnectionProperties.empty());
		c.open();
		return c;
	}

	@BeforeEach
	void sales() {
		connection = connect();
		String name = "Sales" + System.nanoTime();
		db = connection.addDatabase(name);
		IDimension region = db.addDimension("Region");
		region.addElements(new String[] { "North", "South", "Total" }, new ElementType[] { ElementType.ELEMENT_NUMERIC, ElementType.ELEMENT_NUMERIC, ElementType.ELEMENT_CONSOLIDATED });
		region.addConsolidations(new com.proclos.joc.IConsolidation[] { region.newConsolidation(e(region, "Total"), e(region, "North"), 1),
				region.newConsolidation(e(region, "Total"), e(region, "South"), 2) });
		IDimension month = db.addDimension("Month");
		month.addElements(new String[] { "Jan", "Feb", "Q1" }, new ElementType[] { ElementType.ELEMENT_NUMERIC, ElementType.ELEMENT_NUMERIC, ElementType.ELEMENT_NUMERIC });
		month.addConsolidations(new com.proclos.joc.IConsolidation[] { month.newConsolidation(e(month, "Q1"), e(month, "Jan"), 1),
				month.newConsolidation(e(month, "Q1"), e(month, "Feb"), 1) });
		db.addCube("Revenue", new IDimension[] { region, month });
	}

	@AfterEach
	void drop() {
		if (connection != null && db != null && connection.getDatabaseByName(db.getName()) != null) {
			connection.removeDatabase(db);
		}
		if (connection != null) {
			connection.close();
		}
	}

	private static IElement e(IDimension dim, String name) {
		IElement e = dim.getElementByName(name);
		assertNotNull(e, name + " in " + dim.getName());
		return e;
	}

	private ICube cube() {
		return db.getCubeByName("Revenue");
	}

	private IElement[] path(String region, String month) {
		return new IElement[] { e(db.getDimensionByName("Region"), region), e(db.getDimensionByName("Month"), month) };
	}

	private void load(boolean add, Object... pairs) {
		IElement[][] paths = new IElement[pairs.length / 3][];
		Object[] values = new Object[pairs.length / 3];
		for (int i = 0; i < values.length; i++) {
			paths[i] = path((String) pairs[3 * i], (String) pairs[3 * i + 1]);
			values[i] = pairs[3 * i + 2];
		}
		cube().loadCells(paths, values, new CellLoadContext(SplashMode.SPLASH_DEFAULT, 1000, add, false), null);
	}

	private static Map<String, Object> read(ICellsExporter ex) {
		Map<String, Object> cells = new TreeMap<>();
		while (ex.hasNext()) {
			ICell c = ex.next();
			cells.put(String.join("/", c.getPathNames()), c.getValue());
		}
		return cells;
	}

	private static CellExportContext context(boolean onlyBases) {
		return new CellExportContext(CellsExportType.BOTH, 10000, false, onlyBases, true);
	}

	@Test
	void theDriverIsFoundAndReportsWhatItOffers() {
		assertInstanceOf(FluxHttpConnection.class, connection);
		assertTrue(connection.supports(JocCapability.WRITE));
		assertTrue(connection.supports(JocCapability.BACKUP_RESTORE));
		assertFalse(connection.supports(JocCapability.PLANNING));
		assertFalse(connection.supports(JocCapability.VIRTUAL_ELEMENTS));
		assertFalse(connection.isEmbedded());
		assertTrue(connection.getEngineStatistics().startsWith("{\"engine\":"));
		// the server made the attribute dimension and cube and the system dimension's element
		assertNotNull(db.getDimensionByName("#_Region_"));
		assertNotNull(db.getCubeByName("#_Region_"));
		assertNotNull(db.getDimensionByName("#_DIMENSION_").getElementByName("Region"));
		assertEquals(List.of("Month", "Region"), Arrays.stream(db.getDimensions(false)).map(IDimension::getName).sorted().toList());
	}

	@Test
	void loadsSplashAddAndReadBack() {
		load(false, "North", "Jan", 10, "South", "Jan", 5.0, "North", "Feb", "20");
		assertEquals(10.0, cube().getCell(path("North", "Jan")).getValue());
		// Total = North + 2 * South
		assertEquals(40.0, cube().getCell(path("Total", "Q1")).getValue());
		load(true, "North", "Jan", 1, "South", "Feb", 2);
		assertEquals(11.0, cube().getCell(path("North", "Jan")).getValue());
		assertEquals(2.0, cube().getCell(path("South", "Feb")).getValue());
		// a value at a consolidated coordinate splashes to the base cells
		load(false, "Total", "Feb", 30);
		assertEquals(30.0, cube().getCell(path("Total", "Feb")).getValue());
		// before: North/Feb 20 + 2 * South/Feb 2 = 24, scaled to 30
		assertEquals(25.0, (Double) cube().getCell(path("North", "Feb")).getValue(), 1e-9);
		assertEquals(2.5, (Double) cube().getCell(path("South", "Feb")).getValue(), 1e-9);
		assertEquals(Long.valueOf(4), cube().getNumberOfFilledCells().longValue());
		assertNotNull(cube().getLastModified());
	}

	@Test
	void exportsBaseCellsAndAggregates() {
		load(false, "North", "Jan", 10, "South", "Jan", 5, "North", "Feb", 20);
		IDimension region = db.getDimensionByName("Region");
		IDimension month = db.getDimensionByName("Month");
		assertEquals(Map.of("North/Feb", 20.0, "North/Jan", 10.0, "South/Jan", 5.0), read(cube().getCellsExporter(null, context(true))));
		// Total stands for its base elements; nothing aggregates
		assertEquals(Map.of("North/Jan", 10.0, "South/Jan", 5.0),
				read(cube().getCellsExporter(new IElement[][] { { e(region, "Total") }, { e(month, "Jan") } }, context(true))));
		// aggregated: only cells with a value
		Map<String, Object> totals = read(cube().getCellsExporter(new IElement[][] { region.getElements(), { e(month, "Q1") } }, context(false)));
		assertEquals(Map.of("North/Q1", 30.0, "South/Q1", 5.0, "Total/Q1", 40.0), totals);
		CellExportContext limited = context(true);
		limited.setLimit(2);
		assertEquals(2, read(cube().getCellsExporter(null, limited)).size());
		CellExportContext virtual = context(false);
		virtual.setVirtualElements(new VirtualElement[][] { { new VirtualElement(-1, "V", new int[] { 0 }, new double[] { 1 }) }, null });
		assertThrows(JocUnsupportedException.class, () -> cube().getCellsExporter(null, virtual));
	}

	@Test
	void clearsAnArea() {
		load(false, "North", "Jan", 1, "South", "Jan", 1, "North", "Feb", 1, "South", "Feb", 1);
		IDimension region = db.getDimensionByName("Region");
		cube().clearCells(new IElement[][] { { e(region, "Total") }, { e(db.getDimensionByName("Month"), "Jan") } });
		assertEquals(Map.of("North/Feb", 1.0, "South/Feb", 1.0), read(cube().getCellsExporter(null, context(true))));
		cube().clearCells(new IElement[][] { { e(region, "North") }, null });
		assertEquals(Map.of("South/Feb", 1.0), read(cube().getCellsExporter(null, context(true))));
		cube().clear();
		assertEquals(0, read(cube().getCellsExporter(null, context(true))).size());
	}

	@Test
	void anAggregatedReadLargerThanOneQueryIsSliced() {
		IDimension a = db.addDimension("A");
		IDimension b = db.addDimension("B");
		String[] an = new String[1100];
		String[] bn = new String[1000];
		ElementType[] at = new ElementType[an.length];
		ElementType[] bt = new ElementType[bn.length];
		for (int i = 0; i < an.length; i++) {
			an[i] = "a" + i;
			at[i] = ElementType.ELEMENT_NUMERIC;
		}
		for (int i = 0; i < bn.length; i++) {
			bn[i] = "b" + i;
			bt[i] = ElementType.ELEMENT_NUMERIC;
		}
		a.addElements(an, at);
		b.addElements(bn, bt);
		ICube big = db.addCube("Big", new IDimension[] { a, b });
		big.loadCells(new IElement[][] { { e(a, "a0"), e(b, "b0") }, { e(a, "a1099"), e(b, "b999") }, { e(a, "a550"), e(b, "b3") } }, new Object[] { 1, 2, 3 },
				new CellLoadContext(SplashMode.SPLASH_DEFAULT, 1000, false, false), null);
		// 1.1 million combinations: more than one query may read
		assertEquals(Map.of("a0/b0", 1.0, "a1099/b999", 2.0, "a550/b3", 3.0), read(big.getCellsExporter(null, context(false))));
	}

	@Test
	void consolidationsAndElementChanges() {
		IDimension region = db.getDimensionByName("Region");
		region.addElements(new String[] { "East" }, new ElementType[] { ElementType.ELEMENT_NUMERIC });
		region.addConsolidations(new com.proclos.joc.IConsolidation[] { region.newConsolidation(e(region, "Total"), e(region, "East"), 1) });
		assertEquals(3, e(region, "Total").getChildren().length);
		// update replaces the whole structure
		region.updateConsolidations(new com.proclos.joc.IConsolidation[] { region.newConsolidation(e(region, "Total"), e(region, "East"), 1) });
		assertEquals(List.of("East"), Arrays.stream(e(region, "Total").getChildren()).map(IElement::getName).toList());
		region.removeConsolidations(new IElement[] { e(region, "Total") });
		assertEquals(0, e(region, "Total").getChildren().length);
		region.addConsolidations(new com.proclos.joc.IConsolidation[] { region.newConsolidation(e(region, "Total"), e(region, "North"), 1),
				region.newConsolidation(e(region, "Total"), e(region, "South"), 1) });
		assertEquals(2, region.removeAllConsolidations());
		region.renameElement("East", "Ost");
		assertNotNull(region.getElementByName("Ost"));
		region.removeElements(new IElement[] { e(region, "Ost") });
		assertNull(region.getElementByName("Ost"));
		region.moveElements(new IElement[] { e(region, "Total") }, new Integer[] { 0 });
		assertEquals("Total", region.getElements()[0].getName());
		// another connection sees the same
		IConnection other = connect();
		try {
			IDimension seen = other.getDatabaseByName(db.getName()).getDimensionByName("Region");
			assertEquals("Total", seen.getElements()[0].getName());
			assertEquals(0, seen.getElementByName("Total").getChildren().length);
		} finally {
			other.close();
		}
		assertThrows(JocUnsupportedException.class, () -> region.addElements(new String[] { "X" }, new ElementType[] { ElementType.ELEMENT_NUMERIC }, new int[] { 99 }));
	}

	@Test
	void attributesOfBaseAndConsolidatedElements() {
		IDimension region = db.getDimensionByName("Region");
		IAttribute manager = region.addAttribute("Manager", ElementType.ELEMENT_STRING);
		IAttribute size = region.addAttribute("Size", ElementType.ELEMENT_NUMERIC);
		region.addAttributeValues(manager, new IElement[] { e(region, "North"), e(region, "Total") }, new Object[] { "4711", "Bo\"ss\\Ü" });
		region.addAttributeValues(size, new IElement[] { e(region, "South") }, new Object[] { 3 });
		IConnection other = connect();
		try {
			IDimension seen = other.getDatabaseByName(db.getName()).getDimensionByName("Region");
			IAttribute m = seen.getAttributeByName("Manager");
			assertNotNull(m);
			assertEquals("4711", seen.getAttributeValue(m, seen.getElementByName("North"), false));
			assertEquals("Bo\"ss\\Ü", seen.getAttributeValue(m, seen.getElementByName("Total"), false));
			assertEquals("4711", seen.getElementByName("North").getAttributeValue(m)); // a string stays a string
			assertEquals(3.0, seen.getAttributeValue(seen.getAttributeByName("Size"), seen.getElementByName("South"), false));
		} finally {
			other.close();
		}
		region.removeAttributeValues(manager, new IElement[] { e(region, "North") });
		region.removeAttributes(new IAttribute[] { size });
		IConnection third = connect();
		try {
			IDimension seen = third.getDatabaseByName(db.getName()).getDimensionByName("Region");
			assertNull(seen.getAttributeByName("Size"));
			Object north = seen.getAttributeValue(seen.getAttributeByName("Manager"), seen.getElementByName("North"), false);
			assertTrue(north == null || "".equals(north), "cleared: " + north);
		} finally {
			third.close();
		}
	}

	@Test
	void renamingKeepsAttributesAndCubesTogether() {
		load(false, "North", "Jan", 7);
		db.renameDimension("Region", "Area");
		assertNull(db.getDimensionByName("Region"));
		assertNotNull(db.getDimensionByName("#_Area_"));
		assertNotNull(db.getCubeByName("#_Area_"));
		assertNotNull(db.getDimensionByName("#_DIMENSION_").getElementByName("Area"));
		IDimension area = db.getDimensionByName("Area");
		area.addAttribute("Code", ElementType.ELEMENT_STRING);
		db.renameCube("Revenue", "Sales");
		ICube sales = db.getCubeByName("Sales");
		assertEquals(7.0, sales.getCell(new IElement[] { e(area, "North"), e(db.getDimensionByName("Month"), "Jan") }).getValue());
		connection.renameDatabase(db.getName(), db.getName() + "R");
		assertNotNull(connection.getDatabaseByName(db.getName()));
		db.removeCube(sales);
		assertNull(db.getCubeByName("Sales"));
		db.removeDimension(db.getDimensionByName("Month"));
		assertNull(db.getDimensionByName("#_Month_"));
		assertEquals(DimensionType.DIMENSION_NORMAL, area.getType());
	}

	@Test
	void locksCommitAndRulesAreNone() {
		int lock = cube().lockArea(new IElement[][] { { e(db.getDimensionByName("Region"), "North") }, null });
		load(false, "North", "Jan", 1);
		cube().commitLock(lock);
		cube().commitLock(cube().lockComplete());
		assertEquals(0, cube().getRules().length);
		cube().removeRules();
		assertThrows(JocUnsupportedException.class, () -> cube().addRule("[]=1", true, null, null));
		assertThrows(JocUnsupportedException.class, () -> cube().getLocks());
	}

	@Test
	void backupAndRestore() throws Exception {
		load(false, "North", "Jan", 10);
		Path file = Files.createTempFile("flux-http-backup", ".bin.zst");
		try {
			db.backup(file.toString());
			assertTrue(Files.size(file) > 0);
			load(false, "North", "Jan", 99, "South", "Feb", 1);
			String name = db.getName();
			connection.restoreDatabase(name, IDatabase.DatabaseType.DATABASE_NORMAL, file.toString());
			db = connection.getDatabaseByName(name);
			assertEquals(10.0, cube().getCell(path("North", "Jan")).getValue());
			assertEquals(Map.of("North/Jan", 10.0), read(cube().getCellsExporter(null, context(true))));
			assertEquals(1, Arrays.stream(connection.getDatabases()).filter(d -> d.getName().startsWith(name)).count(), "the old one is gone");
			// a restore under another name
			connection.restoreDatabase(name + "Copy", IDatabase.DatabaseType.DATABASE_NORMAL, file.toString());
			IDatabase copy = connection.getDatabaseByName(name + "Copy");
			assertNotNull(copy);
			assertNotNull(connection.getDatabaseByName(name));
			connection.removeDatabase(copy);
		} finally {
			Files.deleteIfExists(file);
		}
	}

	@Test
	void compactingChangesNoValue() throws Exception {
		load(false, "North", "Jan", 12, "South", "Feb", 5);
		IDimension region = db.getDimensionByName("Region");
		region.addAttributeValues(region.addAttribute("Manager", ElementType.ELEMENT_STRING), new IElement[] { e(region, "Total") }, new Object[] { "Boss" });
		cube().compact();
		region.compact();
		try (java.net.http.HttpClient http = java.net.http.HttpClient.newHttpClient()) {
			String stats = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://127.0.0.1:" + port + "/api/v1/stats")).build(),
					java.net.http.HttpResponse.BodyHandlers.ofString()).body();
			String own = stats.substring(stats.indexOf('"' + db.getName() + '"'));
			assertTrue(own.contains("\"cold_cells\":2") && own.contains("\"cold_cells\":1"), own);
			assertFalse(own.contains("\"hot_cells\":2") || own.contains("\"hot_cells\":1"), own);
		}
		assertEquals(12.0, cube().getCell(path("North", "Jan")).getValue());
		assertEquals(22.0, cube().getCell(path("Total", "Q1")).getValue());
		load(true, "North", "Jan", 1);
		assertEquals(13.0, cube().getCell(path("North", "Jan")).getValue());
	}

	@Test
	void savedWritesSurviveARestart() throws Exception {
		load(false, "North", "Jan", 12);
		String name = db.getName();
		connection.save();
		assertFalse(db.isDirty());
		connection.close();
		server.destroyForcibly(); // no clean shutdown: only what was saved survives
		server.waitFor(30, TimeUnit.SECONDS);
		start();
		connection = connect();
		db = connection.getDatabaseByName(name);
		assertNotNull(db, "the database survived");
		assertEquals(12.0, cube().getCell(path("North", "Jan")).getValue());
	}

	@Test
	void aLargeStreamArrivesWhole() {
		IDimension a = db.addDimension("A");
		IDimension b = db.addDimension("B");
		String[] an = new String[300];
		String[] bn = new String[400];
		ElementType[] at = new ElementType[300];
		ElementType[] bt = new ElementType[400];
		Arrays.fill(at, ElementType.ELEMENT_NUMERIC);
		Arrays.fill(bt, ElementType.ELEMENT_NUMERIC);
		for (int i = 0; i < 300; i++) {
			an[i] = "a" + i;
		}
		for (int i = 0; i < 400; i++) {
			bn[i] = "b" + i;
		}
		a.addElements(an, at);
		b.addElements(bn, bt);
		ICube big = db.addCube("Big", new IDimension[] { a, b });
		List<IElement[]> paths = new ArrayList<>();
		List<Object> values = new ArrayList<>();
		double sum = 0;
		for (IElement x : a.getElements()) {
			for (IElement y : b.getElements()) {
				paths.add(new IElement[] { x, y });
				double v = paths.size();
				values.add(v);
				sum += v;
			}
		}
		big.loadCells(paths.toArray(new IElement[0][]), values.toArray(), new CellLoadContext(SplashMode.SPLASH_DEFAULT, 1000, false, false), null);
		ICellsExporter ex = big.getCellsExporter(null, context(true));
		double read = 0;
		int n = 0;
		Map<String, Integer> seen = new HashMap<>();
		while (ex.hasNext()) {
			ICell c = ex.next();
			read += (Double) c.getValue();
			n++;
			seen.merge(c.getPathIds().toString(), 1, Integer::sum);
		}
		assertEquals(120_000, n);
		assertEquals(120_000, seen.size());
		assertEquals(sum, read);
	}

	/**
	 * Another client (the nightly dimension load) deletes an element this one has read: the write names the cell and the
	 * element, the cells before it are written (the server rejects the whole batch, the driver sends them again), those
	 * after it not -- as the embedded driver, so the cube load recovers the same way.
	 */
	@Test
	void aWriteToAnElementAnotherClientDeletedNamesIt() {
		IElement[] northJan = path("North", "Jan");
		IElement[] southJan = path("South", "Jan");
		IElement[] northFeb = path("North", "Feb");
		IConnection other = connect();
		try {
			IDimension region = other.getDatabaseByName(db.getName()).getDimensionByName("Region");
			region.removeElements(new IElement[] { e(region, "South") });
		} finally {
			other.close();
		}
		StaleElementException stale = assertThrows(StaleElementException.class, () -> cube().loadCells(new IElement[][] { northJan, southJan, northFeb },
				new Object[] { 1.0, 2.0, 3.0 }, new CellLoadContext(SplashMode.SPLASH_DEFAULT, 1000, false, false), null));
		assertEquals(1, stale.getFailedIndex());
		assertEquals(0, stale.getDimensionIndex());
		assertEquals("Region", stale.getDimensionName());
		assertEquals("South", stale.getElementName());
		Map<String, Object> cells = read(cube().getCellsExporter(new IElement[][] { {}, {} }, context(true)));
		assertEquals(Map.of("North/Jan", 1.0), cells, "the cell before the deleted element's is written, the one after it not");

		OlapException other2 = assertThrows(OlapException.class, () -> cube().loadCells(new IElement[][] { { northJan[0] } }, new Object[] { 1.0 },
				new CellLoadContext(SplashMode.SPLASH_DEFAULT, 1000, false, false), null));
		assertTrue(other2.getMessage().contains("(item 0 of the request)"), other2.getMessage());
	}

	@Test
	void aDimensionFromTheListLoadsItsElementsWhenAsked() {
		IConnection other = connect();
		try {
			for (IDimension d : other.getDatabaseByName(db.getName()).getDimensions(false)) {
				assertEquals(3, d.getElements().length, d.getName());
			}
			IDimension region = other.getDatabaseByName(db.getName()).getDimensionByName("Region");
			region.unload();
			assertEquals(3, region.getElements().length, "a reference kept over an unload");
		} finally {
			other.close();
		}
	}

	/** Readers see the elements of before or after a write, never a part of them. */
	@Test
	void readersSeeWholeDimensionsWhileAJobAddsElements() throws Exception {
		IDimension region = db.getDimensionByName("Region");
		String[] names = new String[3000];
		ElementType[] types = new ElementType[names.length];
		for (int i = 0; i < names.length; i++) {
			names[i] = "Shop " + i;
			types[i] = ElementType.ELEMENT_NUMERIC;
		}
		region.addElements(names, types);
		java.util.concurrent.atomic.AtomicBoolean done = new java.util.concurrent.atomic.AtomicBoolean();
		java.util.concurrent.atomic.AtomicReference<String> problem = new java.util.concurrent.atomic.AtomicReference<>();
		Thread reader = new Thread(() -> {
			int least = names.length + 3;
			while (!done.get()) {
				try {
					int n = region.getElements().length;
					if (n < least || region.getElementByName("Total") == null || region.getElementByName("Total").getChildren().length != 2) {
						problem.set("saw " + n + " elements after " + least);
						return;
					}
					least = n;
				} catch (RuntimeException e) {
					problem.set(e.toString());
					return;
				}
			}
		});
		reader.start();
		for (int i = 0; i < 20; i++) {
			region.addBaseElement("New " + i, ElementType.ELEMENT_NUMERIC);
		}
		done.set(true);
		reader.join(10_000);
		assertEquals(null, problem.get());
		assertEquals(names.length + 23, region.getElements().length);
	}
}
