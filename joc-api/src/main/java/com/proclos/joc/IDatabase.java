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

import java.time.Instant;
import java.util.Set;

import com.proclos.joc.ICube.CubeType;
import com.proclos.joc.IDimension.DimensionType;

/**
 * represent a database in olap server
 * 
 * @author khaddadin
 *
 */
public interface IDatabase {

	/**
	 * database types in olap server
	 * 
	 * @author khaddadin
	 *
	 */
	public static enum DatabaseType {
		/**
		 * normal
		 */
		DATABASE_NORMAL,
		/**
		 * system e.g. System database
		 */
		DATABASE_SYSTEM,
		/**
		 * (ordinal value 2 is not used)
		 */
		NOTUSED,
		/**
		 * userinfo e.g. config,fgrp1
		 */
		DATABASE_USERINFO
	}

	/**
	 * Get the id of the database
	 * 
	 * @return the id
	 */
	public int getId();

	/**
	 * Get the name of the database
	 * 
	 * @return the name of the database
	 */
	public String getName();

	/**
	 * database info {@link IDatabaseInfo}
	 * 
	 * @return database info
	 */
	public IDatabaseInfo getDatabaseInfo();

	/**
	 * Get the type of the database {@link DatabaseType}
	 * 
	 * @return type of the database
	 */
	public DatabaseType getType();

	/**
	 * Get the list of the dimensions in the database including all types of dimensions
	 * 
	 * @return list of the dimensions
	 * @throws OlapException  exception from OLAP server
	 * @throws JocException exception from the library itself
	 */
	public IDimension[] getDimensions() throws OlapException, JocException;

	public IDimension[] getDimensions(boolean includeSystemDimensions) throws OlapException, JocException;

	/**
	 * Get the list of the cubes in the database including all types of cubes: normal,attribute,system, userinfo and gpu.
	 * 
	 * @return list of the cubes
	 * @throws OlapException  exception from OLAP server
	 * @throws JocException exception from the library itself
	 */
	public ICube[] getCubes() throws OlapException, JocException;

	public ICube[] getCubes(boolean includeSystemCubes) throws OlapException, JocException;

	/**
	 * Get the list of the cubes which include the given dimension.
	 * 
	 * @param dim dimension
	 * @return list of the cubes
	 * @throws OlapException  exception from OLAP server
	 * @throws JocException exception from the library itself
	 */
	public ICube[] getCubes(IDimension dim) throws OlapException, JocException;

	/**
	 * Create a new dimension with type normal
	 * 
	 * @param name name of the new dimension
	 * @return the newly created dimension
	 * @throws OlapException  exception from OLAP server
	 * @throws JocException exception from the library itself
	 */
	public IDimension addDimension(String name) throws OlapException, JocException;

	/**
	 * Create a new dimension
	 * 
	 * @param name name of the new dimension
	 * @param type type of the dimension (normal, user info)
	 * @return the newly created dimension
	 * @throws OlapException  exception from OLAP server
	 * @throws JocException exception from the library itself
	 */
	public IDimension addDimension(String name, DimensionType type) throws OlapException, JocException;

	/**
	 * Create a new cube with type normal
	 * 
	 * @param name       name of the new cube
	 * @param dimensions list of dimensions
	 * @return the newly created cube
	 * @throws OlapException  exception from OLAP server
	 * @throws JocException exception from the library itself
	 */
	public ICube addCube(String name, IDimension[] dimensions) throws OlapException, JocException;

	/**
	 * Create a new cube with type normal
	 * 
	 * @param name       name of the new cube
	 * @param dimensions list of dimensions
	 * @param type       type of the cube (normal, user info)
	 * @return the newly created cube
	 * @throws OlapException  exception from OLAP server
	 * @throws JocException exception from the library itself
	 */
	public ICube addCube(String name, IDimension[] dimensions, CubeType type) throws OlapException, JocException;

	/**
	 * Get a certain dimension by it is name, return null if does not exist.
	 * 
	 * @param name name of the needed dimension
	 * @return dimension
	 * @throws OlapException  exception from OLAP server
	 * @throws JocException exception from the library itself
	 */
	public IDimension getDimensionByName(String name) throws OlapException, JocException;

