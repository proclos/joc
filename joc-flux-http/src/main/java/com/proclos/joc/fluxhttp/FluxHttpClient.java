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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;

import javax.net.ssl.SSLContext;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.proclos.joc.OlapException;

/**
 * The HTTP side of the driver: JSON requests to a fluxolap server's {@code /api/v1}, answers as {@link JsonNode} or as a
 * stream. A problem answer (RFC 9457) becomes an {@link OlapException} with the server's {@code detail} (and the
 * failing item's index of a batch), as the embedded driver reports engine errors.
 */
final class FluxHttpClient {

	static final ObjectMapper JSON = new ObjectMapper();
	static final JsonFactory FACTORY = JSON.getFactory();

	/**
	 * A problem answer (RFC 9457) as the server gave it, for the callers that act on its fields:
	 * {@link #put(String, Body, boolean)}. Every other request turns it into {@link #toOlapException()}.
	 */
	static final class Problem extends RuntimeException {

		private static final long serialVersionUID = 1L;

		private final int status;
		private final String code;
		private final Long index;
		private final String where;

		Problem(int status, String code, String detail, Long index, String where) {
			super(detail);
			this.status = status;
			this.code = code;
			this.index = index;
			this.where = where;
		}

		/** The HTTP status. */
		int status() {
			return status;
		}

		/** The problem's {@code code} ({@code invalid_coordinates}, {@code element_not_found}, ...), {@code null} without one. */
		String code() {
			return code;
		}

		/** The failing item of a batch request, {@code null} for the request as a whole. */
		Long index() {
			return index;
		}

		OlapException toOlapException() {
			return toOlapException(0);
		}

		/** {@code start}: the place of the request's first item in the caller's list, so that the message names the item there. */
		OlapException toOlapException(int start) {
			return new OlapException(getMessage() + (index != null ? " (item " + (start + index) + " of the request)" : "") + " [" + where + "]");
		}
	}

	/** Builds a request body. */
	interface Body {
		void write(JsonGenerator g) throws IOException;
	}

