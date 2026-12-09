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

import com.proclos.joc.ICell;
import com.proclos.joc.IDimension;
import com.proclos.joc.JocException;
import com.proclos.joc.OlapException;

import java.util.Arrays;
import java.util.List;


/**
 * 
 * @author khaddadin
 * 
 */
public class Cell implements ICell {

	private final List<Integer> path;
	private final Object value;
	private final CellType type;
	private final IDimension[] dimensions;
	private final String[] pathNames;

	public Cell(List<Integer> path, Object value, CellType type, IDimension[] dimensions, String[] pathNames) {

		this.path = path;
		this.value = value;
		this.type = type;
		this.dimensions = dimensions;
		this.pathNames = pathNames;
	}

	public List<Integer> getPathIds() {
		return path;
	}

	public String getPathIdsAsString() {
		Integer[] p = path.toArray(new Integer[path.size()]);
		return Arrays.toString(p).substring(1, Arrays.toString(p).length() - 1).replaceAll(" ", "");
	}

	public String[] getPathNames() throws OlapException, JocException {
		if (pathNames != null)
			return pathNames;

		String[] pathNames = new String[path.size()];
		for (int i = 0; i < path.size(); i++)
			pathNames[i] = dimensions[i].getElementById(path.get(i)).getName();

		return pathNames;
	}

	public String getPathNameAt(int index) throws OlapException, JocException {
		if (pathNames != null)
			return pathNames[index];

		return dimensions[index].getElementById(path.get(index)).getName();

	}

	private Object getDefaultValue() {
		if (type.equals(CellType.CELL_NUMERIC))
			return Double.valueOf(0.0);
		return "";
	}

	public Object getValue() {
		try {
			if (type.equals(CellType.CELL_NUMERIC)) {
				// a Double as it is: the text round trip cost a Double.toString and a parse on every read (millions per large dashboard
				// widget) and gives the same value. Other types (text from Palo's HTTP API) go the old way; a Float would not be the same.
				if (value instanceof Double d) {
					return d;
				}
				return Double.parseDouble(value.toString());
			}
			return value;
		} catch (Exception e) {
			return getDefaultValue();
		}
	}

	public CellType getType() {
		return type;
	}

	public IDimension[] getDimensions() {
		return dimensions;
	}

}
