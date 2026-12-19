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

/**
 *
 */

/**
*   This program is free software; you can redistribute it and/or modify it
*   under the terms of the GNU General Public License (Version 2) as published
*   by the Free Software Foundation at http://www.gnu.org/copyleft/gpl.html.
*
*   This program is distributed in the hope that it will be useful, but WITHOUT
*   ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
*   FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for
*   more details.
*/

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.StringWriter;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Arrays;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.List;
import java.util.stream.Collectors;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.proclos.joc.palo.http.PaloEmptyResponseException;
import com.proclos.joc.OlapException;
import com.proclos.joc.JocException;
import com.proclos.joc.palo.HttpHandlerInfo;

import de.siegmar.fastcsv.reader.CsvReader;
import de.siegmar.fastcsv.reader.CsvReader.CsvReaderBuilder;
import de.siegmar.fastcsv.reader.CsvRecordHandler;
import de.siegmar.fastcsv.writer.CsvWriter;
import de.siegmar.fastcsv.writer.CsvWriter.CsvWriterBuilder;

import io.opentelemetry.api.GlobalOpenTelemetry;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Scope;

/**
 * Handler to send the palo requests, for each unique connection there is one handler.
 *
 * Basic OTel span coverage only - this http/socket CSV transport is slated for replacement by a REST/binary-JSON interface as part of the
 * planned Palo server rewrite, so instrumentation here deliberately stays minimal (one span per request) rather than modelling the protocol in
 * detail.
 *
 * @author khaddadin
 *
 */
public class HttpHandler {

	private static final Tracer TRACER = GlobalOpenTelemetry.getTracer("etl.olap");
	private static final Logger log = LogManager.getLogger(HttpHandler.class.getSimpleName());
	private static final byte[] CRLF = new byte[] { (byte) 13, (byte) 10 };
	private HttpHandlerInfo info = null;
	protected static final String LOGIN_REQUEST = "/server/login?";
	private static final String LOGOUT_REQUEST = "/server/logout?";
	public static boolean acceptGzip = true;

	public HttpHandler(HttpHandlerInfo info) {
		this.info = info;
	}

	public synchronized void setSessionId() throws OlapException {
		String sessionId = null;
		if (this.info.getLoginRequest() != null) {
			String[][] response = send(this.info.getLoginRequest(), false, false);
			sessionId = response[0][0];
		} else {

			try {
				StringBuilder LOGIN_REQUEST_BUFFER = new StringBuilder(LOGIN_REQUEST);
				StringBuilder currentRequest = LOGIN_REQUEST_BUFFER.append(info.getSessionInfoString(info.getClientInfo())).append("&user=")
						.append(info.getEncodedUsername()).append("&password=").append(Helpers.encrpytPassword(info.getPassword()));
				this.info.setLoginRequest(currentRequest);
				String[][] response = send(currentRequest, false, false);
				sessionId = response[0][0];
			} catch (OlapException e) {
				// for supervision server
				if (e.getCode().equals("1019")) {
					StringBuilder LOGIN_REQUEST_BUFFER = new StringBuilder(LOGIN_REQUEST);
					StringBuilder currentRequest = LOGIN_REQUEST_BUFFER.append(info.getSessionInfoString(info.getClientInfo())).append("&user=")
							.append(info.getEncodedUsername()).append("&password=").append(Helpers.urlEncode(info.getPassword()));
					String[][] response = send(currentRequest, false, false);
					sessionId = response[0][0];
				} else {
					throw e;
				}
			}
		}
		info.setSessionId(sessionId);
	}

	public void resetSessionId(boolean stop) throws OlapException {

		try {
			StringBuilder LOGOUT_REQUEST_BUFFER = new StringBuilder(LOGOUT_REQUEST);
			StringBuilder currentRequest = LOGOUT_REQUEST_BUFFER.append("sid=").append(info.getSessionId()).append(stop ? "&type=1" : "");
			if (stop)
				this.info.setResendRequestIfError(false);
			send(currentRequest, false, false);
			info.setSessionId(null);
		} catch (Exception e) {
			log.debug("While logging out the connection: " + e.getMessage());
		} finally {
		}
	}

