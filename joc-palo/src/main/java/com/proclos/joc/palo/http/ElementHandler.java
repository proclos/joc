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

package com.proclos.joc.palo.http;

import com.proclos.joc.OlapException;
import com.proclos.joc.JocException;

/**
 * handler used by {@link Element} to make request on olap server
 * 
 * @author khaddadin
 *
 */

public final class ElementHandler {

	private static final String ELEMENT_INFO_REQUEST = "/element/info?";
	private static final String ELEMENT_RENAME_REQUEST = "/element/rename?";
	private static final String ELEMENT_MOVE_REQUEST = "/element/move?";
	private final HttpHandler handler;

	public ElementHandler(HttpHandler handler) throws OlapException, JocException {
		this.handler = handler;
	}

	protected String getInfo(int databaseId, int dimensionId, int id) throws OlapException, JocException {

		StringBuilder ELEMENT_INFO_REQUEST_BUFFER = new StringBuilder(ELEMENT_INFO_REQUEST);
		StringBuilder currentRequest = ELEMENT_INFO_REQUEST_BUFFER.append("database=").append(databaseId).append("&dimension=").append(dimensionId)
				.append("&element=").append(id);
		String[][] response = handler.send(currentRequest, true, true);
		return response[0][0];
	}

	public void rename(int databaseId, int dimensionId, int id, String name) throws OlapException, JocException {
		StringBuilder ELEMENT_RENAME_REQUEST_BUFFER = new StringBuilder(ELEMENT_RENAME_REQUEST);
		StringBuilder currentRequest = ELEMENT_RENAME_REQUEST_BUFFER.append("dimension=").append(dimensionId).append("&database=").append(databaseId)
				.append("&element=").append(id).append("&new_name=").append(name);
		handler.send(currentRequest, true, false);

	}

	public void move(int databaseId, int dimensionId, int id, int position) {
		StringBuilder ELEMENT_MOVE_REQUEST_BUFFER = new StringBuilder(ELEMENT_MOVE_REQUEST);
		StringBuilder currentRequest = ELEMENT_MOVE_REQUEST_BUFFER.append("dimension=").append(dimensionId).append("&database=").append(databaseId)
				.append("&element=").append(id).append("&position=").append(position);
		handler.send(currentRequest, true, false);

	}

}
