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

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import com.proclos.joc.core.CellLoadContext;
import com.proclos.joc.OlapException;
import com.proclos.joc.JocException;
import com.proclos.joc.palo.http.CubeHandler;
import com.proclos.joc.palo.http.Helpers;
import com.proclos.joc.ICell;
import com.proclos.joc.ICellExportContext;
import com.proclos.joc.ICellLoadContext;
import com.proclos.joc.ICellsExporter;
import com.proclos.joc.ICube;
import com.proclos.joc.ICubeInfo;
import com.proclos.joc.IDatabase;
import com.proclos.joc.IDimension;
import com.proclos.joc.IElement;
import com.proclos.joc.IRule;

public class Cube implements ICube {

	/* final variables are not part of the cache */
	private final CubeHandler cubehandler;
	private final int id;
	private final IDatabase database;
	private ICubeInfo cubeInfo;
	private String name;
	private CubeType type = null;

	public Cube(CubeHandler cubehandler, int id, String name, IDatabase database, ICubeInfo info) throws OlapException, JocException {
		this.cubehandler = cubehandler;
		this.id = id;
		this.name = name;
		this.database = database;
		this.cubeInfo = info;
		if (info != null)
			type = info.getType();
	}

	/*-------------------------------- public method from the interface ----------------------------*/

	public String getName() {
		return name;
	}

	public ICubeInfo getCubeInfo() {
		if (cubeInfo == null) {
			cubeInfo = calculateCubeInfo();
		}
		return cubeInfo;
	}

	public IDimension[] getDimensions() throws OlapException, JocException {

		List<IDimension> cubeDims = new ArrayList<>();
		int[] dimensionsIds = getDimensionIds();
		for (int id : dimensionsIds) {
			cubeDims.add(database.getDimensionById(id));
		}
		return cubeDims.toArray(new Dimension[cubeDims.size()]);
	}

	public IElement[] getCellPath(String[] names) throws OlapException, JocException {

		int[] dimensionsIds = getDimensionIds();

		if (names.length != dimensionsIds.length)
			throw new JocException("The number of given names should match the number of dimensions in the cube.");

		IElement[] result = new IElement[names.length];

		for (int i = 0; i < dimensionsIds.length; i++) {
			IDimension dim = database.getDimensionById(dimensionsIds[i]);
			IElement e = dim.getElementByName(names[i]);

			if (e == null)
				throw new JocException("Element " + names[i] + " does not exist in dimension " + dim.getName());

			result[i] = e;
		}

		return result;
	}

	/*
	 * protected ICell[] extractCells(IElement[][] area,ExportType type,int blockSize,boolean useRules, boolean onlyBases, boolean skipEmpty){ return
	 * cubehandler.extractCells(database.getId(),id,type, blockSize, useRules, onlyBases, skipEmpty, area,this.getDimensions()); }
	 */

	public BigInteger getNumberOfFilledCells() throws OlapException {
		// always get them new
		return getCubeInfo().getNumberOfFilledCells();
	}

	public BigInteger getNumberOfCells() throws OlapException {
		// always get them new
		return getCubeInfo().getNumberOfCells();
	}

	public CubeType getType() throws OlapException {
		if (type != null) {
			return type;
		} else {
			// always get them new
			return getCubeInfo().getType();
		}
	}

	public int[] getDimensionIds() throws OlapException {
		return getCubeInfo().getDimensionIds();
	}

	public void clear() throws OlapException {
		cubehandler.clear(database, name, id, null);
		database.setDirty(true);
	}

	public void clearCells(IElement[][] area) throws OlapException {
		if (area == null)
			throw new JocException("Parameter area can not be null");
		cubehandler.clear(database, name, id, area);
		cubeInfo = calculateCubeInfo();
		database.setDirty(true);
	}

	public void save() throws OlapException {
		cubehandler.save(database, name, id);
	}

	public int lockComplete() throws OlapException {
		return cubehandler.lock(database, id);
	}

	public int lockArea(IElement[][] area) throws OlapException {
		return cubehandler.lock(database, id, area);
	}

	public void commitLock(int lockId) throws OlapException {
		cubehandler.commitLock(database, id, lockId);
	}

