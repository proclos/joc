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

package com.proclos.joc.palo;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import com.proclos.joc.core.Cell;
import com.proclos.joc.OlapException;
import com.proclos.joc.JocException;
import com.proclos.joc.palo.http.CubeHandler;
import com.proclos.joc.palo.http.Helpers;
import com.proclos.joc.palo.http.HttpHandler;
import com.proclos.joc.ICell;
import com.proclos.joc.ICellsExporter;
import com.proclos.joc.IDimension;
import com.proclos.joc.IElement;
import com.proclos.joc.ICell.CellType;
import com.proclos.joc.ICube.CellsExportType;

public class CellsExporter implements ICellsExporter {

	private IDimension[] dimensions;
	private StringBuilder initialRequest;
	private ArrayList<ICell> cells;
	private Iterator<ICell> iter;
	private ICell lastCell;
	private boolean lastBulkRecieved;
	private static final String CELLS_EXPORT_REQUEST = "/cell/export?";
	private HttpHandler handler;

	public CellsExporter(IElement[][] area, CellsExportType type, int blockSize, boolean useRules, boolean onlyBases, boolean skipEmpty,
			CubeHandler cubehandler, IDimension[] dimensions, int databaseId, int cubeId, String condition) throws OlapException, JocException {
		this.handler = cubehandler.getHttpHandler();
		this.dimensions = dimensions;
		String stringtype = cubehandler.parseTypeToString(type);
		StringBuilder stringareabuffer = cubehandler.fillAreaBuffer(area);

		StringBuilder GET_CELLS_REQUEST_BUFFER = new StringBuilder(CELLS_EXPORT_REQUEST);
		initialRequest = GET_CELLS_REQUEST_BUFFER.append("database=").append(databaseId).append("&cube=").append(cubeId).append("&blocksize=").append(blockSize)
				.append("&type=").append(stringtype).append("&use_rules=").append((useRules ? "1" : "0")).append("&base_only=").append((onlyBases ? "1" : "0"))
				.append("&skip_empty=").append((skipEmpty ? "1" : "0")).append("&area=").append(stringareabuffer.toString());
		if (condition != null) {
			initialRequest.append("&condition=").append(Helpers.urlEncode(condition));
		}
	}

	public ICell next() throws OlapException {

		// only the first time
		if (cells == null) {
			cells = extractCellsFromPath(initialRequest, null);
			iter = cells.iterator();
		}

		// if the iterator still delivers a cell
		if (iter.hasNext()) {
			lastCell = iter.next();
			return lastCell;
		} else if (lastBulkRecieved) {
			return null;
		} else {
			String lastPath = ((Cell) lastCell).getPathIdsAsString();
			cells.clear();
			cells = extractCellsFromPath(initialRequest, lastPath);
			if (cells.isEmpty())
				return null;
			iter = cells.iterator();
			return next();
		}
	}

	public void reset() {
		cells = null;
	}

	public boolean hasNext() throws OlapException {
		if (cells == null) {
			cells = extractCellsFromPath(initialRequest, null);
			iter = cells.iterator();
		}

		if (!iter.hasNext() && lastBulkRecieved)
			return false;

		return true;
	}

	protected ArrayList<ICell> extractCellsFromPath(StringBuilder request, String path) throws OlapException {

		path = ((path == null) ? "" : "&path=" + path);
		StringBuilder originalRequest = new StringBuilder(request);
		StringBuilder currentRequest = originalRequest.append(path);

		String[][] response = handler.send(currentRequest, true, false);
		ArrayList<ICell> cells = new ArrayList<ICell>();

		for (int i = 0; i < response.length; i++) {
			if (response[i].length > 3 && !response[i][3].isEmpty()) {

				String[] pathIdsStr = response[i][3].split(",");
				List<Integer> pathIds = new ArrayList<Integer>(pathIdsStr.length);

				for (int j = 0; j < pathIdsStr.length; j++) {
					pathIds.add(Integer.parseInt(pathIdsStr[j]));
				}
				Cell cell = new Cell(pathIds, response[i][2], (response[i][0].equals("1") ? CellType.CELL_NUMERIC : CellType.CELL_STRING), this.dimensions,
						null);
				cells.add((ICell) cell);

			} else {
				if (Float.parseFloat(response[i][0]) / Float.parseFloat(response[i][1]) >= 1.0) {
					lastBulkRecieved = true;
				}
			}
		}
		return cells;
	}

	public IDimension[] getDimensions() {
		return this.dimensions;
	}

}
