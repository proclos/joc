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

package com.proclos.joc;

import java.util.Set;


/**
 * An OLAP driver, as {@code java.sql.Driver} is a JDBC driver: it serves the connection URLs it accepts and hands out
 * {@link IConnection}s for them. A driver is a jar on the class path with a
 * {@code META-INF/services/com.proclos.joc.JocDriver} entry, found by {@link JocDriverManager}; it can also be
 * registered by hand ({@link JocDriverManager#register}).
 *
 * <p>The driver owns its instance policy: an embedded engine hands out its one connection per process, a client of a
 * server may pool by host and user. Callers cache what they get, but must not assume either policy.
 */
public interface JocDriver {

	/**
	 * The driver's name, which is also its URL scheme: the driver {@code flux} serves {@code joc:flux:…}, the driver
	 * {@code palo} serves {@code joc:palo://host:port}.
	 */
	String name();

	/** Whether this driver serves the URL. By default: the URL's driver name ({@link JocUrl#driverName}) is {@link #name()}. */
	default boolean acceptsUrl(String url) {
		return name().equals(JocUrl.driverName(url));
	}

	/**
	 * A connection for the URL. The properties carry what the URL doesn't: user, password, timeouts and the driver's own
	 * settings ({@link JocConnectionProperties}). Whether it is open already is the driver's choice (an embedded engine
	 * opens, a client of a server may leave that to the caller): callers call {@code open()}, which does nothing on an
	 * open connection.
	 *
	 * @throws OlapException if the backend can't be reached or refuses the connection
	 */
	IConnection connect(String url, JocConnectionProperties properties) throws OlapException;

	/**
	 * What the driver can offer at most ({@link JocCapability}), for questions asked before a connection exists: a
	 * connection's {@link IConnection#capabilities()} are a subset. Empty by default.
	 */
	default Set<JocCapability> capabilities() {
		return Set.of();
	}

	/**
	 * Whether {@link #connect} would be allowed, without connecting: for an application that chooses between drivers
	 * (colibri's default OLAP backend). Throws {@link JocDriverUnavailableException} if the driver can't serve (the
	 * embedded fluxolap driver without a valid licence); does nothing by default. May do I/O, must not open the
	 * connection.
	 */
	default void check(String url, JocConnectionProperties properties) throws JocDriverUnavailableException {
	}

	/**
	 * What the driver reports about itself for a status page, as ordered name/value pairs: the embedded fluxolap driver's
	 * licence (holder, end, state), for example. Empty by default. Must not open a connection or block.
	 */
	default java.util.Map<String, String> details() {
		return java.util.Map.of();
	}

	/**
	 * Releases everything the driver holds (connections, native resources). Called once when the application stops;
	 * a later {@link #connect} starts afresh. Does nothing by default.
	 */
	default void shutdown() {
	}
}
