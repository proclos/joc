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

import com.ibm.icu.text.Normalizer2;

/**
 * A case- and form-insensitive key function for {@link ElementTree}: Unicode case folding with NFKC normalization
 * ({@code NFKC_Casefold}), then trimmed of whitespace. So {@code "Straße "}, {@code "STRASSE"} and {@code "strasse"} are
 * the same element. The keys colibri's tree cache has always used; the fluxolap and Palo drivers look names up by it.
 */
public final class IcuKeys {

	private static final Normalizer2 FOLD = Normalizer2.getNFKCCasefoldInstance();

	private IcuKeys() {
	}

	public static String key(String name) {
		if (name == null || name.isEmpty()) {
			return name;
		}
		String folded = FOLD.isNormalized(name) ? name : FOLD.normalize(name);
		int start = 0;
		int end = folded.length();
		while (start < end && Character.isWhitespace(folded.charAt(start))) {
			start++;
		}
		while (end > start && Character.isWhitespace(folded.charAt(end - 1))) {
			end--;
		}
		return start > 0 || end < folded.length() ? folded.substring(start, end) : folded;
	}
}
