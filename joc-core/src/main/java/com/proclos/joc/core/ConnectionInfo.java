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

package com.proclos.joc.core;

import com.proclos.joc.IConnectionInfo;


public class ConnectionInfo implements Cloneable, IConnectionInfo {

	private final String majorVersion;
	private final String minorVersion;
	private final String bugfixVersion;
	private final String buildNumber;
	private final EncryptionType encryptionType;
	private final int httpsPort;
	private int token;

	protected Object clone() throws CloneNotSupportedException {
		return super.clone();
	}

	public ConnectionInfo(String majorVersion, String minorVersion, String bugfixVersion, String buildNumber, String encryptionType, String httpsPort) {
		this.majorVersion = majorVersion;
		this.minorVersion = minorVersion;
		this.bugfixVersion = bugfixVersion;
		this.buildNumber = buildNumber;

		if (encryptionType.equals("0"))
			this.encryptionType = EncryptionType.ENCRYPTION_NONE;
		else if (encryptionType.equals("1"))
			this.encryptionType = EncryptionType.ENCRYPTION_OPTIONAL;
		else
			this.encryptionType = EncryptionType.ENCRYPTION_REQUIRED;

		this.httpsPort = Integer.parseInt(httpsPort);

	}

	public String getMajorVersion() {
		return majorVersion;
	}

	public String getMinorVersion() {
		return minorVersion;
	}

	public String getBugfixVersion() {
		return bugfixVersion;
	}

	public String getBuildNumber() {
		return buildNumber;
	}

	public EncryptionType getEncryptionType() {
		return encryptionType;
	}

	public int getHttpsPort() {
		return httpsPort;
	}

	public int getToken() {
		return token;
	}

	public void setToken(int token) {
		this.token = token;
	}

}
