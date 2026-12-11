/*
 * JOC (Java OLAP Connectivity)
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
 * A cell write named an element its dimension no longer has: the element was deleted, or the dimension rebuilt, after
 * the caller read it. A long-running load (a streaming cube load, for example) meets this when another job changes a
 * dimension under it.
 * <p>
 * Thrown by {@link ICube#loadCells} where a driver can tell which cell and which element: the cells before
 * {@link #getFailedIndex()} were written, the one at it and those after it were not. The caller can reload the dimension
 * ({@link IDimension#unload()}, {@link IDimension#load()}), look the element up again by name and write the rest.
 */
public class StaleElementException extends JocException {

	private static final long serialVersionUID = 1L;

	private final int failedIndex;
	private final int dimensionIndex;
	private final String dimensionName;
	private final String elementName;

	/**
	 * @param failedIndex    index of the failing cell in the paths given to {@code loadCells}
	 * @param dimensionIndex index of the stale element in that cell's path (the cube's dimension order)
	 * @param dimensionName  name of that dimension
	 * @param elementName    name of the element as the caller had it
	 */
	public StaleElementException(int failedIndex, int dimensionIndex, String dimensionName, String elementName) {
		super("Element '" + elementName + "' no longer exists in dimension '" + dimensionName + "' (deleted or the dimension rebuilt after it was read)");
		this.failedIndex = failedIndex;
		this.dimensionIndex = dimensionIndex;
		this.dimensionName = dimensionName;
		this.elementName = elementName;
	}

	/** Index of the failing cell: the cells before it were written, it and those after it not. */
	public int getFailedIndex() {
		return failedIndex;
	}

	/** Index of the stale element in the failing cell's path. */
	public int getDimensionIndex() {
		return dimensionIndex;
	}

	public String getDimensionName() {
		return dimensionName;
	}

	public String getElementName() {
		return elementName;
	}
}
