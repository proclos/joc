/*
 * JOC (Java OLAP Connectivity)
 * Copyright (C) 2018-2026 proclos flexco, Wien, Austria
 *
 * This library is free software; you can redistribute it and/or modify it under the terms of the GNU Lesser General
 * Public License as published by the Free Software Foundation; either version 2.1 of the License, or (at your option)
 * any later version.
 *
 * This library is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied
 * warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU Lesser General Public License for more
 * details.
 *
 * You should have received a copy of the GNU Lesser General Public License along with this library; if not, see
 * <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */

package com.proclos.joc.palo;

import java.util.Set;

import com.proclos.joc.JocCapability;
import com.proclos.joc.JocConnectionProperties;
import com.proclos.joc.JocDriver;
import com.proclos.joc.JocUrl;
import com.proclos.joc.OlapException;
import com.proclos.joc.JocException;
import com.proclos.joc.palo.http.HttpHandler;
import com.proclos.joc.IConnection;
import com.proclos.joc.IConnectionConfiguration.ConnectionType;
import com.proclos.joc.ClientInfo;
import com.proclos.joc.core.ConnectionConfiguration;

/**
 * The JOC driver of a Palo/Jedox server: URL {@code joc:palo://host:port}, found by {@code JocDriverManager} through
 * {@code META-INF/services/com.proclos.joc.JocDriver}.
 *
 * <p><b>Properties</b>: the standard ones ({@code user}, {@code password}, {@code timeout} in milliseconds,
 * {@code client}, {@code clientDescription}; {@code sslPreferred=true} is refused, the driver has no TLS), {@link Connection#PRELOAD} and
 * {@link Connection#PRELOAD_DELAY}, and two settings of the HTTP client that apply to the whole process (they always
 * did): {@value #ACCEPT_GZIP} and {@value #REUSE_SOCKETS}, applied on every {@link #connect} that sets them.
 *
 * <p><b>Instances</b>: a new connection on every {@link #connect}, as with JDBC; whoever gets it closes it
 * ({@code close()} logs out of the server). It is handed out <em>unopened</em>: a caller may prepare the transport
 * (colibri trusts the server's certificate first) and then calls {@code open()}, which does nothing on an open
 * connection.
 */
public final class PaloDriver implements JocDriver {

	public static final String NAME = "palo";

	/** {@code false} asks the server not to compress its answers. Process-wide. */
	public static final String ACCEPT_GZIP = "acceptGzip";

	/** {@code true} keeps sockets to the server open between requests. Process-wide. */
	public static final String REUSE_SOCKETS = "reuseSockets";

	/**
	 * What a Palo server offers: writes, rules, backup and restore (through the shared directory) and its user model; no
	 * virtual elements, no planning writes, no element ids chosen by the caller, no read-only databases.
	 */
	static final Set<JocCapability> CAPABILITIES = Set.of(JocCapability.WRITE, JocCapability.RULES, JocCapability.BACKUP_RESTORE,
			JocCapability.USER_INFO);

	@Override
	public String name() {
		return NAME;
	}

	@Override
	public Set<JocCapability> capabilities() {
		return CAPABILITIES;
	}

	/** The URL of a server: {@code joc:palo://host:port}. */
	public static String url(String host, String port) {
		return JocUrl.of(NAME, "//" + host + ":" + port);
	}

	@Override
	public IConnection connect(String url, JocConnectionProperties properties) throws OlapException {
		JocConnectionProperties p = properties == null ? JocConnectionProperties.empty() : properties;
		String rest = JocUrl.rest(url);
		if (rest == null || !rest.startsWith("//")) {
			throw new JocException("Not a Palo URL (expected joc:palo://host:port): " + url);
		}
		String hostPort = rest.substring(2);
		int colon = hostPort.lastIndexOf(':');
		String host = colon < 0 ? hostPort : hostPort.substring(0, colon);
		String port = colon < 0 ? "7777" : hostPort.substring(colon + 1);
		if (Boolean.parseBoolean(p.get(JocConnectionProperties.SSL_PREFERRED, "false").trim())) {
			// refused, not ignored: whoever sets it would believe the password and the data travel encrypted
			throw new JocException("The Palo driver has no encrypted connection: " + JocConnectionProperties.SSL_PREFERRED
					+ "=true is not supported. Leave it out, and protect the way to the server (a VPN or an SSH tunnel).");
		}
		applyProcessSettings(p);
		String user = p.get(JocConnectionProperties.USER);
		ConnectionConfiguration config = new ConnectionConfiguration();
		config.setConnectionType(ConnectionType.PALO);
		config.setHost(host);
		config.setPort(port);
		config.setUsername(user);
		config.setPassword(p.get(JocConnectionProperties.PASSWORD));
		config.setTimeout(Integer.parseInt(p.get(JocConnectionProperties.TIMEOUT, "0").trim()));
		String client = p.get(JocConnectionProperties.CLIENT);
		if (client != null) {
			config.setClientInfo(new ClientInfo(client, p.get(JocConnectionProperties.CLIENT_DESCRIPTION, "")));
		}
		return new Connection(config, p);
	}

	private static void applyProcessSettings(JocConnectionProperties p) {
		String gzip = p.get(ACCEPT_GZIP);
		if (gzip != null && !gzip.isBlank()) {
			HttpHandler.acceptGzip = Boolean.parseBoolean(gzip.trim());
		}
		String reuse = p.get(REUSE_SOCKETS);
		if (reuse != null && !reuse.isBlank()) {
			HttpHandlerInfo.setReuseSockets(Boolean.parseBoolean(reuse.trim()));
		}
	}

}
