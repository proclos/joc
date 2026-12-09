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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.proclos.joc.core.DatabaseInfo;
import com.proclos.joc.ICube;
import com.proclos.joc.JocCapability;
import com.proclos.joc.ICube.CubeType;
import com.proclos.joc.IDatabase;
import com.proclos.joc.IDatabaseInfo;
import com.proclos.joc.IDimension;
import com.proclos.joc.IDimension.DimensionType;
import com.proclos.joc.xmla.client.Row;
import com.proclos.joc.xmla.client.XmlaClient.Discover;
import com.proclos.joc.xmla.client.XmlaException;

/**
 * A catalog of an XMLA server. Its cubes are the catalog's cubes, each with dimensions of its own: two cubes'
 * dimensions of the same name may differ (members, level names), so they are not shared. The catalog's dimensions
 * ({@link #getDimensions()}, {@link #getDimensionByName}) are one per name, the first cube's; code that reads a cube
 * takes the dimensions from the cube. Each dimension is the members of its default hierarchy. The metadata is read in three
 * requests (cubes, dimensions, member properties) on first use.
 */
public final class XmlaDatabase implements IDatabase {

	/** A member property of a level, as {@code MDSCHEMA_PROPERTIES} lists it. */
	record Property(String hierarchy, String level, String name, int dataType) {
	}

	private final XmlaConnection connection;
	private final int id;
	private final String name;
	private Map<String, XmlaCube> cubes;
	private Map<String, XmlaDimension> dimensions;
	/** Every dimension, by id: the shared ones and each cube's own {@code Measures}. */
	private List<XmlaDimension> allDimensions;

	XmlaDatabase(XmlaConnection connection, int id, String name) {
		this.connection = connection;
		this.id = id;
		this.name = name;
	}

	XmlaConnection connection() {
		return connection;
	}

	private synchronized void loadMetadata() {
		if (cubes != null) {
			return;
		}
		try {
			Map<String, String> restriction = Map.of("CATALOG_NAME", name);
			Map<String, String> properties = Map.of("Catalog", name);
			Map<String, List<Row>> dimensionRowsByCube = new LinkedHashMap<>();
			for (Row r : connection.client().discover(Discover.MDSCHEMA_DIMENSIONS, restriction, properties)) {
				dimensionRowsByCube.computeIfAbsent(r.get("CUBE_NAME"), k -> new ArrayList<>()).add(r);
			}
			Map<String, List<Property>> propertiesByHierarchy = new LinkedHashMap<>();
			Map<String, String> propertyRestriction = new LinkedHashMap<>(restriction);
			propertyRestriction.put("PROPERTY_TYPE", "1");
			for (Row r : connection.client().discover(Discover.MDSCHEMA_PROPERTIES, propertyRestriction, properties)) {
				String hierarchy = r.get("HIERARCHY_UNIQUE_NAME");
				String level = r.get("LEVEL_UNIQUE_NAME");
				String property = r.get("PROPERTY_NAME");
				if (hierarchy == null || level == null || property == null) {
					continue;
				}
				List<Property> list = propertiesByHierarchy.computeIfAbsent(hierarchy, k -> new ArrayList<>());
				if (list.stream().noneMatch(p -> p.level().equals(level) && p.name().equals(property))) {
					list.add(new Property(hierarchy, level, property, r.getInt("DATA_TYPE", 130)));
				}
			}
			Map<String, XmlaDimension> dims = new LinkedHashMap<>();
			List<XmlaDimension> all = new ArrayList<>();
			Map<String, XmlaCube> cubeMap = new LinkedHashMap<>();
			for (Row cubeRow : connection.client().discover(Discover.MDSCHEMA_CUBES, restriction, properties)) {
				String cubeName = cubeRow.get("CUBE_NAME");
				String source = cubeRow.get("CUBE_SOURCE");
				if (cubeName == null || (source != null && !source.isBlank() && !source.trim().equals("1"))) {
					continue; // SSAS lists its dimensions as cubes too (CUBE_SOURCE 2)
				}
				List<XmlaDimension> cubeDimensions = new ArrayList<>();
				for (Row d : dimensionRowsByCube.getOrDefault(cubeName, List.of())) {
					String dimName = d.get("DIMENSION_NAME");
					if (dimName == null) {
						continue;
					}
					// every cube has dimensions of its own: two cubes' dimensions of the same name may differ (Mondrian's
					// FoodMart: Sales' and HR's Time); the catalog lists the first cube's under each name
					boolean measures = "2".equals(d.get("DIMENSION_TYPE"));
					String uniqueName = d.get("DIMENSION_UNIQUE_NAME");
					String hierarchy = d.get("DEFAULT_HIERARCHY");
					if (hierarchy == null || hierarchy.isBlank()) {
						hierarchy = uniqueName;
					}
					XmlaDimension dim = new XmlaDimension(this, all.size(), dimName, uniqueName, hierarchy, cubeName,
							propertiesByHierarchy.getOrDefault(hierarchy, List.of()), measures);
					all.add(dim);
					dims.putIfAbsent(dimName.toLowerCase(), dim);
					cubeDimensions.add(dim);
				}
				cubeMap.put(cubeName.toLowerCase(), new XmlaCube(this, cubeMap.size(), cubeName, cubeDimensions.toArray(new XmlaDimension[0])));
			}
			dimensions = dims;
			allDimensions = all;
			cubes = cubeMap;
		} catch (XmlaException e) {
			throw XmlaConnection.failed("Cannot read the metadata of catalog " + name, e);
		}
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
		return DatabaseType.DATABASE_NORMAL;
	}

