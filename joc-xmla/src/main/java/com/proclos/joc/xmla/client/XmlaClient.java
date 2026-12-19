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

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

import javax.net.ssl.SSLContext;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/**
 * A client of an XML for Analysis (XMLA) server: {@code Discover} (metadata rowsets) and {@code Execute} (MDX),
 * with the responses read while they arrive. Thread-safe; one client per server endpoint and user.
 *
 * <pre>
 * XmlaClient client = XmlaClient.builder(URI.create("http://localhost:8080/emondrian/xmla")).build();
 * List&lt;Row&gt; cubes = client.discover(Discover.MDSCHEMA_CUBES, Map.of("CATALOG_NAME", "FoodMart"), Map.of("Catalog", "FoodMart"));
 * client.execute("FoodMart", "SELECT ... FROM [Sales]", handler);
 * </pre>
 */
public final class XmlaClient {

	/** Common Discover request types. Any other type the server supports can be passed as a string. */
	public static final class Discover {
		public static final String DISCOVER_DATASOURCES = "DISCOVER_DATASOURCES";
		public static final String DISCOVER_PROPERTIES = "DISCOVER_PROPERTIES";
		public static final String DBSCHEMA_CATALOGS = "DBSCHEMA_CATALOGS";
		public static final String MDSCHEMA_CUBES = "MDSCHEMA_CUBES";
		public static final String MDSCHEMA_DIMENSIONS = "MDSCHEMA_DIMENSIONS";
		public static final String MDSCHEMA_HIERARCHIES = "MDSCHEMA_HIERARCHIES";
		public static final String MDSCHEMA_LEVELS = "MDSCHEMA_LEVELS";
		public static final String MDSCHEMA_MEASURES = "MDSCHEMA_MEASURES";
		public static final String MDSCHEMA_MEMBERS = "MDSCHEMA_MEMBERS";
		public static final String MDSCHEMA_PROPERTIES = "MDSCHEMA_PROPERTIES";

		private Discover() {
		}
	}

	private static final String SOAP_NS = "http://schemas.xmlsoap.org/soap/envelope/";
	/** Errors and warnings inside a result (Analysis Services). */
	private static final String EXCEPTION_NS = "urn:schemas-microsoft-com:xml-analysis:exception";
	private static final String XMLA_NS = "urn:schemas-microsoft-com:xml-analysis";
	private static final String ROWSET_NS = "urn:schemas-microsoft-com:xml-analysis:rowset";
	private static final String XSI_NS = "http://www.w3.org/2001/XMLSchema-instance";

	private static final XMLInputFactory XML = createInputFactory();

	/** The JVM's default proxy selector as it is at each request (an application may change it after the client is built). */
	private static final java.net.ProxySelector CURRENT_DEFAULT_PROXY = new java.net.ProxySelector() {
		@Override
		public List<java.net.Proxy> select(URI uri) {
			java.net.ProxySelector current = java.net.ProxySelector.getDefault();
			return current == null || current == this ? List.of(java.net.Proxy.NO_PROXY) : current.select(uri);
		}

		@Override
		public void connectFailed(URI uri, java.net.SocketAddress address, IOException e) {
			java.net.ProxySelector current = java.net.ProxySelector.getDefault();
			if (current != null && current != this) {
				current.connectFailed(uri, address, e);
			}
		}
	};

	private final URI endpoint;
	private final HttpClient http;
	private final String authorization;
	private final Duration requestTimeout;
	private final AtomicLong requests = new AtomicLong();

	private XmlaClient(Builder b) {
		this.endpoint = b.endpoint;
		this.requestTimeout = b.requestTimeout;
		this.http = b.httpClient != null ? b.httpClient : client(b);
		this.authorization = b.user == null ? null
				: "Basic " + Base64.getEncoder().encodeToString((b.user + ":" + (b.password == null ? "" : b.password)).getBytes(StandardCharsets.UTF_8));
	}

	private static HttpClient client(Builder b) {
		HttpClient.Builder http = HttpClient.newBuilder().connectTimeout(b.connectTimeout).followRedirects(HttpClient.Redirect.NEVER).proxy(CURRENT_DEFAULT_PROXY);
		if (b.sslContext != null) {
			http.sslContext(b.sslContext);
		}
		return http.build();
	}

