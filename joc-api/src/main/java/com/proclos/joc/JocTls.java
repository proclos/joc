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

import java.net.Socket;
import java.security.GeneralSecurityException;
import java.security.NoSuchAlgorithmException;
import java.security.cert.X509Certificate;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509ExtendedTrustManager;

/**
 * The TLS context of a connection by its {@link JocConnectionProperties#SSL} mode. {@code trust} accepts the server's
 * certificate without any check, its name included, for this connection only: never a JVM default. Everything else is
 * the JVM's default context (its trust store, host name verification).
 */
public final class JocTls {

	/** The default mode: the JVM's trust store and the host name. */
	public static final String VERIFY = "verify";
	/** Accept any certificate, for any name. */
	public static final String TRUST = "trust";

	private static volatile SSLContext trustAll;

	private JocTls() {
	}

	/** Whether the properties ask for {@link #TRUST}. */
	public static boolean trusts(JocConnectionProperties properties) {
		return properties != null && TRUST.equalsIgnoreCase(properties.get(JocConnectionProperties.SSL, VERIFY).trim());
	}

	/** The context for the properties' mode. */
	public static SSLContext context(JocConnectionProperties properties) {
		return context(trusts(properties));
	}

	/** The trust-all context if {@code trust}, else the JVM's default context. */
	public static SSLContext context(boolean trust) {
		try {
			return trust ? trustAll() : SSLContext.getDefault();
		} catch (NoSuchAlgorithmException e) {
			throw new JocException("No TLS context: " + e.getMessage(), e);
		}
	}

	/** The trust manager of {@link #trustAll()}, for clients that take trust managers instead of a context. */
	public static X509ExtendedTrustManager trustAllManager() {
		return TRUST_ALL;
	}

	private static final X509ExtendedTrustManager TRUST_ALL = new TrustAll();

	/** A context that accepts any server certificate, for any name (shared; it keeps no state of a connection). */
	public static SSLContext trustAll() {
		SSLContext c = trustAll;
		if (c == null) {
			synchronized (JocTls.class) {
				c = trustAll;
				if (c == null) {
					try {
						c = SSLContext.getInstance("TLS");
						c.init(null, new TrustManager[] { TRUST_ALL }, null);
					} catch (GeneralSecurityException e) {
						throw new JocException("No TLS context: " + e.getMessage(), e);
					}
					trustAll = c;
				}
			}
		}
		return c;
	}

	/**
	 * Checks nothing. An extended trust manager: JSSE wraps a plain {@code X509TrustManager} in one that verifies the
	 * host name, this one it uses as it is.
	 */
	private static final class TrustAll extends X509ExtendedTrustManager {

		@Override
		public void checkClientTrusted(X509Certificate[] chain, String authType) {
		}

		@Override
		public void checkServerTrusted(X509Certificate[] chain, String authType) {
		}

		@Override
		public void checkClientTrusted(X509Certificate[] chain, String authType, Socket socket) {
		}

		@Override
		public void checkServerTrusted(X509Certificate[] chain, String authType, Socket socket) {
		}

		@Override
		public void checkClientTrusted(X509Certificate[] chain, String authType, SSLEngine engine) {
		}

		@Override
		public void checkServerTrusted(X509Certificate[] chain, String authType, SSLEngine engine) {
		}

		@Override
		public X509Certificate[] getAcceptedIssuers() {
			return new X509Certificate[0];
		}
	}
}
