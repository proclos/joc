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

package com.proclos.joc.palo.http;

import java.io.IOException;
import java.io.InputStream;

/**
 * Fixed length inputstream, this uses the info response-length in palo header response to know when the stream ends.
 * 
 * @author khaddadin
 *
 */
public class FixedLengthInputStream extends InputStream {

	private final int maximumBytes;
	private int bytesRead;
	private boolean isClosed;
	private InputStream inStream = null;

	public FixedLengthInputStream(InputStream inStream, int maximumBytes) {
		this.maximumBytes = maximumBytes;
		this.inStream = inStream;
	}

	/**
	 * read one byte
	 */
	public final synchronized int read() throws IOException {
		if (isClosed)
			throw new IOException("InputStream is closed!");

		if (bytesRead >= maximumBytes)
			return -1;

		bytesRead++;
		return this.inStream.read();
	}

	/**
	 * read specific number of bytes
	 */
	public final int read(byte[] b) throws IOException {
		if (isClosed)
			throw new IOException("InputStream is closed!");

		if (bytesRead >= maximumBytes)
			return -1;

		int len = b.length;

		// check length
		if (bytesRead + len > maximumBytes) {
			len = (int) (maximumBytes - bytesRead);
		}
		int count = this.inStream.read(b, 0, len);
		bytesRead += count;
		return count;
	}

	/**
	 * closes the stream
	 */
	public final synchronized void close() throws IOException {
		if (!isClosed) {
			try {
				// we read until end:
				byte bytes[] = new byte[1024];
				while (this.read(bytes) >= 0 && !Thread.interrupted()) {
					;
				}
			} finally {
				isClosed = true;
			}
		}
	}

}