	public static Builder builder(URI endpoint) {
		return new Builder(endpoint);
	}

	/** Builds a client. Only the endpoint is required. */
	public static final class Builder {
		private final URI endpoint;
		private String user;
		private String password;
		private Duration connectTimeout = Duration.ofSeconds(30);
		private Duration requestTimeout;
		private HttpClient httpClient;
		private SSLContext sslContext;

		private Builder(URI endpoint) {
			this.endpoint = Objects.requireNonNull(endpoint);
		}

		/** HTTP Basic authentication. */
		public Builder basicAuth(String user, String password) {
			this.user = user;
			this.password = password;
			return this;
		}

		public Builder connectTimeout(Duration timeout) {
			this.connectTimeout = Objects.requireNonNull(timeout);
			return this;
		}

		/** The longest a request may take until its response begins; none by default. */
		public Builder requestTimeout(Duration timeout) {
			this.requestTimeout = timeout;
			return this;
		}

		/**
		 * An HTTP client of the caller's (TLS settings, a fixed proxy); the connect timeout is then the client's. Without
		 * one, the client uses the JVM's default proxy selector as it is at each request.
		 */
		public Builder httpClient(HttpClient client) {
			this.httpClient = client;
			return this;
		}

		/** The TLS context of the client built here (not with {@link #httpClient}); the JVM's default without one. */
		public Builder sslContext(SSLContext context) {
			this.sslContext = context;
			return this;
		}

		public XmlaClient build() {
			return new XmlaClient(this);
		}
	}

	public URI getEndpoint() {
		return endpoint;
	}

	/** How many requests this client has sent: for measurements and tests. */
	public long getRequestCount() {
		return requests.get();
	}

	// ---- Discover

	/**
	 * A Discover request, every row handed to {@code rows} as it is read.
	 *
	 * @param requestType  e.g. {@link Discover#MDSCHEMA_CUBES}
	 * @param restrictions column name to required value (e.g. {@code CATALOG_NAME}); empty for none
	 * @param properties   XMLA properties (e.g. {@code Catalog}); {@code Format} is set to {@code Tabular}
	 * @throws XmlaException for a SOAP fault, an error inside the result, an HTTP error or an unreadable response
	 */
	public void discover(String requestType, Map<String, String> restrictions, Map<String, String> properties, Consumer<Row> rows) {
		StringBuilder body = new StringBuilder(512);
		body.append("<Discover xmlns=\"").append(XMLA_NS).append("\"><RequestType>").append(escape(requestType)).append("</RequestType>");
		body.append("<Restrictions><RestrictionList>");
		appendElements(body, restrictions);
		body.append("</RestrictionList></Restrictions><Properties><PropertyList>");
		Map<String, String> props = new LinkedHashMap<>(properties == null ? Map.of() : properties);
		props.put("Format", "Tabular");
		appendElements(body, props);
		body.append("</PropertyList></Properties></Discover>");
		send("Discover", body, reader -> readRows(reader, rows));
	}

	/** A Discover request, all rows collected. */
	public List<Row> discover(String requestType, Map<String, String> restrictions, Map<String, String> properties) {
		List<Row> result = new ArrayList<>();
		discover(requestType, restrictions, properties, result::add);
		return result;
	}

	/** The catalogs (databases) of the server. */
	public List<Row> catalogs() {
		return discover(Discover.DBSCHEMA_CATALOGS, Map.of(), Map.of());
	}

	/** The cubes of a catalog. */
	public List<Row> cubes(String catalog) {
		return discover(Discover.MDSCHEMA_CUBES, Map.of("CATALOG_NAME", catalog), Map.of("Catalog", catalog));
	}

	/** The dimensions of a cube. */
	public List<Row> dimensions(String catalog, String cube) {
		return discover(Discover.MDSCHEMA_DIMENSIONS, cubeRestriction(catalog, cube), Map.of("Catalog", catalog));
	}

	/** The hierarchies of a cube. */
	public List<Row> hierarchies(String catalog, String cube) {
		return discover(Discover.MDSCHEMA_HIERARCHIES, cubeRestriction(catalog, cube), Map.of("Catalog", catalog));
	}

