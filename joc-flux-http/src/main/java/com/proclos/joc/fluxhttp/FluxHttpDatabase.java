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

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import com.fasterxml.jackson.databind.JsonNode;
import com.proclos.joc.ICube;
import com.proclos.joc.ICube.CubeType;
import com.proclos.joc.IDatabase;
import com.proclos.joc.IDatabaseInfo;
import com.proclos.joc.IDimension;
import com.proclos.joc.IDimension.DimensionType;
import com.proclos.joc.JocCapability;
import com.proclos.joc.JocException;
import com.proclos.joc.core.DatabaseInfo;

/**
 * A database of a fluxolap server: its dimensions and cubes, read on first use and again after every change of the
 * structure (the server keeps the attribute dimensions and cubes and the system dimension in step, so the lists are read
 * back rather than changed here). Dimension objects are kept across those reads, so callers' references stay valid.
 */
final class FluxHttpDatabase implements IDatabase {

	private static final String SYSTEM_DIMENSION = "#_DIMENSION_";

	private final FluxHttpConnection connection;
	private final int id;
	private final DatabaseType type;
	private volatile String name;
	/**
	 * What was read from the server; {@code null}: not loaded. Changed only under this object's monitor, read without it: a
	 * dimension asks for its attribute dimension and cube while it holds its own lock, and whoever holds the monitor (unload,
	 * removeDimension) may be waiting for that lock.
	 */
	private volatile Structure structure;
	private final AtomicLong writes = new AtomicLong();
	private final AtomicLong savedWrites = new AtomicLong();
	private final AtomicLong backedUpWrites = new AtomicLong();
	private volatile Instant lastModified = Instant.now();

	/** One reading of the dimension and cube lists, never changed afterwards. */
	private record Structure(Map<String, FluxHttpDimension> dimensionsByName, Map<Integer, FluxHttpDimension> dimensionsById,
			Map<String, FluxHttpCube> cubesByName, Map<Integer, FluxHttpCube> cubesById) {

		static final Structure EMPTY = new Structure(Map.of(), Map.of(), Map.of(), Map.of());
	}

	FluxHttpDatabase(FluxHttpConnection connection, int id, String name, DatabaseType type) {
		this.connection = connection;
		this.id = id;
		this.name = name;
		this.type = type;
	}

	FluxHttpClient client() {
		return connection.client();
	}

	FluxHttpConnection connection() {
		return connection;
	}

	String path() {
		return "/databases/" + id;
	}

	void renamed(String newName) {
		this.name = newName;
	}

	private static String key(String name) {
		return FluxHttpConnection.key(name);
	}

	static String attributeName(String dimension) {
		return "#_" + dimension + "_";
	}

	@Override
	public int getId() {
		return id;
	}

	@Override
	public String getName() {
		return name;
	}

	@Override
	public DatabaseType getType() {
		return type;
	}

	@Override
	public IDatabaseInfo getDatabaseInfo() {
		Structure s = structure;
		Structure known = s == null ? Structure.EMPTY : s;
		return new DatabaseInfo(String.valueOf(known.cubesByName().size()), String.valueOf(known.dimensionsByName().size()), s != null ? "1" : "0");
	}

	// ---- structure

	@Override
	public IDatabase load() {
		structure();
		return this;
	}

	/** The lists, read from the server if they aren't there. */
	private Structure structure() {
		Structure s = structure;
		if (s != null) {
			return s;
		}
		synchronized (this) {
			return structure != null ? structure : readStructure();
		}
	}

