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

import java.net.URI;
import java.time.Duration;
import java.util.EnumSet;
import java.util.Set;

import com.proclos.joc.IConnection;
import com.proclos.joc.JocCapability;
import com.proclos.joc.JocConnectionProperties;
import com.proclos.joc.JocDriver;
import com.proclos.joc.JocException;
import com.proclos.joc.JocTls;
import com.proclos.joc.JocUrl;

/**
 * The driver of a fluxolap server, over its JSON REST API: URL {@code joc:flux-http://host:port} (or
 * {@code joc:flux-http:https://host/prefix} behind a proxy that adds TLS). fluxolap has no authentication, so the server
 * must be reachable only by its clients (a container network, {@code FLUXOLAP_HOST=127.0.0.1}).
 *
 * <p>Like a JDBC driver, {@link #connect} hands out a new connection, unopened; whoever got it closes it. Own property:
 * {@value #BATCH} (cells or elements per write request, default 100,000). {@code timeout} (milliseconds) limits each
 * request until its answer begins, a streamed export too; without one only connecting is limited (10 s). {@code ssl} ({@code trust}: an https server's
 * certificate is accepted without checks, see {@link JocTls}).
 */
public final class FluxHttpDriver implements JocDriver {

	public static final String NAME = "flux-http";
	/** Cells per {@code PUT .../cells} request of a load. */
	public static final String BATCH = "batch";
	static final int DEFAULT_BATCH = 100_000;

	/** What a fluxolap server offers over HTTP; planning, virtual elements and read-only databases need the embedded engine. */
	static final Set<JocCapability> CAPABILITIES = Set.copyOf(EnumSet.of(JocCapability.WRITE, JocCapability.BACKUP_RESTORE, JocCapability.LOCAL_FILES, JocCapability.ENGINE_STATISTICS));

	@Override
	public String name() {
		return NAME;
	}

	/** The URL of the server at {@code host:port}. */
	public static String url(String host, int port) {
		return JocUrl.of(NAME, "//" + host + ":" + port);
	}

	@Override
	public IConnection connect(String url, JocConnectionProperties properties) {
		JocConnectionProperties p = properties == null ? JocConnectionProperties.empty() : properties;
		URI base = baseUri(url);
		long timeout = parseLong(p.get(JocConnectionProperties.TIMEOUT), 0);
		int batch = (int) Math.max(1, Math.min(Integer.MAX_VALUE, parseLong(p.get(BATCH), DEFAULT_BATCH)));
		return new FluxHttpConnection(new FluxHttpClient(base, timeout > 0 ? Duration.ofMillis(timeout) : null, JocTls.trusts(p) ? JocTls.trustAll() : null), batch);
	}

	/** The REST API's base URI ({@code .../api/v1}) of a driver URL. */
	static URI baseUri(String url) {
		String rest = JocUrl.rest(url);
		if (rest == null || rest.isBlank()) {
			throw new JocException("Not a fluxolap server URL (expected joc:flux-http://host:port): " + url);
		}
		String server;
		if (rest.startsWith("//")) {
			server = "http:" + rest;
		} else if (rest.startsWith("http://") || rest.startsWith("https://")) {
			server = rest;
		} else {
			throw new JocException("Not a fluxolap server URL (expected joc:flux-http://host:port): " + url);
		}
		while (server.endsWith("/")) {
			server = server.substring(0, server.length() - 1);
		}
		try {
			URI uri = URI.create(server + "/api/v1");
			if (uri.getHost() == null) {
				throw new IllegalArgumentException("no host");
			}
			return uri;
		} catch (IllegalArgumentException e) {
			throw new JocException("Not a fluxolap server URL (" + e.getMessage() + "): " + url);
		}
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

	@Override
	public Set<JocCapability> capabilities() {
		return CAPABILITIES;
	}
}
