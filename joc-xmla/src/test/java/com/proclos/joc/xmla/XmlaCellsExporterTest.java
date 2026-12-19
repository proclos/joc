/*
 * JOC (Java OLAP Connectivity) -- XMLA driver and client
 * Copyright (C) 2026 proclos flexco, Wien, Austria
 *
 * Licensed under either of the MIT License (LICENSE-MIT) or the Apache License, Version 2.0 (LICENSE-APACHE), at your
 * option.
 *
 * SPDX-License-Identifier: MIT OR Apache-2.0
 */

package com.proclos.joc.xmla;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.proclos.joc.ICell;
import com.proclos.joc.ICellsExporter;
import com.proclos.joc.ICube;
import com.proclos.joc.ICube.CellsExportType;
import com.proclos.joc.IDimension;
import com.proclos.joc.IElement;
import com.proclos.joc.IElement.ElementType;
import com.proclos.joc.JocConnectionProperties;
import com.proclos.joc.JocException;
import com.proclos.joc.OlapReadCancelledException;
import com.proclos.joc.ReadControl;
import com.proclos.joc.core.CellExportContext;
import com.proclos.joc.core.ElementTree;
import com.proclos.joc.core.IcuKeys;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/** Cell reads against a stand-in: one cube with one dimension, a root over two streets whose names share a key. */
class XmlaCellsExporterTest {

	private static final String ROOT = "[Street].[All]";
	private static final String SS = ROOT + ".[Strasse]";
	private static final String SZ = ROOT + ".[Stra\u00dfe]";

	private HttpServer server;
	private final List<String> reads = new CopyOnWriteArrayList<>();
	private boolean empty;
	private Runnable onRead = () -> {
	};
	private ICube cube;

	@BeforeEach
	void start() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/xmla", this::answer);
		server.start();
		var connection = new XmlaDriver().connect("joc:xmla:http://127.0.0.1:" + server.getAddress().getPort() + "/xmla",
				JocConnectionProperties.empty().with("max-cells", "1"));
		connection.open();
		cube = connection.getDatabaseByName("Shop").getCubeByName("Orders");
	}

	@AfterEach
	void stop() {
		server.stop(0);
	}

	private static String row(String... columns) {
		StringBuilder b = new StringBuilder("<row>");
		for (int i = 0; i < columns.length; i += 2) {
			b.append('<').append(columns[i]).append('>').append(columns[i + 1]).append("</").append(columns[i]).append('>');
		}
		return b.append("</row>").toString();
	}

	private static String member(String name) {
		return "<Tuple><Member Hierarchy=\"[Street]\"><UName>" + name + "</UName><Caption>c</Caption><LName>[Street].[L]</LName><LNum>1</LNum>"
				+ (name.equals(ROOT) ? "" : "<PARENT_UNIQUE_NAME>" + ROOT + "</PARENT_UNIQUE_NAME>") + "</Member></Tuple>";
	}

	private void answer(HttpExchange x) throws IOException {
		String q = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
		String rows = null;
		String axis = "";
		String cells = "";
		if (q.contains("<Discover ")) {
			rows = q.contains("DBSCHEMA_CATALOGS") ? row("CATALOG_NAME", "Shop")
					: q.contains("MDSCHEMA_CUBES") ? row("CATALOG_NAME", "Shop", "CUBE_NAME", "Orders")
							: q.contains("MDSCHEMA_DIMENSIONS")
									? row("CUBE_NAME", "Orders", "DIMENSION_NAME", "Street", "DIMENSION_UNIQUE_NAME", "[Street]", "DEFAULT_HIERARCHY", "[Street]")
									: "";
		} else if (q.contains("PARENT_UNIQUE_NAME")) {
			axis = "<Axis name=\"Axis0\"><Tuples/></Axis><Axis name=\"Axis1\"><Tuples>" + member(ROOT) + member(SS) + member(SZ) + "</Tuples></Axis>";
		} else {
			reads.add(q);
			onRead.run();
			StringBuilder tuples = new StringBuilder();
			int n = 0;
			for (String m : new String[] { SS, SZ }) {
				if (!empty && q.contains(m)) {
					tuples.append(member(m));
					cells += "<Cell CellOrdinal=\"" + n++ + "\"><Value>" + (m.equals(SS) ? "ss" : "sz") + "</Value></Cell>";
				}
			}
			axis = "<Axis name=\"Axis0\"><Tuples>" + tuples + "</Tuples></Axis>";
		}
		String root = rows != null ? "<root xmlns=\"urn:schemas-microsoft-com:xml-analysis:rowset\">" + rows + "</root>"
				: "<root xmlns=\"urn:schemas-microsoft-com:xml-analysis:mddataset\"><Axes>" + axis + "</Axes><CellData>" + cells + "</CellData></root>";
		byte[] b = ("<soap:Envelope xmlns:soap=\"http://schemas.xmlsoap.org/soap/envelope/\"><soap:Body><R xmlns=\"urn:schemas-microsoft-com:xml-analysis\"><return>"
				+ root + "</return></R></soap:Body></soap:Envelope>").getBytes(StandardCharsets.UTF_8);
		x.getResponseHeaders().set("Content-Type", "text/xml");
		x.sendResponseHeaders(200, b.length);
		x.getResponseBody().write(b);
		x.close();
	}

	private static CellExportContext bases() {
		return new CellExportContext(CellsExportType.BOTH, 1000, true, true, true);
	}

	private IElement element(String name) {
		return new ElementTree("other", IcuKeys::key).provide(name, ElementType.ELEMENT_NUMERIC);
	}

	/** The root stands for its base elements; the two whose names share a key each keep their own cell. */
	@Test
	void aConsolidatedElementStandsForItsBaseElements() {
		IDimension street = cube.getDimensions()[0];
		List<String> values = new ArrayList<>();
		ICellsExporter cells = cube.getCellsExporter(new IElement[][] { { element(ROOT) } }, bases());
		while (cells.hasNext()) {
			ICell c = cells.next();
			values.add(c.getPathNames()[0] + "=" + c.getValue() + "/" + street.getElementById(c.getPathIds().get(0)).getName());
		}
		assertEquals(List.of(SS + "=ss/" + SS, SZ + "=sz/" + SZ), values);
	}

	@Test
	void aSingleCellIsReadForExactlyTheMemberNamed() {
		cube.getCell(new IElement[] { element(SS) });
		assertTrue(reads.getLast().contains(SS), reads.getLast());
	}

	@Test
	void anUnknownElementIsAnError() {
		JocException e = assertThrows(JocException.class, () -> cube.getCellsExporter(new IElement[][] { { element("[Street].[Nowhere]") } }, bases()));
		assertTrue(e.getMessage().contains("[Street].[Nowhere]"), e.getMessage());
	}

	/** One member per query ({@code max-cells} 1), none with a cell. */
	@Test
	void aReadIsCancelledBetweenEmptySlices() {
		empty = true;
		CellExportContext context = bases();
		ReadControl control = new ReadControl(null);
		context.setReadControl(control);
		onRead = () -> control.cancel("the test");
		assertThrows(OlapReadCancelledException.class, () -> cube.getCellsExporter(new IElement[][] { { element(ROOT) } }, context).hasNext());
		assertEquals(1, reads.size());
	}
}
