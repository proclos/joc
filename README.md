# JOC (Java OLAP Connectivity)

JOC is to OLAP servers what JDBC is to SQL databases: one Java API for databases, cubes, dimensions, elements and
cells, and drivers that implement it for a backend. A program writes against the API and picks the backend with a
URL; the driver is a jar on the class path.

```java
JocConnectionProperties props = JocConnectionProperties.empty()
        .with(JocConnectionProperties.USER, "admin")
        .with(JocConnectionProperties.PASSWORD, secret);
IConnection connection = JocDriverManager.getConnection("joc:palo://localhost:7777", props);
try {
    connection.open();
    IDatabase database = connection.getDatabaseByName("Demo");
    ICube cube = database.getCubeByName("Sales");
    for (IDimension dimension : cube.getDimensions()) {
        System.out.println(dimension.getName() + ": " + dimension.getRootElements().length + " roots");
    }
    if (connection.supports(JocCapability.WRITE)) {
        // load cells, add elements, ...
    }
} finally {
    connection.close();
}
```

## Modules

One Maven project, one version, one module per artefact. Java 25.

| Module | Package | What | Depends on | Licence |
|---|---|---|---|---|
| `joc-api` | `com.proclos.joc` | the interfaces, exceptions and the driver registry | the JDK only | LGPL-2.1-or-later |
| `joc-core` | `com.proclos.joc.core` | value classes and help for writing a driver (an in-memory element tree) | `joc-api`, ICU4J | LGPL-2.1-or-later |
| `joc-palo` | `com.proclos.joc.palo` | the driver of a Palo server, `joc:palo://host:port` | `joc-core`, fastcsv, the OpenTelemetry API, log4j-api | LGPL-2.1-or-later |
| `joc-xmla` | `com.proclos.joc.xmla` | the driver of an XMLA server (read-only), `joc:xmla:<endpoint URL>`; its XMLA client `com.proclos.joc.xmla.client` needs the JDK only | `joc-core`, log4j-api (both optional for the client alone) | MIT OR Apache-2.0 |
| `joc-flux-http` | `com.proclos.joc.fluxhttp` | the driver of a [fluxolap](https://github.com/vherolf/fluxolap) server over its JSON REST API, `joc:flux-http://host:port` | `joc-core`, Jackson | MIT OR Apache-2.0 |

Build and install into the local Maven repository: `mvn install`. Then depend on `joc-api` (and `joc-core` where you
use its value classes) and add the drivers you need, best as `runtime` dependencies, so that no code names a driver
class:

```xml
<dependency>
    <groupId>com.proclos</groupId>
    <artifactId>joc-api</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>
<dependency>
    <groupId>com.proclos</groupId>
    <artifactId>joc-palo</artifactId>
    <version>1.0.0-SNAPSHOT</version>
    <scope>runtime</scope>
</dependency>
```

## The API

Everything is in one package, `com.proclos.joc`, as `java.sql` is.

- **The object model**: `IConnection` → `IDatabase` → `ICube` and `IDimension` → `IElement`, with `IAttribute`,
  `IConsolidation` (parent, child, weight), `ICell` and the exporters (`ICellsExporter`, read one cell at a time). The
  `I…Info` interfaces describe a server, database, cube or dimension.
- **Names and captions**: an element's name identifies it; `IElement.getCaption()` is what to show, the name by
  default. A backend whose names are identifiers gives its caption there (XMLA: `[Store].[USA].[CA]` is shown as
  `CA`).
- **Consolidations**: `IDimension.updateConsolidations` replaces the dimension's whole structure (the Palo server
  replaces only the children of the parents given); `IDimension.addConsolidations` adds links and keeps the rest.
- **Exceptions**, all unchecked:
    - `OlapException`: an error the OLAP server reported (code, message, description, reason);
    - `JocException`: an error of the client side (wrong arguments, a missing element, no driver for a URL);
    - `JocUnsupportedException` (a `JocException`): a method of a capability the backend lacks; it names the
      capability (`getCapability()`);
    - `OlapReadCancelledException`: a read stopped by its `ReadControl` (time limit or cancel).