	public void loadCells(IElement[][] paths, Object[] values, ICellLoadContext context, IElement[][] lockedPaths) throws JocException, OlapException {
		getDimensions(); // reset dimension expiry and ensure dimensions keep loaded on long loads.
		cubehandler.loadCells(database.getId(), id, paths, values, context.getBlockSize(), context.isAdd(), context.getSplashMode(), context.isEventProcessor(),
				lockedPaths);
		cubeInfo = calculateCubeInfo();
		database.setDirty(true);
	}

	public IRule[] getRules() throws OlapException {
		return cubehandler.getRules(database, id);
	}

	public IDimension getDimensionByName(String name) throws OlapException, JocException {
		IDimension d = database.getDimensionByName(name);
		return d == null ? null : (IntStream.of(getDimensionIds()).anyMatch(id -> id == d.getId()) ? d : null); // only return dimensions present in cube
	}

	public int getId() {
		return id;
	}

	public void addRule(String definition, boolean activate, String externalIdentifier, String comment) throws OlapException {
		cubehandler.addRule(database, this, definition, activate, externalIdentifier, comment);
		database.setDirty(true);
	}

	public void updateRule(int id, String definition, boolean activate, String externalIdentifier, String comment) throws OlapException {
		cubehandler.updateRule(database, this, id, definition, activate, externalIdentifier, comment);
		database.setDirty(true);
	}

	public String parseRule(String definition) throws OlapException, JocException {
		if (definition == null || definition.trim().isEmpty())
			throw new JocException("Rule may not be empty.");
		return cubehandler.parseRule(database, this, definition);
	}

	public void removeRules(IRule[] rules) throws OlapException {
		if (rules == null || rules.length == 0)
			throw new JocException("rules parameter can not be null or empty.");
		cubehandler.removeRules(database, this, rules);
		database.setDirty(true);
	}

	public void removeRules() throws OlapException {
		cubehandler.removeRules(database, this, null);
		database.setDirty(true);
	}

	public ICellsExporter getCellsExporter(IElement[][] area, ICellExportContext context) throws OlapException, JocException {
		return new CellsExporter(area, context.getCellsExportType(), context.getBlockSize(), context.isUseRules(), context.isOnlyBases(), context.isSkipEmpty(),
				cubehandler, this.getDimensions(), database.getId(), id, context.getCondition());
	}

	public ICell getCell(IElement[] path) throws OlapException, JocException {
		return cubehandler.getCell(database, this, path);
	}

	public void rename(String name) throws OlapException {
		cubehandler.rename(database, id, Helpers.urlEncode(name));
		this.name = name;
		database.setDirty(true);
	}

	public long getCBToken() throws OlapException {
		return cubeInfo.getCB_Token();
	}

	public long getCCToken() throws OlapException {
		return cubeInfo.getCC_Token();
	}

	@Override
	public void activateRules(IRule[] rules) throws OlapException {
		if (rules == null || rules.length == 0)
			throw new JocException("rules parameter can not be null or empty.");
		cubehandler.changeRuleActivation(database, this, rules, true);
		database.setDirty(true);
	}

	@Override
	public void deactivateRules(IRule[] rules) throws OlapException {
		if (rules == null || rules.length == 0)
			throw new JocException("rules parameter can not be null or empty.");
		cubehandler.changeRuleActivation(database, this, rules, false);
		database.setDirty(true);
	}

	@Override
	public ICellLoadContext getCellLoadContext(SplashMode mode, int blockSize, boolean add, boolean eventProcessor) {
		return new CellLoadContext(mode, blockSize, add, eventProcessor);
	}

	private ICubeInfo calculateCubeInfo() {
		return cubehandler.getCubeInfo(database.getId(), id, true);
	}

	@Override
	public IDimension getDimensionById(Integer id) throws JocException, OlapException {
		IDimension d = database.getDimensionById(id);
		return d == null ? null : (IntStream.of(getDimensionIds()).anyMatch(i -> i == d.getId()) ? d : null); // only return dimensions present in cube
	}

	public IDatabase getDatabase() {
		return database;
	}
}
