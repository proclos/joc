/*
 * JOC (Java OLAP Connectivity) -- XMLA driver and client
 * Copyright (C) 2026 proclos flexco, Wien, Austria
 *
 * Licensed under either of the MIT License (LICENSE-MIT) or the Apache License, Version 2.0 (LICENSE-APACHE), at your
 * option.
 *
 * SPDX-License-Identifier: MIT OR Apache-2.0
 */

package com.proclos.joc.xmla.client;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** A row of a Discover rowset: column name to value, in the server's order. A column the server left out is null. */
public final class Row {

	private final Map<String, String> values;

	public Row(Map<String, String> values) {
		this.values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
	}

	/** The value, null if the row has none. */
	public String get(String column) {
		return values.get(column);
	}

	/** The value as an int, {@code defaultValue} if there is none or it is not a number. */
	public int getInt(String column, int defaultValue) {
		String v = values.get(column);
		if (v == null || v.isBlank()) {
			return defaultValue;
		}
		try {
			return Integer.parseInt(v.trim());
		} catch (NumberFormatException e) {
			return defaultValue;
		}
	}

	/** The value as a boolean ({@code true}, case-insensitive), {@code defaultValue} if there is none. */
	public boolean getBoolean(String column, boolean defaultValue) {
		String v = values.get(column);
		return v == null || v.isBlank() ? defaultValue : Boolean.parseBoolean(v.trim());
	}

	/** All values, unmodifiable. */
	public Map<String, String> values() {
		return values;
	}

	@Override
	public String toString() {
		return values.toString();
	}
}
