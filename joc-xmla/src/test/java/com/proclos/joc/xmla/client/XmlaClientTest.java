/*
 * JOC (Java OLAP Connectivity) -- XMLA driver and client
 * Copyright (C) 2026 proclos flexco, Wien, Austria
 *
 * Licensed under either of the MIT License (LICENSE-MIT) or the Apache License, Version 2.0 (LICENSE-APACHE), at your
 * option.
 *
 * SPDX-License-Identifier: MIT OR Apache-2.0
 */

package com.proclos.joc.xmla.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

/** The client against a local HTTP server that answers with recorded-style responses. */
class XmlaClientTest {

	private HttpServer server;
	private final AtomicReference<String> lastRequest = new AtomicReference<>();
	private final AtomicReference<String> lastAuthorization = new AtomicReference<>();
	private final AtomicReference<String> lastSoapAction = new AtomicReference<>();

	private XmlaClient serve(int status, String contentType, String resourceOrBody) throws IOException {
		byte[] body;
		try (InputStream in = getClass().getResourceAsStream(resourceOrBody)) {
			body = in != null ? in.readAllBytes() : resourceOrBody.getBytes(StandardCharsets.UTF_8);
		}
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/xmla", exchange -> {
			lastRequest.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
			lastAuthorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
			lastSoapAction.set(exchange.getRequestHeaders().getFirst("SOAPAction"));
			exchange.getResponseHeaders().set("Content-Type", contentType);
			exchange.sendResponseHeaders(status, body.length);
			try (OutputStream out = exchange.getResponseBody()) {
				out.write(body);
			}
		});
		server.start();
		return XmlaClient.builder(URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/xmla")).basicAuth("ann", "s3cret").build();
	}

	@AfterEach
	void stop() {
		if (server != null) {
			server.stop(0);
		}
	}

	@Test
	void discoverReadsRowsAndDecodesNames() throws IOException {
		XmlaClient client = serve(200, "text/xml", "discover-rows.xml");
		List<Row> rows = client.memberProperties("Shop", "Orders");
		assertEquals(2, rows.size());
		assertEquals("Floor Area", rows.get(0).get("PROPERTY_NAME"));
		assertEquals(5, rows.get(0).getInt("DATA_TYPE", -1));
		assertEquals("a & b", rows.get(0).get("Odd Column&More"));
		assertNull(rows.get(1).get("DATA_TYPE"), "a column the server left out");
		assertEquals(-1, rows.get(1).getInt("DATA_TYPE", -1));
		String request = lastRequest.get();
		assertTrue(request.contains("<RequestType>MDSCHEMA_PROPERTIES</RequestType>"), request);
		assertTrue(request.contains("<CATALOG_NAME>Shop</CATALOG_NAME><CUBE_NAME>Orders</CUBE_NAME><PROPERTY_TYPE>1</PROPERTY_TYPE>"), request);
		assertTrue(request.contains("<Format>Tabular</Format>"), request);
		assertEquals("Basic YW5uOnMzY3JldA==", lastAuthorization.get());
		assertEquals("\"urn:schemas-microsoft-com:xml-analysis:Discover\"", lastSoapAction.get());
		assertEquals(1, client.getRequestCount());
	}

	@Test
	void executeStreamsAxesAndTypedCells() throws IOException {
		XmlaClient client = serve(200, "text/xml;charset=UTF-8", "execute-cellset.xml");
		List<String> tuples = new ArrayList<>();
		List<Object> cells = new ArrayList<>();
		int[][] sizes = new int[1][];
		Member[] outlet1 = new Member[1];
		client.execute("Shop", "SELECT {[Measures].[Quantity]} ON 0 FROM [Orders] WHERE [Period].[2025] AND 1 < 2", new CellSetHandler() {
			@Override
			public void tuple(int axis, int position, List<Member> members) {
				tuples.add(axis + ":" + position + ":" + members.get(0).uniqueName());
				if (axis == 1 && position == 0) {
					outlet1[0] = members.get(0);
				}
			}

			@Override
			public void axesDone(int[] axisSizes) {
				sizes[0] = axisSizes;
			}

			@Override
			public void cell(long ordinal, Object value, String formatted) {
				cells.add(ordinal + "=" + value + "(" + (value == null ? null : value.getClass().getSimpleName()) + "," + formatted + ")");
			}
		});
		assertEquals(List.of("0:0:[Measures].[Quantity]", "0:1:[Measures].[Revenue]", "1:0:[Outlet].[North].[Outlet 1]", "1:1:[Outlet].[North].[Outlet 2]",
				"-1:0:[Period].[2025]"), tuples);
		assertEquals(2, sizes[0].length);
		assertEquals(2, sizes[0][0]);
		assertEquals(2, sizes[0][1]);
		assertEquals(List.of("0=12.0(Double,12)", "1=34.5(Double,34.50)", "3=7(Long,null)"), cells);
		Member m = outlet1[0];
		assertEquals("[Outlet]", m.hierarchy());
		assertEquals("Outlet 1", m.caption());
		assertEquals("[Outlet].[Outlet Name]", m.levelName());
		assertEquals(2, m.levelNumber());
		assertEquals("1200", m.property("Floor Area"));
		assertEquals("[Outlet].[North]", m.property("PARENT_UNIQUE_NAME"));
		String request = lastRequest.get();
		assertTrue(request.contains("WHERE [Period].[2025] AND 1 &lt; 2"), "the statement is escaped: " + request);
		assertTrue(request.contains("<Catalog>Shop</Catalog><Format>Multidimensional</Format><AxisFormat>TupleFormat</AxisFormat>"), request);
	}

	@Test
	void aSoapFaultBecomesAnException() throws IOException {
		XmlaClient client = serve(500, "text/xml", "fault.xml");
		XmlaException e = assertThrows(XmlaException.class, () -> client.execute("Shop", "SELECT FROM [Nope]", new CellSetHandler() {
		}));
		assertEquals("SOAP-ENV:Server.00HSBE02", e.getFaultCode());
		assertEquals("XMLA SOAP Body processing error", e.getFaultString());
		assertTrue(e.getMessage().contains("MDX cube 'Nope' not found"), e.getMessage());
		assertEquals(500, e.getHttpStatus());
	}

	@Test
	void anHttpErrorWithoutXmlBecomesAnException() throws IOException {
		XmlaClient client = serve(401, "text/html", "<html>Unauthorized</html>");
		XmlaException e = assertThrows(XmlaException.class, () -> client.catalogs());
		assertEquals(401, e.getHttpStatus());
		assertTrue(e.getMessage().contains("Unauthorized"), e.getMessage());
	}

	@Test
	void anUnreachableServerBecomesAnException() {
		XmlaClient client = XmlaClient.builder(URI.create("http://127.0.0.1:1/xmla")).build();
		assertThrows(XmlaException.class, () -> client.discover("DBSCHEMA_CATALOGS", Map.of(), Map.of()));
	}

	@Test
	void namesAndValues() {
		assertEquals("Store Type", XmlNames.decode("Store_x0020_Type"));
		assertEquals("a_b", XmlNames.decode("a_b"));
		assertEquals("_x00ZZ_", XmlNames.decode("_x00ZZ_"));
		assertEquals("😀", XmlNames.decode("_x0001F600_"));
		assertEquals(1.5, XmlaClient.typed("xsd:double", "1.5"));
		assertEquals(3L, XmlaClient.typed("xsd:long", " 3 "));
		assertEquals(Boolean.TRUE, XmlaClient.typed("xsd:boolean", "true"));
		assertEquals("x", XmlaClient.typed(null, "x"));
		assertEquals("n/a", XmlaClient.typed("xsd:double", "n/a"));
		assertEquals("&lt;a&gt; &amp; &quot;b&quot; &apos;c&apos;", XmlaClient.escape("<a> & \"b\" 'c'"));
	}
}
