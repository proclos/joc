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

/**
*   @brief <Description of Class>
*
*   @file
*
*   Copyright (C) 2008-2013 Jedox AG
*
*   This program is free software; you can redistribute it and/or modify it
*   under the terms of the GNU General Public License (Version 2) as published
*   by the Free Software Foundation at http://www.gnu.org/copyleft/gpl.html.
*
*   This program is distributed in the hope that it will be useful, but WITHOUT
*   ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
*   FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for
*   more details.
*
*   You should have received a copy of the GNU General Public License along with
*   this program; if not, write to the Free Software Foundation, Inc., 59 Temple
*   Place, Suite 330, Boston, MA 02111-1307 USA
*
*   If you are developing and distributing open source applications under the
*   GPL License, then you are free to use Palo under the GPL License.  For OEMs,
*   ISVs, and VARs who distribute Palo with their products, and do not license
*   and distribute their source code under the GPL, Jedox provides a flexible
*   OEM Commercial License.
*
*	 Exclusive worldwide exploitation right (commercial copyright) has Jedox AG, Freiburg.
*
*   @author Kais Haddadin, Jedox AG, Freiburg, Germany
*/

import java.io.IOException;
import java.io.InputStream;
import java.net.SocketException;

import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.LogManager;

/**
 * parses the palo header and saves it's information
 * 
 * @author khaddadin
 *
 */
public class HeaderParser {

	private int contentLength = 0;
	private int errorCode = -1;
	private String errorMessage;
	private String token;
	private int asyncCallId = -1;
	private String contentType = null;
	private String contentEncoding = null;

	@SuppressWarnings("unused")
	private static final Logger log = LogManager.getLogger(HeaderParser.class.getSimpleName());

	public final void parse(InputStream in) throws IOException, SocketException {

		String response = null;

		for (;;) {
			response = new HttpParser().readHeaderLine(in);
			if (response.trim().length() < 1) {
				break;
			}
			// uncomment if needed
			// log.debug("header:" + response);

			if (response.startsWith("HTTP/1.1")) {
				String code = response.substring(9).trim();
				int index = code.indexOf(" ");
				setErrorCode(Integer.parseInt(code.substring(0, index)));
				setErrorMessage(code.substring(index).trim());
			} else if (response.startsWith("X-PALO")) {
				if (response.startsWith("X-PALO-SV") || response.startsWith("X-PALO-DB") || response.startsWith("X-PALO-DIM")
						|| response.startsWith("X-PALO-CC"))
					this.token = response.substring(response.indexOf(':') + 2);
				else if (response.startsWith("X-PALO-AC"))
					asyncCallId = Integer.parseInt(response.substring(response.indexOf(':') + 2).toString().trim());
			} else if (response.startsWith("Content-Type:")) {
				contentType = response.substring(response.indexOf(':') + 1).toString().trim();
			} else if (response.startsWith("Content-Encoding:")) {
				contentEncoding = response.substring(response.indexOf(':') + 1).toString().trim();
				// log.debug(contentEncoding);
			} else if (response.startsWith("Content-Length:"))
				this.contentLength = Integer.parseInt(response.substring(16));

		}
	}

	/**
	 * set the error code from palo response (only if error exists)
	 * 
	 * @param errorCode olap error code
	 */
	private final void setErrorCode(int errorCode) {
		this.errorCode = errorCode;
	}

	/**
	 * set the error message from palo response (only if error exists)
	 * 
	 * @param errorMessage olap error message
	 */
	private final void setErrorMessage(String errorMessage) {
		this.errorMessage = errorMessage;
	}

	/**
	 * get the content length of the response
	 * 
	 * @return content length of olap response
	 */
	public final int getContentLength() {
		return contentLength;
	}

	/**
	 * get the token of component that is used in the palo call
	 * 
	 * @return OLAP server token
	 */
	public final String getToken() {
		return this.token;
	}

	/**
	 * set the error code from olap response (only if error exists)
	 * 
	 * @return errorCode olap error code
	 */
	public final int getErrorCode() {
		return errorCode;
	}

	/**
	 * get the error message from olap response (only if error exists)
	 * 
	 * @return errormessage olap error message
	 */
	public final String getErrorMessage() {
		return errorMessage;
	}

	/**
	 * get the response content type
	 * 
	 * @return contentType response content type
	 */
	public final String getContentType() {
		return contentType;
	}

	/**
	 * get the response content encoding
	 * 
	 * @return contentEncoding response content type
	 */
	public final String getContentEncoding() {
		return contentEncoding;
	}

	/**
	 * return a async id for this request, this is only returned for async requests (e.g. cell/replace_bulk)
	 * 
	 * @return
	 */
	public final int getAsyncCallId() {
		return asyncCallId;
	}

}