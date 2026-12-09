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

import com.proclos.joc.IAttribute;

/**
 * Where an {@link ElementTree} gets attribute values it doesn't hold yet: the hook for drivers that load values
 * lazily. Without one, a missing value is simply absent.
 */
public interface AttributeSource {

	/**
	 * The element's value of the attribute, asked when the element's own values don't have it. May load values into the
	 * tree ({@link ElementTree#storeAttributeValue}) as a side effect, and then answer from there.
	 *
	 * @return the value, null if the element has none
	 */
	Object resolve(TreeElement element, IAttribute attribute);

	/**
	 * Called before code reads an element's whole value map ({@link TreeElement#getAttributes()}), so a lazy source can
	 * complete it first. Does nothing by default.
	 */
	default void beforeAttributesRead(TreeElement element) {
	}
}
