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

import java.math.BigInteger;
import java.time.Instant;
import java.util.List;


/**
 * represent a cube in database
 * 
 * @author khaddadin
 *
 */
public interface ICube {

	/**
	 * olap cell export type
	 * 
	 * @author khaddadin
	 *
	 */
	public static enum CellsExportType {
		/**
		 * only numeric cells
		 */
		ONLY_NUMERIC,
		/**
		 * only string cells
		 */
		ONLY_STRING,
		/**
		 * all cells
		 */
		BOTH
	}

	/**
	 * olap cube type
	 * 
	 * @author khaddadin
	 *
	 */
	public static enum CubeType {
		/**
		 * normal
		 */
		CUBE_NORMAL,
		/**
		 * system
		 */
		CUBE_SYSTEM,
		/**
		 * attribute
		 */
		CUBE_ATTRIBUTE,
		/**
		 * userinfo
		 */
		CUBE_USERINFO,
		/**
		 * gpu
		 */
		CUBE_GPU
	}

	/**
	 * olap cube splash mode
	 * 
	 * @author khaddadin
	 *
	 */
	public static enum SplashMode {
		/**
		 * no splashing is allowed
		 */
		SPLASH_NOSPLASHING,
		/**
		 * default splash mode
		 */
		SPLASH_DEFAULT,
		/**
		 * add splash
		 */
		SPLASH_ADD,
		/**
		 * set splash
		 */
		SPLASH_SET
	}

	/**
	 * Get the name of the cube.
	 * 
	 * @return name of the cube
	 */
	public String getName();

	/**
	 * Get the ID of the Cube
	 * 
	 * @return Cube ID
	 */
	public int getId();

	/**
	 * Get the cube type {@link CubeType}
	 * 
	 * @return cube type
	 * @throws OlapException exception from OLAP server
	 */
	public CubeType getType() throws OlapException;

	/**
	 * Get the number of cells, filled and empty ones.
	 * 
	 * @return overall number of possible cells in the cube
	 * @throws OlapException exception from OLAP server
	 */
	public BigInteger getNumberOfCells() throws OlapException;

	/**
	 * Get the number of filled cells in the cube.
	 * 
	 * @return number of filled cells.
	 * @throws OlapException exception from OLAP server
	 */
	public BigInteger getNumberOfFilledCells() throws OlapException;

	/**
	 * How a planning write onto a consolidated cell is spread onto its base cells (OLAP planning). On a base cell: set,
	 * except {@code ADD_EACH} (adds) and {@code PERCENT} (changes by a percentage). The order is the engine's wire number.
	 */
	public static enum PlanWriteMode {
		/** Stored base cells scaled to the target; an empty area filled evenly by weight (Palo's default). */
		PROPORTIONAL,
		/** Every base cell set to the value (Palo "!"). */
		SET_EACH,
		/** The value added to every base cell (Palo "!!"). */
		ADD_EACH,
		/** Every base cell target / sum of weights, so the total is the target. */
		EQUAL,
		/** Every stored base cell changed by the value in percent. */
		PERCENT
	}

	/**
	 * A planning write of one numeric cell, spread onto the base cells by {@code mode} when it is consolidated. Bounded by
	 * the engine's splash limit. Needs {@link JocCapability#PLANNING}.
	 */
	public default void writePlanCell(IElement[] path, double value, PlanWriteMode mode) throws OlapException, JocException {
		throw new JocUnsupportedException(JocCapability.PLANNING, "Planning writes are not supported by this OLAP connection");
	}

	/**
	 * Copies the cells of one base element of {@code dimension} onto another's, numeric values times {@code factor}; the
	 * target's cells are replaced. The cells written. Needs {@link JocCapability#PLANNING}.
	 */
	public default long copySlice(IDimension dimension, IElement from, IElement to, double factor) throws OlapException, JocException {
		throw new JocUnsupportedException(JocCapability.PLANNING, "Copying a slice is not supported by this OLAP connection");
	}

	/**
	 * The cube's locks, area and whole-cube ones. An engine that keeps locks with the cube's data lists locks taken before
	 * it was last started too, whose takers are gone. Needs {@link JocCapability#PLANNING}.
	 */
	public default List<CubeLock> getLocks() throws OlapException {
		throw new JocUnsupportedException(JocCapability.PLANNING, "Listing locks is not supported by this OLAP connection");
	}

	/** Undoes every write made under an area lock ({@link #lockArea}) and removes the lock. Needs {@link JocCapability#PLANNING}. */
	public default void rollbackLock(int lockId) throws OlapException {
		throw new JocUnsupportedException(JocCapability.PLANNING, "Rolling back a lock is not supported by this OLAP connection");
	}

