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
import java.io.IOException;
import java.io.InputStream;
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
		ByteArrayOutputStream baos = new ByteArrayOutputStream();
		try {
			int ch;
			while (((ch = inStream.read()) >= 0) && !Thread.currentThread().isInterrupted()) {

				String chunkSizeHexa = "";
				while ((char) ch != '\r') {
					chunkSizeHexa += (char) ch;
					ch = inStream.read();
				}
				ch = inStream.read();// to get rid of the \n

				int chunkSize = Integer.parseInt(chunkSizeHexa, 16);

				if (chunkSize == 0)
					break;

				for (int i = 0; i < chunkSize; i++) {
					baos.write(inStream.read());
				}

				if (inStream.read() != '\r')
					throw new RuntimeException("no \r was found after the chunk.");

				if (inStream.read() != '\n')
					throw new RuntimeException("no \r\n was found after the chunk.");
			}
			baos.flush();

		} catch (IOException e) {
			throw e;
		} finally {
			baos.close();
		}

		String response = readGzipContent(new GZIPInputStream(new ByteArrayInputStream(baos.toByteArray())));
		// log.debug(response);
		return new ByteArrayInputStream(response.getBytes());
	}

	private String readGzipContent(GZIPInputStream in) throws IOException {
		StringBuilder sb = new StringBuilder();
		int ch;
		try {
			while ((ch = in.read()) >= 0 && !Thread.currentThread().isInterrupted()) {
				sb.append((char) ch);
				// log.debug(sb.toString());
			}

			return sb.toString();

		} finally {
			in.close();
		}
	}

}