	/** Reads the dimension and cube lists, keeping the objects of those still there and linking attribute backing by name. */
	private synchronized Structure readStructure() {
		Structure before = structure == null ? Structure.EMPTY : structure;
		Map<String, FluxHttpDimension> dimsByName = new LinkedHashMap<>();
		Map<Integer, FluxHttpDimension> dimsById = new HashMap<>();
		for (JsonNode d : client().get(path() + "/dimensions?limit=1000000").path("items")) {
			int dimId = d.get("id").asInt();
			String dimName = d.get("name").asText();
			FluxHttpDimension dim = before.dimensionsById().get(dimId);
			if (dim == null) {
				dim = new FluxHttpDimension(this, dimId, dimName, Wire.dimensionType(d.path("type").asText("normal")));
			} else if (!dim.getName().equals(dimName)) {
				dim.renamed(dimName);
			}
			dimsByName.put(key(dimName), dim);
			dimsById.put(dimId, dim);
		}
		Map<String, FluxHttpCube> cbsByName = new LinkedHashMap<>();
		Map<Integer, FluxHttpCube> cbsById = new HashMap<>();
		for (JsonNode c : client().get(path() + "/cubes?limit=1000000").path("items")) {
			int cubeId = c.get("id").asInt();
			String cubeName = c.get("name").asText();
			FluxHttpCube cube = before.cubesById().get(cubeId);
			if (cube == null) {
				int[] dims = new int[c.path("dimensions").size()];
				for (int i = 0; i < dims.length; i++) {
					dims[i] = c.path("dimensions").get(i).asInt();
				}
				cube = new FluxHttpCube(this, cubeId, cubeName, dims, Wire.cubeType(c.path("type").asText("normal")));
			} else {
				cube.renamed(cubeName);
			}
			cbsByName.put(key(cubeName), cube);
			cbsById.put(cubeId, cube);
		}
		for (FluxHttpDimension dim : dimsByName.values()) {
			if (dim.getType() == DimensionType.DIMENSION_NORMAL || dim.getType() == DimensionType.DIMENSION_SYSTEM) {
				FluxHttpDimension attrDim = dimsByName.get(key(attributeName(dim.getName())));
				FluxHttpCube attrCube = cbsByName.get(key(attributeName(dim.getName())));
				dim.setAttributeBacking(attrDim == null ? -1 : attrDim.getId().intValue(), attrCube == null ? -1 : attrCube.getId());
			}
		}
		for (FluxHttpDimension gone : before.dimensionsById().values()) {
			if (!dimsById.containsKey(gone.getId().intValue())) {
				gone.unload();
			}
		}
		structure = new Structure(dimsByName, dimsById, cbsByName, cbsById);
		return structure;
	}

	/** After a change of the structure: the lists again, and the system dimension's elements on next use. */
	private Structure structureChanged() {
		Structure now = readStructure();
		FluxHttpDimension system = now.dimensionsByName().get(key(SYSTEM_DIMENSION));
		if (system != null) {
			system.unload();
		}
		setDirty(true);
		return now;
	}

	@Override
	public IDimension[] getDimensions() {
		return structure().dimensionsByName().values().toArray(new IDimension[0]);
	}

	@Override
	public IDimension[] getDimensions(boolean includeSystemDimensions) {
		List<IDimension> result = new ArrayList<>();
		for (IDimension dim : getDimensions()) {
			if (includeSystemDimensions || !(dim.getType() == DimensionType.DIMENSION_SYSTEM || dim.getType() == DimensionType.DIMENSION_ATTRIBUTE)) {
				result.add(dim);
			}
		}
		return result.toArray(new IDimension[0]);
	}

	@Override
	public IDimension getDimensionByName(String name) {
		FluxHttpDimension d = name == null ? null : structure().dimensionsByName().get(key(name));
		return d == null ? null : d.load();
	}

	@Override
	public IDimension getDimensionById(int id) {
		FluxHttpDimension d = structure().dimensionsById().get(id);
		return d == null ? null : d.load();
	}

	/** The dimension object without loading its elements (cubes name their dimensions this way). */
	FluxHttpDimension dimension(int id) {
		return structure().dimensionsById().get(id);
	}

	@Override
	public ICube[] getCubes() {
		return structure().cubesByName().values().toArray(new ICube[0]);
	}

	@Override
	public ICube[] getCubes(boolean includeSystemCubes) {
		List<ICube> result = new ArrayList<>();
		for (ICube c : getCubes()) {
			if (includeSystemCubes || c.getType() == CubeType.CUBE_NORMAL) {
				result.add(c);
			}
		}
		return result.toArray(new ICube[0]);
	}

	@Override
	public ICube[] getCubes(IDimension dim) {
		List<ICube> result = new ArrayList<>();
		for (ICube c : getCubes()) {
			if (((FluxHttpCube) c).uses(dim.getId().intValue())) {
				result.add(c);
			}
		}
		return result.toArray(new ICube[0]);
	}

	@Override
	public ICube getCubeByName(String name) {
		return name == null ? null : structure().cubesByName().get(key(name));
	}

	@Override
	public ICube getCubeById(int id) {
		return structure().cubesById().get(id);
	}

	@Override
	public IDimension addDimension(String name) {
		return addDimension(name, DimensionType.DIMENSION_NORMAL);
	}

	@Override
	public synchronized IDimension addDimension(String name, DimensionType type) {
		checkWritable();
		JsonNode d = client().post(path() + "/dimensions", g -> {
			g.writeStartObject();
			g.writeStringField("name", name);
			g.writeStringField("type", Wire.dimensionType(type));
			g.writeEndObject();
		});
		return structureChanged().dimensionsById().get(d.get("id").asInt()).load();
	}

	@Override
	public ICube addCube(String name, IDimension[] dimensions) {
		return addCube(name, dimensions, CubeType.CUBE_NORMAL);
	}

