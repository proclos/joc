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

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.NoSuchElementException;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.proclos.joc.ICell;
import com.proclos.joc.ICell.CellType;
import com.proclos.joc.ICellExportContext;
import com.proclos.joc.ICellsExporter;
import com.proclos.joc.IDimension;
import com.proclos.joc.IElement;
import com.proclos.joc.OlapException;
import com.proclos.joc.ReadControl;
import com.proclos.joc.core.Cell;
import com.proclos.joc.core.PathKey;

/**
 * The cells of an area, as the embedded driver delivers them: only cells with a value, in no particular order.
 *
 * <ul>
 * <li><b>Base cells</b> ({@code onlyBases}): {@code POST .../cells/export}, read as it arrives, one NDJSON line per cell,
 * so neither side holds the whole answer. A consolidated element stands for its base elements, a dimension without
 * elements for all of them, no area at all for every stored cell.</li>
 * <li><b>Aggregated</b>: {@code POST .../cells/query} with {@code skip_empty}: consolidated coordinates sum their base
 * cells. The server answers at most {@value #MAX_QUERY} combinations per query, so a larger area is read in slices of
 * its largest dimensions, one after the other; only one slice's answer is in memory.</li>
 * </ul>
 *
 * A {@link ReadControl} is checked every few thousand cells and before every slice; when it stops the read, the connection to the server is
 * closed.
 */
final class FluxHttpCellsExporter implements ICellsExporter {

	/** The most combinations one {@code cells/query} reads (the server's limit). */
	static final long MAX_QUERY = 1_000_000;
	private static final int CHECK_EVERY = 4096;

	/** One cell of a read: element ids and the value (a {@code Double} or a {@code String}). */
	interface CellSink {
		void accept(int[] path, Object value);
	}

	/** Where the next cells come from. */
	private interface Source {
		/** The next cell, or null at the end. */
		ICell next() throws IOException;

		void close();
	}

	private final IDimension[] dimensions;
	private final Source source;
	private final ReadControl control;
	private final int limit;
	private ICell next;
	private int delivered;
	private boolean done;

	private FluxHttpCellsExporter(IDimension[] dimensions, Source source, ICellExportContext context) {
		this.dimensions = dimensions;
		this.source = source;
		this.control = context.getReadControl();
		this.limit = context.getLimit();
	}

	static FluxHttpCellsExporter bases(FluxHttpCube cube, IDimension[] dims, IElement[][] area, ICellExportContext context) {
		boolean whole = area == null || Arrays.stream(area).allMatch(a -> a == null);
		FluxHttpClient.Body body = g -> {
			g.writeStartObject();
			if (!whole) {
				Wire.writeArea(g, area, dims.length);
			}
			g.writeEndObject();
		};
		check(context.getReadControl());
		return new FluxHttpCellsExporter(dims, new StreamSource(((FluxHttpDatabase) cube.getDatabase()).client(), cube.path(), body, dims),
				context);
	}

	static FluxHttpCellsExporter aggregated(FluxHttpCube cube, IDimension[] dims, IElement[][] area, ICellExportContext context) {
		int[][] ids = new int[dims.length][];
		for (int d = 0; d < dims.length; d++) {
			IElement[] elements = area != null && d < area.length && area[d] != null ? area[d] : dims[d].getElements();
			ids[d] = Arrays.stream(elements).mapToInt(e -> e.getId().intValue()).toArray();
		}
		check(context.getReadControl());
		return new FluxHttpCellsExporter(dims, new SliceSource(((FluxHttpDatabase) cube.getDatabase()).client(), cube.path(), ids, dims, context.getReadControl()), context);
	}

	private static void check(ReadControl control) {
		if (control != null) {
			control.check();
		}
	}

	@Override
	public IDimension[] getDimensions() {
		return dimensions;
	}

	@Override
	public boolean hasNext() {
		if (next == null && !done) {
			advance();
		}
		return next != null;
	}

	@Override
	public ICell next() {
		if (!hasNext()) {
			throw new NoSuchElementException();
		}
		ICell cell = next;
		next = null;
		return cell;
	}

	private void advance() {
		if (limit > 0 && delivered >= limit) {
			finish();
			return;
		}
		try {
			if (control != null && delivered % CHECK_EVERY == 0) {
				if (control.isCancelled() || control.isTimedOut()) {
					finish();
					throw control.stopped();
				}
			}
			next = source.next();
		} catch (IOException e) {
			finish();
			throw new UncheckedIOException("Reading cells from the fluxolap server", e);
		} catch (RuntimeException e) {
			finish();
			throw e;
		}
		if (next == null) {
			finish();
		} else {
			delivered++;
		}
	}

	private void finish() {
		done = true;
		source.close();
	}

	@Override
	public void close() {
		finish();
	}

	static ICell cell(int[] path, Object value, IDimension[] dimensions) {
		return value instanceof String s ? new Cell(new PathKey(path), s, CellType.CELL_STRING, dimensions, null)
				: new Cell(new PathKey(path), value, CellType.CELL_NUMERIC, dimensions, null);
	}

