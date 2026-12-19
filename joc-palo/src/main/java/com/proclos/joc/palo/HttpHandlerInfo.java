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

package com.proclos.joc.palo;

import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.LogManager;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.UnknownHostException;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

import com.proclos.joc.JocException;
import com.proclos.joc.palo.http.Helpers;
import com.proclos.joc.IConnectionConfiguration;
import com.proclos.joc.IConnectionInfo;
import com.proclos.joc.core.ConnectionConfiguration;

/**
 * @author khaddadin
 *
 */
/**
 * extends the ConnectionConfiguration to manage SSL communication and server information (needed sometimes to see which request syntax is possible)
 * 
 * @author khaddadin
 *
 */
public final class HttpHandlerInfo extends ConnectionConfiguration {

	private static final Logger log = LogManager.getLogger(HttpHandlerInfo.class);

	public static final String defaultClient = "Palojlib";
	public static final String defaultClientDesc = "Jedox OLAP java client library";
	private StringBuilder loginRequest = null;
	private boolean resendRequestIfError = true;
	private Queue<Socket> queue = new LinkedList<>();
	private String sessionId;
	private Map<String, String> sessionInfos = new HashMap<String, String>();
	private IConnectionInfo serverInfo;

	/** The longest to wait for a server to accept a connection, in milliseconds; a shorter timeout of the connection counts. */
	private static final int CONNECT_TIMEOUT = 10_000;

	private static boolean reuseSockets = true;

	private void setSessionInfos() {
		sessionInfos.put("client", "%s");
		sessionInfos.put("lib", "palojlib");
		sessionInfos.put("lib_ver", "5.2");
		sessionInfos.put("java", System.getProperty("java.runtime.version"));
		sessionInfos.put("platform", System.getProperty("os.name") + " " + System.getProperty("os.arch"));
		sessionInfos.put("desc", "%s");
	}

	public HttpHandlerInfo(IConnectionConfiguration config) {
		setConnectionType(ConnectionType.PALO); // a Palo connection's configuration
		overwrite(config);
		setSessionInfos();
	}

	protected void overwrite(IConnectionConfiguration config) {
		setHost(config.getHost());
		setPort(config.getPort());
		setUsername(config.getUsername());
		setPassword(config.getPassword());
		setTimeout(config.getTimeout());
		setSslPreferred(config.isSslPreferred());
		setClientInfo(config.getClientInfo());
	}

	/**
	 * @return the loginRequest
	 */
	public StringBuilder getLoginRequest() {
		return loginRequest;
	}

	/**
	 * @param loginRequest the loginRequest to set
	 */
	public void setLoginRequest(StringBuilder loginRequest) {
		this.loginRequest = loginRequest;
	}

	/**
	 * get whether the request should be resent if error occurs
	 * 
	 * @return true is it should be resent, otherwise false
	 */
	public boolean isResendRequestIfError() {
		return resendRequestIfError;
	}

	/**
	 * set whether the request should be resent if error occurs
	 * 
	 * @param resendRequestIfError whether the request should be resent in case of an error
	 */
	public void setResendRequestIfError(boolean resendRequestIfError) {
		this.resendRequestIfError = resendRequestIfError;
	}

	/**
	 * A socket to the server: one from the pool if {@code reuse} allows it, else a new one. A pooled socket may have been
	 * closed by the server meanwhile, so a request that must not be sent twice asks for a new one.
	 */
	public Socket retrieveSocket(boolean reuse) throws JocException {
		Socket socket;
		synchronized (this) {
			socket = reuse ? queue.poll() : null;
		}
		if (socket == null) {
			try {
				socket = createSocket();
			} catch (Exception e) {
				throw new JocException(e.getMessage());
			}
		}
		return socket;
	}

	private void closeSocket(Socket socket) {
		try {
			if (socket != null) {
				socket.close();
			}
		} catch (Exception e) {
			log.debug("Socket not closed: " + e);
		}
	}

	/**
	 * Gives a socket back after a request. Only one whose answer was read to its end ({@code complete}) may serve another
	 * request: on any other the rest of the answer, or nothing at all, would be taken for the next request's answer.
	 */
	public synchronized void returnSocket(Socket socket, boolean complete) {
		if (complete && isReuseSockets()) {
			queue.add(socket);
		} else {
			closeSocket(socket);
		}
	}

	private Socket createSocket() throws NumberFormatException, UnknownHostException, IOException {

		Socket srvConnection = new Socket();
		try {
			srvConnection.connect(new InetSocketAddress(getHost(), Integer.parseInt(getPort())),
					getTimeout() > 0 ? Math.min(getTimeout(), CONNECT_TIMEOUT) : CONNECT_TIMEOUT);
		} catch (IOException e) {
			closeSocket(srvConnection);
			throw e;
		}
		srvConnection.setSoTimeout(getTimeout());
		srvConnection.setReuseAddress(true);
		srvConnection.setSoLinger(true, 0);
		return srvConnection;
	}

	/** Closes the pooled sockets; a later request opens a new one. */
	public synchronized void close() {
		for (Socket socket : queue) {
			closeSocket(socket);
		}
		queue.clear();
	}

	public static boolean isReuseSockets() {
		return reuseSockets;
	}

	public static void setReuseSockets(boolean reuseSockets) {
		HttpHandlerInfo.reuseSockets = reuseSockets;
	}

	public int getMajorVersion() {
		return Integer.parseInt(getServerInfo().getMajorVersion());
	}

	public int getMinorVersion() {
		return Integer.parseInt(getServerInfo().getMinorVersion());
	}

	public int getBuildNumber() {
		return Integer.parseInt(getServerInfo().getBuildNumber());
	}

	public String getSessionId() {
		return sessionId;
	}

	public void setSessionId(String sessionId) {
		this.sessionId = sessionId;
	}

	public String getSessionInfoString(IClientInfo info) {

		if (info == null)
			return "";

		String newName = "{";
		Set<String> keys = sessionInfos.keySet();
		for (String key : keys) {
			newName = newName + "\"" + key + "\":\"" + sessionInfos.get(key) + "\",";
		}

		newName = String.format(newName, (info.getClient() != null ? info.getClient() : defaultClient),
				(info.getClientDesc() != null ? info.getClientDesc() : defaultClientDesc));

		newName = Helpers.urlEncode(newName.substring(0, newName.length() - 1) + "}");
		return "new_name=" + newName;
	}

	public int getSslPort() {
		return getServerInfo().getHttpsPort();
	}

	public IConnectionInfo getServerInfo() {
		return serverInfo;
	}

	public void setServerInfo(IConnectionInfo serverInfo) {
		this.serverInfo = serverInfo;
	}

}
