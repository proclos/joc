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

import java.util.ArrayList;
import java.util.List;

import com.proclos.joc.ICube.CellsExportType;

/**
 * represent a cell export context object used with {@link ICellsExporter} to read data from cubes
 * 
 * @author khaddadin
 *
 */
public interface ICellExportContext extends IExecutableStatus {

	public static final Integer defaultBlockSize = 10000000;

	/**
	 * get the type of the export {@link CellsExportType}.
	 * 
	 * @return type of the export
	 */
	public CellsExportType getCellsExportType();

	/**
	 * get the maximum number of cells returned for each server call.
	 * 
	 * @return blocksize
	 */
	public int getBlockSize();

	/**
	 * get whether the export should contain only base cells. true means only numeric/string base cells and string consolidated cells (everything in olap csv files), false means all
	 * cells.
	 * 
	 * @return onlyBases
	 */
	public boolean isOnlyBases();

	/**
	 * get whether rule-based cells should be exported. true means rule based cells should be exported, otherwise false
	 * 
	 * @return useRules
	 */
	public boolean isUseRules();

	/**
	 * get whether empty cells should be exported. true means empty cells are not exported e.g. zero for numeric and "" for string cells, false means all cells.
	 * 
	 * @return skipEmpty
	 */
	public boolean isSkipEmpty();

	/**
	 * The most cells the caller will ever read from the exporter, or 0 if it may read them all. A hint that lets a backend avoid
	 * producing results nobody will look at -- a 1000-line preview of a very large cube. Backends that stream their results (the
	 * legacy Palo connector reads block by block) can ignore it; the caller still applies its own limit.
	 */
	public default int getLimit() {
		return 0;
	}

	/**
	 * Time limit and cancel of this read (shared by every read of one user request), or {@code null} for none -- ETL reads. A
	 * backend that can stop a running read does so and throws {@link com.proclos.joc.OlapReadCancelledException};
	 * one that can't ignores it.
	 */
	/**
	 * Whether the caller reads the cells one after the other and doesn't keep them, so that a backend can deliver them
	 * piece by piece instead of building the whole result first. Such a caller must call {@link ICellsExporter#close()}.
	 *
	 * @return true to read in pieces where the backend can
	 */
	public default boolean isStreaming() {
		return false;
	}

	/**
	 * Per cube dimension (null, or a null or empty entry = none) the virtual elements to read besides the area's real elements,
	 * each summed over its children; the cells of every combination with the other dimensions' elements come back. Only for a cube
	 * that {@link ICube#supports} {@link JocCapability#VIRTUAL_ELEMENTS}; not with {@link #isOnlyBases()}.
	 */
	public default VirtualElement[][] getVirtualElements() {
		return null;
	}

	public default ReadControl getReadControl() {
		return null;
	}

	public default String getCondition() {
		return null;
	}

	public default List<Integer> getFilterDimensionPositions() {
		return new ArrayList<>();
	}

	public default List<String> getSlicerDimensions() {
		return new ArrayList<>();
	}

}
