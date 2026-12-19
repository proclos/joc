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
import java.util.List;
import java.util.LinkedHashSet;
import java.util.NoSuchElementException;
import java.util.Set;

import com.proclos.joc.core.Cell;
import com.proclos.joc.ICell;
import com.proclos.joc.ICell.CellType;
import com.proclos.joc.ICellExportContext;
import com.proclos.joc.ICellsExporter;
import com.proclos.joc.IDimension;
import com.proclos.joc.IElement;
import com.proclos.joc.JocException;
import com.proclos.joc.core.PathKey;
import com.proclos.joc.core.TreeElement;
import com.proclos.joc.xmla.client.CellSetHandler;
import com.proclos.joc.xmla.client.Member;
import com.proclos.joc.xmla.client.XmlaException;

/**
 * A cell read of an XMLA cube: the area's sets cross-joined on one axis, so a cell's ordinal is its tuple's position.
 * An area entry that is null means all elements of the dimension. With {@code onlyBases} only base elements are read; a
 * consolidated element of the area then stands for its base elements.
 *
 * <p><b>Slices</b>: when the area holds more than the connection's {@code max-cells} cells, the largest dimension's set
 * is split (repeatedly, also other dimensions') until a slice is small enough; the slices are queried one after the
 * other as the cells are read, so only one slice's cells are in memory.
 */
final class XmlaCellsExporter implements ICellsExporter {

	private final XmlaCube cube;
	private final XmlaDimension[] dimensions;
	private final ICellExportContext context;
	private final List<List<TreeElement>> sets = new ArrayList<>();
	private final boolean[] complete;
	private final int[] chunkSize;
	private final int[] chunk;
	private boolean finished;

	private TreeElement[][] tuples;
	private Object[] values;
	private boolean[] present;
	private int position;
	private int count;
	private int queries;

	XmlaCellsExporter(XmlaCube cube, IElement[][] area, ICellExportContext context, long maxCells) {
		this.cube = cube;
		this.dimensions = cube.dimensions();
		this.context = context;
		int n = dimensions.length;
		complete = new boolean[n];
		chunkSize = new int[n];
		chunk = new int[n];
		for (int i = 0; i < n; i++) {
			XmlaDimension d = dimensions[i];
			IElement[] requested = area != null && i < area.length ? area[i] : null;
			List<TreeElement> set = new ArrayList<>();
			if (requested == null) {
				for (TreeElement e : d.getElementsSet()) {
					if (!context.isOnlyBases() || e.getChildCount() == 0) {
						set.add(e);
					}
				}
				complete[i] = !context.isOnlyBases();
			} else {
				Set<TreeElement> bases = new LinkedHashSet<>();
				for (IElement r : requested) {
					TreeElement e = r == null ? null : d.member(r.getName());
					if (e == null) {
						throw new JocException("Element " + (r == null ? null : r.getName()) + " not found in dimension " + d.getName() + ".");
					}
					if (!context.isOnlyBases()) {
						set.add(e);
					} else { // a consolidated element stands for its base elements, each once
						for (TreeElement b : d.getDescendants(e, true)) {
							if (b.getChildCount() == 0) {
								bases.add(b);
							}
						}
					}
				}
				set.addAll(bases);
			}
			if (set.isEmpty()) {
				finished = true;
			}
			sets.add(set);
			chunkSize[i] = Math.max(1, set.size());
		}
		// split the largest chunks until a slice is small enough
		while (!finished && product(chunkSize) > Math.max(1, maxCells)) {
			int largest = 0;
			for (int i = 1; i < n; i++) {
				if (chunkSize[i] > chunkSize[largest]) {
					largest = i;
				}
			}
			if (chunkSize[largest] <= 1) {
				break;
			}
			chunkSize[largest] = (chunkSize[largest] + 1) / 2;
		}
	}

	/** The number of cells, at most {@link Long#MAX_VALUE}. */
	private static long product(int[] sizes) {
		long p = 1;
		for (int s : sizes) {
			p = p > Long.MAX_VALUE / s ? Long.MAX_VALUE : p * s;
		}
		return p;
	}

	/** The number of MDX queries run so far: for tests. */
	int queries() {
		return queries;
	}

	@Override
	public IDimension[] getDimensions() {
		return dimensions;
	}

	@Override
	public boolean hasNext() {
		while (true) {
			if (tuples != null) {
				while (position < count) {
					if (present[position] || !context.isSkipEmpty()) {
						return true;
					}
					position++;
				}
				tuples = null;
				if (!advance()) {
					finished = true;
				}
			}
			if (finished) {
				return false;
			}
			runSlice();
		}
	}

