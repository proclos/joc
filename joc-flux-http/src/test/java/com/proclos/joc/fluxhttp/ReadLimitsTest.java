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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringWriter;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.core.JsonGenerator;
import com.proclos.joc.ICellsExporter;
import com.proclos.joc.ICube;
import com.proclos.joc.ICube.CellsExportType;
import com.proclos.joc.JocConnectionProperties;
import com.proclos.joc.OlapException;
import com.proclos.joc.OlapReadCancelledException;
import com.proclos.joc.ReadControl;
import com.proclos.joc.core.CellExportContext;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/** What ends a read that has no end of its own: a cancel between empty slices, a timeout until the answer begins. */
class ReadLimitsTest {

	private HttpServer server;
	private final AtomicInteger queries = new AtomicInteger();
	private final ReadControl control = new ReadControl(null);

	@BeforeEach
	void start() throws IOException {
		server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
		server.createContext("/", this::answer);
		server.start();
	}

	@AfterEach
	void stop() {
		server.stop(0);
	}

	private void answer(HttpExchange x) throws IOException {
		x.getRequestBody().readAllBytes();
		String path = x.getRequestURI().getPath().replaceFirst("^/api/v1", "");
		try {
			switch (path) {
				case "/silent" -> Thread.sleep(20_000);
				case "/slow" -> {
					x.sendResponseHeaders(200, 0);
					x.getResponseBody().write('a');
					x.getResponseBody().flush();
					Thread.sleep(1_200);
					x.getResponseBody().write('b');
					x.close();
					return;
				}
				default -> {
				}
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
		if (path.endsWith("/cells/query") && queries.incrementAndGet() == 3) {
			control.cancel("the test");
		}
		StringBuilder elements = new StringBuilder();
		for (int i = 0; i < 3000; i++) {
			elements.append(i > 0 ? "," : "").append("{\"id\":").append(i).append(",\"name\":\"E").append(i).append("\",\"type\":\"numeric\",\"position\":").append(i).append('}');
		}
		String body = switch (path) {
			case "", "/" -> "{\"version\":\"3.0.0\"}";
			case "/databases" -> "{\"items\":[{\"id\":1,\"name\":\"Sales\",\"type\":\"normal\"}]}";
			case "/databases/1/dimensions" -> "{\"items\":[{\"id\":10,\"name\":\"A\",\"type\":\"normal\"},{\"id\":11,\"name\":\"B\",\"type\":\"normal\"}]}";
			case "/databases/1/cubes" -> "{\"items\":[{\"id\":20,\"name\":\"Orders\",\"dimensions\":[10,11],\"type\":\"normal\"}]}";
			default -> path.endsWith("/elements") ? "{\"items\":[" + elements + "]}" : path.endsWith("/cells/query") ? "{\"items\":[]}" : "{}";
		};
		byte[] b = body.getBytes(StandardCharsets.UTF_8);
		x.sendResponseHeaders(200, b.length);
		x.getResponseBody().write(b);
		x.close();
	}

	private FluxHttpClient client(Duration timeout) {
		return new FluxHttpClient(URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/api/v1"), timeout);
	}

	/** 3,000 x 3,000 combinations without a cell: at least nine queries. */
	@Test
	void aReadIsCancelledBetweenEmptySlices() {
		var connection = new FluxHttpDriver().connect(FluxHttpDriver.url("127.0.0.1", server.getAddress().getPort()), JocConnectionProperties.empty());
		connection.open();
		ICube cube = connection.getDatabaseByName("Sales").getCubeByName("Orders");
		CellExportContext context = new CellExportContext(CellsExportType.BOTH, 1000, true, false, true);
		context.setReadControl(control);
		ICellsExporter cells = cube.getCellsExporter(null, context);
		assertThrows(OlapReadCancelledException.class, cells::hasNext);
		assertEquals(3, queries.get());
	}

	@Test
	void aStreamedRequestTimesOutUntilItsAnswerBegins() {
		FluxHttpClient client = client(Duration.ofMillis(400));
		OlapException e = assertTimeoutPreemptively(Duration.ofSeconds(5), () -> assertThrows(OlapException.class, () -> client.stream("GET", "/silent", null)));
		assertTrue(e.getMessage().contains("400 ms"), e.getMessage());
	}

	@Test
	void anAnswerThatHasBegunMayTakeLonger() throws IOException {
		try (InputStream in = client(Duration.ofMillis(400)).stream("GET", "/slow", null)) {
			assertEquals("ab", new String(in.readAllBytes(), StandardCharsets.US_ASCII));
		}
	}

	@Test
	void textThatLooksLikeAJavaNumberStaysText() throws IOException {
		StringWriter out = new StringWriter();
		try (JsonGenerator g = FluxHttpClient.FACTORY.createGenerator(out)) {
			g.writeStartArray();
			for (String s : new String[] { "12", "-1.5e3", ".5", " 7 ", "12d", "7f", "0x1p3", "NaN", "Infinity", "" }) {
				Wire.writeValue(g, s);
			}
			g.writeEndArray();
		}
		assertEquals("[12.0,-1500.0,0.5,7.0,\"12d\",\"7f\",\"0x1p3\",\"NaN\",\"Infinity\",\"\"]", out.toString());
	}
}
