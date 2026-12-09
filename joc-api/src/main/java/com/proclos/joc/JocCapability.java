/*
 * JOC (Java OLAP Connectivity)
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

/**
 * An optional part of the API: what a backend may or may not offer. Asked at three levels, each at most what the one
 * above allows:
 * <ul>
 * <li>{@link JocDriver#capabilities()}: what the driver can offer at most, known before a connection exists (for
 * example to refuse a load component on a read-only driver while the project is checked);</li>
 * <li>{@link IConnection#capabilities()}: what this connection offers (a server's version or configuration may offer
 * less than the driver can);</li>
 * <li>{@link IDatabase#supports}, {@link ICube#supports}: the connection's, without the writes while the database is
 * {@link IDatabase#isReadOnly() read-only}.</li>
 * </ul>
 * A caller asks before it uses a feature and takes its own way where the answer is no (colibri's Java pivot instead of
 * {@link #VIRTUAL_ELEMENTS}, no rule handling without {@link #RULES}). A driver throws {@link JocUnsupportedException}
 * from the methods of a capability it lacks; reads that only list (a cube's rules) answer empty instead.
 */
public enum JocCapability {
	/** The engine runs inside this process: no server to reach, backup and restore file names are local paths. */
	EMBEDDED(false),
	/** Engine statistics for monitoring ({@link IConnection#getEngineStatistics()}). */
	ENGINE_STATISTICS(false),
	/**
	 * Writes of data and structure: cells, elements, attributes, consolidations, dimensions, cubes, databases. Without it
	 * the connection only reads.
	 */
	WRITE(true),
	/** Cube rules ({@link ICube#addRule}, {@link ICube#getRules} and the rest): a rule engine in the backend. */
	RULES(false),
	/**
	 * Virtual elements in a cell read ({@link ICellExportContext#getVirtualElements()}): elements that exist only for the
	 * read, summed by the engine like consolidations.
	 */
	VIRTUAL_ELEMENTS(false),
	/** Planning writes: {@link ICube#writePlanCell}, {@link ICube#copySlice}, {@link ICube#rollbackLock}. */
	PLANNING(true),
	/** {@link IDatabase#backup} and {@link IConnection#restoreDatabase}. */
	BACKUP_RESTORE(false),
	/**
	 * The file names of {@link IDatabase#backup} and {@link IConnection#restoreDatabase} are paths on this machine: the
	 * driver writes and reads the file itself (an embedded engine, or one that transfers the file). Without it they are
	 * paths on the server's machine (a Palo server writes its backup itself).
	 */
	LOCAL_FILES(false),
	/** {@link IConnection#getUserInfo}: the server's users, groups and rights. */
	USER_INFO(false),
	/** Elements added with ids chosen by the caller ({@code IDimension.addElements(names, types, ids)}). */
	EXPLICIT_ELEMENT_IDS(true),
	/** Databases can be set read-only and back ({@link IDatabase#setReadOnly}). */
	READ_ONLY_DATABASES(false);

	private final boolean write;

	JocCapability(boolean write) {
		this.write = write;
	}

	/** Whether the capability changes data, so that a {@link IDatabase#isReadOnly() read-only} database lacks it. */
	public boolean isWrite() {
		return write;
	}
}
