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

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

import com.proclos.joc.JocCapability;
import com.proclos.joc.OlapException;
import com.proclos.joc.JocException;
import com.proclos.joc.palo.http.CubeHandler;
import com.proclos.joc.palo.http.DatabaseHandler;
import com.proclos.joc.palo.http.DimensionHandler;
import com.proclos.joc.palo.http.Helpers;
import com.proclos.joc.ICube;
import com.proclos.joc.ICube.CubeType;
import com.proclos.joc.IDatabase;
import com.proclos.joc.IDatabaseInfo;
import com.proclos.joc.IDimension;
import com.proclos.joc.IDimension.DimensionType;
import com.proclos.joc.IDimensionInfo;
import com.proclos.joc.core.DatabaseInfo;

public class Database implements IDatabase {

	private static final String SYSTEMDIM = "#_DIMENSION_";

	private final DatabaseHandler databasehandler;
	private final int id;
	private final DatabaseType type;
	private boolean dirty = false;

	/* variables needed for the cache */
	private String name;
	private IDatabaseInfo info;
	private Map<String, IDimension> dimensionsNameMap = new LinkedHashMap<String, IDimension>();
	private Map<Integer, IDimension> dimensionsIdMap = new HashMap<Integer, IDimension>();
	private Map<String, ICube> cubesNameMap = new LinkedHashMap<String, ICube>();
	private Map<Integer, ICube> cubesIdMap = new HashMap<Integer, ICube>();
	private boolean loaded = false;
	private ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
	private Long timestamp;
	private Instant lastModified = Instant.now();

	public Database(DatabaseHandler databasehandler, int id, String name, DatabaseType type, String dimensionsNumber, String cubesNumber, String status)
			throws OlapException, JocException {
		this.databasehandler = databasehandler;
		this.id = id;
		this.name = name;
		this.type = type;
		this.info = new DatabaseInfo(cubesNumber, dimensionsNumber, status);
	}

	/** For this database's dimensions, see Dimension.databaseLock. */
	Lock readLock() {
		return lock.readLock();
	}

	private String getKey(String name) {
		return name.toLowerCase();
	}

	private String getAttributeDimennsionName(String dimName) {
		return "#_" + dimName + "_";
	}

	private String getAttributeCubeName(String dimName) {
		return "#_" + dimName + "_";
	}

	/************************** public method from the interface *****************************/

	public String getName() {
		return name;
	}

	public DatabaseType getType() {
		return this.type;
	}

	public IDimension addDimension(String name, DimensionType type) throws OlapException, JocException {
		try {
			lock.writeLock().lock();
			IDimension dim = databasehandler.addDimension(this, name, type);
			dimensionsNameMap.put(getKey(dim.getName()), dim);
			dimensionsIdMap.put(dim.getId().intValue(), dim);
			IDimensionInfo di = dim.getDimensionInfo();
			// add newly created attribute dimension
			IDimension attributeDimension = PaloObjectFactory.getInstance().createDimension(new DimensionHandler(databasehandler.getHandler()),
					di.getAttributeDimensionId(), getAttributeDimennsionName(name), this, DimensionType.DIMENSION_ATTRIBUTE, "-1", "-1", "0", "0", "0", "-1",
					"0");
			dimensionsNameMap.put(getKey(attributeDimension.getName()), attributeDimension);
			dimensionsIdMap.put(attributeDimension.getId().intValue(), attributeDimension);
			// add newly created attribute cube
			ICube attributeCube = PaloObjectFactory.getInstance().createCube(new CubeHandler(databasehandler.getHandler()), di.getAttributeCubeId(),
					getAttributeCubeName(name), this, null);
			cubesNameMap.put(getKey(attributeCube.getName()), attributeCube);
			cubesIdMap.put(attributeCube.getId(), attributeCube);
			dimensionsNameMap.get(getKey(SYSTEMDIM)).unload(); // invalidate system Dimension holding meta info to force reload
			info = getServerDatabaseInfo();
			return dim;
		} finally {
			dirty = true;
			lock.writeLock().unlock();
		}
	}

	public IDimension addDimension(String name) throws OlapException, JocException {
		return addDimension(name, DimensionType.DIMENSION_NORMAL);
	}

	public IDimension[] getDimensions() throws OlapException, JocException {
		try {
			lock.readLock().lock();
			return dimensionsNameMap.values().toArray(new Dimension[dimensionsNameMap.size()]);
		} finally {
			lock.readLock().unlock();
		}
	}

	public IDimension[] getDimensions(boolean includeSystemDimensions) throws OlapException, JocException {
		List<IDimension> dimensions = new ArrayList<>();
		for (IDimension dim : getDimensions()) {
			if ((!includeSystemDimensions
					&& (DimensionType.DIMENSION_SYSTEM.equals(dim.getType()) || DimensionType.DIMENSION_ATTRIBUTE.equals(dim.getType())))) {
				continue;
			}
			dimensions.add(dim);
		}
		return dimensions.toArray(new IDimension[dimensions.size()]);
	}

