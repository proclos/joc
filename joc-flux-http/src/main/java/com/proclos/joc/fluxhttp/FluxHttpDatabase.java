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
	private boolean loaded;
	private Map<String, FluxHttpDimension> dimensionsByName = new LinkedHashMap<>();
	private Map<Integer, FluxHttpDimension> dimensionsById = new HashMap<>();
	private Map<String, FluxHttpCube> cubesByName = new LinkedHashMap<>();
	private Map<Integer, FluxHttpCube> cubesById = new HashMap<>();
	private final AtomicLong writes = new AtomicLong();
	private final AtomicLong savedWrites = new AtomicLong();
	private final AtomicLong backedUpWrites = new AtomicLong();
	private volatile Instant lastModified = Instant.now();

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
	public synchronized IDatabaseInfo getDatabaseInfo() {
		return new DatabaseInfo(String.valueOf(cubesByName.size()), String.valueOf(dimensionsByName.size()), loaded ? "1" : "0");
	}

	// ---- structure

	@Override
	public synchronized IDatabase load() {
		if (!loaded) {
			readStructure();
			loaded = true;
		}
		return this;
	}

	/** Reads the dimension and cube lists, keeping the objects of those still there and linking attribute backing by name. */
	private void readStructure() {
		Map<String, FluxHttpDimension> dimsByName = new LinkedHashMap<>();
		Map<Integer, FluxHttpDimension> dimsById = new HashMap<>();
		for (JsonNode d : client().get(path() + "/dimensions?limit=1000000").path("items")) {
			int dimId = d.get("id").asInt();
			String dimName = d.get("name").asText();
			FluxHttpDimension dim = dimensionsById.get(dimId);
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
			FluxHttpCube cube = cubesById.get(cubeId);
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
		for (FluxHttpDimension gone : dimensionsById.values()) {
			if (!dimsById.containsKey(gone.getId().intValue())) {
				gone.unload();
			}
		}
		dimensionsByName = dimsByName;
		dimensionsById = dimsById;
		cubesByName = cbsByName;
		cubesById = cbsById;
	}

	/** After a change of the structure: the lists again, and the system dimension's elements on next use. */
	private void structureChanged() {
		readStructure();
		FluxHttpDimension system = dimensionsByName.get(key(SYSTEM_DIMENSION));
		if (system != null) {
			system.unload();
		}
		setDirty(true);
	}

	@Override
	public IDimension[] getDimensions() {
		load();
		synchronized (this) {
			return dimensionsByName.values().toArray(new IDimension[0]);
		}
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
		load();
		FluxHttpDimension d;
		synchronized (this) {
			d = name == null ? null : dimensionsByName.get(key(name));
		}
		return d == null ? null : d.load();
	}

	@Override
	public IDimension getDimensionById(int id) {
		load();
		FluxHttpDimension d;
		synchronized (this) {
			d = dimensionsById.get(id);
		}
		return d == null ? null : d.load();
	}

	/** The dimension object without loading its elements (cubes name their dimensions this way). */
	synchronized FluxHttpDimension dimension(int id) {
		load();
		return dimensionsById.get(id);
	}

	@Override
	public ICube[] getCubes() {
		load();
		synchronized (this) {
			return cubesByName.values().toArray(new ICube[0]);
		}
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
		load();
		synchronized (this) {
			return name == null ? null : cubesByName.get(key(name));
		}
	}

	@Override
	public ICube getCubeById(int id) {
		load();
		synchronized (this) {
			return cubesById.get(id);
		}
	}

	@Override
	public IDimension addDimension(String name) {
		return addDimension(name, DimensionType.DIMENSION_NORMAL);
	}

	@Override
	public synchronized IDimension addDimension(String name, DimensionType type) {
		checkWritable();
		load();
		JsonNode d = client().post(path() + "/dimensions", g -> {
			g.writeStartObject();
			g.writeStringField("name", name);
			g.writeStringField("type", Wire.dimensionType(type));
			g.writeEndObject();
		});
		structureChanged();
		return dimensionsById.get(d.get("id").asInt()).load();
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
		load();
		long[] ids = new long[dimensions.length];
		for (int i = 0; i < dimensions.length; i++) {
			FluxHttpDimension d = dimensionsByName.get(key(dimensions[i].getName()));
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
		readStructure();
		setDirty(true);
		return cubesById.get(c.get("id").asInt());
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
		FluxHttpDimension d = dimensionsByName.get(key(oldName));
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
		ICube c = cubesByName.get(key(oldName));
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
		for (FluxHttpDimension d : dimensionsById.values()) {
			d.unload();
		}
		dimensionsByName = new LinkedHashMap<>();
		dimensionsById = new HashMap<>();
		cubesByName = new LinkedHashMap<>();
		cubesById = new HashMap<>();
		loaded = false;
	}

	@Override
	public synchronized boolean isLoaded() {
		return loaded;
	}

	@Override
	public void checkUnload(long expiry) {
		List<FluxHttpDimension> dims;
		synchronized (this) {
			dims = new ArrayList<>(dimensionsById.values());
		}
		for (FluxHttpDimension d : dims) {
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
