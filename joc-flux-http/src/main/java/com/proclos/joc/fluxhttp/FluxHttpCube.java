/*
 * JOC (Java OLAP Connectivity) -- fluxolap-server driver
 * Copyright (C) 2026 proclos flexco, Wien, Austria
 *
 * Licensed under either of the MIT License (LICENSE-MIT) or the Apache License, Version 2.0 (LICENSE-APACHE), at your
 * option.
 *
 * SPDX-License-Identifier: MIT OR Apache-2.0
 */

package com.proclos.joc.fluxhttp;

import java.math.BigInteger;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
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
import com.proclos.joc.JocCapability;
import com.proclos.joc.JocException;
import com.proclos.joc.OlapException;
import com.proclos.joc.JocUnsupportedException;
import com.proclos.joc.StaleElementException;
import com.proclos.joc.VirtualElement;
import com.proclos.joc.core.Cell;
import com.proclos.joc.core.CellLoadContext;
import com.proclos.joc.core.CubeInfo;

/**
 * A cube of a fluxolap server. Reads: {@link FluxHttpCellsExporter}. Loads: {@code PUT .../cells} in batches, splashing
 * at consolidated coordinates, or adding to the stored numbers when the load context says so. No rules (fluxolap has no
 * rule engine): a cube reports none, and removing or switching none does nothing, as with the embedded driver.
 */
final class FluxHttpCube implements ICube {

	private final FluxHttpDatabase database;
	private final int id;
	private final int[] dimensionIds;
	private final CubeType type;
	private volatile String name;

	FluxHttpCube(FluxHttpDatabase database, int id, String name, int[] dimensionIds, CubeType type) {
		this.database = database;
		this.id = id;
		this.name = name;
		this.dimensionIds = dimensionIds;
		this.type = type;
	}

	String path() {
		return database.path() + "/cubes/" + id;
	}

	void renamed(String newName) {
		this.name = newName;
	}

	boolean uses(int dimensionId) {
		for (int d : dimensionIds) {
			if (d == dimensionId) {
				return true;
			}
		}
		return false;
	}

	private FluxHttpClient client() {
		return database.client();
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
		return type;
	}

	@Override
	public IDatabase getDatabase() {
		return database;
	}

	@Override
	public IDimension[] getDimensions() {
		IDimension[] result = new IDimension[dimensionIds.length];
		for (int i = 0; i < dimensionIds.length; i++) {
			result[i] = database.getDimensionById(dimensionIds[i]);
		}
		return result;
	}

	@Override
	public IDimension getDimensionByName(String name) {
		IDimension d = database.getDimensionByName(name);
		return d != null && uses(d.getId().intValue()) ? d : null;
	}

	@Override
	public IDimension getDimensionById(Integer id) {
		return id != null && uses(id) ? database.getDimensionById(id) : null;
	}

	@Override
	public IElement[] getCellPath(String[] names) {
		IDimension[] dims = getDimensions();
		if (names.length != dims.length) {
			throw new JocException("The number of given names should match the number of dimensions in the cube.");
		}
		IElement[] result = new IElement[names.length];
		for (int i = 0; i < dims.length; i++) {
			IElement e = dims[i].getElementByName(names[i]);
			if (e == null) {
				throw new JocException("Element " + names[i] + " does not exist in dimension " + dims[i].getName());
			}
			result[i] = e;
		}
		return result;
	}

	// ---- figures

	private JsonNode info() {
		return client().get(path());
	}

	@Override
	public BigInteger getNumberOfFilledCells() {
		return BigInteger.valueOf(info().path("cell_count").asLong());
	}

	@Override
	public BigInteger getNumberOfCells() {
		BigInteger total = BigInteger.ONE;
		for (IDimension dim : getDimensions()) {
			total = total.multiply(BigInteger.valueOf(dim.getBaseElementCount()));
		}
		return total;
	}

	@Override
	public Instant getLastModified() {
		JsonNode modified = info().get("modified");
		return modified == null || modified.isNull() ? null : Instant.ofEpochSecond(modified.asLong());
	}

	@Override
	public ICubeInfo getCubeInfo() {
		return new CubeInfo(dimensionIds.clone(), getNumberOfCells().toString(), getNumberOfFilledCells().toString(), Wire.cubeTypeCode(type), "0", "0");
	}

	@Override
	public long getCBToken() {
		return 0;
	}