	@Override
	public IDatabaseInfo getDatabaseInfo() {
		loadMetadata();
		return new DatabaseInfo(String.valueOf(cubes.size()), String.valueOf(dimensions.size()), "1");
	}

	@Override
	public IDimension[] getDimensions() {
		loadMetadata();
		return dimensions.values().toArray(new IDimension[0]);
	}

	@Override
	public IDimension[] getDimensions(boolean includeSystemDimensions) {
		return getDimensions();
	}

	@Override
	public ICube[] getCubes() {
		loadMetadata();
		return cubes.values().toArray(new ICube[0]);
	}

	@Override
	public ICube[] getCubes(boolean includeSystemCubes) {
		return getCubes();
	}

	@Override
	public ICube[] getCubes(IDimension dim) {
		List<ICube> result = new ArrayList<>();
		for (ICube c : getCubes()) {
			if (c.getDimensionByName(dim.getName()) != null) {
				result.add(c);
			}
		}
		return result.toArray(new ICube[0]);
	}

	/** A dimension by name: the first cube's of that name (each cube has its own: ask the cube). */
	@Override
	public XmlaDimension getDimensionByName(String dimensionName) {
		loadMetadata();
		return dimensionName == null ? null : dimensions.get(dimensionName.toLowerCase());
	}

	@Override
	public XmlaCube getCubeByName(String cubeName) {
		loadMetadata();
		return cubeName == null ? null : cubes.get(cubeName.toLowerCase());
	}

	/** A dimension by id: every cube's dimensions have ids of their own. */
	@Override
	public IDimension getDimensionById(int dimensionId) {
		loadMetadata();
		return dimensionId >= 0 && dimensionId < allDimensions.size() ? allDimensions.get(dimensionId) : null;
	}

	@Override
	public ICube getCubeById(int cubeId) {
		ICube[] all = getCubes();
		return cubeId >= 0 && cubeId < all.length ? all[cubeId] : null;
	}

	@Override
	public boolean isLoaded() {
		return cubes != null;
	}

	@Override
	public void checkUnload(long expiry) {
		if (allDimensions != null) {
			for (XmlaDimension d : allDimensions) {
				d.checkUnload(expiry);
			}
		}
	}

	@Override
	public IDimension addDimension(String dimensionName) {
		throw ReadOnly.refused("add dimension " + dimensionName);
	}

	@Override
	public IDimension addDimension(String dimensionName, DimensionType type) {
		throw ReadOnly.refused("add dimension " + dimensionName);
	}

	@Override
	public ICube addCube(String cubeName, IDimension[] dims) {
		throw ReadOnly.refused("add cube " + cubeName);
	}

	@Override
	public ICube addCube(String cubeName, IDimension[] dims, CubeType type) {
		throw ReadOnly.refused("add cube " + cubeName);
	}

	@Override
	public void removeCube(ICube cube) {
		throw ReadOnly.refused("remove cube " + cube.getName());
	}

	@Override
	public void removeDimension(IDimension dimension) {
		throw ReadOnly.refused("remove dimension " + dimension.getName());
	}

	@Override
	public void renameDimension(String oldName, String newName) {
		throw ReadOnly.refused("rename dimension " + oldName);
	}

	@Override
	public void renameCube(String oldName, String newName) {
		throw ReadOnly.refused("rename cube " + oldName);
	}

	@Override
	public void save(boolean complete) {
	}

	@Override
	public void backup(String filename) {
		throw ReadOnly.refused(JocCapability.BACKUP_RESTORE, "backup");
	}
}
