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

/**
 * represent a consolidation relationship between two elements in a dimension
 * 
 * @author khaddadin
 *
 */
public interface IConsolidation {

	/**
	 * get the parent element
	 * 
	 * @return the parent
	 */
	public IElement getParent();

	/**
	 * get the child element
	 * 
	 * @return the child element
	 */
	public IElement getChild();

	/**
	 * get the weight of the child to this parent
	 * 
	 * @return weight value
	 */
	public Double getWeight();

}