	@Override
	public ICell next() {
		if (!hasNext()) {
			throw new NoSuchElementException();
		}
		TreeElement[] tuple = tuples[position];
		Object value = values[position];
		position++;
		int[] ids = new int[tuple.length];
		String[] names = new String[tuple.length];
		for (int i = 0; i < tuple.length; i++) {
			ids[i] = tuple[i].getId().intValue();
			names[i] = tuple[i].getName();
		}
		CellType type = value instanceof String ? CellType.CELL_STRING : CellType.CELL_NUMERIC;
		return new Cell(new PathKey(ids), value, type, dimensions, names);
	}

	/** Moves {@link #chunk} to the next slice; false after the last one. */
	private boolean advance() {
		for (int i = chunk.length - 1; i >= 0; i--) {
			if ((chunk[i] + 1) * chunkSize[i] < sets.get(i).size()) {
				chunk[i]++;
				return true;
			}
			chunk[i] = 0;
		}
		return false;
	}

	private List<TreeElement> slice(int i) {
		List<TreeElement> set = sets.get(i);
		int from = chunk[i] * chunkSize[i];
		return set.subList(from, Math.min(set.size(), from + chunkSize[i]));
	}

	/** The MDX of the current slice. */
	String query() {
		StringBuilder mdx = new StringBuilder("SELECT ");
		if (context.isSkipEmpty()) {
			mdx.append("NON EMPTY ");
		}
		for (int i = 0; i < dimensions.length; i++) {
			if (i > 0) {
				mdx.append(" * ");
			}
			StringBuilder set = new StringBuilder();
			List<TreeElement> slice = slice(i);
			if (complete[i] && slice.size() == sets.get(i).size()) {
				set.append('{').append(dimensions[i].hierarchy()).append(".AllMembers}");
			} else {
				set.append('{');
				for (int j = 0; j < slice.size(); j++) {
					if (j > 0) {
						set.append(", ");
					}
					set.append(slice.get(j).getName());
				}
				set.append('}');
			}
			mdx.append(context.isUseRules() ? set : "StripCalculatedMembers(" + set + ")");
		}
		return mdx.append(" ON 0 FROM ").append(XmlaDimension.bracket(cube.getName())).toString();
	}

	private void runSlice() {
		if (context.getReadControl() != null) {
			context.getReadControl().check();
		}
		List<TreeElement[]> axis = new ArrayList<>();
		List<Object[]> cells = new ArrayList<>();
		queries++;
		try {
			cube.database().connection().client().execute(cube.database().getName(), query(), new CellSetHandler() {
				@Override
				public void tuple(int axisNumber, int pos, List<Member> members) {
					if (axisNumber != 0) {
						return;
					}
					TreeElement[] tuple = new TreeElement[dimensions.length];
					for (int i = 0; i < members.size() && i < dimensions.length; i++) {
						tuple[i] = dimensions[i].member(members.get(i).uniqueName());
					}
					axis.add(tuple);
				}

				@Override
				public void cell(long ordinal, Object value, String formatted) {
					cells.add(new Object[] { ordinal, value });
				}
			});
		} catch (XmlaException e) {
			throw XmlaConnection.failed("Cannot read cells of cube " + cube.getName(), e);
		}
		count = axis.size();
		tuples = axis.toArray(new TreeElement[0][]);
		values = new Object[count];
		present = new boolean[count];
		for (Object[] c : cells) {
			long ordinal = (Long) c[0];
			if (ordinal >= 0 && ordinal < count) {
				values[(int) ordinal] = c[1];
				present[(int) ordinal] = c[1] != null;
			}
		}
		// a tuple whose member the dimension doesn't know (a calculated member outside the default hierarchy) is skipped
		for (int p = 0; p < count; p++) {
			for (TreeElement e : tuples[p]) {
				if (e == null) {
					present[p] = false;
					values[p] = null;
					if (!context.isSkipEmpty()) {
						tuples[p] = null;
					}
					break;
				}
			}
		}
		if (!context.isSkipEmpty()) {
			compactUnknown();
		}
		position = 0;
	}

	private void compactUnknown() {
		int w = 0;
		for (int r = 0; r < count; r++) {
			if (tuples[r] != null) {
				tuples[w] = tuples[r];
				values[w] = values[r];
				present[w] = present[r];
				w++;
			}
		}
		count = w;
	}
}
