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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * Against a real server: Mondrian's FoodMart sample (eMondrian Community), the endpoint in XMLA_TEST_URL, e.g.
 * http://127.0.0.1:8080/emondrian/xmla. Skipped without it.
 */
class XmlaServerTest {

	private static XmlaClient client() {
		String url = System.getenv("XMLA_TEST_URL");
		assumeTrue(url != null, "no XMLA server (XMLA_TEST_URL)");
		return XmlaClient.builder(URI.create(url)).build();
	}

	@Test
	void metadata() {
		XmlaClient c = client();
		assertTrue(c.catalogs().stream().anyMatch(r -> "FoodMart".equals(r.get("CATALOG_NAME"))));
		assertTrue(c.cubes("FoodMart").stream().anyMatch(r -> "Sales".equals(r.get("CUBE_NAME"))));
		assertTrue(c.dimensions("FoodMart", "Sales").stream().anyMatch(r -> "[Store]".equals(r.get("DIMENSION_UNIQUE_NAME"))));
		assertFalse(c.levels("FoodMart", "Sales").isEmpty());
		assertTrue(c.memberProperties("FoodMart", "Sales").stream().anyMatch(r -> "Store Type".equals(r.get("PROPERTY_NAME"))));
	}

	@Test
	void membersWithTheirPropertiesInOneQuery() {
		XmlaClient c = client();
		List<Member> stores = new ArrayList<>();
		c.execute("FoodMart", "SELECT {} ON 0, [Store].[Store Name].MEMBERS DIMENSION PROPERTIES [Store].[Store Name].[Store Type], PARENT_UNIQUE_NAME ON 1 FROM [Sales]",
				new CellSetHandler() {
					@Override
					public void tuple(int axis, int position, List<Member> members) {
						if (axis == 1) {
							stores.add(members.get(0));
						}
					}
				});
		assertTrue(stores.size() > 20, "stores: " + stores.size());
		Member store = stores.get(0);
		assertNotNull(store.property("Store Type"), store.toString());
		assertNotNull(store.property("PARENT_UNIQUE_NAME"), store.toString());
		assertEquals(1, c.getRequestCount());
	}

	@Test
	void cellsAndFaults() {
		XmlaClient c = client();
		long[] count = { 0 };
		double[] sum = { 0 };
		c.execute("FoodMart", "SELECT {[Measures].[Unit Sales]} ON 0, NON EMPTY [Time].[1997].Children ON 1 FROM [Sales]", new CellSetHandler() {
			@Override
			public void cell(long ordinal, Object value, String formatted) {
				count[0]++;
				sum[0] += ((Number) value).doubleValue();
			}
		});
		assertEquals(4, count[0]);
		assertEquals(266773.0, sum[0], 0.5, "FoodMart's Unit Sales of 1997");
		XmlaException e = assertThrows(XmlaException.class, () -> c.execute("FoodMart", "SELECT FROM [Nope]", new CellSetHandler() {
		}));
		assertTrue(e.getMessage().contains("Nope"), e.getMessage());
	}
}
