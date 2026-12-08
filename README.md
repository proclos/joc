# JOC (Java OLAP Connectivity)

OLAP drivers like JDBC drivers. One Maven project, one version, one module per artefact:

| Module | Package | What | Licence |
|---|---|---|---|
| `joc-api` | `com.proclos.joc` | the interfaces, exceptions and the driver registry; the JDK only | LGPL-2.1-or-later |
| `joc-core` | `com.proclos.joc.core` | value classes and implementation help for drivers (element tree); `joc-api`, ICU4J | LGPL-2.1-or-later |
| `joc-palo` | `com.proclos.joc.palo` | the Palo/Jedox driver, `joc:palo://host:port` | LGPL-2.1-or-later |
| `joc-xmla` | `com.proclos.joc.xmla` | an XMLA client (JDK only) and the XMLA driver, `joc:xmla:<URL>`; driver dependencies optional | MIT OR Apache-2.0 |
| `joc-flux-http` | `com.proclos.joc.fluxhttp` | the driver of a fluxolap server over its JSON REST API, `joc:flux-http://host:port`; `joc-core`, Jackson | MIT OR Apache-2.0 |

The embedded fluxolap driver (`joc-flux`) lives in colibri, beside the engine it embeds; `joc-flux-http` reaches the same engine as a separate server. Colibri uses this repository as a
git submodule (`joc/`) in its Maven build. Build alone: `mvn install` (Java 25).

The architecture (the API's contract, capabilities, how drivers are found, writing a driver) is documented in colibri's
`resource/doc/joc-architecture.md`.
