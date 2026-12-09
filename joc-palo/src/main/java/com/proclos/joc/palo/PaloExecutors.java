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

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The Palo client's own executor for its background work (loading a dimension's elements and attribute cells side by
 * side, the delayed preload): virtual threads, since the work waits on the server. Before the driver split it used
 * colibri's shared pools.
 */
final class PaloExecutors {

	static final ExecutorService POOL = Executors.newVirtualThreadPerTaskExecutor();

	private PaloExecutors() {
	}
}