	// ---- the streamed export

	/** Reads a streamed export into {@code sink} whole (attribute values); the total line must come and match. */
	static void readStream(FluxHttpClient client, String path, FluxHttpClient.Body body, ReadControl control, CellSink sink) {
		try (NdjsonReader reader = new NdjsonReader(client.stream("POST", path, body), path)) {
			long n = 0;
			int[][] holder = new int[1][];
			Object value;
			while ((value = reader.next(holder)) != NdjsonReader.END) {
				if (control != null && ++n % CHECK_EVERY == 0) {
					control.check();
				}
				sink.accept(holder[0], value);
			}
		}
	}

	private static final class StreamSource implements Source {
		private final FluxHttpClient client;
		private final String path;
		private final FluxHttpClient.Body body;
		private final IDimension[] dims;
		private NdjsonReader reader;
		private final int[][] holder = new int[1][];

		StreamSource(FluxHttpClient client, String cubePath, FluxHttpClient.Body body, IDimension[] dims) {
			this.client = client;
			this.path = cubePath + "/cells/export";
			this.body = body;
			this.dims = dims;
		}

		@Override
		public ICell next() {
			if (reader == null) {
				reader = new NdjsonReader(client.stream("POST", path, body), path);
			}
			Object value = reader.next(holder);
			return value == NdjsonReader.END ? null : cell(holder[0], value, dims);
		}

		@Override
		public void close() {
			if (reader != null) {
				reader.close();
			}
		}
	}

	/**
	 * The lines of {@code POST .../cells/export}: {@code [id, ..., id, value]}, then {@code {"total": n}}. Element ids are
	 * read straight from the bytes; a string value goes through the JSON parser (escapes).
	 */
	static final class NdjsonReader implements AutoCloseable {
		static final Object END = new Object();

		private final InputStream in;
		private final String what;
		private final byte[] buf = new byte[1 << 16];
		private int len;
		private int pos;
		private byte[] line = new byte[256];
		private int lineLength;
		private long cells;
		private boolean ended;

		NdjsonReader(InputStream in, String what) {
			this.in = in;
			this.what = what;
		}

		/** The next cell's value (its path into {@code holder[0]}), or {@link #END} after the total line. */
		Object next(int[][] holder) {
			while (true) {
				if (!readLine()) {
					throw new OlapException("The fluxolap server's answer ended early (" + cells + " cells, no total line): " + what);
				}
				if (lineLength == 0) {
					continue;
				}
				if (line[0] == '[') {
					cells++;
					return parseCell(holder);
				}
				long total = parseTotal();
				if (total != cells) {
					throw new OlapException("The fluxolap server's answer is incomplete (" + cells + " of " + total + " cells): " + what);
				}
				ended = true;
				return END;
			}
		}

		private boolean readLine() {
			lineLength = 0;
			try {
				while (true) {
					if (pos == len) {
						len = in.read(buf);
						pos = 0;
						if (len <= 0) {
							len = 0;
							return lineLength > 0;
						}
					}
					int start = pos;
					while (pos < len && buf[pos] != '\n') {
						pos++;
					}
					int n = pos - start;
					if (lineLength + n > line.length) {
						line = Arrays.copyOf(line, Math.max(line.length * 2, lineLength + n));
					}
					System.arraycopy(buf, start, line, lineLength, n);
					lineLength += n;
					if (pos < len) {
						pos++; // the newline
						return true;
					}
				}
			} catch (IOException e) {
				throw new UncheckedIOException("Reading " + what, e);
			}
		}

		private Object parseCell(int[][] holder) {
			int[] ids = new int[8];
			int n = 0;
			int i = 1;
			while (true) {
				int start = i;
				int v = 0;
				while (i < lineLength && line[i] >= '0' && line[i] <= '9') {
					v = v * 10 + (line[i++] - '0');
				}
				if (i > start && i < lineLength && line[i] == ',') {
					if (n == ids.length) {
						ids = Arrays.copyOf(ids, n * 2);
					}
					ids[n++] = v;
					i++;
					continue;
				}
				i = start; // the value
				break;
			}
			holder[0] = Arrays.copyOf(ids, n);
			int end = lineLength - 1; // the closing ]
			if (line[i] == '"') {
				boolean escaped = false;
				for (int k = i + 1; k < end - 1; k++) {
					if (line[k] == '\\') {
						escaped = true;
						break;
					}
				}
				if (!escaped) { // the usual case: the bytes between the quotes are the string
					return new String(line, i + 1, end - i - 2, StandardCharsets.UTF_8);
				}
				try (JsonParser p = FluxHttpClient.FACTORY.createParser(line, i, end - i)) {
					p.nextToken();
					return p.getText();
				} catch (IOException e) {
					throw new OlapException("Unreadable cell in " + what + ": " + new String(line, 0, lineLength, StandardCharsets.UTF_8));
				}
			}
			String number = new String(line, i, end - i, StandardCharsets.ISO_8859_1);
			if ("null".equals(number)) {
				return null;
			}
			return Double.parseDouble(number);
		}