	@Override
	public synchronized ICube addCube(String name, IDimension[] dimensions, CubeType type) {
		checkWritable();
		if (dimensions == null || dimensions.length == 0) {
			throw new JocException("Cube " + name + " cannot be created, at least one dimension should be specified.");
		}
		Structure s = structure();
		long[] ids = new long[dimensions.length];
		for (int i = 0; i < dimensions.length; i++) {
			FluxHttpDimension d = s.dimensionsByName().get(key(dimensions[i].getName()));
			if (d == null) {
				throw new JocException("Cube " + name + " cannot be created, dimension " + dimensions[i].getName() + " does not exist.");
			}
			ids[i] = d.getId();
		}
		JsonNode c = client().post(path() + "/cubes", g -> {
			g.writeStartObject();
			g.writeStringField("name", name);
			g.writeArrayFieldStart("dimensions");
			for (long dimId : ids) {
				g.writeNumber(dimId);
			}
			g.writeEndArray();
			g.writeStringField("type", Wire.cubeType(type));
			g.writeEndObject();
		});
		Structure now = readStructure();
		setDirty(true);
		return now.cubesById().get(c.get("id").asInt());
	}

	@Override
	public synchronized void removeCube(ICube cube) {
		checkWritable();
		client().delete(path() + "/cubes/" + cube.getId());
		readStructure();
		setDirty(true);
	}

	@Override
	public synchronized void removeDimension(IDimension dimension) {
		checkWritable();
		client().delete(path() + "/dimensions/" + dimension.getId());
		dimension.unload();
		structureChanged();
	}

	@Override
	public synchronized void renameDimension(String oldName, String newName) {
		checkWritable();
		FluxHttpDimension d = structure().dimensionsByName().get(key(oldName));
		if (d == null) {
			throw new JocException("Dimension " + oldName + " does not exist in database " + name + ".");
		}
		d.rename(newName);
	}

	/** After the server renamed a dimension (and with it its attribute dimension, cube and system element). */
	synchronized void dimensionRenamed() {
		structureChanged();
	}

	@Override
	public synchronized void renameCube(String oldName, String newName) {
		checkWritable();
		ICube c = structure().cubesByName().get(key(oldName));
		if (c == null) {
			throw new JocException("Cube " + oldName + " does not exist in database " + name + ".");
		}
		c.rename(newName);
		readStructure();
	}

	@Override
	public synchronized void rename(String newName) {
		checkWritable();
		client().patch(path(), g -> {
			g.writeStartObject();
			g.writeStringField("name", newName);
			g.writeEndObject();
		});
		this.name = newName;
		setDirty(true);
	}

	// ---- saving, backup

	@Override
	public void save(boolean complete) {
		long covered = writes();
		client().post(path() + "/save", null);
		saved(covered);
	}

	/** The database file ({@code GET .../export}) into {@code filename}, on this machine. */
	@Override
	public void backup(String filename) {
		client().download(path() + "/export", Path.of(filename));
	}

	@Override
	public synchronized void unload() {
		Structure s = structure;
		if (s != null) {
			for (FluxHttpDimension d : s.dimensionsById().values()) {
				d.unload();
			}
			structure = null; // last: a thread that holds one of their locks still finds the lists and goes on
		}
	}

	@Override
	public boolean isLoaded() {
		return structure != null;
	}

	@Override
	public void checkUnload(long expiry) {
		Structure s = structure;
		for (FluxHttpDimension d : s == null ? List.<FluxHttpDimension>of() : s.dimensionsById().values()) {
			d.checkUnload(expiry);
		}
	}

	// ---- changes: counted here, as the embedded driver does, for callers that save or back up only what changed

	@Override
	public boolean isDirty() {
		return writes.get() > savedWrites.get();
	}

	@Override
	public void setDirty(boolean dirty) {
		if (dirty) {
			lastModified = Instant.now();
			writes.incrementAndGet();
		} else {
			saved(writes());
		}
	}

	@Override
	public long writes() {
		return writes.get();
	}

	void saved(long covered) {
		savedWrites.accumulateAndGet(covered, Math::max);
	}

	@Override
	public boolean isChangedSinceBackup() {
		return writes.get() > backedUpWrites.get();
	}

	@Override
	public void setBackedUp(long covered) {
		backedUpWrites.accumulateAndGet(covered, Math::max);
	}

	@Override
	public Instant getLastModified() {
		return lastModified;
	}

	@Override
	public Set<JocCapability> capabilities() {
		return FluxHttpDriver.CAPABILITIES;
	}

	@Override
	public String toString() {
		return name;
	}
}
