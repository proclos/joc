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

import java.util.HashMap;
import java.util.Map;

import com.proclos.joc.OlapException;
import com.proclos.joc.JocException;
import com.proclos.joc.IConnectionInfo;
import com.proclos.joc.IDatabase;
import com.proclos.joc.IDatabase.DatabaseType;
import com.proclos.joc.palo.Connection;
import com.proclos.joc.core.ConnectionInfo;
import com.proclos.joc.palo.HttpHandlerInfo;
import com.proclos.joc.palo.PaloObjectFactory;
import com.proclos.joc.core.UserInfo;

/**
 * handler used by {@link Connection} to make request on olap server
 * 
 * @author khaddadin
 *
 */
public class ConnectionHandler {

	private final HttpHandlerInfo connectionConfiguration;
	private final HttpHandler handler;
	private static final String SERVER_INFO_REQUEST = "/server/info";
	private static final String SERVER_SHUTDOWN_REQUEST = "/server/shutdown?";
	private static final String LIST_DATABASE_REQUEST = "/server/databases?";
	private static final String CREATE_DATABASE_REQUEST = "/database/create?";
	private static final String USER_INFO_REQUEST = "/server/user_info?";
	private static final String REMOVE_DATABASE_REQUEST = "/database/destroy?";
	private static final String SERVER_SAVE_REQUEST = "/server/save?";

	public ConnectionHandler(HttpHandlerInfo connectionConfiguration) throws OlapException, JocException {
		this.connectionConfiguration = connectionConfiguration;
		IConnectionInfo info = getServerInfo();
		connectionConfiguration.setServerInfo(info);
		handler = new HttpHandler(connectionConfiguration);
	}

	public HttpHandler getHttpHandler() {
		return handler;
	}

	public int getServerToken() throws OlapException {

		StringBuilder SERVER_INFO_REQUEST_BUFFER = new StringBuilder(SERVER_INFO_REQUEST);
		StringBuilder currentRequest = SERVER_INFO_REQUEST_BUFFER;
		String[][] response = handler.send(currentRequest, false, true);
		return Integer.parseInt(response[0][0]);
	}

	public IConnectionInfo getServerInfo() throws OlapException {

		StringBuilder SERVER_INFO_REQUEST_BUFFER = new StringBuilder(SERVER_INFO_REQUEST);
		StringBuilder currentRequest = SERVER_INFO_REQUEST_BUFFER;
		// special case, this should be possible even without calling open()
		HttpHandler handler = new HttpHandler(connectionConfiguration);
		String[][] response = handler.send(currentRequest, false, false);
		return new ConnectionInfo(response[0][0], response[0][1], response[0][2], response[0][3], response[0][4], response[0][5]);
	}

	public Map<String, IDatabase> getDatabases() throws OlapException, NumberFormatException, JocException {

		StringBuilder LIST_DATABASE_REQUEST_BUFFER = new StringBuilder(LIST_DATABASE_REQUEST);
		StringBuilder currentRequest = LIST_DATABASE_REQUEST_BUFFER.append("show_normal=1&show_system=1&show_user_info=1");
		String[][] responses = handler.send(currentRequest, true, false);
		HashMap<String, IDatabase> databases = new HashMap<>();
		DatabaseType type = DatabaseType.DATABASE_NORMAL;
		for (int i = 0; i < responses.length; i++) {
			switch (Integer.parseInt(responses[i][5])) {
			case 0:
				type = DatabaseType.DATABASE_NORMAL;
				break;
			case 1:
				type = DatabaseType.DATABASE_SYSTEM;
				break;
			case 3:
				type = DatabaseType.DATABASE_USERINFO;
				break;
			default:
				throw new JocException(responses[i][5] + " is not a possible value for database type.");
			}

			databases.put(responses[i][1].toLowerCase(), PaloObjectFactory.getInstance().createDatabase(new DatabaseHandler(handler),
					Integer.parseInt(responses[i][0]), responses[i][1], type, responses[i][2], responses[i][3], responses[i][4]));
		}
		return databases;
	}

	public IDatabase addDatabase(String name, DatabaseType type) throws OlapException {

		StringBuilder CREATE_DATABASE_REQUEST_BUFFER = new StringBuilder(CREATE_DATABASE_REQUEST);
		StringBuilder currentRequest = CREATE_DATABASE_REQUEST_BUFFER.append("new_name=").append(Helpers.urlEncode(name)).append("&type=")
				.append(type.ordinal());
		String[][] responses = handler.send(currentRequest, true, false);
		return PaloObjectFactory.getInstance().createDatabase(new DatabaseHandler(handler), Integer.parseInt(responses[0][0]), responses[0][1], type,
				responses[0][2], responses[0][3], responses[0][4]);
	}

	public IDatabase restoreDatabase(String name, DatabaseType type, String filename) {
		StringBuilder CREATE_DATABASE_REQUEST_BUFFER = new StringBuilder(CREATE_DATABASE_REQUEST);
		StringBuilder currentRequest = CREATE_DATABASE_REQUEST_BUFFER.append("new_name=").append(Helpers.urlEncode(name)).append("&type=")
				.append(type.ordinal()).append("&external_identifier=").append(Helpers.urlEncode(filename));
		String[][] responses = handler.send(currentRequest, true, false);
		return PaloObjectFactory.getInstance().createDatabase(new DatabaseHandler(handler), Integer.parseInt(responses[0][0]), responses[0][1], type,
				responses[0][2], responses[0][3], responses[0][4]);
	}

	public boolean removeDatabase(int id) throws OlapException {
		StringBuilder REMOVE_DATABASE_REQUEST_BUFFER = new StringBuilder(REMOVE_DATABASE_REQUEST);
		StringBuilder currentRequest = REMOVE_DATABASE_REQUEST_BUFFER.append("database=").append(id);
		String[][] responses = handler.send(currentRequest, true, false);
		return responses[0][0] == "1";
	}

	public String open() throws OlapException {
		handler.setSessionId(); // now connectionConfiguration holds session id.
		return connectionConfiguration.getSessionId();
	}

	public void close(boolean stop) throws OlapException {
		handler.resetSessionId(stop);
	}

	public UserInfo getUserInfo(boolean withPermission) {

		StringBuilder USER_INFO_REQUEST_BUFFER = new StringBuilder(USER_INFO_REQUEST);
		USER_INFO_REQUEST_BUFFER.append(withPermission ? "&show_permission=1" : "");
		String[][] response = handler.send(USER_INFO_REQUEST_BUFFER, true, false);
		return new UserInfo(response[0][0], response[0][1], response[0][2].split(","), response[0][3].split(","),
				((response[0].length >= 6 && !response[0][5].trim().isEmpty()) ? response[0][5] : null));

	}

	public void save(boolean complete) throws OlapException, JocException {
		StringBuilder SERVER_SAVE_REQUEST_BUFFER = new StringBuilder(SERVER_SAVE_REQUEST);
		StringBuilder currentRequest = SERVER_SAVE_REQUEST_BUFFER.append("complete=").append(complete ? "1" : "0");
		handler.send(currentRequest, true, false);
	}

	public void shutdownServer() throws OlapException, JocException {
		StringBuilder SERVER_SHUTDOWN_REQUEST_BUFFER = new StringBuilder(SERVER_SHUTDOWN_REQUEST);
		handler.send(SERVER_SHUTDOWN_REQUEST_BUFFER, true, false);
	}

}
