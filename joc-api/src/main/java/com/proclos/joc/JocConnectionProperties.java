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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * What a connection needs beyond its URL, as {@code java.util.Properties} is for JDBC: the standard keys below, and
 * each driver's own settings under names the driver documents (the flux driver's {@code data-dir}, for example).
 * Immutable; {@link #with} returns a copy. A driver ignores keys it doesn't know.
 */
public final class JocConnectionProperties {

	/** The user name, for drivers that authenticate. */
	public static final String USER = "user";
	/** The password, for drivers that authenticate. Never shown by {@link #toString()}. */
	public static final String PASSWORD = "password";
	/** Timeout in milliseconds, for drivers that talk to a server. */
	public static final String TIMEOUT = "timeout";
	/** {@code true} to prefer an encrypted connection, for drivers that talk to a server. */
	public static final String SSL_PREFERRED = "sslPreferred";
	/**
	 * How an https server's certificate is checked, for drivers that talk to one over HTTP: {@code verify} (the
	 * default: the JVM's trust store and the host name) or {@code trust} (this connection accepts any certificate, for
	 * any name). See {@link JocTls}.
	 */
	public static final String SSL = "ssl";
	/** The client's name, for servers that log who connects. */
	public static final String CLIENT = "client";
	/** The client's description, for servers that log who connects. */
	public static final String CLIENT_DESCRIPTION = "clientDescription";

	private static final JocConnectionProperties EMPTY = new JocConnectionProperties(Map.of());

	private final Map<String, String> values;

	private JocConnectionProperties(Map<String, String> values) {
		this.values = values;
	}

	public static JocConnectionProperties empty() {
		return EMPTY;
	}

	/** The given values; null values are left out. */
	public static JocConnectionProperties of(Map<String, String> values) {
		Map<String, String> copy = new LinkedHashMap<>();
		values.forEach((k, v) -> {
			if (v != null) {
				copy.put(Objects.requireNonNull(k), v);
			}
		});
		return new JocConnectionProperties(Collections.unmodifiableMap(copy));
	}

	/** A copy with {@code key} set to {@code value}, or removed if {@code value} is null. */
	public JocConnectionProperties with(String key, String value) {
		Map<String, String> copy = new LinkedHashMap<>(values);
		if (value == null) {
			copy.remove(key);
		} else {
			copy.put(Objects.requireNonNull(key), value);
		}
		return new JocConnectionProperties(Collections.unmodifiableMap(copy));
	}

	/** The value, null if unset. */
	public String get(String key) {
		return values.get(key);
	}

	/** The value, or {@code defaultValue} if unset or blank. */
	public String get(String key, String defaultValue) {
		String value = values.get(key);
		return value == null || value.isBlank() ? defaultValue : value;
	}

	public boolean isEmpty() {
		return values.isEmpty();
	}

	/** All values, unmodifiable. */
	public Map<String, String> asMap() {
		return values;
	}

	@Override
	public boolean equals(Object other) {
		return other instanceof JocConnectionProperties p && values.equals(p.values);
	}

	@Override
	public int hashCode() {
		return values.hashCode();
	}

	@Override
	public String toString() {
		Map<String, String> shown = new LinkedHashMap<>(values);
		shown.computeIfPresent(PASSWORD, (k, v) -> "***");
		return shown.toString();
	}
}
