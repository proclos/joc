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
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.proclos.joc.JocDriverManager;
import com.proclos.joc.JocException;

/** URLs and discovery, without a server. */
class FluxHttpDriverUrlTest {

	@Test
	void urlsNameTheServersApi() {
		assertEquals("http://olap:7777/api/v1", FluxHttpDriver.baseUri("joc:flux-http://olap:7777").toString());
		assertEquals("http://olap:7777/api/v1", FluxHttpDriver.baseUri("joc:flux-http://olap:7777/").toString());
		assertEquals("https://example.org/olap/api/v1", FluxHttpDriver.baseUri("joc:flux-http:https://example.org/olap").toString());
		assertEquals("joc:flux-http://127.0.0.1:7777", FluxHttpDriver.url("127.0.0.1", 7777));
		assertThrows(JocException.class, () -> FluxHttpDriver.baseUri("joc:flux-http:olap"));
		assertThrows(JocException.class, () -> FluxHttpDriver.baseUri("joc:flux-http:"));
	}

	@Test
	void theDriverIsDiscovered() {
		assertTrue(JocDriverManager.findDriver("joc:flux-http://olap:7777").orElse(null) instanceof FluxHttpDriver);
	}
}
