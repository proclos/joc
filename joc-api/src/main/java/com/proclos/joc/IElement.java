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

import java.util.Map;


/**
 * represent an Element in an olap dimension
 * 
 * @author khaddadin
 *
 */
public interface IElement extends IElementProxy {

	public static enum ElementOperation {
		SUM, LEAVES, AVG, STD, MIN, MAX, SCRIPT // TODO LEAVES IS SUM ON LEAVES. This is dirty, but practical for TimeUtil. Reconsider!
	}

	/**
	 * element types
	 * 
	 * @author khaddadin
	 *
	 */
	public static enum ElementType {
		/**
		 * string base elements
		 */
		ELEMENT_STRING,
		/**
		 * numeric base element
		 */
		ELEMENT_NUMERIC,
		/**
		 * consolidated element
		 */
		ELEMENT_CONSOLIDATED,
		/**
		 * dynamic overlay
		 */
		ELEMENT_DYNAMIC,
		/**
		 * dynamic time element
		 */
		ELEMENT_DYNAMIC_TIME,
		/**
		 * dynamic time element
		 */
		ELEMENT_DYNAMIC_TIME_COMPARISON;

		public boolean isDynamic() {
			switch (this) {
				case ELEMENT_DYNAMIC: // fallthrough
				case ELEMENT_DYNAMIC_TIME: // fallthrough
				case ELEMENT_DYNAMIC_TIME_COMPARISON:
					return true;
				default:
					return false;
			}
		}
	}

	/**
	 * element permission in olap.
	 * 
	 * @author khaddadin
	 *
	 */
	/* The sequence here is "very" important, please don't change */
	public static enum ElementPermission {
		/**
		 * none
		 */
		N,
		/**
		 * read
		 */
		R,
		/**
		 * read+write
		 */
		W,
		/**
		 * read+write+execute
		 */
		D,
		/**
		 * splash
		 */
		S;

		/**
		 * check wither a permission is higher or equal to another permission
		 * 
		 * @param permission
		 *            element permission
		 * @return true if higher or equal e.g D greater than W, false otherwise
		 */
		public boolean higherOrEqual(ElementPermission permission) {

			if (permission.ordinal() <= this.ordinal())
				return true;

			return false;
		}
	}

	/**
	 * Get the name of the element
	 * 
	 * @return name element name
	 */
	public String getName();

	/**
	 * Get the type of the element {@link ElementType}
	 * 
	 * @return type element type
	 */
	public ElementType getType();

	/**
	 * Get the value of the attribute for this element
	 * 
	 * @param attributeName
	 *            attribute name
	 * @return the attribute value
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public Object getAttributeValue(IAttribute attribute) throws JocException, OlapException;

	/**
	 * Get the children of the element
	 * 
	 * @return children list
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public IElement[] getChildren() throws OlapException, JocException;

	/**
	 * Get the parents of the element
	 * 
	 * @return parents list
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public IElement[] getParents() throws OlapException, JocException;

	/**
	 * Get the number of children for this element
	 * 
	 * @return number of children
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public int getChildCount() throws OlapException, JocException;

	/**
	 * Get the number of parents for this element
	 * 
	 * @return number of parents
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public int getParentCount() throws OlapException, JocException;

	/**
	 * Get the weight of this element under this parent element
	 * 
	 * @param parent
	 *            parent element
	 * @return double value
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public Double getWeight(IElement parent) throws OlapException, JocException;

	/**
	 * Get a map that maps an element to its children, only the elements and its descendants will be included in the map.
	 * 
	 * @return map that maps an element name to a list of children element
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public Map<String, IElement[]> getSubTree() throws OlapException, JocException;

	/**
	 * Get a map that maps an element to its attributes-values map, only the elements and its descendants will be included in the map.
	 * 
	 * @return map that maps an element to its attributes-values map
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public Map<String, Map<String, Object>> getSubTreeAttributes() throws OlapException, JocException;

	public Map<String, Object> getAttributes();

	public default void setAttributeValue(IAttribute attribute, Object value) {
	}

	/**
	 * get the current position
	 * 
	 * @return positive integer value
	 */
	public int getPosition();

	public Long getId();

	public default boolean isVisible() {
		return true;
	}

	public default ElementOperation getOperation() {
		return ElementOperation.SUM;
	}

	public default ElementOperation getAggOperation() {
		return getOperation();
	}

	public default String getScript() {
		return null;
	}

	public default IElement getElement() {
		return this;
	}

	public default String getKey() {
		return getName();
	}

	/**
	 * What to show for the element: its name by default. A backend whose names are identifiers rather than labels gives
	 * its caption here (XMLA: the member caption, where the name is the unique name such as {@code [Store].[USA].[CA]}).
	 */
	public default String getCaption() {
		return getName();
	}

}
