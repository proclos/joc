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

package com.proclos.joc.core;

import java.util.AbstractList;
import java.util.Arrays;
import java.util.List;
import java.util.RandomAccess;

/**
 * A cell path (one element id per cube dimension) as an immutable list over an {@code int[]}, with its hash computed once.
 * The synthetic pivot of a large widget hashes and compares millions of paths; boxed {@code ArrayList<Integer>} keys made
 * that most of its time. {@link #hashCode()} and {@link #equals(Object)} keep the {@link List} contract, so a PathKey and
 * an {@code ArrayList} with the same ids find each other in the same map. The ids are not copied: whoever passes an array
 * must not change it afterwards. Read with {@link #at(int)} where no boxing is wanted.
 */
public final class PathKey extends AbstractList<Integer> implements RandomAccess {

	private final int[] ids;
	private final int hash;

	public PathKey(int[] ids) {
		this.ids = ids;
		int h = 1;
		for (int id : ids) {
			h = 31 * h + Integer.hashCode(id); // List.hashCode()
		}
		this.hash = h;
	}

	/** The ids of {@code path} as an array to change and wrap again. */
	public static int[] toArray(List<Integer> path) {
		if (path instanceof PathKey key) {
			return key.ids.clone();
		}
		int[] result = new int[path.size()];
		for (int i = 0; i < result.length; i++) {
			result[i] = path.get(i);
		}
		return result;
	}

	/** The id at {@code index} of a path, without boxing when it is a PathKey. */
	public static int at(List<Integer> path, int index) {
		return path instanceof PathKey key ? key.ids[index] : path.get(index);
	}

	public int at(int index) {
		return ids[index];
	}

	@Override
	public Integer get(int index) {
		return ids[index];
	}

	@Override
	public int size() {
		return ids.length;
	}

	@Override
	public int hashCode() {
		return hash;
	}

	@Override
	public boolean equals(Object o) {
		if (o == this) {
			return true;
		}
		if (o instanceof PathKey other) {
			return hash == other.hash && Arrays.equals(ids, other.ids);
		}
		if (!(o instanceof List<?> list) || list.size() != ids.length) {
			return false;
		}
		for (int i = 0; i < ids.length; i++) {
			if (!(list.get(i) instanceof Integer value) || value.intValue() != ids[i]) {
				return false;
			}
		}
		return true;
	}
}
