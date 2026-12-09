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

package com.proclos.joc;

/**
 * Exception that are caught from OLAP server
 *
 * @author Kais Haddadin, Jedox AG, Freiburg, Germany
 */
public final class OlapException extends RuntimeException {

	private static final long serialVersionUID = 1L;
	private final String errorCode;
	private final String errorMsg;
	private final String errorDescription;
	private final String errorReason;

	/**
	 * build the object
	 * 
	 * @param errorStrings olap server response as received from OLAP server
	 */
	public OlapException(String[] errorStrings) {
		String errorString = errorStrings[0];
		String[] errorSections = errorString.substring(9).split(";");
		this.errorCode = errorSections[0];
		this.errorMsg = errorSections[1].trim().replaceAll("\"", "");
		this.errorDescription = errorSections[2].trim().replaceAll("\"", "");

		if (errorSections.length > 3)
			this.errorReason = errorSections[3].trim().replaceAll("\"", "");
		else
			this.errorReason = "";
	}

	public OlapException(String errorString) {
		this.errorCode = "-1";
		this.errorMsg = errorString;
		this.errorReason = "";
		this.errorDescription = "";
	}

	/**
	 * get error code in OLAP server(e.g. 3 for "invalid license")
	 * 
	 * @return error code
	 */
	public final String getCode() {
		return errorCode;
	}

	/**
	 * get the short error message as received from OLAP server
	 * 
	 * @return short error message
	 */
	public final String getMessage() {
		return errorMsg.replaceAll("\"", "") + "," + (errorReason.isEmpty() ? errorDescription : errorReason) + "(Olap server error code: " + errorCode + ")";
	}

	/**
	 * get the long error message as received from OLAP server
	 * 
	 * @return long error message
	 */
	public final String getDescription() {
		return errorDescription;
	}

	/**
	 * get the error reason message as received from OLAP server (Optional)
	 * 
	 * @return error reason message if doesn't exist, description is returned.
	 */
	public final String getReason() {
		return errorReason;
	}

}
