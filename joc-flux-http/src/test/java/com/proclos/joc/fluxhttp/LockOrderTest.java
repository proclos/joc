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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.proclos.joc.IConnection;
import com.proclos.joc.IDatabase;
import com.proclos.joc.IDimension;
import com.proclos.joc.IElement.ElementType;
import com.proclos.joc.JocConnectionProperties;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * Threads that use the attributes of a dimension while another changes the database must not wait for each other. A stand-in
 * for the server holds one answer back until the second thread is under way; a deadlock shows as a timeout.
 */
class LockOrderTest {

	private static final Executor THREADS = r -> Thread.ofPlatform().daemon().start(r);

	private HttpServer server;
	private IDatabase db;
	/** The request held back, as {@code POST /databases/1/dimensions}. */
	private volatile String held = "";
	private final CountDownLatch arrived = new CountDownLatch(1);
	private final CountDownLatch release = new CountDownLatch(1);

	@BeforeEach
	void start() throws IOException {
		server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
		server.createContext("/", this::answer);
		server.start();
		IConnection connection = new FluxHttpDriver().connect(FluxHttpDriver.url("127.0.0.1", server.getAddress().getPort()), JocConnectionProperties.empty());
		connection.open();
		db = connection.getDatabaseByName("Sales");
	}

	@AfterEach
	void stop() {
		release.countDown();
		server.stop(0);
	}

	private void answer(HttpExchange x) throws IOException {
		x.getRequestBody().readAllBytes();
		String path = x.getRequestURI().getPath().replaceFirst("^/api/v1", "");
		if ((x.getRequestMethod() + " " + path).equals(held)) {
			arrived.countDown();
			try {
				release.await();
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}
		boolean read = "GET".equals(x.getRequestMethod());
		String body = switch (path) {
			case "", "/" -> "{\"version\":\"3.0.0\"}";
			case "/databases" -> "{\"items\":[{\"id\":1,\"name\":\"Sales\",\"type\":\"normal\"}]}";
			case "/databases/1/dimensions" -> read ? "{\"items\":[" + dimension(10, "Region", "normal") + "," + dimension(11, "#_Region_", "attribute") + ","
					+ dimension(12, "#_DIMENSION_", "system") + "," + dimension(13, "#_#_DIMENSION__", "attribute") + "]}" : dimension(10, "Region", "normal");
			case "/databases/1/cubes" -> "{\"items\":[{\"id\":20,\"name\":\"#_Region_\",\"dimensions\":[11,10],\"type\":\"attribute\"},"
					+ "{\"id\":21,\"name\":\"#_#_DIMENSION__\",\"dimensions\":[13,12],\"type\":\"attribute\"}]}";
			default -> path.endsWith("/elements") ? "{\"items\":[{\"id\":1,\"name\":\"North\",\"type\":\"numeric\",\"position\":0}]}" : "{}";
		};
		byte[] b = body.getBytes(StandardCharsets.UTF_8);
		x.sendResponseHeaders(200, b.length);
		x.getResponseBody().write(b);
		x.close();
	}

	private static String dimension(int id, String name, String type) {
		return "{\"id\":" + id + ",\"name\":\"" + name + "\",\"type\":\"" + type + "\"}";
	}

	/** {@code second} runs up to where it waits, or to its end, while {@code first} waits for the held answer. */
	private void overlap(String request, Runnable first, Runnable second) throws Exception {
		held = request;
		CompletableFuture<Void> one = CompletableFuture.runAsync(first, THREADS);
		assertTrue(arrived.await(5, TimeUnit.SECONDS), "the held request came");
		CompletableFuture<Void> two = CompletableFuture.runAsync(second, THREADS);
		Thread.sleep(300);
		release.countDown();
		CompletableFuture.allOf(one, two).get(5, TimeUnit.SECONDS); // a TimeoutException is the deadlock
	}

	/** Adding a dimension unloads the system dimension: it needs that one's lock while it holds the database's. */
	@Test
	void anAttributeIsAddedWhileTheDatabaseChanges() throws Exception {
		IDimension system = db.getDimensionByName("#_DIMENSION_");
		overlap("POST /databases/1/dimensions", () -> db.addDimension("New"), () -> system.addAttribute("Title", ElementType.ELEMENT_STRING));
	}

	/** Unloading needs each dimension's lock while it holds the database's. */
	@Test
	void theDatabaseIsUnloadedWhileAnAttributeIsAdded() throws Exception {
		IDimension region = db.getDimensionByName("Region");
		overlap("PUT /databases/1/dimensions/11/elements", () -> region.addAttribute("Title", ElementType.ELEMENT_STRING), db::unload);
		assertEquals(4, db.getDimensions().length);
	}

	@Test
	void readersDontWaitForAnAddedDimension() throws Exception {
		db.load();
		held = "POST /databases/1/dimensions";
		CompletableFuture<Void> writer = CompletableFuture.runAsync(() -> db.addDimension("New"), THREADS);
		assertTrue(arrived.await(5, TimeUnit.SECONDS));
		assertEquals(4, CompletableFuture.supplyAsync(db::getDimensions, THREADS).get(5, TimeUnit.SECONDS).length);
		release.countDown();
		writer.get(5, TimeUnit.SECONDS);
	}
}