	/**
	 * send the http request to Palo OLAP server
	 * 
	 * @param requestbuffer the request
	 * @param withSession   boolean value to indicate if a session should be added to request
	 * @param onlyToken     indicates if only the token is needed from the response
	 * @return response as a array of string where each string indicate one line
	 * @throws IOException exception while reading/writing to tcp sockets
	 */
	protected final String[][] httpsend(StringBuilder requestbuffer, boolean withSession, boolean onlyToken) throws IOException {
		return httpsend(requestbuffer, withSession, onlyToken, isRepeatable(requestbuffer));
	}

	private String[][] httpsend(StringBuilder requestbuffer, boolean withSession, boolean onlyToken, boolean reuseSocket) throws IOException {

		if (withSession) {
			if ((requestbuffer.charAt(requestbuffer.length() - 1)) != '?')
				requestbuffer.append('&');

			requestbuffer.append("sid=").append(info.getSessionId());
		}

		String request = "GET ".concat(requestbuffer.toString()).concat(" HTTP/1.1\r\n");
		log.debug("Request:" + forLog(requestbuffer));

		Span span = TRACER.spanBuilder("olap.request").setSpanKind(SpanKind.CLIENT).setAttribute("olap.operation", extractOperation(requestbuffer))
				.setAttribute("net.peer.name", String.valueOf(info.getHost())).setAttribute("net.peer.port", info.getPort()).startSpan();
		try (Scope scope = span.makeCurrent()) {

			InputStream in = null;
			boolean complete = false;

			Socket srvConnection = null;
			// for communication:
			BufferedOutputStream toServer;
			BufferedInputStream fromServer;

			try {
				srvConnection = info.retrieveSocket(reuseSocket);

				int outSize = Math.min(srvConnection.getSendBufferSize(), 2048);
				int inSize = Math.min(srvConnection.getReceiveBufferSize(), 2048);
				toServer = new BufferedOutputStream(srvConnection.getOutputStream(), outSize);
				fromServer = new BufferedInputStream(srvConnection.getInputStream(), inSize);

			} catch (Exception e) {
				info.returnSocket(srvConnection, false);
				throw new NotConnectedException("Could not connect to OLAP server at host '" + info.getHost() + "' on port '" + info.getPort() + "': " + e.getMessage());
			}

			try {

				toServer.write(request.getBytes("UTF-8"));
				if (acceptGzip)
					toServer.write("Accept-Encoding: gzip\r\n".getBytes("UTF-8"));
				toServer.write(CRLF);
				toServer.flush();

				// get response:
				HeaderParser headerHandler = new HeaderParser();
				headerHandler.parse(fromServer);

				if (headerHandler.getErrorCode() == -1) {
					throw new PaloEmptyResponseException("OLAP server response is empty, please check your antivirus.");
				}

				List<String[]> respLines = new ArrayList<>();

				String contentEncoding = headerHandler.getContentEncoding();
				if (contentEncoding == null || !contentEncoding.equals("gzip")) {
					in = new FixedLengthInputStream(fromServer, headerHandler.getContentLength());
				} else {
					in = new ChunkedTransferHandler().getUncompressedInputStream(fromServer);
				}
				CsvRecordHandler handler = CsvRecordHandler.builder().maxFields(16_384).maxFieldSize(16_777_216).build();
				CsvReaderBuilder builder = CsvReader.builder().fieldSeparator(';').allowExtraFields(true).allowMissingFields(true);
				respLines = builder.build(handler, new InputStreamReader(in, StandardCharsets.UTF_8)).stream().map(l -> l.getFields().toArray(new String[0])).collect(Collectors.toList());

				complete = !Thread.currentThread().isInterrupted();

				if (headerHandler.getErrorCode() != 200) {
					String[][] result = respLines.toArray(new String[respLines.size()][]);
					if (result.length == 0 || result[0].length < 3) { // no Palo error line (code;message;description): the status alone
						result = new String[][] { { String.valueOf(headerHandler.getErrorCode()), String.valueOf(headerHandler.getErrorMessage()),
								"The OLAP server answered with HTTP status " + headerHandler.getErrorCode() } };
					}
					log.debug("Palo error occured while sending request: " + forLog(requestbuffer));
					result[0][0] = "PALOERROR" + result[0][0];
					span.setAttribute("olap.error", result[0][0]);
					return result;
				}

				if (onlyToken && headerHandler.getToken() != null) {
					String[][] result = new String[1][1];
					result[0][0] = headerHandler.getToken();
					return result;
				}

				if (headerHandler.getAsyncCallId() != -1) {
					log.debug("Async id for this request is: " + headerHandler.getAsyncCallId());
				}

				return respLines.toArray(new String[0][]);
			} finally {
				info.returnSocket(srvConnection, complete);
			}
		} catch (Exception e) {
			span.recordException(e);
			throw e;
		} finally {
			span.end();
		}
	}