	private IDimension checkLoaded(IDimension d) {
		return d != null ? (d.isLoaded() ? d : d.load()) : null;
	}

	public IDimension getDimensionByName(String name) throws OlapException, JocException {
		try {
			lock.readLock().lock();
			IDimension d = dimensionsNameMap.get(getKey(name));
			return checkLoaded(d);
		} finally {
			lock.readLock().unlock();
		}
	}

	public ICube addCube(String name, IDimension[] dimensions, CubeType type) throws OlapException, JocException {
		try {
			lock.writeLock().lock();
			if (dimensions.length == 0) {
				throw new JocException("Cube " + name + "cannot be created, at least one dimension should be specified.");
			}

			int[] dimensionIds = new int[dimensions.length];
			for (int i = 0; i < dimensions.length; i++) {
				IDimension d = this.dimensionsNameMap.get(dimensions[i].getName().toLowerCase());
				if (d == null) {
					throw new JocException("Cube " + name + "cannot be created, dimension " + dimensions[i].getName() + " does not exit.");
				} else {
					dimensionIds[i] = d.getId().intValue();
				}
			}
			ICube cube = databasehandler.addCube(this, name, dimensionIds, type);
			cubesNameMap.put(getKey(cube.getName()), cube);
			cubesIdMap.put(cube.getId(), cube);
			info = getServerDatabaseInfo();
			return cube;
		} finally {
			dirty = true;
			lock.writeLock().unlock();
		}
	}

	public ICube addCube(String name, IDimension[] dimensions) throws OlapException, JocException {
		return addCube(name, dimensions, CubeType.CUBE_NORMAL);
	}

	public ICube[] getCubes() throws OlapException, JocException {
		return cubesNameMap.values().toArray(new ICube[cubesNameMap.size()]);
	}

	@Override
	public ICube[] getCubes(boolean includeSystemCubes) throws OlapException, JocException {
		List<ICube> cubes = new ArrayList<>();
		for (ICube c : getCubes()) {
			if (includeSystemCubes || ICube.CubeType.CUBE_NORMAL.equals(c.getType())) {
				cubes.add(c);
			}
		}
		return cubes.toArray(new ICube[cubes.size()]);
	}

	public ICube[] getCubes(IDimension dim) throws OlapException, JocException {
		try {
			lock.readLock().lock();
			ArrayList<ICube> cubesResult = new ArrayList<ICube>();
			for (ICube cube : cubesNameMap.values()) {
				if (cube.getDimensionByName(dim.getName()) != null) {
					cubesResult.add(cube);
				}
			}
			return cubesResult.toArray(new ICube[cubesResult.size()]);
		} finally {
			lock.readLock().unlock();
		}
	}

	public ICube getCubeByName(String name) throws OlapException, JocException {
		try {
			lock.readLock().lock();
			ICube c = cubesNameMap.get(getKey(name));
			if (c != null) {
				Arrays.asList(c.getDimensions()).stream().forEach(d -> this.getDimensionById(d.getId().intValue())); // make sure cube dimensions are initialized
			}
			return c;
		} finally {
			lock.readLock().unlock();
		}
	}

	public void removeCube(ICube c) throws OlapException, JocException {
		try {
			lock.writeLock().lock();
			databasehandler.removeCube(id, c);
			info = getServerDatabaseInfo();
			cubesIdMap.remove(c.getId());
			cubesNameMap.remove(getKey(c.getName()));
		} finally {
			dirty = true;
			lock.writeLock().unlock();
		}
	}

	public void removeDimension(IDimension d) throws OlapException, JocException {
		try {
			lock.writeLock().lock();
			d.unload();
			databasehandler.removeDimension(id, d);
			info = getServerDatabaseInfo();
			dimensionsIdMap.remove(d.getId().intValue());
			dimensionsNameMap.remove(getKey(d.getName()));
			// remove attribute dimension
			IDimension aDim = dimensionsIdMap.get(d.getDimensionInfo().getAttributeDimensionId());
			if (aDim != null) {
				dimensionsIdMap.remove(aDim.getId().intValue());
				dimensionsNameMap.remove(getKey(aDim.getName()));
			}
			ICube aCube = cubesIdMap.get(d.getDimensionInfo().getAttributeCubeId());
			if (aCube != null) {
				cubesIdMap.remove(aCube.getId());
				cubesNameMap.remove(getKey(aCube.getName()));
			}
			dimensionsNameMap.get(getKey(SYSTEMDIM)).unload(); // invalidate system Dimension holding meta info to force reload
		} finally {
			dirty = true;
			lock.writeLock().unlock();
		}
	}

	public void save() throws OlapException, JocException {
		save(false);
	}

