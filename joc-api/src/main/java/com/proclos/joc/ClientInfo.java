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

import com.proclos.joc.IConnectionConfiguration.IClientInfo;

/**
 * Information about the client connecting to olap
 * 
 * @author khaddadin
 *
 */
public class ClientInfo implements IClientInfo, Cloneable {

	private final String client;
	private final String clientDesc;

	/**
	 * Constructor to build a ClientInfo object
	 * 
	 * @param client     client name
	 * @param clientDesc client descriptor
	 */
	public ClientInfo(String client, String clientDesc) {
		this.client = client;
		this.clientDesc = clientDesc;
	}

	/**
	 * get the client name, e.g. ETL
	 * 
	 * @return client name
	 */
	public String getClient() {
		return client;
	}

	/**
	 * get the client description, e.g. Jedox ETL server
	 * 
	 * @return client description
	 */
	public String getClientDesc() {
		return clientDesc;
	}

	protected Object clone() throws CloneNotSupportedException {
		return super.clone();
	}

}
