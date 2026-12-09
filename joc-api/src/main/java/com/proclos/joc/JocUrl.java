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

/**
 * JOC connection URLs: {@code joc:<driver>:<driver-specific part>}, for example {@code joc:flux:} or
 * {@code joc:palo://localhost:7777}.
 */
public final class JocUrl {

	/** Every JOC URL starts with this. */
	public static final String PREFIX = "joc:";

	private JocUrl() {
	}

	/** {@code joc:<driver>:}, the URL that names a driver with no further part. */
	public static String of(String driverName) {
		return PREFIX + driverName + ":";
	}

	/** {@code joc:<driver>:<rest>}. */
	public static String of(String driverName, String rest) {
		return PREFIX + driverName + ":" + (rest == null ? "" : rest);
	}

	/** The driver name of a JOC URL ({@code flux} for {@code joc:flux:}), null if the URL is not a JOC URL. */
	public static String driverName(String url) {
		if (url == null || !url.startsWith(PREFIX)) {
			return null;
		}
		int end = url.indexOf(':', PREFIX.length());
		String name = end < 0 ? url.substring(PREFIX.length()) : url.substring(PREFIX.length(), end);
		return name.isEmpty() ? null : name;
	}

	/** What follows {@code joc:<driver>:}, empty if nothing does; null if the URL is not a JOC URL. */
	public static String rest(String url) {
		String name = driverName(url);
		if (name == null) {
			return null;
		}
		int start = PREFIX.length() + name.length() + 1;
		return start >= url.length() ? "" : url.substring(start);
	}
}
