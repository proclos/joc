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

import java.util.Arrays;
import java.util.List;

import com.proclos.joc.IElement.ElementType;

/**
 * represent an attribute in a dimension
 * 
 * @author khaddadin
 *
 */
public interface IAttribute {

	/**
	 * get the name of the attribute
	 * 
	 * @return name
	 */
	public String getName();

	/**
	 * get the type of the attribute, same types as the element {@link IElement.ElementType}
	 * 
	 * @return type type of the attribute
	 */
	public ElementType getType();

	public default Object evaluate(IElement element, boolean fallbackToId) {
		if (element == null) {
			return "";
		}
		Object aValue = element.getAttributeValue(this);

		if (fallbackToId && (aValue == null || aValue.toString().isEmpty())) {
			return element.getName();
		} else {
			return aValue != null ? aValue.toString() : "";
		}
	}

	public default Object evaluate(IElement element) {
		return evaluate(element, true);
	}

	public default boolean isFile() {
		return getName().startsWith("*[") && getName().endsWith("]*");
	}

	public default List<String> getAttributeDisplayList() {
		return Arrays.asList(getLabel());
	}

	public default List<String> getAttributeValueList() {
		return Arrays.asList(getName());
	}

	public default List<String> evaluateList(IElement element) {
		return Arrays.asList(evaluate(element).toString());
	}

	public default List<String> evaluateList(IElement element, boolean fallbackToId) {
		return Arrays.asList(evaluate(element, fallbackToId).toString());
	}

	public default Object evaluateList(IElement element, String name) {
		return evaluate(element);
	}

	public default boolean isMultiColumn() {
		return false;
	}

	public default List<String> getMultiColumnNames() {
		return Arrays.asList(getName());
	}

	public default Long getId() {
		return null;
	}

	public default String getLabel() {
		return getName();
	}

	public default boolean isDynamic() {
		return ElementType.ELEMENT_DYNAMIC.equals(getType());
	}

	public String getKey();

}
