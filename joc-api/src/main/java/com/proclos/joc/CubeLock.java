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
 */

package com.proclos.joc;

import java.util.Arrays;

/**
 * A lock on a cube as {@link ICube#getLocks()} lists it: an area lock ({@link ICube#lockArea}) journals the writes made
 * in its area so a rollback ({@link ICube#rollbackLock}) can undo them; a whole-cube lock ({@link ICube#lockComplete})
 * has no journal and can only be committed ({@link ICube#commitLock}).
 *
 * @param id the lock's id, as {@code lockArea}/{@code lockComplete} returned it
 * @param whole a whole-cube lock
 * @param area per dimension of the cube, the elements the lock names; {@code null} for a dimension it covers whole, and
 *            {@code null} altogether for a whole-cube lock
 * @param writes the writes journaled under the lock (what a rollback undoes)
 */
public record CubeLock(int id, boolean whole, IElement[][] area, int writes) {

	@Override
	public boolean equals(Object o) {
		return o instanceof CubeLock l && id == l.id && whole == l.whole && writes == l.writes && Arrays.deepEquals(area, l.area);
	}

	@Override
	public int hashCode() {
		return 31 * (31 * id + Boolean.hashCode(whole)) + Arrays.deepHashCode(area) + writes;
	}

	@Override
	public String toString() {
		return "CubeLock[" + id + (whole ? " whole" : "") + ", " + writes + " writes]";
	}
}