	/**
	 * When the cube's cells last changed (a write, a clear, a rollback): the state of
	 * its data. Default is {@code null}, "unknown" -- legacy Palo has no such value.
	 * The fluxolap backend also answers {@code null} for a cube that was never written
	 * or was last written before the engine recorded the time.
	 *
	 * @return the time of the last change, or {@code null} if unknown
	 * @throws OlapException exception from OLAP server
	 */
	public default Instant getLastModified() throws OlapException {
		return null;
	}

	/**
	 * Hint that a caller is about to bulk-load approximately {@code count} cells
	 * into this cube (e.g. a whole-cube migration whose true final size is
	 * already known from the source), so an implementation that benefits from
	 * reserving storage capacity up front may do so. Default is a no-op --
	 * legacy Palo has no equivalent concept, and every backend must remain
	 * correct if this is never called at all; it is purely a memory/performance
	 * optimization, never a correctness requirement.
	 *
	 * @param count approximate number of cells about to be written
	 */
	public default void reserveCells(long count) {
	}

	/**
	 * Hint that a caller has finished a meaningful write (or batch of writes) to this
	 * cube and now is a good moment to compact/optimize its storage, if the backend
	 * benefits from doing so. Default is a no-op -- legacy Palo has no equivalent
	 * concept, and every backend must remain correct if this is never called at all;
	 * it is purely a memory/performance optimization, never a correctness requirement.
	 * Deliberately never called automatically after an ordinary write (batch or
	 * otherwise): a backend whose compaction cost scales with total cube size, not
	 * batch size, would regress badly if every write triggered one. Callers that know
	 * a real bulk load (or a save/finalize point) just completed should call this
	 * explicitly.
	 */
	public default void compact() {
	}

	/**
	 * Get the list of dimensions in this cube.
	 * 
	 * @return list of dimensions
	 * @throws OlapException  exception from OLAP server
	 * @throws JocException exception from the library itself
	 */
	public IDimension[] getDimensions() throws OlapException, JocException;

	/**
	 * Get a specific dimension in this cube
	 * 
	 * @param name name of the dimension
	 * @return dimension
	 * @throws OlapException  exception from OLAP server
	 * @throws JocException exception from the library itself
	 */
	public IDimension getDimensionByName(String name) throws JocException, OlapException;

	public IDimension getDimensionById(Integer id) throws JocException, OlapException;

	/**
	 * Get an exporter to use later to export cells from an olap cube
	 * 
	 * @param area    Area contained from the cartesian product of the elements mentioned in each dimension. The dimensions in the array has the same order as in the cube. So,
	 *                Element[0] refers to elements in the first dimension of the cube. If no elements are given for a certain dimension, then all elements will be used.
	 * @param context of the export {@link ICellExportContext}
	 * @return exporter to get the cells in blocks and only when needed {@link ICellsExporter}.
	 * @throws OlapException  exception from OLAP server
	 * @throws JocException exception from the library itself
	 */
	public ICellsExporter getCellsExporter(IElement[][] area, ICellExportContext context) throws OlapException, JocException;

	/**
	 * Write cells back in palo server.
	 * 
	 * @param paths       each path specify cell coordinates.
	 * @param values      each value is a cell value
	 * @param context     load context {@link ICellLoadContext}
	 * @param lockedPaths paths where Splashing will not change them and their sources areas if they are consolidated.
	 * @throws OlapException  exception from OLAP server
	 * @throws JocException exception from the library itself; a {@link StaleElementException} where the driver can tell
	 *                      that a path names an element its dimension no longer has, and which
	 */
	public void loadCells(IElement[][] paths, Object[] values, ICellLoadContext context, IElement[][] lockedPaths) throws OlapException, JocException;

	/**
	 * get the value of a single cell typically using cell/value
	 * 
	 * @param path path to certain cell
	 * @return cube cell with its value {@link ICell}
	 * @throws OlapException  exception from OLAP server
	 * @throws JocException exception from the library itself
	 */
	public ICell getCell(IElement[] path) throws OlapException, JocException;

	/**
	 * empty cells in an area within a cube
	 * 
	 * @param area Area contained from the cartesian product of the elements mentioned in each dimension. The dimensions in the array has the same order as in the cube. So, Element[0]
	 *             refers to elements in the first dimension of the cube. If no elements are given for a certain dimension, then all elements will be used.
	 * @throws OlapException exception from OLAP server
	 */

	public void clearCells(IElement[][] area) throws OlapException;

	/**
	 * add a rule to cube.
	 * 
	 * @param definition         definition of the rule
	 * @param activate           true when rule should be active, false otherwise.
	 * @param externalIdentifier optional external ID
	 * @param comment            optional comment
	 * @throws OlapException exception from OLAP server
	 */
	public void addRule(String definition, boolean activate, String externalIdentifier, String comment) throws OlapException;