- **Optional features are capabilities**, reached through default methods, not casts. Callers ask the object
  (`supports(...)`), never check its class. Optimisations and hints (`getLastModified`, `reserveCells`,
  `IDimension.preloadAttributes`, `ICellsExporter.getCellCountHint`) are plain default methods that a driver may
  ignore.

### Capabilities

`JocCapability` lists what a backend may or may not offer:

| Capability | What it covers | flux-http | palo | xmla |
|---|---|---|---|---|
| `WRITE` | writes of data and structure | ✓ | ✓ | |
| `RULES` | cube rules (`addRule`, `getRules`, …) | | ✓ | |
| `BACKUP_RESTORE` | `IDatabase.backup`, `IConnection.restoreDatabase` | ✓ | ✓ | |
| `LOCAL_FILES` | the file names of backup and restore are paths on the client's machine (the driver writes and reads the file); without it they are paths on the server | ✓ | | |
| `ENGINE_STATISTICS` | `IConnection.getEngineStatistics()` | ✓ | | |
| `USER_INFO` | `IConnection.getUserInfo` | | ✓ | |
| `PLANNING` | `writePlanCell`, `copySlice`, `rollbackLock`, `getLocks` | | | |
| `VIRTUAL_ELEMENTS` | elements that exist only for a read, summed by the engine | | | |
| `EXPLICIT_ELEMENT_IDS` | `addElements(names, types, ids)` | | | |
| `READ_ONLY_DATABASES` | `IDatabase.setReadOnly` | | | |
| `EMBEDDED` | the engine runs in this process | | | |

The last five are for drivers of engines that offer them; none of the drivers here does. Three levels, each at most
what the one above allows:

- `JocDriver.capabilities()`: what the driver can offer at most, known before a connection exists;
- `IConnection.capabilities()` / `supports(c)`: what this connection offers (a server may offer less than its driver);
- `IDatabase.supports(c)`, `ICube.supports(c)`: the connection's, without the writes (`WRITE`, `PLANNING`,
  `EXPLICIT_ELEMENT_IDS`) while the database is read-only.

Methods of a missing capability throw `JocUnsupportedException`. Reads that only list answer empty instead:
`getRules()` of a backend without rules is no rules.

## Drivers and URLs

- **URL**: `joc:<driver>:<rest>`; `JocUrl` builds and splits them.
- **`JocDriverManager.getConnection(url, properties)`** finds the first driver that accepts the URL. Drivers are
  found through `META-INF/services/com.proclos.joc.JocDriver` (`ServiceLoader`, through the thread's context class
  loader and the manager's own); a driver that fails to load is logged and skipped, and a lookup that found nothing is
  not kept, so the next use looks again. `register(driver)` and `deregister` add or remove drivers by hand (asked
  before the discovered ones, the latest first). `shutdown()` shuts every driver down; `rediscover()` looks again.
- **Driver folder**: drivers can also come as jars in a folder named by `-Djoc.drivers.dir` (or `JOC_DRIVERS_DIR`),
  for an application whose class path is fixed at build time. Each jar gets a class loader whose parent is
  `JocDriverManager`'s, so it shares the JOC API with the application. It must name the JOC API version it was built
  against in its manifest (`JOC-API-Version`), and it is loaded only for the same major version and a minor version no
  newer than `JocDriverManager.apiVersion()`. A driver class also on the class path is taken from there. Jars that
  are not loaded are listed in `rejectedDrivers()` with the reason.
- **A driver that can't serve** throws `JocDriverUnavailableException` from `connect` (with a `state` such as
  `unlicensed`), so the application can fall back to another driver; `JocDriver.check(url, properties)` asks the same
  without connecting, and `JocDriver.details()` gives what a status page shows about a driver (both do nothing by
  default).
- **`JocConnectionProperties`**: what the URL doesn't say. Standard keys `user`, `password`, `timeout`,
  `sslPreferred`, `client`, `clientDescription`; each driver documents its own. Immutable (`with` returns a copy);
  `toString()` hides the password.
- **Instances, as with JDBC**: `connect` hands out a new connection and whoever got it closes it
  (`IConnection.close()`). Whether it comes open is the driver's choice: call `open()`, which does nothing on an open
  connection.

