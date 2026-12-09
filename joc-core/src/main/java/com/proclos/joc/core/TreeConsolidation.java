/*
 * JOC (Java OLAP Connectivity)
 * Copyright (C) 2026 proclos flexco, Wien, Austria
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

import java.util.Objects;

import com.proclos.joc.IConsolidation;
import com.proclos.joc.IElement;

/**
 * A parent–child link with its weight. Equality is by element names: by parent and child, or, for a <em>unique</em>
 * consolidation, by the child alone (a set of unique consolidations keeps one parent per child).
 */
public final class TreeConsolidation implements IConsolidation {

	private final IElement parent;
	private final IElement child;
	private final Double weight;
	private final boolean unique;

	public TreeConsolidation(IElement parent, IElement child, Double weight) {
		this(parent, child, weight, false);
	}

	public TreeConsolidation(IElement parent, IElement child, Double weight, boolean unique) {
		this.parent = parent;
		this.child = child;
		this.weight = weight;
		this.unique = unique;
	}

	@Override
	public IElement getParent() {
		return parent;
	}

	@Override
	public IElement getChild() {
		return child;
	}

	@Override
	public Double getWeight() {
		return weight;
	}

	public boolean isUnique() {
		return unique;
	}

	private static String nameOf(IElement element) {
		return element == null ? null : element.getName();
	}

	@Override
	public boolean equals(Object other) {
		if (!(other instanceof IConsolidation c)) {
			return false;
		}
		if (!Objects.equals(nameOf(child), nameOf(c.getChild()))) {
			return false;
		}
		return unique || Objects.equals(nameOf(parent), nameOf(c.getParent()));
	}

	@Override
	public int hashCode() {
		return unique ? Objects.hashCode(nameOf(child)) : Objects.hash(nameOf(parent), nameOf(child));
	}

	@Override
	public String toString() {
		return nameOf(parent) + " -> " + nameOf(child) + (weight == null || weight != 1.0 ? " (" + weight + ")" : "");
	}
}
