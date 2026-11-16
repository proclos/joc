# joc-xmla

An XMLA client and the JOC driver of XMLA servers built on it.

- **The client** (`com.proclos.joc.xmla.client`): plain Java, nothing beyond the JDK. Usable without JOC: the module's dependencies (`joc-core`, the Log4j API) are optional, so a program that only uses the client gets none of them.
- **The driver** (`com.proclos.joc.xmla`): URL `joc:xmla:<endpoint URL>`, read-only, found through `META-INF/services/com.proclos.joc.JocDriver`. A program that uses it adds `joc-core` (and with it `joc-api`) and the Log4j API itself.

Licence: MIT OR Apache-2.0, at your option (`LICENSE-MIT`, `LICENSE-APACHE`).

## The client

A small Java client for XML for Analysis (XMLA) servers: `Discover` (metadata rowsets) and `Execute` (MDX), with
the responses read while they arrive (StAX), so a large dimension or cell set never sits in memory as a DOM. Plain
Java 17, no dependencies beyond the JDK.

```java
XmlaClient client = XmlaClient.builder(URI.create("http://localhost:8080/emondrian/xmla"))
        .basicAuth("user", "password")          // optional
        .requestTimeout(Duration.ofMinutes(5))  // optional
        .build();

List<Row> cubes = client.cubes("FoodMart");
List<Row> properties = client.memberProperties("FoodMart", "Sales");

client.execute("FoodMart",
        "SELECT {} ON 0, [Store].[Store Name].MEMBERS DIMENSION PROPERTIES [Store].[Store Name].[Store Type] ON 1 FROM [Sales]",
        new CellSetHandler() {
            @Override
            public void tuple(int axis, int position, List<Member> members) {
                Member m = members.get(0);
                System.out.println(m.uniqueName() + " " + m.property("Store Type"));
            }

            @Override
            public void cell(long ordinal, Object value, String formatted) {
            }
        });
```

- **Discover**: `discover(requestType, restrictions, properties, rowConsumer)` for any rowset, and shortcuts for
  catalogs, cubes, dimensions, hierarchies, levels, measures and member properties. Column names come decoded
  (`Store_x0020_Type` → `Store Type`).
- **Execute**: `execute(catalog, mdx, handler)`; the handler gets every tuple of every axis (with the member
  properties the query asked for), then the cells in ordinal order, values typed by their `xsi:type`.
- **Errors**: a SOAP fault, an HTTP error or an unreadable response is an `XmlaException` (unchecked).
- **Thread-safe**: one client per endpoint and user, shared freely.

## Tested against

- eMondrian Community (Mondrian), FoodMart sample.
- Eclipse Daanse (its PostgreSQL image), a small catalog of its own: hierarchies, member properties, cells.

The tests in `XmlaServerTest` run against a server named by `XMLA_TEST_URL`; without it they are skipped.

## Licence

Licensed under either of the [MIT License](LICENSE-MIT) or the [Apache License, Version 2.0](LICENSE-APACHE), at
your option (`SPDX-License-Identifier: MIT OR Apache-2.0`).