	/** Extracts the request path (e.g. "/cube/cells") from a palo request buffer, for basic span naming/tagging. */
	private static String extractOperation(StringBuilder requestbuffer) {
		int end = requestbuffer.indexOf("?");
		return end >= 0 ? requestbuffer.substring(0, end) : requestbuffer.substring(0, Math.min(requestbuffer.length(), 64));
	}

	/** The connection to the server was not opened: nothing was sent. */
	private static final class NotConnectedException extends RuntimeException {

		private static final long serialVersionUID = 1L;

		NotConnectedException(String message) {
			super(message);
		}
	}

	/** Requests that change nothing (or, as login, logout and save, nothing a second time): these may be sent again after a failure. */
	private static final Set<String> REPEATABLE = Set.of("/cell/export", "/cell/value", "/cube/cells", "/cube/info", "/cube/rules", "/cube/save",
			"/database/cubes", "/database/dimensions", "/database/info", "/database/save", "/dimension/elements", "/dimension/info", "/element/info",
			"/rule/parse", "/server/databases", "/server/info", "/server/login", "/server/logout", "/server/save", "/server/user_info");

	/**
	 * Whether the request may be sent again when its answer didn't arrive. Any other may have been carried out already: sent
	 * twice, an adding {@code /cell/replace_bulk} doubles its values.
	 */
	static boolean isRepeatable(StringBuilder request) {
		return REPEATABLE.contains(extractOperation(request));
	}

	private static final Pattern SECRETS = Pattern.compile("([?&](?:password|sid)=)[^&]*");

	/** The start of a request for the log, without password and session id. */
	static String forLog(StringBuilder request) {
		return SECRETS.matcher(request.substring(0, Math.min(request.length(), 1000))).replaceAll("$1***");
	}

	public final String[][] send(StringBuilder request, boolean withSession, boolean onlyToken) throws OlapException {
		String[][] result = null;
		StringBuilder requestBackup = new StringBuilder(request.toString());

		try {
			result = httpsend(request, withSession, onlyToken);
		} catch (Exception e) {
			try {
				if (!this.info.isResendRequestIfError() || !(e instanceof NotConnectedException || isRepeatable(request))) {
					throw e;
				}
				log.debug(e.getMessage() + ". Sending the request again.");
				result = httpsend(request, false, onlyToken, false);
			} catch (JocException e1) {
				throw e1;
			} catch (OlapException e1) {
				throw e1;
			} catch (Exception e1) {
				throw new RuntimeException(e1.getMessage());
			}
		}

		// if the result id empty or starts with word PALOERROR then throw an exception
		if (result.length != 0 && result[0].length > 0 && result[0][0].startsWith("PALOERROR")) {
			// build error descriptor for backwards compatibility
			String[] errors = new String[result.length];
			CsvWriterBuilder builder = CsvWriter.builder().fieldSeparator(';').autoFlush(true);
			for (int i = 0; i < result.length; i++) {
				StringWriter w = new StringWriter();
				builder.build(w).writeRecord(Arrays.asList(result[i]));
				errors[i] = w.toString();
			}
			OlapException ex = new OlapException(errors);
			if (this.info.isResendRequestIfError() && ex.getCode().equals("1015")) {
				if (!requestBackup.toString().startsWith(HttpHandler.LOGOUT_REQUEST)) {
					log.debug("Session is invalid, trying to get a new one and resend the request.");
					try {
						setSessionId();
						result = httpsend(requestBackup, withSession, onlyToken);
					} catch (Exception e) {
						// clean before throwing an exception
						throw ex;
					}
				} else {
					log.debug("Session is already invalid.");
				}
				if (result.length != 0 && result[0].length > 0 && result[0][0].startsWith("PALOERROR")) {
					// clean before throwing an exception
					throw new OlapException(errors);
				}
			} else {
				// clean before throwing an exception
				throw ex;
			}
		}
		return result;

	}

}
