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

import java.time.Duration;

/**
 * An OLAP read stopped by its {@link com.proclos.joc.ReadControl}: its time limit passed ({@link #timedOut()}) or it
 * was cancelled ({@link #getCancelledBy()} says by whom).
 */
public class OlapReadCancelledException extends RuntimeException {

	private static final long serialVersionUID = 1L;

	private final boolean timedOut;
	private final Duration elapsed;
	private final Duration limit;
	private final String cancelledBy;

	public OlapReadCancelledException(boolean timedOut, Duration elapsed, Duration limit, String cancelledBy) {
		super(timedOut ? "OLAP read stopped after " + seconds(elapsed) + " s (time limit " + seconds(limit) + " s)"
				: "OLAP read cancelled by " + cancelledBy + " after " + seconds(elapsed) + " s");
		this.timedOut = timedOut;
		this.elapsed = elapsed;
		this.limit = limit;
		this.cancelledBy = cancelledBy;
	}

	private static long seconds(Duration d) {
		return d == null ? 0 : d.toSeconds();
	}

	/** True when the time limit stopped the read, false when it was cancelled. */
	public boolean timedOut() {
		return timedOut;
	}

	public Duration getElapsed() {
		return elapsed;
	}

	/** The time limit, {@code null} for none. */
	public Duration getLimit() {
		return limit;
	}

	public String getCancelledBy() {
		return cancelledBy;
	}
}
