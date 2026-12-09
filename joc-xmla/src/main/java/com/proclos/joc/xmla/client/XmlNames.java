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

/**
 * XMLA writes names that are not valid XML names (a property {@code Store Type}) as element names with every character
 * that isn't allowed escaped as {@code _xHHHH_} ({@code Store_x0020_Type}). This turns them back.
 */
public final class XmlNames {

	private XmlNames() {
	}

	/** The name with every {@code _xHHHH_} (and {@code _xHHHHHHHH_}) replaced by its character. */
	public static String decode(String name) {
		if (name == null || name.indexOf("_x") < 0) {
			return name;
		}
		StringBuilder out = new StringBuilder(name.length());
		int i = 0;
		while (i < name.length()) {
			if (name.startsWith("_x", i)) {
				int end = name.indexOf('_', i + 2);
				int digits = end - i - 2;
				if (end > 0 && (digits == 4 || digits == 8) && isHex(name, i + 2, end)) {
					out.appendCodePoint(Integer.parseInt(name, i + 2, end, 16));
					i = end + 1;
					continue;
				}
			}
			out.append(name.charAt(i++));
		}
		return out.toString();
	}

	private static boolean isHex(String s, int from, int to) {
		for (int i = from; i < to; i++) {
			if (Character.digit(s.charAt(i), 16) < 0) {
				return false;
			}
		}
		return true;
	}
}
