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

import java.io.EOFException;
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
		byte[] one = new byte[1];
		return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
	}

	/**
	 * read specific number of bytes
	 */
	public final int read(byte[] b) throws IOException {
		return read(b, 0, b.length);
	}

	/**
	 * @throws EOFException if the server closed the connection before the announced length: what came so far is not the answer
	 */
	@Override
	public final synchronized int read(byte[] b, int off, int length) throws IOException {
		if (isClosed)
			throw new IOException("InputStream is closed!");

		if (length == 0)
			return 0;

		if (bytesRead >= maximumBytes)
			return -1;

		int count = this.inStream.read(b, off, Math.min(length, maximumBytes - bytesRead));
		if (count < 0) {
			throw new EOFException("The OLAP server's answer ended after " + bytesRead + " of " + maximumBytes + " bytes.");
		}
		bytesRead += count;
		return count;
	}

	/**
	 * closes the stream
	 */
	public final synchronized void close() throws IOException {
		isClosed = true;
	}

}
