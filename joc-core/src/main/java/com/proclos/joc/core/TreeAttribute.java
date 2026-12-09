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

import com.proclos.joc.IAttribute;
import com.proclos.joc.IElement.ElementType;

/**
 * An attribute of an {@link ElementTree}: name, type and the key the tree's key function made of the name. Two
 * attributes are equal when their keys are, whatever their names' spelling.
 */
public final class TreeAttribute implements IAttribute {

	private final String name;
	private final ElementType type;
	private final String key;

	public TreeAttribute(String name, ElementType type, String key) {
		this.name = Objects.requireNonNull(name);
		this.type = type != null ? type : ElementType.ELEMENT_STRING;
		this.key = Objects.requireNonNull(key);
	}

	@Override
	public String getName() {
		return name;
	}

	@Override
	public ElementType getType() {
		return type;
	}

	@Override
	public String getKey() {
		return key;
	}

	@Override
	public boolean equals(Object other) {
		return other instanceof IAttribute a && key.equals(a.getKey());
	}

	@Override
	public int hashCode() {
		return key.hashCode();
	}

	@Override
	public String toString() {
		return name;
	}
}