		private long parseTotal() {
			String text = new String(line, 0, lineLength, StandardCharsets.UTF_8);
			int colon = text.indexOf(':');
			int close = text.lastIndexOf('}');
			if (!text.startsWith("{") || colon < 0 || close < colon) {
				throw new OlapException("Unexpected line in " + what + ": " + text);
			}
			return Long.parseLong(text.substring(colon + 1, close).trim());
		}

		@Override
		public void close() {
			try {
				in.close();
			} catch (IOException e) {
				// closing a finished or abandoned stream
			}
		}

		boolean ended() {
			return ended;
		}
	}

	// ---- aggregated reads in slices

	private static final class SliceSource implements Source {
		private final FluxHttpClient client;
		private final String path;
		private final IDimension[] dims;
		/** Per dimension its element ids, cut into chunks. */
		private final int[][][] chunks;
		private final int[] at;
		private boolean slicesDone;
		private final Deque<ICell> pending = new ArrayDeque<>();

		private final ReadControl control;

		SliceSource(FluxHttpClient client, String cubePath, int[][] ids, IDimension[] dims, ReadControl control) {
			this.control = control;
			this.client = client;
			this.path = cubePath + "/cells/query";
			this.dims = dims;
			int n = ids.length;
			int[] parts = new int[n];
			Arrays.fill(parts, 1);
			// halve the dimension with the largest chunk until a slice fits one query
			while (true) {
				long product = 1;
				int largest = -1;
				long largestSize = 0;
				for (int d = 0; d < n; d++) {
					long size = (ids[d].length + parts[d] - 1) / parts[d];
					product = product > MAX_QUERY ? product : product * Math.max(size, 1); // beyond the limit its size no longer matters, and could overflow
					if (size > largestSize && parts[d] < ids[d].length) {
						largestSize = size;
						largest = d;
					}
				}
				if (product <= MAX_QUERY || largest < 0) {
					break;
				}
				parts[largest] = Math.min(ids[largest].length, parts[largest] * 2);
			}
			chunks = new int[n][][];
			boolean empty = false;
			for (int d = 0; d < n; d++) {
				int size = Math.max(1, (ids[d].length + parts[d] - 1) / parts[d]);
				int count = (ids[d].length + size - 1) / size;
				chunks[d] = new int[count][];
				for (int c = 0; c < count; c++) {
					chunks[d][c] = Arrays.copyOfRange(ids[d], c * size, Math.min(ids[d].length, (c + 1) * size));
				}
				empty |= count == 0;
			}
			at = new int[n];
			slicesDone = empty;
		}

		@Override
		public ICell next() throws IOException {
			while (pending.isEmpty() && !slicesDone) {
				check(control); // here too: over a sparse area many slices in a row may have no cell
				query();
				step();
			}
			return pending.poll();
		}

		/** The odometer over the chunks of every dimension. */
		private void step() {
			for (int d = at.length - 1; d >= 0; d--) {
				if (++at[d] < chunks[d].length) {
					return;
				}
				at[d] = 0;
			}
			slicesDone = true;
		}

		private void query() throws IOException {
			try (InputStream in = client.stream("POST", path, g -> {
				g.writeStartObject();
				g.writeBooleanField("skip_empty", true);
				g.writeArrayFieldStart("area");
				for (int d = 0; d < at.length; d++) {
					g.writeArray(chunks[d][at[d]], 0, chunks[d][at[d]].length);
				}
				g.writeEndArray();
				g.writeEndObject();
			}); JsonParser p = FluxHttpClient.FACTORY.createParser(in)) {
				if (p.nextToken() != JsonToken.START_OBJECT) {
					throw new OlapException("Unreadable answer of " + path);
				}
				while (p.nextToken() == JsonToken.FIELD_NAME) {
					String field = p.currentName();
					JsonToken t = p.nextToken();
					if (!"items".equals(field) || t != JsonToken.START_ARRAY) {
						p.skipChildren();
						continue;
					}
					while (p.nextToken() == JsonToken.START_OBJECT) {
						int[] cellPath = null;
						Object value = null;
						while (p.nextToken() == JsonToken.FIELD_NAME) {
							String f = p.currentName();
							JsonToken v = p.nextToken();
							if ("path".equals(f)) {
								int[] ids = new int[dims.length];
								int i = 0;
								while (p.nextToken() != JsonToken.END_ARRAY) {
									ids[i++] = p.getIntValue();
								}
								cellPath = ids;
							} else if ("value".equals(f)) {
								value = v == JsonToken.VALUE_STRING ? p.getText() : v == JsonToken.VALUE_NULL ? null : (Object) p.getDoubleValue();
							} else {
								p.skipChildren();
							}
						}
						if (cellPath != null && value != null) {
							pending.add(cell(cellPath, value, dims));
						}
					}
				}
			}
		}

		@Override
		public void close() {
			slicesDone = true;
			pending.clear();
		}
	}
}
