# joc-core

Implementation help and value classes for JOC callers and drivers. Package `com.proclos.joc.core`; depends on `joc-api` and ICU4J.

- **Value classes**: `Cell`, `CellLoadContext`, `CellExportContext`, `ConnectionConfiguration`, `ConnectionInfo`, `CubeInfo`, `DatabaseInfo`, `DimensionInfo`, `PathKey`, `Rule`, `UserInfo`.
- **Element tree**: `ElementTree` (an in-memory element tree with hooks for the key function and lazily loaded attribute values), `TreeDimension` (an `IDimension` over it), `TreeElement`, `TreeAttribute`, `TreeConsolidation`, and `IcuKeys`.

Licence: GNU Lesser General Public License, version 2.1 or later (`LICENSE`); origin and copyright: `NOTICE`.
