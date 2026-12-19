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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.util.zip.GZIPInputStream;

import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.LogManager;

/**
 * Handler for chunked transfer encoding and gzip compression.
 * 
 * @author khaddadin
 *
 */
public class ChunkedTransferHandler {

	private static final Logger log = LogManager.getLogger(ChunkedTransferHandler.class.getSimpleName());

	/**
	 * Unzip and unchunk a HTTP Server response
	 * 
	 * @param inStream InputStream with the Server response in chunks and compressed
	 * @return the unzipped and unchunked Input Stream
	 * @throws IOException
	 */
	public InputStream getUncompressedInputStream(InputStream inStream) throws IOException {

		log.debug("Getting response with gzip compression");
		ByteArrayOutputStream body = new ByteArrayOutputStream();
		while (true) {
			if (Thread.currentThread().isInterrupted()) {
				throw new InterruptedIOException("Interrupted while reading the OLAP server's answer.");
			}
			String size = readLine(inStream);
			int extension = size.indexOf(';');
			int chunkSize = Integer.parseInt((extension < 0 ? size : size.substring(0, extension)).trim(), 16);
			if (chunkSize == 0) {
				while (!readLine(inStream).isEmpty()) {
					// trailer headers up to the empty line that ends the answer
				}
				break;
			}
			byte[] chunk = inStream.readNBytes(chunkSize);
			if (chunk.length < chunkSize || !readLine(inStream).isEmpty()) {
				throw new EOFException("The OLAP server's answer is incomplete.");
			}
			body.write(chunk);
		}
		return new GZIPInputStream(new ByteArrayInputStream(body.toByteArray()));
	}

	/** A line without its CR LF. */
	private static String readLine(InputStream in) throws IOException {
		StringBuilder line = new StringBuilder();
		int ch;
		while ((ch = in.read()) != '\n') {
			if (ch < 0) {
				throw new EOFException("The OLAP server's answer is incomplete.");
			}
			if (ch != '\r') {
				line.append((char) ch);
			}
		}
		return line.toString();
	}

}
