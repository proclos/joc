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

import com.proclos.joc.IDatabaseInfo;
import com.proclos.joc.JocException;


/**
 * @author khaddadin
 *
 */

public class DatabaseInfo implements IDatabaseInfo {

	private final int dimensionsNumber;
	private final int cubesNumber;
	private final DatabaseStatus status;

	public DatabaseInfo(String cubesNum, String dimsNum, String status) {
		this.dimensionsNumber = Integer.parseInt(dimsNum);
		this.cubesNumber = Integer.parseInt(cubesNum);
		switch (Integer.parseInt(status)) {
		case 0:
			this.status = DatabaseStatus.UNLOADED;
			break;
		case 1:
			this.status = DatabaseStatus.LOADED;
			break;
		case 2:
			this.status = DatabaseStatus.CHANGED;
			break;
		default:
			throw new JocException("Database status can be " + status);
		}

	}

	/**
	 * @return the cubesNumber
	 */
	public int getCubesNumber() {
		return cubesNumber;
	}

	/**
	 * @return the dimensionsNumber
	 */
	public int getDimensionsNumber() {
		return dimensionsNumber;
	}

	/**
	 * @return the status
	 */
	public DatabaseStatus getStatus() {
		return status;
	}

}
