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

package com.proclos.joc.core;

import com.proclos.joc.IConnectionConfiguration;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;


/**
 * A connection's configuration as plain data. The connection type is {@link ConnectionType#FLUX} unless set; an
 * application that has a default of its own sets it (colibri: {@code OlapConnectionConfiguration}).
 */
public class ConnectionConfiguration implements IConnectionConfiguration {

	private String host;
	private String port;
	private String username;
	private String password;
	private int timeout;
	private boolean sslPreferred;
	private IClientInfo clientInfo;
	private ConnectionType connectionType = ConnectionType.FLUX;

	public ConnectionConfiguration() {
	}

	public String getHost() {
		return this.host;
	}

	public String getPort() {
		return this.port;
	}

	public String getUsername() {
		return this.username;
	}

	public String getEncodedUsername() {
		if (this.username == null || this.username.isEmpty())
			return this.username;
		return URLEncoder.encode(this.username, StandardCharsets.UTF_8);
	}

	public String getPassword() {
		return this.password;
	}

	public int getTimeout() {
		return this.timeout;
	}

	public boolean isSslPreferred() {
		return this.sslPreferred;
	}

	public void setHost(String host) {
		this.host = host;
	}

	public void setPort(String port) {
		this.port = port;
	}

	public void setUsername(String username) {
		this.username = username;
	}

	public void setPassword(String password) {
		this.password = password;
	}

	public void setTimeout(int timeout) {
		this.timeout = timeout;
	}

	public void setSslPreferred(boolean sslPreferred) {
		this.sslPreferred = sslPreferred;
	}

	public IClientInfo getClientInfo() {
		return clientInfo;
	}

	public void setClientInfo(IClientInfo info) {
		this.clientInfo = info;
	}

	public ConnectionType getConnectionType() {
		return connectionType;
	}

	public void setConnectionType(ConnectionType type) {
		this.connectionType = type;
	}

}
