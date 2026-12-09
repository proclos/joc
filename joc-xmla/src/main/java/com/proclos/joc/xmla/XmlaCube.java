/*
 * JOC (Java OLAP Connectivity) -- XMLA driver and client
 * Copyright (C) 2026 proclos flexco, Wien, Austria
 *
 * Licensed under either of the MIT License (LICENSE-MIT) or the Apache License, Version 2.0 (LICENSE-APACHE), at your
 * option.
 *
 * SPDX-License-Identifier: MIT OR Apache-2.0
 */

package com.proclos.joc.xmla;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;

import com.proclos.joc.core.Cell;
import com.proclos.joc.core.CellLoadContext;
import com.proclos.joc.core.CubeInfo;
import com.proclos.joc.ICell;
import com.proclos.joc.ICell.CellType;
import com.proclos.joc.ICellExportContext;
import com.proclos.joc.ICellLoadContext;
import com.proclos.joc.ICellsExporter;
import com.proclos.joc.ICube;
import com.proclos.joc.ICubeInfo;
import com.proclos.joc.IDatabase;
import com.proclos.joc.IDimension;
import com.proclos.joc.IElement;
import com.proclos.joc.IRule;
import com.proclos.joc.JocException;
import com.proclos.joc.core.PathKey;
import com.proclos.joc.core.TreeElement;
import com.proclos.joc.xmla.client.CellSetHandler;
import com.proclos.joc.xmla.client.XmlaException;

/** A cube of an XMLA catalog, read with MDX. Read-only. */
public final class XmlaCube implements ICube {

	private final XmlaDatabase database;
	private final int id;
	private final String name;
	private final XmlaDimension[] dimensions;

	XmlaCube(XmlaDatabase database, int id, String name, XmlaDimension[] dimensions) {
		this.database = database;
		this.id = id;
		this.name = name;
		this.dimensions = dimensions;
	}

	XmlaDatabase database() {
		return database;
	}

	XmlaDimension[] dimensions() {
		return dimensions.clone();
	}

	@Override
	public String getName() {
		return name;
	}

	@Override
	public int getId() {
		return id;
	}

	@Override
	public CubeType getType() {
		return CubeType.CUBE_NORMAL;
	}

	@Override
	public IDatabase getDatabase() {
		return database;
	}

	@Override
	public IDimension[] getDimensions() {
		return dimensions.clone();
	}

	@Override
	public IDimension getDimensionByName(String dimensionName) {
		for (XmlaDimension d : dimensions) {
			if (d.getName().equalsIgnoreCase(dimensionName)) {
				return d;
			}
		}
		return null;
	}

	@Override
	public IDimension getDimensionById(Integer dimensionId) {
		for (XmlaDimension d : dimensions) {
			if (d.getId().intValue() == dimensionId) {
				return d;
			}
		}
		return null;
	}

	/** The product of the dimensions' sizes (loads every dimension). */
	@Override
	public BigInteger getNumberOfCells() {
		BigInteger cells = BigInteger.ONE;
		for (XmlaDimension d : dimensions) {
			cells = cells.multiply(BigInteger.valueOf(d.getElementsSet().size()));
		}
		return cells;
	}

	/** Unknown for an XMLA server: 0. */
	@Override
	public BigInteger getNumberOfFilledCells() {
		return BigInteger.ZERO;
	}

	@Override
	public ICubeInfo getCubeInfo() {
		int[] ids = new int[dimensions.length];
		for (int i = 0; i < ids.length; i++) {
			ids[i] = dimensions[i].getId().intValue();
		}
		return new CubeInfo(ids, "0", "0", "0", "0", "0");
	}

	@Override
	public ICellsExporter getCellsExporter(IElement[][] area, ICellExportContext context) {
		return new XmlaCellsExporter(this, area, context, database.connection().maxCells());
	}

