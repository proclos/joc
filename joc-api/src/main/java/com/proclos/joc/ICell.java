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

import java.util.List;


/**
 * represent a cell in a cube
 * 
 * @author khaddadin
 *
 */
public interface ICell {

	public static enum CellType {
		/**
		 * string cell
		 */
		CELL_STRING,
		/**
		 * numeric cell, can only contain numeric values
		 */
		CELL_NUMERIC
	}

	/**
	 * get the names of the elements building this cell path
	 * 
	 * @return array of element names
	 * @throws OlapException  exception from OLAP server
	 * @throws JocException exception from the library itself
	 */
	public String[] getPathNames() throws OlapException, JocException;

	/**
	 * get the name of the element building this cell path at a certain position
	 * 
	 * @param index path index
	 * @return element name
	 * @throws OlapException  exception from OLAP server
	 * @throws JocException exception from the library itself
	 */
	public String getPathNameAt(int index) throws OlapException, JocException;

	/**
	 * get the value of the cell as an object
	 * 
	 * @return object can be numeric or string
	 */
	public Object getValue();

	/**
	 * get the type of the cell {@link CellType}
	 * 
	 * @return cell type
	 */
	public CellType getType();

	public List<Integer> getPathIds();

	public default Integer getCalculationType() {
		return 0; // default calculation type from olap server
	}

	public default ICellMarkup getMarkup() {
		return null;
	}

	public IDimension[] getDimensions();

}