	/** The levels of a cube. */
	public List<Row> levels(String catalog, String cube) {
		return discover(Discover.MDSCHEMA_LEVELS, cubeRestriction(catalog, cube), Map.of("Catalog", catalog));
	}

	/** The measures of a cube. */
	public List<Row> measures(String catalog, String cube) {
		return discover(Discover.MDSCHEMA_MEASURES, cubeRestriction(catalog, cube), Map.of("Catalog", catalog));
	}

	/** The user-defined member properties of a cube's levels ({@code PROPERTY_TYPE} 1). */
	public List<Row> memberProperties(String catalog, String cube) {
		Map<String, String> r = cubeRestriction(catalog, cube);
		r.put("PROPERTY_TYPE", "1");
		return discover(Discover.MDSCHEMA_PROPERTIES, r, Map.of("Catalog", catalog));
	}

	private static Map<String, String> cubeRestriction(String catalog, String cube) {
		Map<String, String> r = new LinkedHashMap<>();
		r.put("CATALOG_NAME", catalog);
		r.put("CUBE_NAME", cube);
		return r;
	}

	// ---- Execute

	/**
	 * Executes an MDX statement; the result's axes and cells are handed to {@code handler} as they are read.
	 *
	 * @param catalog the catalog the statement runs in, null for the server's default
	 * @throws XmlaException for a SOAP fault (an MDX error, for example), an error inside the result, an HTTP error or an unreadable
	 *                       response
	 */
	public void execute(String catalog, String mdx, CellSetHandler handler) {
		StringBuilder body = new StringBuilder(mdx.length() + 512);
		body.append("<Execute xmlns=\"").append(XMLA_NS).append("\"><Command><Statement>").append(escape(mdx)).append("</Statement></Command>");
		body.append("<Properties><PropertyList>");
		Map<String, String> props = new LinkedHashMap<>();
		if (catalog != null) {
			props.put("Catalog", catalog);
		}
		props.put("Format", "Multidimensional");
		props.put("AxisFormat", "TupleFormat");
		appendElements(body, props);
		body.append("</PropertyList></Properties></Execute>");
		send("Execute", body, reader -> readCellSet(reader, handler));
	}

	// ---- transport

	@FunctionalInterface
	private interface ResponseReader {
		void read(XMLStreamReader reader) throws XMLStreamException;
	}

	private void send(String method, StringBuilder payload, ResponseReader responseReader) {
		String envelope = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><soap:Envelope xmlns:soap=\"" + SOAP_NS + "\"><soap:Body>" + payload
				+ "</soap:Body></soap:Envelope>";
		HttpRequest.Builder request = HttpRequest.newBuilder(endpoint).header("Content-Type", "text/xml; charset=utf-8")
				.header("SOAPAction", "\"" + XMLA_NS + ":" + method + "\"").POST(HttpRequest.BodyPublishers.ofString(envelope, StandardCharsets.UTF_8));
		if (authorization != null) {
			request.header("Authorization", authorization);
		}
		if (requestTimeout != null) {
			request.timeout(requestTimeout);
		}
		requests.incrementAndGet();
		HttpResponse<InputStream> response;
		try {
			response = http.send(request.build(), HttpResponse.BodyHandlers.ofInputStream());
		} catch (IOException e) {
			throw new XmlaException("XMLA request to " + endpoint + " failed: " + e.getMessage(), e);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new XmlaException("XMLA request to " + endpoint + " interrupted", e);
		}
		try (InputStream in = response.body()) {
			String type = response.headers().firstValue("Content-Type").orElse("");
			if (response.statusCode() >= 300 && response.statusCode() < 400) {
				// not followed: the login would go along to wherever it leads
				throw XmlaException.http(response.statusCode(),
						"the server redirects to " + response.headers().firstValue("Location").orElse("another address") + "; use that address if it is right");
			}
			if (response.statusCode() >= 400 && !type.contains("xml")) {
				throw XmlaException.http(response.statusCode(), new String(in.readNBytes(2000), StandardCharsets.UTF_8));
			}
			XMLStreamReader reader = XML.createXMLStreamReader(in);
			try {
				FaultCheckingReader checked = new FaultCheckingReader(reader, response.statusCode());
				responseReader.read(checked);
				checked.requireAnswer();
			} finally {
				reader.close();
			}
		} catch (XMLStreamException e) {
			throw new XmlaException("Unreadable XMLA response from " + endpoint + ": " + e.getMessage(), e);
		} catch (IOException e) {
			throw new XmlaException("XMLA response from " + endpoint + " broke off: " + e.getMessage(), e);
		}
	}