	@Override
	public long getCCToken() {
		return 0;
	}

	// ---- reads

	@Override
	public ICellsExporter getCellsExporter(IElement[][] area, ICellExportContext context) {
		VirtualElement[][] virtuals = context.getVirtualElements();
		if (virtuals != null) {
			for (VirtualElement[] v : virtuals) {
				if (v != null && v.length > 0) {
					throw new JocUnsupportedException(JocCapability.VIRTUAL_ELEMENTS, "Virtual elements need the embedded fluxolap engine.");
				}
			}
		}
		IDimension[] dims = getDimensions();
		return context.isOnlyBases() ? FluxHttpCellsExporter.bases(this, dims, area, context) : FluxHttpCellsExporter.aggregated(this, dims, area, context);
	}

	@Override
	public ICell getCell(IElement[] path) {
		StringBuilder ids = new StringBuilder();
		String[] names = new String[path.length];
		List<Integer> pathIds = new ArrayList<>(path.length);
		for (int i = 0; i < path.length; i++) {
			ids.append(i == 0 ? "" : ",").append(path[i].getId().longValue());
			names[i] = path[i].getName();
			pathIds.add(path[i].getId().intValue());
		}
		JsonNode value = client().get(path() + "/cells/" + ids).get("value");
		if (value == null || value.isNull()) {
			return new Cell(pathIds, 0.0, ICell.CellType.CELL_NUMERIC, getDimensions(), names);
		}
		return value.isNumber() ? new Cell(pathIds, value.asDouble(), ICell.CellType.CELL_NUMERIC, getDimensions(), names)
				: new Cell(pathIds, value.asText(), ICell.CellType.CELL_STRING, getDimensions(), names);
	}

	// ---- writes

	@Override
	public void loadCells(IElement[][] paths, Object[] values, ICellLoadContext context, IElement[][] lockedPaths) {
		database.checkWritable();
		if (paths.length != values.length) {
			throw new JocException("paths and values must have the same length.");
		}
		writeCells(paths, values, context != null && context.isAdd(), true);
	}

	/**
	 * {@code PUT .../cells} in batches; {@code splash} false stores values as they are (attribute cubes). The server
	 * checks a batch's coordinates before it writes any of it: when an item names an element its dimension no longer has
	 * (deleted by another job after the caller read the dimension), the items before it are sent again and
	 * {@link StaleElementException} names the item and the element, as the embedded driver does.
	 */
	void writeCells(IElement[][] paths, Object[] values, boolean add, boolean splash) {
		int batch = database.connection().batch();
		try {
			for (int from = 0; from < paths.length; from += batch) {
				int start = from;
				int end = Math.min(paths.length, from + batch);
				try {
					putCells(paths, values, start, end, add, splash);
				} catch (FluxHttpClient.Problem p) {
					StaleElementException stale = staleElement(p, paths, start);
					if (stale == null) {
						throw p.toOlapException(start);
					}
					if (stale.getFailedIndex() > start) {
						putCells(paths, values, start, stale.getFailedIndex(), add, splash);
					}
					throw stale;
				}
			}
		} finally {
			database.setDirty(true);
		}
	}

	/**
	 * The {@link StaleElementException} for a rejected batch whose failing item names an element that is gone (checked
	 * element by element on the server), {@code null} for any other problem.
	 */
	private StaleElementException staleElement(FluxHttpClient.Problem p, IElement[][] paths, int start) {
		if (!"invalid_coordinates".equals(p.code()) || p.index() == null) {
			return null;
		}
		int failed = start + p.index().intValue();
		if (failed >= paths.length) {
			return null;
		}
		IElement[] path = paths[failed];
		for (int j = 0; j < path.length && j < dimensionIds.length; j++) {
			if (path[j] == null) {
				continue;
			}
			try {
				client().getOrProblem(database.path() + "/dimensions/" + dimensionIds[j] + "/elements/" + path[j].getId().intValue());
			} catch (FluxHttpClient.Problem answer) {
				if (answer.status() != 404) { // only "not found" says that the element is gone
					throw answer.toOlapException();
				}
				IDimension dimension = database.getDimensionById(dimensionIds[j]);
				return new StaleElementException(failed, j, dimension != null ? dimension.getName() : String.valueOf(dimensionIds[j]), path[j].getName());
			}
		}
		return null;
	}

