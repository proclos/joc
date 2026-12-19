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

	private static String envelope(String content) {
		return "<soap:Envelope xmlns:soap=\"http://schemas.xmlsoap.org/soap/envelope/\"><soap:Body><DiscoverResponse xmlns=\"urn:schemas-microsoft-com:xml-analysis\">"
				+ "<return>" + content + "</return></DiscoverResponse></soap:Body></soap:Envelope>";
	}

	private static String messages(String message) {
		return "<Messages xmlns=\"urn:schemas-microsoft-com:xml-analysis:exception\">" + message + "</Messages>";
	}

	private static final String ERROR = "<Exception xmlns=\"urn:schemas-microsoft-com:xml-analysis:exception\"/>"
			+ messages("<Error ErrorCode=\"3238658121\" Description=\"The operation timed out\" Source=\"Analysis Services\"/>");

	private void assertTimedOut(Runnable request) {
		XmlaException e = assertThrows(XmlaException.class, request::run);
		assertTrue(e.getMessage().contains("The operation timed out"), e.getMessage());
		assertEquals("3238658121", e.getFaultCode());
		stop();
	}

	/** Analysis Services reports an error after the start of an answer inside it, with status 200. */
	@Test
	void anErrorInsideAResultBecomesAnException() throws IOException {
		XmlaClient empty = serve(200, "text/xml", envelope("<root xmlns=\"urn:schemas-microsoft-com:xml-analysis:empty\">" + ERROR + "</root>"));
		assertTimedOut(() -> empty.execute("Shop", "SELECT", new CellSetHandler() {
		}));
		XmlaClient rows = serve(200, "text/xml", envelope("<root xmlns=\"urn:schemas-microsoft-com:xml-analysis:rowset\"><row><A>1</A></row>" + ERROR + "</root>"));
		assertTimedOut(rows::catalogs);
		XmlaClient inRow = serve(200, "text/xml", envelope("<root xmlns=\"urn:schemas-microsoft-com:xml-analysis:rowset\"><row><A>1</A> " + ERROR + "</row></root>"));
		assertTimedOut(inRow::catalogs);
		XmlaClient cells = serve(200, "text/xml", envelope("<root xmlns=\"urn:schemas-microsoft-com:xml-analysis:mddataset\"><CellData><Cell CellOrdinal=\"0\">"
				+ "<Value>1</Value></Cell>" + ERROR + "</CellData></root>"));
		assertTimedOut(() -> cells.execute("Shop", "SELECT", new CellSetHandler() {
		}));
	}

	@Test
	void aWarningIsNoError() throws IOException {
		XmlaClient client = serve(200, "text/xml", envelope("<root xmlns=\"urn:schemas-microsoft-com:xml-analysis:rowset\"><row><A>1</A></row>"
				+ messages("<Warning WarningCode=\"1\" Description=\"slow\"/>") + "</root>"));
		assertEquals(1, client.catalogs().size());
	}

	@Test
	void aCellThatCantBeCalculatedSaysSo() throws IOException {
		XmlaClient client = serve(200, "text/xml", envelope("<root xmlns=\"urn:schemas-microsoft-com:xml-analysis:mddataset\"><CellData><Cell CellOrdinal=\"0\">"
				+ "<Value><Error><ErrorCode>2148497527</ErrorCode><Description>wrong type</Description></Error></Value></Cell>"
				+ "<Cell CellOrdinal=\"1\"><Value>a</Value></Cell></CellData></root>"));
		List<Object> values = new ArrayList<>();
		client.execute("Shop", "SELECT", new CellSetHandler() {
			@Override
			public void cell(long ordinal, Object value, String formatted) {
				values.add(value);
			}
		});
		assertEquals(List.of("#ERR: wrong type", "a"), values);
	}

	@Test
	void anXmlPageOrAnErrorStatusIsNoEmptyResult() throws IOException {
		XmlaClient page = serve(200, "application/xhtml+xml", "<html><body>Please log in</body></html>");
		assertThrows(XmlaException.class, page::catalogs);
		stop();
		XmlaClient status = serve(503, "text/xml", "<error>busy</error>");
		assertEquals(503, assertThrows(XmlaException.class, status::catalogs).getHttpStatus());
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

	/** The login would go along to the other address. */
	@Test
	void aRedirectIsAnErrorThatNamesTheAddress() throws IOException {
		XmlaClient client = serve(200, "text/xml", "discover-rows.xml");
		server.createContext("/old", x -> {
			x.getResponseHeaders().set("Location", "/xmla");
			x.sendResponseHeaders(307, -1);
			x.close();
		});
		XmlaClient old = XmlaClient.builder(client.getEndpoint().resolve("/old")).basicAuth("ann", "s3cret").build();
		XmlaException e = assertThrows(XmlaException.class, old::catalogs);
		assertEquals(307, e.getHttpStatus());
		assertTrue(e.getMessage().contains("/xmla"), e.getMessage());
		assertNull(lastRequest.get());
	}
}
