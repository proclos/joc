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

import com.proclos.joc.ICube.SplashMode;

/**
 * represent a cell Load context object used with in {@link ICube#loadCells} to write data to cubes
 * 
 * @author khaddadin
 *
 */
public interface ICellLoadContext {

	/**
	 * get the splash mode of the load {@link SplashMode}.
	 * 
	 * @return splash mode
	 */
	public SplashMode getSplashMode();

	/**
	 * get the maximum number of cells written in each server call. It should be a positive number.
	 * 
	 * @return blockSize
	 */
	public int getBlockSize();

	/**
	 * get whether the load should be aggregated with the existing values. Only relevant with numeric cells.
	 * 
	 * @return isAdd
	 */
	public boolean isAdd();

	/**
	 * get whether the load should fire a supervision event call. Only relevant when supervision server is installed.
	 * 
	 * @return eventprocessor
	 */
	public boolean isEventProcessor();

}
