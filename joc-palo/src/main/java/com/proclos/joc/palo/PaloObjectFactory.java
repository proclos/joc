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

package com.proclos.joc.palo;

import com.proclos.joc.palo.http.CubeHandler;
import com.proclos.joc.palo.http.DatabaseHandler;
import com.proclos.joc.palo.http.DimensionHandler;
import com.proclos.joc.ICube;
import com.proclos.joc.ICubeInfo;
import com.proclos.joc.IDatabase;
import com.proclos.joc.IDimension;
import com.proclos.joc.IDatabase.DatabaseType;
import com.proclos.joc.IDimension.DimensionType;

public class PaloObjectFactory {

	private static PaloObjectFactory instance;

	public static PaloObjectFactory getInstance() {
		if (instance == null) {
			instance = new PaloObjectFactory();
		}
		return instance;
	}

	public IDatabase createDatabase(DatabaseHandler databasehandler, int id, String name, DatabaseType type, String dimensionsNumber, String cubesNumber,
			String status) {
		return new Database(databasehandler, id, name, type, dimensionsNumber, cubesNumber, status);
	}

	public ICube createCube(CubeHandler cubehandler, int id, String name, IDatabase database, ICubeInfo info) {
		return new Cube(cubehandler, id, name, database, info);
	}

	public IDimension createDimension(DimensionHandler dimensionHandler, int id, String name, IDatabase database, DimensionType type,
			String attributeDimensionId, String attributeCubeId, String maximumLevel, String maximumIndent, String maximumDepth, String token,
			String numberOfElements) {
		return new Dimension(dimensionHandler, id, name, database, type, attributeDimensionId, attributeCubeId, maximumLevel, maximumIndent, maximumDepth,
				token, numberOfElements);
	}

}
