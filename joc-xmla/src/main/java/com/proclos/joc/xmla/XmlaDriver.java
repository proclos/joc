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

import java.net.URI;
import java.time.Duration;
import java.util.Set;

import com.proclos.joc.JocCapability;
import com.proclos.joc.JocConnectionProperties;
import com.proclos.joc.JocDriver;
import com.proclos.joc.JocException;
import com.proclos.joc.JocTls;
import com.proclos.joc.JocUrl;
import com.proclos.joc.IConnection;
import com.proclos.joc.xmla.client.XmlaClient;

/**
 * The JOC driver of XMLA servers: URL {@code joc:xmla:<endpoint URL>} (for example
 * {@code joc:xmla:http://localhost:8080/emondrian/xmla}), found through {@code META-INF/services}. Read-only.
 *
 * <p><b>Properties</b>: {@code user} and {@code password} (HTTP Basic, sent only when a user is set), {@code timeout}
 * (milliseconds until a response begins, 0 for none), {@value #MAX_CELLS} (the most cells one MDX query of a cell read
 * may return; a larger read is split into slices, default 100,000: servers answer several small cross joins much faster
 * than one large one), {@code ssl} ({@code trust}: an https endpoint's certificate is accepted without checks, see
 * {@link JocTls}).
 *
 * <p><b>Instances</b>: a new connection on every {@link #connect}, as with JDBC; whoever gets it closes it.
 */
public final class XmlaDriver implements JocDriver {

	public static final String NAME = "xmla";

	/** The most cells one query of a cell read may return. */
	public static final String MAX_CELLS = "max-cells";

	static final long DEFAULT_MAX_CELLS = 100_000;

	@Override
	public String name() {
		return NAME;
	}

	/** The URL of an endpoint. */
	public static String url(String endpoint) {
		return JocUrl.of(NAME, endpoint);
	}

	@Override
	public IConnection connect(String url, JocConnectionProperties properties) {
		JocConnectionProperties p = properties == null ? JocConnectionProperties.empty() : properties;
		String endpoint = JocUrl.rest(url);
		if (endpoint == null || !(endpoint.startsWith("http://") || endpoint.startsWith("https://"))) {
			throw new JocException("Not an XMLA URL (expected joc:xmla:http(s)://host/path): " + url);
		}
		String user = p.get(JocConnectionProperties.USER);
		XmlaClient.Builder b = XmlaClient.builder(URI.create(endpoint));
		if (JocTls.trusts(p)) {
			b.sslContext(JocTls.trustAll());
		}
		if (user != null && !user.isBlank()) {
			b.basicAuth(user, p.get(JocConnectionProperties.PASSWORD));
		}
		long timeout = parseLong(p.get(JocConnectionProperties.TIMEOUT), 0);
		if (timeout > 0) {
			b.requestTimeout(Duration.ofMillis(timeout));
		}
		return new XmlaConnection(b.build(), endpoint, user, parseLong(p.get(MAX_CELLS), DEFAULT_MAX_CELLS));
	}

	private static long parseLong(String value, long defaultValue) {
		if (value == null || value.isBlank()) {
			return defaultValue;
		}
		try {
			return Long.parseLong(value.trim());
		} catch (NumberFormatException e) {
			return defaultValue;
		}
	}

	/** None: XMLA connections only read (no {@code WRITE}), and offer none of the optional reads. */
	@Override
	public Set<JocCapability> capabilities() {
		return Set.of();
	}
}
