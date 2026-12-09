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

import com.proclos.joc.ICellExportContext;
import com.proclos.joc.ICube;
import com.proclos.joc.IExecutableStatus;
import com.proclos.joc.ReadControl;
import com.proclos.joc.VirtualElement;

import java.util.ArrayList;
import java.util.List;

import com.proclos.joc.ICube.CellsExportType;

/**
 * @author khaddadin
 *
 */
public class CellExportContext implements ICellExportContext {

	private final CellsExportType type;
	private final int blockSize;
	private final boolean useRules;
	private final boolean onlyBases;
	private final boolean skipEmpty;
	private String condition;
	private int limit = 0;
	private ReadControl readControl;
	private VirtualElement[][] virtualElements;
	private boolean streaming = false;

	private List<String> slicerDimensions = new ArrayList<String>();
	private IExecutableStatus status = null;
	private List<Integer> filterDimensionPositions;

	public CellExportContext(CellsExportType type, int blockSize, boolean useRules, boolean onlyBases, boolean skipEmpty) {
		this.type = type;
		this.blockSize = blockSize;
		this.useRules = useRules;
		this.onlyBases = onlyBases;
		this.skipEmpty = skipEmpty;
	}

	@Override
	public boolean isStreaming() {
		return streaming;
	}

	public void setStreaming(boolean streaming) {
		this.streaming = streaming;
	}

	public CellsExportType getCellsExportType() {
		return type;
	}

	public int getBlockSize() {
		return blockSize;
	}

	public boolean isOnlyBases() {
		return onlyBases;
	}

	public boolean isUseRules() {
		return useRules;
	}

	public boolean isSkipEmpty() {
		return skipEmpty;
	}

	@Override
	public int getLimit() {
		return limit;
	}

	/** @see com.proclos.joc.ICellExportContext#getLimit() */
	public void setLimit(int limit) {
		this.limit = Math.max(limit, 0);
	}

	@Override
	public ReadControl getReadControl() {
		return readControl;
	}

	/** @see com.proclos.joc.ICellExportContext#getReadControl() */
	public void setReadControl(ReadControl readControl) {
		this.readControl = readControl;
	}

	@Override
	public VirtualElement[][] getVirtualElements() {
		return virtualElements;
	}

	public void setVirtualElements(VirtualElement[][] virtualElements) {
		this.virtualElements = virtualElements;
	}

	public String getCondition() {
		return condition;
	}

	public void setCondition(String condition) {
		this.condition = condition;
	}

	public List<String> getSlicerDimensions() {
		return slicerDimensions;
	}

	public void addSlicerDimension(String dimension) {
		slicerDimensions.add(dimension);
	}

	public List<Integer> getFilterDimensionPositions() {
		return filterDimensionPositions;
	}

	public void setFilterDimensionPositions(List<Integer> filterDimensionPositions) {
		this.filterDimensionPositions = filterDimensionPositions;
	}

	public IExecutableStatus getStatus() {
		return status;
	}

	public void setStatus(IExecutableStatus status) {
		this.status = status;
	}

	@Override
	public boolean isExecutable() {
		return status == null ? true : status.isExecutable();
	}

}
