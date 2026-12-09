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

import com.proclos.joc.IDimensionInfo;


public class DimensionInfo implements IDimensionInfo {

	private final int maximumLevel;
	private final int maximumIndent;
	private final int maximumDepth;
	private final int attributeDimensionId;
	private final int attributeCubeId;
	private final int numberOfElements;
	private final int token;

	public DimensionInfo(String attributeDimensionId, String attributeCubeId, String maximumLevel, String maximumIndent, String maximumDepth, String token,
			String numberOfElements) {

		this.attributeDimensionId = Integer.parseInt(attributeDimensionId.equals("") ? "-1" : attributeDimensionId);
		this.attributeCubeId = Integer.parseInt(attributeCubeId.equals("") ? "-1" : attributeCubeId);
		this.maximumLevel = Integer.parseInt(maximumLevel);
		this.maximumIndent = Integer.parseInt(maximumIndent);
		this.maximumDepth = Integer.parseInt(maximumDepth);
		this.numberOfElements = Integer.parseInt(numberOfElements);
		this.token = Integer.parseInt(token);
	}

	public int getAttributeDimensionId() {
		return attributeDimensionId;
	}

	public int getAttributeCubeId() {
		return attributeCubeId;
	}

	public int getMaximumLevel() {
		return maximumLevel;
	}

	public int getMaximumIndent() {
		return maximumIndent;
	}

	public int getMaximumDepth() {
		return maximumDepth;
	}

	public int getNumberOfElements() {
		return numberOfElements;
	}

	public int getToken() {
		return token;
	}
}