	@Override
	public void save(boolean complete) throws OlapException, JocException {
		try {
			lock.writeLock().lock();
			databasehandler.save(id, complete);
			if (complete) {
				setDirty(false);
			}
		} finally {
			lock.writeLock().unlock();
		}
	}

	@Override
	public Set<JocCapability> capabilities() {
		return PaloDriver.CAPABILITIES;
	}

	@Override
	public int getId() {
		return id;
	}

	public void rename(String name) throws OlapException, JocException {
		try {
			lock.writeLock().lock();
			databasehandler.rename(id, Helpers.urlEncode(name));
			this.name = name;
		} finally {
			dirty = true;
			lock.writeLock().unlock();
		}
	}

	/**
	 * @throws OlapException
	 * @throws JocException
	 * @throws NumberFormatException
	 *************************************************************************/
	public IDatabase load() {
		try {
			lock.writeLock().lock();
			if (!loaded) {
				Map<String, IDimension> dimensionsNameMapNew = null;
				Map<Integer, IDimension> dimensionsIdMapNew = null;
				Map<String, ICube> cubesNameMapNew = null;
				HashMap<Integer, ICube> cubesIdMapNew = null;
				dimensionsNameMapNew = databasehandler.getDimensions(this);
				dimensionsIdMapNew = new HashMap<Integer, IDimension>();
				for (IDimension d : dimensionsNameMapNew.values()) {
					dimensionsIdMapNew.put(d.getId().intValue(), d);
				}
				cubesNameMapNew = databasehandler.getCubes(this);
				cubesIdMapNew = new HashMap<Integer, ICube>();
				for (ICube c : cubesNameMapNew.values()) {
					cubesIdMapNew.put(c.getId(), c);
				}
				this.dimensionsNameMap = dimensionsNameMapNew;
				this.dimensionsIdMap = dimensionsIdMapNew;
				this.cubesNameMap = cubesNameMapNew;
				this.cubesIdMap = cubesIdMapNew;
				loaded = true;
			}
			return this;
		} finally {
			timestamp = System.currentTimeMillis();
			lock.writeLock().unlock();
		}
	}

	public void unload() {
		try {
			lock.writeLock().lock();
			if (loaded) {
				this.dimensionsIdMap.values().stream().forEach(d -> d.unload()); // unload dimensions
				this.dimensionsNameMap.clear();
				this.dimensionsIdMap.clear();
				this.cubesNameMap.clear();
				this.cubesIdMap.clear();
				loaded = false;
				timestamp = null;
			}
		} finally {
			lock.writeLock().unlock();
		}
	}

	private DatabaseInfo getServerDatabaseInfo() throws OlapException, JocException {
		return databasehandler.getDatabaseInfo(id);
	}

	public IDatabaseInfo getDatabaseInfo() {
		return info;
	}

	public IDimension getDimensionById(int id) throws OlapException, JocException {
		try {
			lock.readLock().lock();
			IDimension d = dimensionsIdMap.get(id);
			return checkLoaded(d);
		} finally {
			lock.readLock().unlock();
		}
	}

	public ICube getCubeById(int id) throws OlapException, JocException {
		try {
			lock.readLock().lock();
			return cubesIdMap.get(id);
		} finally {
			lock.readLock().unlock();
		}
	}

	@Override
	public void backup(String filename) {
		save(isDirty());
		databasehandler.backup(id, filename);
	}

	@Override
	public void renameDimension(String oldName, String newName) throws OlapException, JocException {
		try {
			lock.writeLock().lock();
			IDimension d = getDimensionByName(oldName);
			d.rename(newName);
			dimensionsNameMap.remove(getKey(oldName));
			dimensionsNameMap.put(getKey(newName), d);
		} finally {
			dirty = true;
			lock.writeLock().unlock();
		}
	}

	@Override
	public void renameCube(String oldName, String newName) throws OlapException, JocException {
		try {
			lock.writeLock().lock();
			ICube c = getCubeByName(oldName);
			c.rename(newName);
			// reload cubes since there seems some bug in olap server that ids stay not constant over rename
			cubesNameMap = databasehandler.getCubes(this);
			cubesIdMap.clear();
			for (ICube cube : cubesNameMap.values()) {
				cubesIdMap.put(cube.getId(), cube);
			}
		} finally {
			dirty = true;
			lock.writeLock().unlock();
		}

	}

	public boolean isDirty() {
		return dirty;
	}

	public void setDirty(boolean dirty) {
		if (dirty) {
			lastModified = Instant.now();
			// reset dimension timeput also
		}
		this.dirty = dirty;
	}

	public boolean isLoaded() {
		if (loaded) {
			timestamp = System.currentTimeMillis();
		}
		return loaded;
	}

	public Instant getLastModified() {
		return lastModified;
	}

	public void checkUnload(long expiry) {
		if (loaded && (System.currentTimeMillis() - expiry * 1000 * 60 > timestamp)) {
			unload();
		}
	}

}