	/**
	 * Raises an error as soon as the reader meets one, wherever the response reader is: a SOAP fault, or an error Analysis
	 * Services reports inside a result that began well, with HTTP status 200 (elements of the namespace {@link #EXCEPTION_NS}).
	 */
	private static final class FaultCheckingReader extends javax.xml.stream.util.StreamReaderDelegate {
		private final int status;
		private boolean envelope;

		FaultCheckingReader(XMLStreamReader reader, int status) {
			super(reader);
			this.status = status;
		}

		@Override
		public int next() throws XMLStreamException {
			int event = super.next();
			if (event == XMLStreamConstants.START_ELEMENT) {
				String name = getLocalName();
				if (SOAP_NS.equals(getNamespaceURI())) {
					envelope |= "Envelope".equals(name);
					if ("Fault".equals(name)) {
						throw readFault(getParent(), status);
					}
				} else if (EXCEPTION_NS.equals(getNamespaceURI()) && ("Exception".equals(name) || "Error".equals(name))) {
					throw readError(getParent(), status);
				}
			}
			return event;
		}

		/** As the parent's, but through {@link #next()}, so that no error is passed over. */
		@Override
		public int nextTag() throws XMLStreamException {
			int event = next();
			while (event == XMLStreamConstants.SPACE || event == XMLStreamConstants.COMMENT || event == XMLStreamConstants.PROCESSING_INSTRUCTION
					|| (event == XMLStreamConstants.CHARACTERS || event == XMLStreamConstants.CDATA) && isWhiteSpace()) {
				event = next();
			}
			if (event != XMLStreamConstants.START_ELEMENT && event != XMLStreamConstants.END_ELEMENT) {
				throw new XMLStreamException("expected a start or end tag", getLocation());
			}
			return event;
		}

		/** An error status or an XML document that is no SOAP answer (a proxy's login page) is not an empty result. */
		void requireAnswer() {
			if (status >= 400) {
				throw XmlaException.http(status, null);
			}
			if (!envelope) {
				throw new XmlaException("The response is no XMLA answer (no SOAP envelope)");
			}
		}
	}

	/** Reads on from an Exception or Error element to the first Error's description; a result has at most one such block. */
	private static XmlaException readError(XMLStreamReader r, int status) throws XMLStreamException {
		while (true) {
			if (r.getEventType() == XMLStreamConstants.START_ELEMENT && "Error".equals(r.getLocalName())) {
				String description = r.getAttributeValue(null, "Description");
				return new XmlaException(r.getAttributeValue(null, "ErrorCode"), description != null ? description : "error in the result", null, status);
			}
			if (!r.hasNext()) {
				return new XmlaException(null, "error in the result", null, status);
			}
			r.next();
		}
	}

	private static XmlaException readFault(XMLStreamReader r, int status) throws XMLStreamException {
		String code = null;
		String string = null;
		StringBuilder detail = new StringBuilder();
		int depth = 1;
		while (depth > 0 && r.hasNext()) {
			int event = r.next();
			if (event == XMLStreamConstants.START_ELEMENT) {
				String name = r.getLocalName();
				if (depth == 1 && name.equals("faultcode")) {
					code = r.getElementText().strip();
				} else if (depth == 1 && name.equals("faultstring")) {
					string = r.getElementText().strip();
				} else {
					depth++;
				}
			} else if (event == XMLStreamConstants.END_ELEMENT) {
				depth--;
			} else if (event == XMLStreamConstants.CHARACTERS && depth > 1) {
				String text = r.getText().strip();
				if (!text.isEmpty()) {
					detail.append(detail.length() > 0 ? " " : "").append(text);
				}
			}
		}
		return new XmlaException(code, string != null ? string : "SOAP fault", detail.toString(), status);
	}

