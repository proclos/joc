/*
 * JOC (Java OLAP Connectivity)
 * Copyright (C) 2008-2013 Jedox AG, Freiburg, Germany (palojlib, relicensed to the LGPL, see NOTICE)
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

import com.proclos.joc.IConnectionInfo.EncryptionType;

/**
 * represent a connection configuration to a server
 * 
 * @author khaddadin
 *
 */
public interface IConnectionConfiguration {

	public interface IClientInfo {
		public String getClient();

		public String getClientDesc();
	}

	/**
	 * which OLAP backend colibri's {@code ConnectionManager} should hand back for this configuration.
	 */
	public static enum ConnectionType {
		/**
		 * A Palo/Jedox server (CSV over HTTP), the only backend before fluxolap. Named {@code legacy} until 2026-11-14;
		 * {@link #parse} still accepts that name ({@link #LEGACY_NAME}).
		 */
		PALO,
		/** The fluxolap engine embedded in this process (driver {@code joc:flux:}). */
		FLUX,
		/** A fluxolap server, over its REST API (driver {@code joc:flux-http://host:port}); written {@code flux-http}. */
		FLUX_HTTP;

		/**
		 * The former validation mode {@code both} (reads from Palo, writes mirrored to fluxolap), removed in 2026-11. Its value is
		 * still accepted in a connection's XML, so that a project keeps loading; only opening such a connection fails, with
		 * {@link #BOTH_REMOVED}. {@code OLAP.migrateToFlux} and {@code OLAP.compareStructures} take a {@code Palo} connection (since 2026-11-16).
		 */
		public static final String REMOVED_BOTH = "both";

		/** The former name of {@link #PALO}, still accepted by {@link #parse}, so existing connections and settings keep working. */
		public static final String LEGACY_NAME = "legacy";

		/** The message for a connection that still asks for {@value #REMOVED_BOTH}. */
		public static final String BOTH_REMOVED = "connectionType 'both' was removed (reads from Palo with writes mirrored to fluxolap); "
				+ "use 'palo', 'flux' or 'flux-http'. OLAP.migrateToFlux and OLAP.compareStructures take a connection of type Palo (the Palo server with its user and password).";

		/**
		 * The type a connection names, case-insensitive and trimmed: {@code palo} (or its former name {@code legacy}) or
		 * {@code flux}.
		 *
		 * @throws IllegalArgumentException for {@value #REMOVED_BOTH} (with {@link #BOTH_REMOVED}) and for unknown values
		 */
		public static ConnectionType parse(String value) {
			String v = value.trim();
			if (REMOVED_BOTH.equalsIgnoreCase(v)) {
				throw new IllegalArgumentException(BOTH_REMOVED);
			}
			if (LEGACY_NAME.equalsIgnoreCase(v)) {
				return PALO;
			}
			return valueOf(v.toUpperCase(java.util.Locale.ROOT).replace('-', '_'));
		}
	}

	/** which backend this connection uses; colibri's configuration defaults it to the application property colibri.olap.connectionType. */
	public ConnectionType getConnectionType();

	public void setConnectionType(ConnectionType type);

	/**
	 * get the olap server host
	 * 
	 * @return host olap host
	 */
	public String getHost();

	/**
	 * get the olap server port
	 * 
	 * @return port olap port
	 */
	public String getPort();

	/**
	 * get the username
	 * 
	 * @return username olap password
	 */
	public String getUsername();

	/**
	 * get the username's password
	 * 
	 * @return password olap user password
	 */
	public String getPassword();

	/**
	 * get the amount of time to wait for response before firing a timeout exception.
	 * 
	 * @return timeout connection timeout
	 */
	public int getTimeout();

	/**
	 * get whether ssl connection is preferred or not. It only has an effect if olap server ssl mode is optional {@link EncryptionType#ENCRYPTION_OPTIONAL}
	 * 
	 * @return sslPreferred if true ssl connection will be used when olap encryption mode is optional, otherwise false.
	 */
	public boolean isSslPreferred();

	/**
	 * set the host of the olap server.
	 * 
	 * @param host olap host
	 */
	public void setHost(String host);

	/**
	 * set the port of the olap connection.
	 * 
	 * @param port olap port
	 */
	public void setPort(String port);

	/**
	 * set the user name in olap server.
	 * 
	 * @param username user name
	 */
	public void setUsername(String username);

	/**
	 * set the password of the user in olap server.
	 * 
	 * @param password olap user password
	 */
	public void setPassword(String password);

	/**
	 * set the amount of time in milliseconds to wait for response before firing a timeout exception.
	 * 
	 * @param timeout connection timeout
	 */
	public void setTimeout(int timeout);

	/**
	 * set whether ssl connection is preferred or not. It only has an effect if olap server ssl mode is optional {@link EncryptionType#ENCRYPTION_OPTIONAL}
	 * 
	 * @param sslPreferred true ssl connection will be used when olap encryption mode is optional, otherwise false.
	 */
	public void setSslPreferred(boolean sslPreferred);

	/**
	 * get the client information of this connection (colibri: {@code ClientInfo})
	 * 
	 * @return client client info
	 */
	public IClientInfo getClientInfo();

	/**
	 * set the client information of this connection (colibri: {@code ClientInfo})
	 * 
	 * @param info client info
	 */
	public void setClientInfo(IClientInfo info);

}