	/** The longest to wait for the server to accept a connection; a shorter {@code timeout} counts. */
	private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);

	private final URI base;
	private final HttpClient http;
	private final Duration timeout;
	private final AtomicLong requests = new AtomicLong();

	FluxHttpClient(URI base, Duration timeout) {
		this(base, timeout, null);
	}

	/** With a TLS context for an https server; null: the JVM's default. */
	FluxHttpClient(URI base, Duration timeout, SSLContext sslContext) {
		this.base = base;
		this.timeout = timeout;
		HttpClient.Builder b = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1);
		if (sslContext != null) {
			b.sslContext(sslContext);
		}
		b.connectTimeout(timeout != null && timeout.compareTo(CONNECT_TIMEOUT) < 0 ? timeout : CONNECT_TIMEOUT);
		this.http = b.build();
	}

	/** The server's base URI, {@code .../api/v1}. */
	URI base() {
		return base;
	}

	long requestCount() {
		return requests.get();
	}

	JsonNode get(String path) {
		return json(send("GET", path, (byte[]) null, null, true));
	}

	/** {@code GET}, an error answer thrown as {@link Problem} for the caller to act on its fields. */
	JsonNode getOrProblem(String path) {
		return json(sendOrProblem("GET", path, HttpRequest.BodyPublishers.noBody(), null, true));
	}

	JsonNode post(String path, Body body) {
		return json(send("POST", path, bytes(body), "application/json", true));
	}

	/** {@code POST} without a body, an error answer thrown as {@link Problem} for the caller to act on its fields. */
	JsonNode postOrProblem(String path) {
		return json(sendOrProblem("POST", path, HttpRequest.BodyPublishers.noBody(), null, true));
	}

	JsonNode put(String path, Body body) {
		return json(send("PUT", path, bytes(body), "application/json", true));
	}

	/** {@code PUT}, an error answer thrown as {@link Problem} for the caller to act on its fields. */
	JsonNode putOrProblem(String path, Body body) {
		return json(sendOrProblem("PUT", path, HttpRequest.BodyPublishers.ofByteArray(bytes(body)), "application/json", true));
	}

	JsonNode patch(String path, Body body) {
		return json(send("PATCH", path, bytes(body), "application/json", true));
	}

	JsonNode delete(String path) {
		return json(send("DELETE", path, (byte[]) null, null, true));
	}

	/** A request whose answer is read as it arrives (the caller closes the stream). */
	InputStream stream(String method, String path, Body body) {
		return send(method, path, body == null ? null : bytes(body), "application/json", false).body();
	}

	/** The answer of {@code GET path} into a file, replaced whole only once complete. */
	void download(String path, Path file) {
		HttpResponse<InputStream> r = send("GET", path, (byte[]) null, null, false);
		Path tmp = file.resolveSibling(file.getFileName() + ".part");
		try (InputStream in = r.body()) {
			Path parent = file.toAbsolutePath().getParent();
			if (parent != null) {
				Files.createDirectories(parent);
			}
			Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
			Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException e) {
			try {
				Files.deleteIfExists(tmp);
			} catch (IOException ignored) {
				// the error that matters is the copy's
			}
			throw new OlapException("Cannot write " + file + " from the fluxolap server: " + e.getMessage());
		}
	}

	/** A file as the body of {@code POST path}. */
	JsonNode upload(String path, Path file) {
		HttpRequest.BodyPublisher publisher;
		try {
			publisher = HttpRequest.BodyPublishers.ofFile(file);
		} catch (IOException e) {
			throw new OlapException("Cannot read " + file + ": " + e.getMessage());
		}
		return json(send("POST", path, publisher, "application/octet-stream"));
	}

	private static byte[] bytes(Body body) {
		if (body == null) {
			return null;
		}
		ByteArrayOutputStream out = new ByteArrayOutputStream(256);
		try (JsonGenerator g = FACTORY.createGenerator(out)) {
			body.write(g);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return out.toByteArray();
	}

	private HttpResponse<InputStream> send(String method, String path, byte[] body, String contentType, boolean limited) {
		return send(method, path, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofByteArray(body),
				body == null ? null : contentType, limited);
	}

	private HttpResponse<InputStream> send(String method, String path, HttpRequest.BodyPublisher body, String contentType) {
		return send(method, path, body, contentType, true);
	}

	private HttpResponse<InputStream> send(String method, String path, HttpRequest.BodyPublisher body, String contentType, boolean limited) {
		try {
			return sendOrProblem(method, path, body, contentType, limited);
		} catch (Problem p) {
			throw p.toOlapException();
		}
	}

	private HttpResponse<InputStream> sendOrProblem(String method, String path, HttpRequest.BodyPublisher body, String contentType, boolean limited) {
		HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + path)).method(method, body).header("accept", "application/json");
		if (contentType != null) {
			b.header("content-type", contentType);
		}
		if (limited && timeout != null) {
			b.timeout(timeout);
		}
		requests.incrementAndGet();
		HttpResponse<InputStream> r;
		try {
			r = limited || timeout == null ? http.send(b.build(), HttpResponse.BodyHandlers.ofInputStream()) : sendStreamed(b.build());
		} catch (IOException e) {
			throw new OlapException("The fluxolap server at " + base + " does not answer (" + method + " " + path + "): " + e.getMessage());
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new OlapException("Interrupted: " + method + " " + path + " at the fluxolap server");
		}
		if (r.statusCode() >= 400) {
			throw problem(r, method, path);
		}
		return r;
	}

	/** A request whose answer may take as long as it likes once it has begun: the timeout ends with the headers. */
	private HttpResponse<InputStream> sendStreamed(HttpRequest request) throws IOException, InterruptedException {
		CompletableFuture<HttpResponse<InputStream>> answer = http.sendAsync(request, HttpResponse.BodyHandlers.ofInputStream());
		try {
			return answer.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
		} catch (TimeoutException e) {
			answer.cancel(true);
			throw new HttpTimeoutException("no answer within " + timeout.toMillis() + " ms");
		} catch (InterruptedException e) {
			answer.cancel(true);
			throw e;
		} catch (ExecutionException e) {
			throw e.getCause() instanceof IOException io ? io : new IOException(e.getCause());
		}
	}

	private static Problem problem(HttpResponse<InputStream> r, String method, String path) {
		String text;
		try (InputStream in = r.body()) {
			text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			text = "";
		}
		String detail = null;
		String code = null;
		Long index = null;
		try {
			JsonNode p = JSON.readTree(text);
			if (p != null && p.hasNonNull("detail")) {
				detail = p.get("detail").asText();
				code = p.hasNonNull("code") ? p.get("code").asText() : null;
				index = p.hasNonNull("index") ? p.get("index").asLong() : null;
			}
		} catch (IOException e) {
			// not a problem document: the status says enough
		}
		if (detail == null) {
			detail = "HTTP " + r.statusCode() + (text.isBlank() ? "" : ": " + text.strip());
		}
		return new Problem(r.statusCode(), code, detail, index, method + " " + path);
	}

	private static JsonNode json(HttpResponse<InputStream> r) {
		try (InputStream in = r.body()) {
			byte[] bytes = in.readAllBytes();
			return bytes.length == 0 ? null : JSON.readTree(bytes);
		} catch (IOException e) {
			throw new OlapException("Unreadable answer of the fluxolap server: " + e.getMessage());
		}
	}
}