	// ---- response parsing

	private static void readRows(XMLStreamReader r, Consumer<Row> rows) throws XMLStreamException {
		while (r.hasNext()) {
			if (r.next() == XMLStreamConstants.START_ELEMENT && "row".equals(r.getLocalName()) && ROWSET_NS.equals(r.getNamespaceURI())) {
				Map<String, String> values = new LinkedHashMap<>();
				while (r.nextTag() == XMLStreamConstants.START_ELEMENT) {
					String column = XmlNames.decode(r.getLocalName());
					values.put(column, readText(r));
				}
				rows.accept(new Row(values));
			}
		}
	}

	/** The text inside the current element (nested elements' text included), the reader left on its end tag. */
	private static String readText(XMLStreamReader r) throws XMLStreamException {
		StringBuilder text = new StringBuilder();
		int depth = 1;
		while (depth > 0) {
			int event = r.next();
			switch (event) {
				case XMLStreamConstants.START_ELEMENT -> depth++;
				case XMLStreamConstants.END_ELEMENT -> depth--;
				case XMLStreamConstants.CHARACTERS, XMLStreamConstants.CDATA, XMLStreamConstants.SPACE -> text.append(r.getText());
				default -> {
				}
			}
		}
		return text.toString();
	}

	private static void readCellSet(XMLStreamReader r, CellSetHandler handler) throws XMLStreamException {
		List<Integer> axisSizes = new ArrayList<>();
		boolean axesReported = false;
		while (r.hasNext()) {
			if (r.next() != XMLStreamConstants.START_ELEMENT) {
				continue;
			}
			switch (r.getLocalName()) {
				case "Axis" -> {
					String name = r.getAttributeValue(null, "name");
					int axis = "SlicerAxis".equals(name) ? CellSetHandler.SLICER : axisNumber(name, axisSizes.size());
					int size = readAxis(r, axis, handler);
					if (axis != CellSetHandler.SLICER) {
						axisSizes.add(size);
					}
				}
				case "CellData" -> {
					if (!axesReported) {
						handler.axesDone(axisSizes.stream().mapToInt(Integer::intValue).toArray());
						axesReported = true;
					}
				}
				case "Cell" -> readCell(r, handler);
				default -> {
				}
			}
		}
		if (!axesReported) {
			handler.axesDone(axisSizes.stream().mapToInt(Integer::intValue).toArray());
		}
	}

	private static int axisNumber(String name, int fallback) {
		if (name != null && name.startsWith("Axis")) {
			try {
				return Integer.parseInt(name.substring(4));
			} catch (NumberFormatException e) {
				// fall through
			}
		}
		return fallback;
	}

	/** Reads one Axis element (the reader on its start tag) and returns its number of tuples. */
	private static int readAxis(XMLStreamReader r, int axis, CellSetHandler handler) throws XMLStreamException {
		int position = 0;
		int depth = 1;
		List<Member> members = null;
		while (depth > 0) {
			int event = r.next();
			if (event == XMLStreamConstants.START_ELEMENT) {
				String name = r.getLocalName();
				if (name.equals("Tuple")) {
					members = new ArrayList<>(2);
					depth++;
				} else if (name.equals("Member") && members != null) {
					members.add(readMember(r));
				} else {
					depth++;
				}
			} else if (event == XMLStreamConstants.END_ELEMENT) {
				if (r.getLocalName().equals("Tuple") && members != null) {
					handler.tuple(axis, position++, members);
					members = null;
				}
				depth--;
			}
		}
		return position;
	}

