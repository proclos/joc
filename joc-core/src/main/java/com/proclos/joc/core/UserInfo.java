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

import com.proclos.joc.IElement;
import com.proclos.joc.IUserInfo;

import java.util.HashMap;

import com.proclos.joc.IElement.ElementPermission;

/**
 * @author khaddadin
 *
 */
public class UserInfo implements IUserInfo {

	private final int id;
	private final String name;
	private final int[] groupIds;
	private final String[] groupNames;
	private HashMap<Predefined_OLAP_Right_Object_Type, ElementPermission> rightObjectsMap;

	public UserInfo(String id, String name, String[] groupIds, String[] groupNames, String rightObjectsStr) {
		this.id = Integer.parseInt(id);
		this.name = name;
		this.groupIds = new int[groupIds.length];
		this.groupNames = new String[groupNames.length];

		if (groupIds.length != groupNames.length) {
			throw new RuntimeException("The number of group ids is not equal to group names.");
		}

		for (int i = 0; i < groupIds.length; i++) {
			this.groupIds[i] = Integer.parseInt(groupIds[i]);
			this.groupNames[i] = groupNames[i];
		}

		rightObjectsMap = null;
		if (rightObjectsStr != null && !rightObjectsStr.isEmpty()) {
			rightObjectsMap = new HashMap<Predefined_OLAP_Right_Object_Type, ElementPermission>();
			String[] rightsObjectSet = rightObjectsStr.split(",");
			for (int i = 0; i < rightsObjectSet.length; i++) {
				String[] pair = rightsObjectSet[i].split(":");
				Predefined_OLAP_Right_Object_Type type = Predefined_OLAP_Right_Object_Type.customValueOf(pair[0].replaceAll("\"", ""));
				if (type != null) {
					ElementPermission permission = ElementPermission.valueOf(pair[1].replaceAll("\"", ""));
					rightObjectsMap.put(type, permission);
				}
			}
		}
	}

	/**
	 * @return the id
	 */
	public int getId() {
		return id;
	}

	/**
	 * @return the name
	 */
	public String getName() {
		return name;
	}

	/**
	 * @return the groupNames
	 */
	public String[] getGroupNames() {
		return groupNames;
	}

	/**
	 * @return the groupids
	 */
	public int[] getGroupids() {
		return groupIds;
	}

	/**
	 * @return the rightObjects
	 */
	public HashMap<Predefined_OLAP_Right_Object_Type, ElementPermission> getRightObjectsMap() {
		return rightObjectsMap;
	}

}
