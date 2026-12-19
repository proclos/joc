/*
 * JOC (Java OLAP Connectivity)
 * Copyright (C) 2026 proclos flexco, Wien, Austria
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

/**
 * Which texts a load stores as numbers. A load hands every value over as text, numeric measures too, and the driver decides.
 */
public final class CellNumbers {

	private CellNumbers() {
	}

	/**
	 * The number a text is, {@code null} if it is none. {@link Double#parseDouble} alone takes Java literals for numbers as
	 * well: the texts {@code 12d}, {@code 7f}, {@code 0x1p3} and {@code NaN} would lose their letters, or become no value.
	 */
	public static Double parse(String text) {
		int end = text.length();
		while (end > 0 && text.charAt(end - 1) <= ' ') {
			end--;
		}
		// each of those literals ends in a letter or has an x
		if (end == 0 || !(isDigit(text.charAt(end - 1)) || text.charAt(end - 1) == '.') || text.indexOf('x') >= 0 || text.indexOf('X') >= 0) {
			return null;
		}
		try {
			return Double.valueOf(text);
		} catch (NumberFormatException e) {
			return null;
		}
	}

	private static boolean isDigit(char c) {
		return c >= '0' && c <= '9';
	}
}
