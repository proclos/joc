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
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;


/**
 * Time limit and cancel for the OLAP reads of one user request, passed to the backend through
 * {@link com.proclos.joc.ICellExportContext#getReadControl()}. The deadline is fixed when the control is created,
 * so every read of the request (a view that needs several area reads) shares it. {@link #cancel(String)} may be called from any
 * thread; a backend that reads in one long native call registers a hook with {@link #onCancel(Runnable)} that stops it.
 * Backends that can't stop a read (legacy Palo) ignore the control; {@link #check()} between reads still stops the request.
 */
public class ReadControl {

	private final Instant started = Instant.now();
	private final Duration timeout;
	private final Instant deadline;
	private final List<Runnable> hooks = new ArrayList<>();
	private volatile String cancelledBy;

	/** @param timeout the time limit from now; {@code null} or zero = none (cancel only) */
	public ReadControl(Duration timeout) {
		boolean limited = timeout != null && !timeout.isZero() && !timeout.isNegative();
		this.timeout = limited ? timeout : null;
		this.deadline = limited ? started.plus(timeout) : null;
	}

	public Instant getStarted() {
		return started;
	}

	/** The time limit, or {@code null} for none. */
	public Duration getTimeout() {
		return timeout;
	}

	/** The deadline in milliseconds since the epoch, {@code 0} for none (what the fluxolap engine takes). */
	public long getDeadlineEpochMillis() {
		return deadline == null ? 0L : deadline.toEpochMilli();
	}

	public boolean isTimedOut() {
		return deadline != null && !Instant.now().isBefore(deadline);
	}

	public boolean isCancelled() {
		return cancelledBy != null;
	}

	/** Who cancelled the read ("a new read of the same view", "an administrator", ...), or {@code null}. */
	public String getCancelledBy() {
		return cancelledBy;
	}

	/** Cancels the running read and every later one of this control. The first reason given is kept. */
	public void cancel(String by) {
		List<Runnable> toRun;
		synchronized (this) {
			if (cancelledBy != null) {
				return;
			}
			cancelledBy = by == null ? "cancelled" : by;
			toRun = new ArrayList<>(hooks);
		}
		toRun.forEach(Runnable::run);
	}

	/**
	 * Registers a hook run on {@link #cancel(String)} while the returned registration is open; runs it at once if the control is
	 * already cancelled. Close the registration when the read has ended.
	 */
	public Registration onCancel(Runnable hook) {
		boolean runNow;
		synchronized (this) {
			runNow = cancelledBy != null;
			if (!runNow) {
				hooks.add(hook);
			}
		}
		if (runNow) {
			hook.run();
		}
		return () -> {
			synchronized (this) {
				hooks.remove(hook);
			}
		};
	}

	/** Throws {@link OlapReadCancelledException} if the control has been cancelled or its deadline has passed. */
	public void check() {
		if (isCancelled() || isTimedOut()) {
			throw stopped();
		}
	}

	/** The exception for a read this control has stopped (cancel wins over the deadline when both apply). */
	public OlapReadCancelledException stopped() {
		Duration elapsed = Duration.between(started, Instant.now());
		return new OlapReadCancelledException(!isCancelled(), elapsed, timeout, cancelledBy);
	}

	/** An open hook registration, see {@link ReadControl#onCancel(Runnable)}. */
	public interface Registration extends AutoCloseable {
		@Override
		void close();
	}
}