	/**
	 * remove all rules.
	 * 
	 * @throws OlapException exception from OLAP server
	 */
	public void removeRules() throws OlapException;

	/**
	 * remove a set of rules, the rules will be removed depending on their identifiers.
	 * 
	 * @param rules rules to be removed
	 * @throws OlapException exception from OLAP server
	 */
	public void removeRules(IRule[] rules) throws OlapException;

	/**
	 * activate a set of rules, the rules will be changed depending on their identifiers.
	 * 
	 * @param rules rules to be activated
	 * @throws OlapException exception from OLAP server
	 */
	public void activateRules(IRule[] rules) throws OlapException;

	/**
	 * deactivate a set of rules, the rules will be changed depending on their identifiers.
	 * 
	 * @param rules rules to be deactivated
	 * @throws OlapException exception from OLAP server
	 */
	public void deactivateRules(IRule[] rules) throws OlapException;

	/**
	 * update an existing rule
	 * 
	 * @param id                 id of the rule.
	 * @param definition         definition of the rule
	 * @param activate           true, if the rule is active, false otherwise.
	 * @param externalIdentifier optional external ID
	 * @param comment            optional comment
	 * @throws OlapException exception from OLAP server
	 */
	public void updateRule(int id, String definition, boolean activate, String externalIdentifier, String comment) throws OlapException;

	/**
	 * get the list of the rules for this cube
	 * 
	 * @return rules {@link IRule}
	 * @throws OlapException exception from OLAP server
	 */
	public IRule[] getRules() throws OlapException;

	/**
	 * parse a definition of the rule
	 * 
	 * @param definition rule definition
	 * @return XML representation of the enterprise rule.
	 * @throws OlapException  exception from OLAP server
	 * @throws JocException exception from the library itself
	 */
	public String parseRule(String definition) throws OlapException, JocException;

	/**
	 * save the cube to the csv files
	 * 
	 * @throws OlapException exception from OLAP server
	 */
	public void save() throws OlapException;

	/**
	 * clears completely the data in the cube
	 * 
	 * @throws OlapException exception from OLAP server
	 */
	public void clear() throws OlapException;

	/**
	 * lock the data in the cube, no reading is possible.
	 * 
	 * @return id of the locked cube area, needed to do the commit later
	 * @throws OlapException exception from OLAP server
	 */
	public int lockComplete() throws OlapException;

	/**
	 * lock only an area in the cube, reading is still possible.
	 * 
	 * @param area cube area
	 * @return id of the locked area, needed to do the commit later
	 * @throws OlapException exception from OLAP server
	 */
	public int lockArea(IElement[][] area) throws OlapException;

	/**
	 * commit/free a lock in the cube
	 * 
	 * @param lockId id of the locked area in the cube
	 * @throws OlapException exception from OLAP server
	 */
	public void commitLock(int lockId) throws OlapException;

	/**
	 * rename a cube
	 * 
	 * @param newname new cube name
	 * @throws OlapException exception from OLAP server
	 */
	public void rename(String newname) throws OlapException;

	/**
	 * get current Palo_CB Token
	 * 
	 * @return Palo_CB token
	 * @throws OlapException exception from OLAP server
	 */
	public long getCBToken() throws OlapException;

	/**
	 * get current Palo_CC Token
	 * 
	 * @return Palo_CC token
	 * @throws OlapException exception from OLAP server
	 */
	public long getCCToken() throws OlapException;

	/**
	 * get the elements object that points to a cell path within the cube
	 * 
	 * @param names the element names
	 * @return element objects
	 */
	public IElement[] getCellPath(String[] names);

	/**
	 * get a cell load context which is needed when writing cell values
	 * 
	 * @param mode           {@link ICellLoadContext#getSplashMode()}
	 * @param blockSize      {@link ICellLoadContext#getBlockSize()}
	 * @param add            {@link ICellLoadContext#isAdd()}
	 * @param eventProcessor {@link ICellLoadContext#isEventProcessor()}
	 * @return cellLoadContext
	 */
	public ICellLoadContext getCellLoadContext(SplashMode mode, int blockSize, boolean add, boolean eventProcessor);

	public ICubeInfo getCubeInfo();

	/**
	 * Whether this cube offers the capability: its database's answer ({@link IDatabase#supports}). For
	 * {@link JocCapability#VIRTUAL_ELEMENTS}: whether {@link #getCellsExporter} reads
	 * {@link ICellExportContext#getVirtualElements()}; without it the context's virtual elements are ignored.
	 */
	public default boolean supports(JocCapability capability) {
		return getDatabase().supports(capability);
	}

	public IDatabase getDatabase();

}
