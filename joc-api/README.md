# joc-api

The JOC ("Java OLAP Connectivity") API: the interfaces, exceptions and the driver registry (`JocDriver`, `JocDriverManager`, `JocUrl`, `JocConnectionProperties`, `JocCapability`) that colibri and its OLAP drivers program against, like `java.sql` for JDBC. Package `com.proclos.joc`; no dependencies beyond the JDK.

The value classes and the implementation help for drivers are in `joc-core`. The contract, how drivers are found and how to write one: colibri's `resource/doc/joc-architecture.md`.

Licence: GNU Lesser General Public License, version 2.1 or later (`LICENSE`); origin and copyright: `NOTICE`.
