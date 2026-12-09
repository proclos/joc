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
 * represent a cells exporter that export cells from a cube
 * 
 * @author khaddadin
 *
 */
public interface ICellsExporter extends AutoCloseable {

	/**
	 * get the next cell in the exported cells list
	 * 
	 * @return next cell in queue
	 * @throws OlapException exception from OLAP server
	 */
	public ICell next() throws OlapException;

	/**
	 * check whether there is still cells to be read
	 * 
	 * @return true if there is a cell to be read, false otherwise.
	 * @throws OlapException exception from OLAP server
	 */
	public boolean hasNext() throws OlapException;

	/**
	 * get the dimensions specified in the cells. In palojlib implementation, it is always the cube dimensions. This is important for the MDX implementation
	 * 
	 * @return dimensions specified in the cells
	 */
	public IDimension[] getDimensions();

	/**
	 * How many cells the export will deliver at most, if the backend knows it before the first {@link #next()} (it has read them
	 * already), so a caller can size its collections once; {@code -1} if unknown (the default).
	 */
	public default long getCellCountHint() {
		return -1;
	}

	/** Ends the read, also before the last cell: what a backend still holds for it goes. Closing twice does no harm. */
	@Override
	public default void close() {
	}

}
