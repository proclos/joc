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
 * represent a rule in olap server cube
 * 
 * @author khaddadin
 *
 */
public interface IRule {

	/**
	 * get the identifier for this rule
	 * 
	 * @return id
	 */
	public int getIdentifier();

	/**
	 * get the rule content or definition
	 * 
	 * @return rule definition
	 */
	public String getDefinition();

	/**
	 * get the external identifier of the rule
	 * 
	 * @return optional id
	 */
	public String getExternalIdentifier();

	/**
	 * get the timestamp of the rule, when it was created
	 * 
	 * @return long value of the timestamp
	 */
	public long getTimestamp();

	/**
	 * optional comment
	 * 
	 * @return comment of the rule
	 */
	public String getComment();

	/**
	 * get the boolean value whether a rule is active
	 * 
	 * @return true if active, false otherwise
	 */
	public boolean isActive();

	/**
	 * get the position for this rule
	 * 
	 * @return position
	 */
	public int getPosition();

}
