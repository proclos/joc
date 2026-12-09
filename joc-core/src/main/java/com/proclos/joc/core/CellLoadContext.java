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

import com.proclos.joc.ICellLoadContext;
import com.proclos.joc.ICube;

import com.proclos.joc.ICube.SplashMode;

/**
 * @author khaddadin
 *
 */
public class CellLoadContext implements ICellLoadContext {

	private final SplashMode mode;
	private final int blockSize;
	private final boolean add;
	private final boolean eventProcessor;

	public CellLoadContext(SplashMode mode, int blockSize, boolean add, boolean eventProcessor) {
		this.mode = mode;
		this.blockSize = blockSize;
		this.add = add;
		this.eventProcessor = eventProcessor;
	}

	public SplashMode getSplashMode() {
		return mode;
	}

	public int getBlockSize() {
		return blockSize;
	}

	public boolean isAdd() {
		return add;
	}

	public boolean isEventProcessor() {
		return eventProcessor;
	}

}