	private void putCells(IElement[][] paths, Object[] values, int start, int end, boolean add, boolean splash) {
		client().putOrProblem(path() + "/cells", g -> {
			g.writeStartObject();
			if (add) {
				g.writeStringField("mode", "add");
			}
			if (!splash) {
				g.writeBooleanField("splash", false);
			}
			g.writeArrayFieldStart("items");
			for (int i = start; i < end; i++) {
				g.writeStartObject();
				g.writeFieldName("path");
				Wire.writePath(g, paths[i]);
				g.writeFieldName("value");
				Wire.writeValue(g, values[i]);
				g.writeEndObject();
			}
			g.writeEndArray();
			g.writeEndObject();
		});
	}

	@Override
	public void clear() {
		database.checkWritable();
		try {
			client().delete(path() + "/cells");
		} finally {
			database.setDirty(true);
		}
	}

	/** {@code POST .../compact}. A server before that endpoint answers 404: it compacts by itself, only later. */
	@Override
	public void compact() {
		try {
			client().postOrProblem(path() + "/compact");
		} catch (FluxHttpClient.Problem p) {
			if (p.status() != 404) {
				throw p.toOlapException();
			}
		}
	}

	@Override
	public void clearCells(IElement[][] area) {
		database.checkWritable();
		int n = dimensionIds.length;
		try {
			client().post(path() + "/cells/clear", g -> {
				g.writeStartObject();
				Wire.writeArea(g, area, n);
				g.writeEndObject();
			});
		} finally {
			database.setDirty(true);
		}
	}

	@Override
	public ICellLoadContext getCellLoadContext(SplashMode mode, int blockSize, boolean add, boolean eventProcessor) {
		return new CellLoadContext(mode, blockSize, add, eventProcessor);
	}

	@Override
	public void save() {
		// saving is per database or server (FluxHttpDatabase.save, FluxHttpConnection.save)
	}

	@Override
	public void rename(String newName) {
		database.checkWritable();
		client().patch(path(), g -> {
			g.writeStartObject();
			g.writeStringField("name", newName);
			g.writeEndObject();
		});
		this.name = newName;
		database.setDirty(true);
	}

	// ---- locks: taking and committing them; their list and rollback belong to planning (the embedded engine)

	@Override
	public int lockComplete() {
		database.checkWritable();
		return client().post(path() + "/locks", g -> {
			g.writeStartObject();
			g.writeEndObject();
		}).get("id").asInt();
	}

	@Override
	public int lockArea(IElement[][] area) {
		database.checkWritable();
		int n = dimensionIds.length;
		// the server locks what a list names, nothing for an empty one: a dimension without a list is every element
		IDimension[] dims = getDimensions();
		IElement[][] full = new IElement[n][];
		for (int d = 0; d < n; d++) {
			full[d] = area != null && d < area.length && area[d] != null ? area[d] : dims[d].getElements();
		}
		return client().post(path() + "/locks", g -> {
			g.writeStartObject();
			Wire.writeArea(g, full, n);
			g.writeEndObject();
		}).get("id").asInt();
	}

	@Override
	public void commitLock(int lockId) {
		client().post(path() + "/locks/" + lockId + "/commit", null);
	}

	// ---- rules: none

	@Override
	public IRule[] getRules() {
		return new IRule[0];
	}

	@Override
	public void removeRules() {
		// no rules
	}

	@Override
	public void removeRules(IRule[] rules) {
		noRules(rules);
	}

	@Override
	public void activateRules(IRule[] rules) {
		noRules(rules);
	}

	@Override
	public void deactivateRules(IRule[] rules) {
		noRules(rules);
	}

	private static void noRules(IRule[] rules) {
		if (rules != null && rules.length > 0) {
			throw rulesUnsupported();
		}
	}

	private static JocUnsupportedException rulesUnsupported() {
		return new JocUnsupportedException(JocCapability.RULES, "fluxolap has no rule engine.");
	}

	@Override
	public void addRule(String definition, boolean activate, String externalIdentifier, String comment) {
		throw rulesUnsupported();
	}

	@Override
	public void updateRule(int id, String definition, boolean activate, String externalIdentifier, String comment) {
		throw rulesUnsupported();
	}

	@Override
	public String parseRule(String definition) {
		throw rulesUnsupported();
	}

	@Override
	public boolean supports(JocCapability capability) {
		return database.supports(capability);
	}

	@Override
	public String toString() {
		return name;
	}
}
