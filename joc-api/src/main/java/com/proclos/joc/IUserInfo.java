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

import com.proclos.joc.IElement.ElementPermission;

/**
 * represent the user information typically result from server/user_info
 * 
 * @author khaddadin
 * @author afroehlich
 *
 */
public interface IUserInfo {

	/*
	 * right objects defined in olap server
	 * 
	 * @author khaddadin
	 *
	 */
	/* The sequence here is very important */
	public static enum Predefined_OLAP_Right_Object_Type {

		/* not used until now */
		/**
		 * user
		 */
		user,
		/**
		 * password
		 */
		password,
		/**
		 * group
		 */
		group,

		/* These will be needed for ETL */
		/**
		 * database
		 */
		database,
		/**
		 * cube
		 */
		cube,
		/**
		 * dimension
		 */
		dimension,
		/**
		 * dimension element
		 */
		dimension_element,
		/**
		 * cell data
		 */
		cell_data,

		/* not used until now */
		/**
		 * rights
		 */
		rights,
		/**
		 * system operation
		 */
		system_operations,
		/**
		 * event processor to svs
		 */
		event_processor,
		/**
		 * subset view
		 */
		sub_set_view,
		/**
		 * user info
		 */
		user_info,
		/**
		 * rule
		 */
		rule,
		/**
		 * report manager
		 */
		ste_reports,
		/**
		 * file manager
		 */
		ste_files,
		/**
		 * palo
		 */
		ste_palo,
		/**
		 * users
		 */
		ste_users,

		/* These will be needed for ETL */
		/**
		 * etl
		 */
		ste_etl,

		/* not used until now */
		/**
		 * connection manager
		 */
		ste_conns,

		/* These will be needed for ETL */
		/**
		 * drillthrough
		 */
		drillthrough,

		/* not used until now */
		/**
		 * scheduler manager
		 */
		ste_scheduler,
		/**
		 * logs
		 */
		ste_logs,
		/**
		 * licenses
		 */
		ste_licenses,
		/**
		 * mobile
		 */
		ste_mobile,
		/**
		 * analyzer
		 */
		ste_analyzer,
		/**
		 * sessions
		 */
		ste_sessions,
		/**
		 * settings
		 */
		ste_settings,
		/**
		 * audit
		 */
		audit,
		/**
		 * performance
		 */
		ste_perf;

		/**
		 * get the type string as used in olap server
		 * 
		 * @param type olap right object string
		 * @return olap right object string
		 */
		public static Predefined_OLAP_Right_Object_Type customValueOf(String type) {
			type = type.replace(' ', '_').replace("-", "_");
			try {
				return valueOf(type);
			} catch (Exception e) {
				return null;
			}
		}
	}

	/**
	 * @return the id
	 */
	public int getId();

	/**
	 * @return the name
	 */
	public String getName();

	/**
	 * @return the groupNames
	 */
	public String[] getGroupNames();

	/**
	 * @return the groupids
	 */
	public int[] getGroupids();

	/**
	 * get a map that maps all right objects to their permission {@link ElementPermission}
	 * 
	 * @return the rightObjects map
	 */
	public Map<Predefined_OLAP_Right_Object_Type, ElementPermission> getRightObjectsMap();

}