	/**
	 * Get a certain cube by it is name, return null if does not exist.
	 * 
	 * @param name name of the needed cube
	 * @return cube
	 * @throws OlapException  exception from OLAP server
	 * @throws JocException exception from the library itself
	 */
	public ICube getCubeByName(String name) throws OlapException, JocException;

	/**
	 * remove a certain cube, the cube will be moved depending on its id.
	 * 
	 * @param cube cube to be removed
	 * @throws OlapException  exception from OLAP server
	 * @throws JocException exception from the library itself
	 */
	public void removeCube(ICube cube) throws OlapException, JocException;

	/**
	 * remove a certain dimension, the dimension will be moved depending on its id.
	 * 
	 * @param dimension dimension to be removed
	 * @throws OlapException  exception from OLAP server
	 * @throws JocException exception from the library itself
	 */
	public void removeDimension(IDimension dimension) throws OlapException, JocException;

	public void renameDimension(String oldName, String newName) throws OlapException, JocException;

	public void renameCube(String oldName, String newName) throws OlapException, JocException;

	/**
	 * save the database to disk.
	 * 
	 * @param complete when true also all cubes data will be saved, otherwise false.
	 * @throws OlapException  exception from OLAP server
	 * @throws JocException exception from the library itself
	 */
	public void save(boolean complete) throws OlapException, JocException;

	/**
	 * rename a database.
	 * 
	 * @param newname new database name
	 * @throws OlapException  exception from OLAP server
	 * @throws JocException exception from the library itself
	 */
	public default void rename(String newname) throws OlapException, JocException {
	};

	public void backup(String filename);

	public IDimension getDimensionById(int id) throws OlapException, JocException;

	public ICube getCubeById(int id) throws OlapException, JocException;

	public default IDatabase load() {
		return null;
	}

	public default void unload() {
	}

	public default boolean isDirty() {
		return false;
	}

	public default void setDirty(boolean dirty) {
	}

	/**
	 * Whether the database was written since its last backup, which isn't the same as {@link #isDirty}: a save, which ends
	 * every ETL run, doesn't make it into a backup. Lost at a restart, like the writes it counts.
	 */
	public default boolean isChangedSinceBackup() {
		return isDirty();
	}

	/** The count of writes so far, taken before a backup for {@link #setBackedUp}. */
	public default long writes() {
		return 0;
	}

	/**
	 * A regular backup has reached its target and covers the writes up to {@code writes}. Not every export is one: a copy for
	 * another installation or a download by an administrator doesn't replace it, so {@code IDatabase.backup} doesn't count.
	 */
	public default void setBackedUp(long writes) {
	}

	/**
	 * Whether this database currently rejects write access. Defaults to false
	 * (writable); the legacy Palo connector never overrides {@link #setReadOnly},
	 * so it stays false there regardless of what a caller sets.
	 *
	 * @return true if the database is read-only
	 */
	public default boolean isReadOnly() {
		return false;
	}

	/**
	 * Marks this database as read-only or writable again. A no-op on backends
	 * without {@link JocCapability#READ_ONLY_DATABASES} (e.g. the Palo connector) --
	 * {@link #isReadOnly()} then always stays false regardless of what is set
	 * here.
	 *
	 * @param readOnly true to reject write access from now on
	 */
	public default void setReadOnly(boolean readOnly) {
	}

	/**
	 * Guard every write method should call first: throws if this database is
	 * currently {@link #isReadOnly()}.
	 *
	 * @throws JocException if the database is read-only
	 */
	public default void checkWritable() throws JocException {
		if (isReadOnly()) {
			throw new JocException("Database \"" + getName() + "\" is read-only.");
		}
	}

	/**
	 * What the connection this database belongs to offers ({@link IConnection#capabilities()}). Empty by default: a driver
	 * that doesn't say is asked for nothing optional.
	 */
	public default Set<JocCapability> capabilities() {
		return Set.of();
	}

	/**
	 * Whether this database offers the capability: its connection's {@link #capabilities()}, without the
	 * {@link JocCapability#isWrite() writes} while the database is {@link #isReadOnly() read-only}.
	 */
	public default boolean supports(JocCapability capability) {
		return capabilities().contains(capability) && !(capability.isWrite() && isReadOnly());
	}

	public default boolean isLoaded() {
		return true;
	}

	public default void checkUnload(long expiry) {
	}

	public default Instant getLastModified() {
		return Instant.now();
	}

}
