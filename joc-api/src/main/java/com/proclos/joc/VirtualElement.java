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

import java.util.Arrays;

/**
 * An element that exists only for one cell read ({@link com.proclos.joc.ICellExportContext#getVirtualElements()}):
 * the sum of {@code children} (ids of real elements of its dimension) times {@code weights}, like a consolidated element with
 * these children. Only for a cube whose {@link com.proclos.joc.ICube#supports} answers {@link com.proclos.joc.JocCapability#VIRTUAL_ELEMENTS} with true. The
 * cells name it by {@code id} (in their path ids) and {@code name} (in their path names); {@code id} may be any id the caller
 * keeps apart from the dimension's real ids. Equal by content, so a set of them can key a cache.
 */
public record VirtualElement(int id, String name, int[] children, double[] weights) {

	public VirtualElement {
		if (children.length != weights.length) {
			throw new IllegalArgumentException("one weight per child");
		}
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof VirtualElement v && id == v.id && name.equals(v.name) && Arrays.equals(children, v.children)
				&& Arrays.equals(weights, v.weights);
	}

	@Override
	public int hashCode() {
		return 31 * (31 * id + Arrays.hashCode(children)) + Arrays.hashCode(weights);
	}

	@Override
	public String toString() {
		return "VirtualElement[" + id + " " + name + ", " + children.length + " children]";
	}
}
