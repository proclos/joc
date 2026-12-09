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
 * represent the olap server connection information typically returned from server/info
 * 
 * @author khaddadin
 *
 */
public interface IConnectionInfo {

	/**
	 * ssl encryption types possible in olap server
	 * 
	 * @author khaddadin
	 *
	 */
	public enum EncryptionType {
		/**
		 * no ssl is used
		 */
		ENCRYPTION_NONE,
		/**
		 * both ssl and non-ssl is possible
		 */
		ENCRYPTION_OPTIONAL,
		/**
		 * only ssl is accepted
		 */
		ENCRYPTION_REQUIRED
	}

	/**
	 * major version
	 * 
	 * @return major version
	 */
	public String getMajorVersion();

	/**
	 * minor version
	 * 
	 * @return minor version
	 */
	public String getMinorVersion();

	/**
	 * bug fix version
	 * 
	 * @return bug fix version
	 */
	public String getBugfixVersion();

	/**
	 * build number
	 * 
	 * @return build number
	 */
	public String getBuildNumber();

	/**
	 * get encryption type used in olap server {@link EncryptionType}
	 * 
	 * @return encryption type
	 */
	public EncryptionType getEncryptionType();

	/**
	 * https port if exists
	 * 
	 * @return https port if exists
	 */
	public int getHttpsPort();

}