	private static Member readMember(XMLStreamReader r) throws XMLStreamException {
		String hierarchy = r.getAttributeValue(null, "Hierarchy");
		String uniqueName = null;
		String caption = null;
		String levelName = null;
		int levelNumber = -1;
		Map<String, String> properties = new LinkedHashMap<>();
		while (r.nextTag() == XMLStreamConstants.START_ELEMENT) {
			String name = XmlNames.decode(r.getLocalName());
			String value = readText(r);
			switch (name) {
				case "UName" -> uniqueName = value;
				case "Caption" -> caption = value;
				case "LName" -> levelName = value;
				case "LNum" -> {
					try {
						levelNumber = Integer.parseInt(value.trim());
					} catch (NumberFormatException e) {
						levelNumber = -1;
					}
				}
				default -> properties.put(name, value);
			}
		}
		return new Member(hierarchy, uniqueName, caption, levelName, levelNumber, properties);
	}

	private static void readCell(XMLStreamReader r, CellSetHandler handler) throws XMLStreamException {
		String ordinalText = r.getAttributeValue(null, "CellOrdinal");
		long ordinal = ordinalText == null ? -1 : Long.parseLong(ordinalText.trim());
		Object value = null;
		String formatted = null;
		while (r.nextTag() == XMLStreamConstants.START_ELEMENT) {
			String name = r.getLocalName();
			if (name.equals("Value")) {
				String type = r.getAttributeValue(XSI_NS, "type");
				boolean nil = "true".equals(r.getAttributeValue(XSI_NS, "nil"));
				value = readValue(r, type);
				value = nil ? null : value;
			} else if (name.equals("FmtValue")) {
				formatted = readText(r);
			} else {
				readText(r);
			}
		}
		handler.cell(ordinal, value, formatted);
	}

	/** A cell's value; a cell the server couldn't calculate has an Error element instead, and gives {@code #ERR: <description>}. */
	private static Object readValue(XMLStreamReader r, String type) throws XMLStreamException {
		StringBuilder text = new StringBuilder();
		String error = null;
		while (r.next() != XMLStreamConstants.END_ELEMENT) {
			if (r.getEventType() == XMLStreamConstants.START_ELEMENT) {
				if ("Error".equals(r.getLocalName())) {
					error = "#ERR";
					while (r.nextTag() == XMLStreamConstants.START_ELEMENT) {
						boolean description = "Description".equals(r.getLocalName());
						String t = readText(r);
						error = description ? "#ERR: " + t.strip() : error;
					}
				} else {
					text.append(readText(r));
				}
			} else if (r.isCharacters()) {
				text.append(r.getText());
			}
		}
		return error != null ? error : typed(type, text.toString());
	}

	/** A value typed by its {@code xsi:type}. */
	static Object typed(String xsiType, String text) {
		if (text == null) {
			return null;
		}
		String type = xsiType == null ? "" : xsiType.substring(xsiType.indexOf(':') + 1);
		try {
			return switch (type) {
				case "double", "float", "decimal" -> Double.valueOf(text.trim());
				case "int", "integer", "long", "short", "byte", "unsignedInt", "unsignedLong", "unsignedShort", "unsignedByte" -> Long.valueOf(text.trim());
				case "boolean" -> Boolean.valueOf(text.trim());
				default -> text;
			};
		} catch (NumberFormatException e) {
			return text;
		}
	}

	// ---- helpers

	private static void appendElements(StringBuilder body, Map<String, String> values) {
		if (values == null) {
			return;
		}
		for (Map.Entry<String, String> e : values.entrySet()) {
			if (e.getValue() != null) {
				body.append('<').append(e.getKey()).append('>').append(escape(e.getValue())).append("</").append(e.getKey()).append('>');
			}
		}
	}

	static String escape(String s) {
		StringBuilder out = new StringBuilder(s.length() + 16);
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			switch (c) {
				case '<' -> out.append("&lt;");
				case '>' -> out.append("&gt;");
				case '&' -> out.append("&amp;");
				case '"' -> out.append("&quot;");
				case '\'' -> out.append("&apos;");
				default -> out.append(c);
			}
		}
		return out.toString();
	}

	private static XMLInputFactory createInputFactory() {
		XMLInputFactory f = XMLInputFactory.newFactory();
		// a server's answer is data: no DTDs, no external entities
		f.setProperty(XMLInputFactory.SUPPORT_DTD, false);
		f.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
		f.setProperty(XMLInputFactory.IS_COALESCING, true);
		f.setProperty(XMLInputFactory.IS_NAMESPACE_AWARE, true);
		return f;
	}
}
