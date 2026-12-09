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

package com.proclos.joc.palo.http;

import java.util.LinkedHashMap;
import java.util.Map;

import com.proclos.joc.OlapException;
import com.proclos.joc.JocException;
import com.proclos.joc.ICube;
import com.proclos.joc.IDatabase;
import com.proclos.joc.IDimension;
import com.proclos.joc.ICube.CubeType;
import com.proclos.joc.IDimension.DimensionType;
import com.proclos.joc.core.CubeInfo;
import com.proclos.joc.palo.Database;
import com.proclos.joc.core.DatabaseInfo;
import com.proclos.joc.palo.PaloObjectFactory;

/**
 * handler used by {@link Database} to make request on olap server
 * 
 * @author khaddadin
 *
 */
public final class DatabaseHandler {

	private static final String DATABASE_INFO_REQUEST = "/database/info?";
	private static final String DATABASE_SAVE_REQUEST = "/database/save?";
	private static final String DATABASE_RENAME_REQUEST = "/database/rename?";
	private static final String CREATE_DIMENSION_REQUEST = "/dimension/create?";
	private static final String CREATE_CUBE_REQUEST = "/cube/create?";
	private static final String GET_DIMENSIONS_REQUEST = "/database/dimensions?";
	private static final String GET_CUBES_REQUEST = "/database/cubes?";
	private static final String DELETE_CUBE_REQUEST = "/cube/destroy?";
	private static final String DELETE_DIMENSION_REQUEST = "/dimension/destroy?";
	private final HttpHandler handler;

	public DatabaseHandler(HttpHandler handler) throws OlapException, JocException {
		this.handler = handler;
	}

	public HttpHandler getHandler() {
		return handler;
	}

	public DatabaseInfo getDatabaseInfo(int id) throws OlapException, JocException {

		StringBuilder LIST_DATABASE_REQUEST_BUFFER = new StringBuilder(DATABASE_INFO_REQUEST);
		StringBuilder currentRequest = LIST_DATABASE_REQUEST_BUFFER.append("database=").append(id);
		String[][] response = handler.send(currentRequest, true, false);
		return new DatabaseInfo(response[0][3], response[0][2], response[0][4]);
	}

	public IDimension addDimension(IDatabase database, String name, DimensionType type) throws OlapException, JocException {

		StringBuilder CREATE_DIMENSION_REQUEST_BUFFER = new StringBuilder(CREATE_DIMENSION_REQUEST);
		StringBuilder currentRequest = CREATE_DIMENSION_REQUEST_BUFFER.append("new_name=").append(Helpers.urlEncode(name)).append("&database=")
				.append(database.getId()).append("&type=").append(type.ordinal());
		String[][] responses = handler.send(currentRequest, true, false);
		int i = 0;
		return PaloObjectFactory.getInstance().createDimension(new DimensionHandler(handler), Integer.parseInt(responses[i][0]), responses[i][1], database,
				type, responses[i][7], responses[i][8], responses[i][3], responses[i][4], responses[i][5], responses[i][10], responses[i][2]);
	}

	public Map<String, IDimension> getDimensions(IDatabase database) throws OlapException, JocException {

		StringBuilder GET_DIMENSIONS_REQUEST_BUFFER = new StringBuilder(GET_DIMENSIONS_REQUEST);
		StringBuilder currentRequest = GET_DIMENSIONS_REQUEST_BUFFER.append("database=").append(database.getId())
				.append("&show_system=1&show_normal=1&show_attribute=1&show_info=1");
		String[][] responses = handler.send(currentRequest, true, false);
		LinkedHashMap<String, IDimension> dimensions = new LinkedHashMap<>();
		for (int i = 0; i < responses.length; i++) {
			DimensionType type = DimensionType.DIMENSION_NORMAL;
			if (responses[i][6].equals("2")) {
				type = DimensionType.DIMENSION_ATTRIBUTE;
			} else if (responses[i][6].equals("1")) {
				type = DimensionType.DIMENSION_SYSTEM;
			} else if (responses[i][6].equals("3")) {
				type = DimensionType.DIMENSION_USERINFO;
			} else if (responses[i][6].equals("4")) {
				type = DimensionType.DIMENSION_SYSTEM_ID;
			} else {
			}
			if (responses[i][7].equals(""))
				responses[i][7] = "-1";
			if (responses[i][8].equals(""))
				responses[i][8] = "-1";
			dimensions.put(responses[i][1].toLowerCase(),
					PaloObjectFactory.getInstance().createDimension(new DimensionHandler(handler), Integer.parseInt(responses[i][0]), responses[i][1], database,
							type, responses[i][7], responses[i][8], responses[i][3], responses[i][4], responses[i][5], responses[i][10], responses[i][2]));
		}
		return dimensions;
	}