	/** One cell, read with {@code SELECT FROM [cube] WHERE (path)}. */
	@Override
	public ICell getCell(IElement[] path) {
		if (path.length != dimensions.length) {
			throw new JocException("A path of cube " + name + " has " + dimensions.length + " elements, not " + path.length + ".");
		}
		int[] ids = new int[path.length];
		String[] names = new String[path.length];
		StringBuilder where = new StringBuilder();
		for (int i = 0; i < path.length; i++) {
			TreeElement e = dimensions[i].getElementByName(path[i].getName());
			if (e == null) {
				throw new JocException("Element " + path[i].getName() + " not found in dimension " + dimensions[i].getName() + ".");
			}
			ids[i] = e.getId().intValue();
			names[i] = e.getName();
			where.append(i > 0 ? ", " : "").append(e.getName());
		}
		Object[] value = { null };
		try {
			database.connection().client().execute(database.getName(), "SELECT FROM " + XmlaDimension.bracket(name) + " WHERE (" + where + ")",
					new CellSetHandler() {
						@Override
						public void cell(long ordinal, Object v, String formatted) {
							value[0] = v;
						}
					});
		} catch (XmlaException e) {
			throw XmlaConnection.failed("Cannot read a cell of cube " + name, e);
		}
		return new Cell(new PathKey(ids), value[0], value[0] instanceof String ? CellType.CELL_STRING : CellType.CELL_NUMERIC, getDimensions(), names);
	}

	@Override
	public IElement[] getCellPath(String[] names) {
		List<IElement> path = new ArrayList<>(names.length);
		for (int i = 0; i < names.length && i < dimensions.length; i++) {
			path.add(dimensions[i].getElementByName(names[i]));
		}
		return path.toArray(new IElement[0]);
	}

	@Override
	public ICellLoadContext getCellLoadContext(SplashMode mode, int blockSize, boolean add, boolean eventProcessor) {
		return new CellLoadContext(mode, blockSize, add, eventProcessor);
	}

	@Override
	public IRule[] getRules() {
		return new IRule[0];
	}

	@Override
	public long getCBToken() {
		return 0;
	}

	@Override
	public long getCCToken() {
		return 0;
	}

	@Override
	public void save() {
	}

	// ---- read-only

	@Override
	public void loadCells(IElement[][] paths, Object[] values, ICellLoadContext context, IElement[][] lockedPaths) {
		throw ReadOnly.refused("write cells of " + name);
	}

	@Override
	public void clearCells(IElement[][] area) {
		throw ReadOnly.refused("clear cells of " + name);
	}

	@Override
	public void clear() {
		throw ReadOnly.refused("clear cube " + name);
	}

	@Override
	public void addRule(String definition, boolean activate, String externalIdentifier, String comment) {
		throw ReadOnly.refused("add a rule to " + name);
	}

	@Override
	public void removeRules() {
		throw ReadOnly.refused("remove rules of " + name);
	}

	@Override
	public void removeRules(IRule[] rules) {
		throw ReadOnly.refused("remove rules of " + name);
	}

	@Override
	public void activateRules(IRule[] rules) {
		throw ReadOnly.refused("activate rules of " + name);
	}

	@Override
	public void deactivateRules(IRule[] rules) {
		throw ReadOnly.refused("deactivate rules of " + name);
	}

	@Override
	public void updateRule(int ruleId, String definition, boolean activate, String externalIdentifier, String comment) {
		throw ReadOnly.refused("update a rule of " + name);
	}

	@Override
	public String parseRule(String definition) {
		throw ReadOnly.refused("parse a rule of " + name);
	}

	@Override
	public int lockComplete() {
		throw ReadOnly.refused("lock " + name);
	}

	@Override
	public int lockArea(IElement[][] area) {
		throw ReadOnly.refused("lock " + name);
	}

	@Override
	public void commitLock(int lockId) {
		throw ReadOnly.refused("lock " + name);
	}

	@Override
	public void rename(String newname) {
		throw ReadOnly.refused("rename cube " + name);
	}
}
