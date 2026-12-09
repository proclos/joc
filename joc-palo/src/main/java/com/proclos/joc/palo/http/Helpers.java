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

import java.io.UnsupportedEncodingException;
import java.math.BigInteger;
import java.net.URLEncoder;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.regex.Pattern;

import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.LogManager;

public final class Helpers {

	private static Pattern quote = Pattern.compile("\"");

	private static final Logger log = LogManager.getLogger(Helpers.class.getSimpleName());

	public static String encrpytPassword(String password) {
		String hashword = null;
		try {
			MessageDigest md5 = MessageDigest.getInstance("MD5");
			md5.update(password.getBytes());
			BigInteger hash = new BigInteger(1, md5.digest());
			hashword = hash.toString(16);
			int old_length = hashword.length();

			for (int i = old_length - 1; i < 31; i++) {
				hashword = "0" + hashword;
			}
		} catch (NoSuchAlgorithmException nsae) {
			// ignore
		}
		return hashword;
	}

	public static String getConcatFromArray(int[] path) {

		StringBuilder pathAsString = new StringBuilder();
		for (int j = 0; j < path.length; j++) {
			pathAsString.append(path[j] + ",");
		}
		pathAsString.deleteCharAt(pathAsString.length() - 1);
		return pathAsString.toString();
	}

	public static String addDoubleQuotes(String value) {
		return "\"" + quote.matcher(value).replaceAll("\"\"") + "\"";
	}

	public static String urlEncode(String value) {

		try {
			value = URLEncoder.encode(value, "UTF-8");
		} catch (UnsupportedEncodingException e) {
			// TODO Auto-generated catch block
			log.debug("Error while encoding the value " + value);
		}

		return value;
	}

	public static boolean isInteger(String number) {
		try {
			Integer.parseInt(number);
			return true;
		} catch (NumberFormatException e) {
			return false;
		}
	}

}
