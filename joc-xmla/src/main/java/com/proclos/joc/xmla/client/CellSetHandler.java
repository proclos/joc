/*
 * JOC (Java OLAP Connectivity) -- XMLA driver and client
 * Copyright (C) 2026 proclos flexco, Wien, Austria
 *
 * Licensed under either of the MIT License (LICENSE-MIT) or the Apache License, Version 2.0 (LICENSE-APACHE), at your
 * option.
 *
 * SPDX-License-Identifier: MIT OR Apache-2.0
 */

package com.proclos.joc.xmla.client;

import java.util.List;

/**
 * Receives an Execute result while it is read, so that a large result never sits in memory as a whole. The axes come
 * first (every tuple of axis 0, then axis 1, …, then the slicer), then the cells in ordinal order. Empty cells are
 * usually not sent; their ordinals are missing.
 */
public interface CellSetHandler {

	/** The slicer axis's number in {@link #tuple}. */
	int SLICER = -1;

	/**
	 * A tuple of an axis.
	 *
	 * @param axis     0, 1, … or {@link #SLICER}
	 * @param position the tuple's position on the axis, from 0
	 * @param members  one member per hierarchy of the axis
	 */
	default void tuple(int axis, int position, List<Member> members) {
	}

	/**
	 * A cell. The ordinal counts through the axes with axis 0 fastest: for two axes, ordinal = position0 + position1 ×
	 * size of axis 0.
	 *
	 * @param value     typed by the server's {@code xsi:type}: {@code Double} for floating point and decimal numbers,
	 *                  {@code Long} for integers, {@code Boolean}, else {@code String}; null for an empty value
	 * @param formatted the server's formatted value, null if it sent none
	 */
	default void cell(long ordinal, Object value, String formatted) {
	}

	/** The number of tuples of each axis, known once the axes are read (before the first cell). */
	default void axesDone(int[] axisSizes) {
	}
}