	public ICube addCube(IDatabase database, String name, int[] dimensionIds, CubeType type) throws OlapException, JocException {
		String dimensions = "";
		for (int id : dimensionIds)
			dimensions = dimensions.concat(id + ",");
		dimensions = dimensions.substring(0, dimensions.length() - 1);
		StringBuilder CREATE_CUBE_REQUEST_BUFFER = new StringBuilder(CREATE_CUBE_REQUEST);
		StringBuilder currentRequest = CREATE_CUBE_REQUEST_BUFFER.append("new_name=").append(Helpers.urlEncode(name)).append("&database=")
				.append(database.getId()).append("&type=").append(type.ordinal()).append("&dimensions=").append(dimensions);
		String[][] responses = handler.send(currentRequest, true, false);
		int i = 0;
		CubeInfo info = new CubeInfo(dimensionIds, responses[i][4], responses[i][5], responses[i][7], responses[i][8], "-1");
		return PaloObjectFactory.getInstance().createCube(new CubeHandler(handler), Integer.parseInt(responses[i][0]), responses[i][1], database, info);
	}

	public Map<String, ICube> getCubes(IDatabase database) throws OlapException, JocException {

		StringBuilder GET_CUBES_REQUEST_BUFFER = new StringBuilder(GET_CUBES_REQUEST);
		StringBuilder currentRequest = GET_CUBES_REQUEST_BUFFER.append("database=").append(database.getId())
				.append("&show_system=1&show_normal=1&show_attribute=1&show_info=1&show_gputype=1");
		String[][] responses = handler.send(currentRequest, true, false);
		LinkedHashMap<String, ICube> cubes = new LinkedHashMap<String, ICube>();

		for (int i = 0; i < responses.length; i++) {

			String[] dimensionIds = responses[i][3].split(",");
			int[] dimensionIdsInt = new int[dimensionIds.length];
			for (int j = 0; j < dimensionIds.length; j++) {
				dimensionIdsInt[j] = Integer.parseInt(dimensionIds[j]);
			}

			// the client token will always be -1
			CubeInfo info = new CubeInfo(dimensionIdsInt, responses[i][4], responses[i][5], responses[i][7], responses[i][8], "-1");
			cubes.put(responses[i][1].toLowerCase(),
					PaloObjectFactory.getInstance().createCube(new CubeHandler(handler), Integer.parseInt(responses[i][0]), responses[i][1], database, info));
		}
		return cubes;
	}

	public void removeCube(int databaseId, ICube c) throws OlapException, JocException {
		StringBuilder DELETE_CUBE_REQUEST_BUFFER = new StringBuilder(DELETE_CUBE_REQUEST);
		StringBuilder currentRequest = DELETE_CUBE_REQUEST_BUFFER.append("database=").append(databaseId).append("&cube=").append(c.getId());
		handler.send(currentRequest, true, false);
	}

	public void removeDimension(int databaseId, IDimension d) throws OlapException, JocException {
		StringBuilder DELETE_DIMENSION_REQUEST_BUFFER = new StringBuilder(DELETE_DIMENSION_REQUEST);
		StringBuilder currentRequest = DELETE_DIMENSION_REQUEST_BUFFER.append("database=").append(databaseId).append("&dimension=").append(d.getId());
		handler.send(currentRequest, true, false);

	}

	public void save(int databaseId, boolean complete) throws OlapException, JocException {
		StringBuilder DATABASE_SAVE_REQUEST_BUFFER = new StringBuilder(DATABASE_SAVE_REQUEST);
		StringBuilder currentRequest = DATABASE_SAVE_REQUEST_BUFFER.append("database=").append(databaseId).append("&complete=").append(complete ? "1" : "0");
		handler.send(currentRequest, true, false);

	}

	public void backup(int databaseId, String filename) {
		StringBuilder DATABASE_SAVE_REQUEST_BUFFER = new StringBuilder(DATABASE_SAVE_REQUEST);
		StringBuilder currentRequest = DATABASE_SAVE_REQUEST_BUFFER.append("database=").append(databaseId).append("&complete=1").append("&external_identifier=")
				.append(Helpers.urlEncode(filename));
		handler.send(currentRequest, true, false);
	}

	public void rename(int id, String name) throws OlapException, JocException {
		StringBuilder RENAME_DATABASE_REQUEST_BUFFER = new StringBuilder(DATABASE_RENAME_REQUEST);
		StringBuilder currentRequest = RENAME_DATABASE_REQUEST_BUFFER.append("&database=").append(id).append("&new_name=").append(name);
		handler.send(currentRequest, true, false);

	}

}
