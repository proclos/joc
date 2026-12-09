/*
 * JOC (Java OLAP Connectivity) -- XMLA driver and client
 * Copyright (C) 2026 proclos flexco, Wien, Austria
 *
 * Licensed under either of the MIT License (LICENSE-MIT) or the Apache License, Version 2.0 (LICENSE-APACHE), at your
 * option.
 *
 * SPDX-License-Identifier: MIT OR Apache-2.0
 */

package com.proclos.joc.xmla.client;

/**
 * An error of an XMLA request: a SOAP fault the server sent ({@link #getFaultCode()}, {@link #getFaultString()}), an
 * HTTP error, or a response the client could not read.
 */
public class XmlaException extends RuntimeException {

	private static final long serialVersionUID = 1L;

	private final String faultCode;
	private final String faultString;
	private final int httpStatus;

	public XmlaException(String message, Throwable cause) {
		super(message, cause);
		this.faultCode = null;
		this.faultString = null;
		this.httpStatus = 0;
	}

	public XmlaException(String message) {
		this(message, null);
	}

	/** A SOAP fault. */
	public XmlaException(String faultCode, String faultString, String detail, int httpStatus) {
		super(faultString + (detail == null || detail.isBlank() ? "" : " (" + detail.strip() + ")") + (faultCode == null ? "" : " [" + faultCode + "]"));
		this.faultCode = faultCode;
		this.faultString = faultString;
		this.httpStatus = httpStatus;
	}

	/** An HTTP status without a SOAP fault. */
	public static XmlaException http(int status, String body) {
		return new XmlaException(null, "HTTP " + status + (body == null || body.isBlank() ? "" : ": " + body.strip()), null, status);
	}

	/** The SOAP fault code, null if this is not a fault. */
	public String getFaultCode() {
		return faultCode;
	}

	/** The SOAP fault string, null if this is not a fault. */
	public String getFaultString() {
		return faultString;
	}

	/** The HTTP status, 0 if none was involved. */
	public int getHttpStatus() {
		return httpStatus;
	}
}