| | flux-http (`FluxHttpDriver`) | palo (`PaloDriver`) | xmla (`XmlaDriver`) |
|---|---|---|---|
| URL | `joc:flux-http://host:port`, or `joc:flux-http:https://host/prefix` behind a TLS proxy | `joc:palo://host:port` (port 7777 if omitted) | `joc:xmla:<endpoint URL>`, e.g. `joc:xmla:https://server/xmla` |
| Connection | a new one per `connect`, unopened; `close()` forgets the server's lists (no session over HTTP) | a new one per `connect`, unopened; `close()` logs out | a new one per `connect`, unopened; `close()` forgets the catalogs (no session over HTTP) |
| Own properties | `batch` (cells or elements per write request; default 100,000); `timeout` limits each request, a streamed read only until it starts | `preload`, `preload-delay`, `acceptGzip`, `reuseSockets` (the last two apply to the whole process) | `max-cells` (the most cells one query of a read returns; default 100,000) |

**flux-http** talks to a `fluxolap-server` over its JSON REST API. Dimension trees are read whole, streamed, and kept
until the next write; base cells are exported as NDJSON read line by line, aggregated reads are queries sliced along
the largest dimensions above 1,000,000 combinations (the server's limit per query); writes go in batches (`add` mode
for adding to existing values). The server keeps writes in memory until `save` (`POST .../save`). Backups are the
database file on the client's disk. The server has no authentication: make it reachable by its clients only. Needs a
fluxolap server with `save`, add mode, plain writes and area clears (since vherolf/fluxolap#3).

**xmla** reads any XMLA server. A catalog is a database; three Discover requests read its cubes, dimensions and
member properties. A dimension is its default hierarchy's members, loaded with one MDX query; element names are member
unique names, the caption is the member's caption (also the attribute `Name`), member properties are attributes.
Cells are read with the area's sets cross-joined on one axis; above `max-cells` the largest sets are split and the
slices read one after the other. Every write fails with a `JocUnsupportedException`.

**palo** speaks the Palo server's HTTP/CSV protocol (derived from Jedox's palojlib): sessions, gzip, socket reuse,
retry on I/O failure and a new login when the session expires.

### Writing a driver

Implement `JocDriver` and the object model, or extend `joc-core`'s classes: `TreeDimension` is a complete in-memory
`IDimension` over an `ElementTree` (reads from the tree; writes go to the backend first, then into the tree), with a
key function for names (`IcuKeys.key` folds case and Unicode form, so `Straße`, `STRASSE` and `strasse` are one
element) and an `AttributeSource` for attribute values loaded lazily. List the class in
`META-INF/services/com.proclos.joc.JocDriver` and declare the driver's capabilities; read-only backends declare no
`WRITE` and throw `JocUnsupportedException` from the writes. The LGPL of `joc-api` lets a driver under another licence
be written against it, as a JDBC driver is written against `java.sql`.

## Tests

`mvn verify` runs the unit tests. The tests against real servers are skipped unless an environment variable names
one:

- `FLUXOLAP_SERVER`: the path of a `fluxolap-server` binary; `FluxHttpDriverTest` starts it on 127.0.0.1 with a data
  directory of its own. CI runs it with the binary of the published image `ghcr.io/vherolf/fluxolap:latest`.
- `PALO_SERVER` (`host:port`, user admin/admin) and `PALO_SHARED` (`local path:path on the server`, a directory both
  see): a Palo server, for `PaloServerTest`, which creates and deletes databases called `JocTest…` only.
- `XMLA_TEST_URL`: the XMLA endpoint of Mondrian's FoodMart sample (eMondrian Community), for `XmlaServerTest`.

## Licence

Each module has its licence text and, where needed, a `NOTICE` (both also in the jar's `META-INF`); see
[LICENSE](LICENSE). `joc-api`, `joc-core` and `joc-palo` are under the LGPL 2.1 or later; parts of them derive from
Jedox's palojlib (Copyright 2008–2013 Jedox AG), which Jedox AG relicensed under the LGPL (their `NOTICE` files say
more). `joc-xmla` and `joc-flux-http` are under MIT OR Apache-2.0, at your option; written new, no third-party code.
