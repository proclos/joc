/*
 * Copyright (C) 2026 proclos flexco
 *
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */
package com.proclos.joc.palo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.proclos.joc.IConnection;
import com.proclos.joc.IDatabase;
import com.proclos.joc.IDimension;
import com.proclos.joc.IElement.ElementType;

/**
 * Threads that load a dimension or write attributes while another changes the database must not wait for each other. The
 * stand-in holds one answer back until the second thread waits for a lock; a deadlock shows as a timeout.
 */
class LockOrderTest {

	private PaloStub server;
	private IConnection connection;
	private IDatabase db;
	/** The request held back: its path and, if any, its dimension. */
	private volatile String held = "";
	private final CountDownLatch arrived = new CountDownLatch(1);
	private final CountDownLatch release = new CountDownLatch(1);

	@BeforeEach
	void start() throws IOException {
		server = new PaloStub(this::answer);
		connection = server.connect();
		db = connection.getDatabaseByName("Sales");
	}

	@AfterEach
	void stop() throws IOException {
		release.countDown();
		server.close(); // not connection.close(), which would wait for a lock a failed test still holds
	}

	private static String dimension(int id, String name, int type, int attributeDimension, int attributeCube) {
		return id + ";\"" + name + "\";1;0;0;0;" + type + ";" + attributeDimension + ";" + attributeCube + ";0;1;\n";
	}

	private String answer(String path, Map<String, String> p) {
		if (!held.isEmpty() && (path + " " + p.get("dimension")).startsWith(held)) {
			arrived.countDown();
			try {
				release.await();
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}
		return salesDatabase(path, p);
	}

	/** A database Sales with the dimension Region, the system dimension and their attributes. */
	static String salesDatabase(String path, Map<String, String> p) {
		return switch (path) {
			case "/server/databases" -> "1;\"Sales\";4;2;1;0;1;\n";
			case "/database/info" -> "1;\"Sales\";4;2;1;0;1;\n";
			case "/database/dimensions" -> dimension(10, "Region", 0, 11, 20) + dimension(11, "#_Region_", 2, -1, -1)
					+ dimension(12, "#_DIMENSION_", 1, 13, 21) + dimension(13, "#_#_DIMENSION__", 2, -1, -1);
			case "/database/cubes" -> "20;\"#_Region_\";2;11,10;1;1;1;2;1;\n21;\"#_#_DIMENSION__\";2;13,12;1;1;1;2;1;\n";
			case "/dimension/create", "/dimension/info" -> dimension(30, "New", 0, 31, 32);
			case "/dimension/elements" -> "1;1;\n" + ("10".equals(p.get("dimension")) ? element(1, "North") : element(5, "Name"));
			case "/cell/export" -> "2;1;\"Norden\";5,1;\n1;1;\n";
			case "/element/replace" -> "6;\"" + p.get("name_element") + "\";1;0;0;0;1;\n";
			default -> "1;\n";
		};
	}

	private static String element(int id, String name) {
		return id + ";\"" + name + "\";0;0;0;0;" + ("Name".equals(name) ? 2 : 1) + ";0;;0;;;\n";
	}

	/** Starts {@code second} once the held request has arrived, and lets the answer go when {@code second} waits for a lock. */
	private void overlap(String request, Runnable first, Runnable second) throws Exception {
		held = request;
		CompletableFuture<Void> one = CompletableFuture.runAsync(first, r -> Thread.ofPlatform().daemon().start(r));
		assertTrue(arrived.await(5, TimeUnit.SECONDS), "the held request came");
		Thread[] thread = new Thread[1];
		CompletableFuture<Void> two = CompletableFuture.runAsync(second, r -> {
			thread[0] = Thread.ofPlatform().daemon().unstarted(r);
			thread[0].start();
		});
		long end = System.nanoTime() + Duration.ofSeconds(5).toNanos();
		while (thread[0].getState() != Thread.State.WAITING && System.nanoTime() < end) {
			Thread.sleep(5);
		}
		assertEquals(Thread.State.WAITING, thread[0].getState(), "the second thread waits for the first");
		release.countDown();
		CompletableFuture.allOf(one, two).get(5, TimeUnit.SECONDS); // a TimeoutException is the deadlock
	}

	@Test
	void aDimensionLoadsWhileAWriterWaitsForTheDatabase() throws Exception {
		overlap("/dimension/elements 11", () -> db.getDimensionByName("Region"), () -> db.save(false));
		IDimension region = db.getDimensionByName("Region");
		assertEquals("Norden", region.getElementByName("North").getAttributeValue(region.getAttributeByName("Name")));
	}

	@Test
	void anAttributeIsAddedWhileTheDatabaseChanges() throws Exception {
		IDimension system = db.getDimensionByName("#_DIMENSION_");
		overlap("/dimension/create", () -> db.addDimension("New"), () -> system.addAttribute("Title", ElementType.ELEMENT_STRING));
	}
}
