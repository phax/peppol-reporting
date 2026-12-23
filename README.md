# peppol-reporting

<!-- ph-badge-start -->
[![Sonatype Central](https://maven-badges.sml.io/sonatype-central/com.helger.peppol/peppol-reporting-parent-pom/badge.svg)](https://maven-badges.sml.io/sonatype-central/com.helger.peppol/peppol-reporting-parent-pom/) [![javadoc](https://javadoc.io/badge2/com.helger.peppol/peppol-reporting-testfiles/javadoc.svg)](https://javadoc.io/doc/com.helger.peppol/peppol-reporting-testfiles)

> If this project saved you some time or made your day a little easier, a star would mean a lot — it helps others find it too.
<!-- ph-badge-end -->

Peppol Reporting support library.
Peppol Reporting is the process of collecting, aggregating and transmitting Peppol Reports to OpenPeppol.

peppol-reporting is part of my Peppol solution stack.
See https://github.com/phax/peppol for other components and libraries in that area.

This library supports the following reports:
* Peppol Transaction Statistics Report 1.0.1 (March 2023)
    * Specification link: https://docs.peppol.eu/edelivery/specs/reporting/tsr/
* Peppol End User Statistics Report 1.1.0 (June 2023)
    * Specification link: https://docs.peppol.eu/edelivery/specs/reporting/eusr/
* OpenPeppol Operational Guideline for Reporting implementation: https://docs.peppol.eu/edelivery/

This library does not deal with the transmission of Reports.
That needs to be done with [phase4](https://github.com/phax/phase4) or another AS4 solution.
See the [phase4 Wiki](https://github.com/phax/phase4/wiki/Profile-Peppol#special-handling-for-peppol-reporting) for detailed guidance on integration with this project.

This library requires Java 17 and Maven to build.

# How to use it

This library offers a Java domain model for EUSR and TSR reports.

*Note*: phase4 v2.2.2 and onwards has direct support for this project.

## Overview images

![Data collection on sending](https://github.com/phax/peppol-reporting/blob/main/docs/collection-sending.png)

![Data collection on receiving](https://github.com/phax/peppol-reporting/blob/main/docs/collection-receiving.png)

![Report creation and transmission](https://github.com/phax/peppol-reporting/blob/main/docs/creation-and-transmission.png)

## Data collection

Data collection needs to happen inside your Access Point instances.

The data for reporting needs to be collected in instances of class `PeppolReportingItem`.
For each sent or received Peppol transmission, such a `PeppolReportingItem` needs to be collected, and persisted.

Each `PeppolReportingItem` consists of the following elements:
* `OffsetDateTime m_aExchangeDTUTC` - timing of the exchange in UTC; for TSR and EUSR
* `EReportingDirection m_eDirection` - direction of the exchange; for TSR and EUSR
* `String m_sC2ID` - Peppol Seat ID of C2; for TSR only
* `String m_sC3ID` - Peppol Seat ID of C3; for TSR only
* `String m_sDocTypeIDScheme` and `String m_sDocTypeIDValue` - Document Type ID of the exchange; for TSR and EUSR
* `String m_sProcessIDScheme` and `String m_sProcessIDValue` - Process ID of the exchange; for TSR and EUSR
* `String m_sTransportProtocol` - the transport protocol used; for TSR only
* `String m_sC1CountryCode` - the country code of C1; for TSR and EUSR
* `String m_sC4CountryCode` - the country code of C4 - only required for received messages; for TSR and EUSR
* `String m_sEndUserID` - the end user ID to aggregate on - this ID is **not** part of any report; for EUSR only

To facilitate this collection, the submodule `peppol-reporting-api` exists.

### JSON serialization

To transfer `PeppolReportingItem` objects over the wire, the class `PeppolReportingJsonHelper` (in the submodule `peppol-reporting-api`) provides a default JSON serialization:

```java
final String sJson = PeppolReportingJsonHelper.toJsonString (aReportingItem);
final PeppolReportingItem aReadBack = PeppolReportingJsonHelper.toDomain (sJson);
```

Each created JSON object contains the field `version` with the value `1`, so that the layout can be extended in a backwards compatible way later on.
Reading a JSON object with an unsupported layout version throws an `IllegalArgumentException`.
An example serialization looks like this:

```json
{
  "version":1,
  "exchangedt":"2026-09-04T10:15:30.123Z",
  "direction":"send",
  "c2id":"POP000001",
  "c3id":"POP000002",
  "dtidscheme":"busdox-docid-qns",
  "dtidvalue":"urn:oasis:names:specification:ubl:schema:xsd:Invoice-2::Invoice##urn:cen.eu:en16931:2017#compliant#urn:fdc:peppol.eu:2017:poacc:billing:3.0::2.1",
  "procidscheme":"cenbii-procid-ubl",
  "procidvalue":"urn:fdc:peppol.eu:2017:poacc:billing:01:1.0",
  "transportid":"peppol-transport-as4-v2_0",
  "c1cc":"FI",
  "enduserid":"abc"
}
```

The field `c4cc` is only present for received messages.

### Envelope for remote collectors

To submit `PeppolReportingItem` objects to a remote reporting collector (e.g. in a setup with multiple Access Point deployments and one central collector that creates and sends the reports), the package `com.helger.peppol.reporting.api.envelope` (in the submodule `peppol-reporting-api`, since v5.0.0) contains:
* `PeppolReportingEnvelope` - the Seat ID of the reporting service provider, the stable ID of the sending Access Point deployment (source ID, max. 64 characters - a UUID is recommended) and between 1 and 100 reporting items.
  Each item is a `PeppolReportingItemWithID`, combining a `PeppolReportingItem` with a unique item ID of max. 64 characters (e.g. the transaction ID of the Access Point).
  The item ID must stay the same when an item is submitted again, so that the collector can ignore duplicates based on source ID and item ID.
* `PeppolReportingEnvelopeJsonHelper` - the JSON serialization of the envelope
* `PeppolReportingSubmissionResponse` and `PeppolReportingSubmissionResponseJsonHelper` - the response of the collector: an envelope is accepted or rejected as a whole.
  A rejected envelope lists the invalid items with a reason, so that the sender can set them aside and submit the remaining items again.

Each envelope and each response contains its own field `version` with the value `1`, independent of the `version` contained in each reporting item.
Reading an unsupported version throws an `IllegalArgumentException`.
An example envelope looks like this (the item is shortened):

```json
{
  "version":1,
  "seatid":"POP000001",
  "sourceid":"5f0c6b1e-0a43-4d5c-9b0e-2c3e5c1f7a10",
  "data":[
    {
      "id":"0e5f3c2a-6f57-4a39-8d21-0c2b6b4f9a77",
      "item":{"version":1,"exchangedt":"2026-09-04T10:15:30.123Z","direction":"send","c2id":"POP000001", ...}
    }
  ]
}
```

An example response for an accepted envelope, and one for a rejected envelope:

```json
{"version":1,"accepted":1,"duplicates":0,"rejected":[]}
{"version":1,"accepted":0,"duplicates":0,"rejected":[{"id":"0e5f3c2a-6f57-4a39-8d21-0c2b6b4f9a77","reason":"C1 country code is invalid"}]}
```

## Data storage

The created reporting item must be stored somewhere, to be able to retrieve them later.

This project comes with different backends for storing `PeppolReportingItem` objects, each in a separate submodule.
Each submodule is described below.

To choose a submodule, it needs to be added as a Maven dependency.
Each submodule registers an `IPeppolReportingBackendProviderSPI` via SPI.
`PeppolReportingBackend.createBackend (IConfig)` selects the provider and creates the backend, which must be closed after usage:

```java
try (final IPeppolReportingBackend aBackend = PeppolReportingBackend.createBackend (aConfig))
{
  // Store an item, using e.g. the transaction ID as the item ID
  aBackend.storeReportingItem (sTransactionID, aReportingItem);

  // Only backends that store the items themselves can read them
  if (aBackend instanceof final IPeppolReportingItemReader aReader)
    aReader.forEachReportingItem (aYearMonth, aAccumulator::accept);
}
```

Long-running applications create the backend once at startup and close it at shutdown.
The backend is thread-safe.

Since v5.1.0 `IPeppolReportingBackend.isReady (Duration)` tells whether the backend can currently reach its storage, e.g. for the readiness check of a load balancer.
It never throws an exception and returns `false` after the backend was closed.
The timeout bounds the calls of the backend where the client supports it; callers that need a hard limit have to enforce it themselves (e.g. by running the check in a separate thread).
The checks reuse the existing connection pool or client:

| Backend | Check |
|---|---|
| `sql` | Borrows a connection from the pool and calls `Connection.isValid` |
| `mongodb` | Runs the `ping` command, bounded by the timeout |
| `redis` | Sends `PING` - bounded by the timeouts of the Redis client |
| `csv` | Checks that the CSV file is writable |
| `inmemory` | Always ready |
| `httpclient` | Always ready - there is no side-effect-free call on the collector |

Custom backends based on `AbstractPeppolReportingBackend` override `isStorageReachable (Duration)`; the default implementation of both methods returns `true`.

The backend is selected with the configuration property **`peppol.reporting.backend`** (since v5.0.0), which contains the ID of the backend (compared case-insensitively): `csv`, `httpclient`, `inmemory`, `mongodb`, `redis` or `sql`.
It is only required if more than one backend submodule is on the classpath.
If it is set but no backend with that ID is found, or if it is not set and more than one backend is found, `createBackend` throws an exception.

Every reporting item is stored together with a unique item ID (since v5.0.0).
Callers should pass a stable item ID (e.g. the transaction ID), so that the same item stored again can be detected as a duplicate.
The deprecated `storeReportingItem (PeppolReportingItem)` uses a new random UUID on every call.
The local backends currently accept the item ID but don't store it.

Alternatively you can implement your own Reporting backend, by implementing the SPI interface `com.helger.peppol.reporting.api.backend.IPeppolReportingBackendProviderSPI` defined in the `peppol-reporting-api` submodule.
The abstract base classes `AbstractPeppolReportingBackend` and `AbstractPeppolReportingBackendWithReader` already validate the arguments, skip non-eligible document types and reject calls after closing.

The API before v5.0.0 (`IPeppolReportingBackendSPI`, `PeppolReportingBackend.getBackendService ()`, `PeppolReportingBackend.withBackendDo (...)`) is still available but deprecated for removal.
It works on top of the new API and also uses the configuration property `peppol.reporting.backend`.
Custom implementations of `IPeppolReportingBackendSPI` are no longer loaded via SPI, but can still be set with `PeppolReportingBackend.setBackendService (...)`.

### Storage in MongoDB

Submodule `peppol-reporting-backend-mongodb` stores data in a MongoDB.
This submodule was introduced in version 2.1.0.

It creates one collection called: `reporting-items`

It supports the following configuration properties:
* **`peppol.reporting.mongodb.connectionstring`**: the connection string to use to connect to MongoDB
* **`peppol.reporting.mongodb.dbname`**: the MongoDB database name to use
* **`peppol.reporting.mongodb.collection`** (since v2.2.1): the MongoDB collection name to use.
  Defaults to `reporting-items`.

The class `MongoClientWrapper` either creates its own `MongoClient` from the connection string, or (since v5.0.1) uses an existing `MongoClient` together with a database name.
An existing client is not closed by `MongoClientWrapper.close ()`, so an application can share one client (including `ClientSession` based transactions) between the reporting items and its own collections.
The client and the database are available via `getMongoClient ()` and `getDatabase ()`.
To use an existing client with the backend, override `createClientWrapper (IConfig)` in a subclass of `PeppolReportingBackendMongoDBSPI`.

### Storage in Redis

Submodule `peppol-reporting-backend-redis` stores data in Redis.
Make sure you use persistent storage for this one.
This submodule was introduced in version 2.1.0.

The used Redis keys are:
* `peppol:reporting:itemidx` - counter for unique IDs
* `peppol:reporting:item:*` - represents a single reporting item hash map
* `peppol:reporting:*` - contains a list of reporting item keys of a single day

It supports the following configuration properties:
* **`peppol.reporting.redis.host`**: the Redis host to connect to
* **`peppol.reporting.redis.port`**: the Redis port to connect to
* **`peppol.reporting.redis.user`** (since v2.2.3; optional): the username used to connect to the Redis server
* **`peppol.reporting.redis.password`** (since v2.2.3; optional): the password used to connect to the Redis server

### Storage in CSV file

Submodule `peppol-reporting-backend-csv` stores data in a CSV file.
This submodule was introduced in version 2.2.4.

It supports the following configuration properties:
* **`peppol.reporting.csv.filename`**: the CSV filename to store the entries in
* **`peppol.reporting.csv.separator-char`** (optional): the CSV cell separator character to use.
  The default is `,`
* **`peppol.reporting.csv.quote-char`** (optional): the CSV quote character to use.
  The default is `"`
* **`peppol.reporting.csv.escape-char`** (optional): the CSV escape character to use.
  The default is `\`

### Storage in SQL databases

Submodule `peppol-reporting-backend-sql` stores data in relational databases.
This submodule was introduced in version 3.0.1.

It supports the following configuration properties:
* **`peppol.reporting.jdbc.database-type`**: the SQL database type to operate on.
  Currently supported are `postgresql`, `mysql`, `sqlserver`, `db2` and `oracle`.
  The value is case-insensitive.
* **`peppol.reporting.jdbc.driver`**: contains the fully qualified class name of the JDBC driver to be used.
  E.g. `org.postgresql.Driver` for PostgreSQL, `com.mysql.cj.jdbc.Driver` for MySQL, `com.microsoft.sqlserver.jdbc.SQLServerDriver` for SQL Server, `com.ibm.db2.jcc.DB2Driver` for DB2 or `oracle.jdbc.OracleDriver` for Oracle
* **`peppol.reporting.jdbc.url`**: contains the full JDBC connection URL to connect to the database
* **`peppol.reporting.jdbc.user`** (optional): the database username to use
* **`peppol.reporting.jdbc.password`** (optional): the database password to use
* **`peppol.reporting.jdbc.schema`** (optional): the database schema to use
* **`peppol.reporting.jdbc.execution-time-warning.enabled`** (optional): if `true` enables warning logging if an SQL command takes too long to execute.
  Defaults to `true`.
* **`peppol.reporting.jdbc.execution-time-warning.ms`** (optional): the number of milliseconds after the which an SQL execution will trigger an execution time warning.
  Defaults to `1000` which is one second.
* **`peppol.reporting.jdbc.debug.connections`** (optional): if `true` enables logging of SQL connection handling.
  Defaults to `false`.
* **`peppol.reporting.jdbc.debug.transactions`** (optional): if `true` enables logging of SQL transactions.
  Defaults to `false`.
* **`peppol.reporting.jdbc.debug.sql`** (optional): if `true` enables logging of SQL statements.
  Defaults to `false`.

For MySQL and MariaDB, create the database with the character set `utf8mb4`, e.g. `CREATE DATABASE peppol_reporting DEFAULT CHARACTER SET utf8mb4;`.
Do not specify an explicit collation, so that the default collation of `utf8mb4` is used.
The table created by Flyway also uses `utf8mb4`, and tables with different collations cannot be compared in joins.

Database change management is done with the Open Source version of Flyway.
All the Flyway DDL scripts are available in the folder https://github.com/phax/peppol-reporting/tree/main/peppol-reporting-backend-sql/src/main/resources/db

It can be configured as followed:
* **`peppol.reporting.flyway.enabled`**: `true` if Flyway should be enabled, `false` if not.
  Defaults to `true`.
* **`peppol.reporting.flyway.jdbc.url`** (optional): allows a specific JDBC URL for usage with Flyway.
  If none is provided, the value of `peppol.reporting.jdbc.url` is used instead.
* **`peppol.reporting.flyway.jdbc.user`** (optional): allows a specific JDBC username for usage with Flyway.
  If none is provided, the value of `peppol.reporting.jdbc.user` is used instead.
* **`peppol.reporting.flyway.jdbc.password`** (optional): allows a specific JDBC password for usage with Flyway.
  If none is provided, the value of `peppol.reporting.jdbc.password` is used instead.
* **`peppol.reporting.flyway.jdbc.schema-create`** (optional): `true` if the DB schema as defined in `peppol.reporting.jdbc.schema` should be automatically created by Flyway.
  Defaults to `false`.
* **`peppol.reporting.flyway.baseline.version`** (optional): the Flyway baseline version to use.
  Defaults to `0`.
* **`peppol.reporting.flyway.history-table`** (since v4.1.3; optional): the name of the Flyway history table.
  Defaults to `flyway_schema_history`.
* **`peppol.reporting.flyway.debug-mode`** (since v4.1.3; optional): `true` to enable Flyway debug mode.
  Defaults to `false`.
* **`peppol.reporting.flyway.repair-mode`** (since v4.1.3; optional): `true` to enable Flyway repair mode.
  Defaults to `false`.

Because `peppol-reporting-backend-sql` is a library and not bound to any specific DB engine, both the JDBC driver and the matching Flyway database module are declared as `optional` (respectively `test` scope) and must be provided by the consuming application manually.
Add the two dependencies matching your database engine:

PostgreSQL:
```xml
    <dependency>
      <groupId>org.postgresql</groupId>
      <artifactId>postgresql</artifactId>
      <version>x.y.z</version>
    </dependency>
    <dependency>
      <groupId>org.flywaydb</groupId>
      <artifactId>flyway-database-postgresql</artifactId>
      <version>x.y.z</version>
    </dependency>
```

MySQL:
```xml
    <dependency>
      <groupId>com.mysql</groupId>
      <artifactId>mysql-connector-j</artifactId>
      <version>x.y.z</version>
    </dependency>
    <dependency>
      <groupId>org.flywaydb</groupId>
      <artifactId>flyway-mysql</artifactId>
      <version>x.y.z</version>
    </dependency>
```

SQL Server:
```xml
    <dependency>
      <groupId>com.microsoft.sqlserver</groupId>
      <artifactId>mssql-jdbc</artifactId>
      <version>x.y.z</version>
    </dependency>
    <dependency>
      <groupId>org.flywaydb</groupId>
      <artifactId>flyway-sqlserver</artifactId>
      <version>x.y.z</version>
    </dependency>
```

DB2:
```xml
    <dependency>
      <groupId>com.ibm.db2</groupId>
      <artifactId>jcc</artifactId>
      <version>x.y.z</version>
    </dependency>
    <dependency>
      <groupId>org.flywaydb</groupId>
      <artifactId>flyway-database-db2</artifactId>
      <version>x.y.z</version>
    </dependency>
```

Oracle:
```xml
    <dependency>
      <groupId>com.oracle.database.jdbc</groupId>
      <artifactId>ojdbc17</artifactId>
      <version>x.y.z</version>
    </dependency>
    <dependency>
      <groupId>org.flywaydb</groupId>
      <artifactId>flyway-database-oracle</artifactId>
      <version>x.y.z</version>
    </dependency>
```

### Storage in memory

Submodule `peppol-reporting-backend-inmemory` stores data in memory only and is **not persistent**.
This submodule was introduced in version 2.1.1.

This module is mainly meant for testing purposes.

### Submission to a remote collector

Submodule `peppol-reporting-backend-httpclient` does not store data locally, but submits it via HTTP POST to a remote reporting collector, which stores the items and creates and sends the reports.
This submodule was introduced in version 5.0.0.

The items are sent as JSON envelopes (see above) with the content type `application/json`, in batches of at most the configured batch size.
The request is authenticated with the HTTP header `X-Token`.

Each reporting item is submitted with its item ID, so that the collector can ignore items it already stored.
Callers should use `storeReportingItem (String, PeppolReportingItem)` or `storeReportingItems (List <PeppolReportingItemWithID>)` with stable item IDs.
This backend does not implement `IPeppolReportingItemReader`, because the reports are created by the collector.
Items with document types that are not eligible for reporting are skipped.
All other items must belong to the configured Seat ID (the C2 ID for sent and the C3 ID for received messages, compared case-insensitively), otherwise an exception is thrown and nothing is submitted.

The HTTP status code of the collector response is interpreted like this:
* `2xx` - the envelope was accepted.
  An optional response body is logged.
* `400` - the envelope was rejected.
  If the response body lists rejected items, a `PeppolReportingSubmissionRejectedException` with the rejected items is thrown, otherwise a `PeppolReportingBackendException`.
  No retry happens.
* `408`, `429` and `5xx`, as well as network errors - the submission is retried with exponential back-off and jitter.
  If all attempts fail, a `PeppolReportingBackendException` is thrown, so that the caller can submit the items again later.
* Any other status code - a `PeppolReportingBackendException` is thrown.
  No retry happens.

If an exception is thrown while submitting multiple batches, the batches submitted before were already stored by the collector.
As the collector ignores duplicates, all items can be submitted again.

It supports the following configuration properties:
* **`peppol.reporting.httpclient.url`**: the full URL of the collector endpoint to POST to.
  Must be an `http` or `https` URL; a warning is logged for `http`, because the token is transmitted unencrypted.
* **`peppol.reporting.httpclient.token`**: the authentication token to send in the HTTP header `X-Token`
* **`peppol.reporting.httpclient.seatid`**: the Seat ID of the reporting service provider
* **`peppol.reporting.httpclient.sourceid`**: the stable ID of this Access Point deployment (max. 64 characters - a UUID is recommended).
  It must stay the same across restarts.
* **`peppol.reporting.httpclient.maxbatchsize`**: the maximum number of items per request.
  Must be between 1 and 100.
  Defaults to `100`.
* **`peppol.reporting.httpclient.retry.maxattempts`**: the maximum number of attempts per request, including the first one.
  Must be at least 1.
  Defaults to `5`.
* **`peppol.reporting.httpclient.retry.initialdelay`**: the delay before the first retry, e.g. `500ms` or `2s`.
  It is doubled for every further retry.
  Defaults to `1s`.
* **`peppol.reporting.httpclient.retry.maxdelay`**: the maximum delay between two attempts.
  Must not be smaller than the initial delay.
  Defaults to `1m`.
* The HTTP client settings of ph-httpclient (proxy, timeouts, TLS etc.) with the prefix `peppol.reporting.httpclient.`, e.g. **`peppol.reporting.httpclient.http.proxy.host`** or **`peppol.reporting.httpclient.http.timeout.response`**.
  They are only read if the provided configuration is an `IConfigWithFallback` (as e.g. the one created by `ConfigFactory.getDefaultConfig ()`).

## Data aggregation

To aggregate data for a single Reporting Period, all the matching `PeppolReportingItem` objects need to be collected first.
All the matching items need to be fed into the respective report builder.

Via the builder `EndUserStatisticsReport.builder ()`, the report of type `EndUserStatisticsReportType` (EUSR) can be created.

Via the builder `TransactionStatisticsReport.builder ()`, the report of type `TransactionStatisticsReportType` (TSR) can be created.

### Batched (streaming) aggregation to prevent Out-Of-Memory errors

When working with large datasets (e.g., millions of records stored in MongoDB or another database), loading all `PeppolReportingItem` objects into memory at once can cause Out-Of-Memory errors.
To handle this, the library provides **accumulator classes** that let you feed items in batches:

* `EUSRReportingItemAccumulator` – for EUSR reports
* `TSRReportingItemAccumulator` – for TSR reports

Both classes are **not thread-safe**; do not share an instance across threads without external synchronisation.

Since v4.5.0 a filled accumulator can be passed to the report builders via `reportingItemAccumulator (...)`.
The pattern is always the same:
1. Create an empty accumulator
2. Feed all reporting items of the reporting period into it, one by one
3. Pass the filled accumulator to the builder and build the report

`reportingItemList (...)` and `reportingItemAccumulator (...)` are alternatives - the one called last is used.
See `ReportingItemAccumulatorBuilderExampleTest` in the `peppol-reporting` submodule for a complete example.

**Example: streaming EUSR aggregation from a backend**

If the items are stored via one of the backends of this project, `IPeppolReportingItemReader.forEachReportingItem` can feed the accumulator directly.
The SQL backend (since v4.5.0) passes each item to the consumer while reading the database result set, without collecting all items in a list first.
The MongoDB backend streams the items via a MongoDB cursor.
Note that some JDBC drivers (e.g. for PostgreSQL and MySQL) still read the complete result set into memory by default.

```java
// 1. Create the accumulator
EUSRReportingItemAccumulator aAccumulator = new EUSRReportingItemAccumulator ();

// 2. Feed all items of the reporting period
aBackend.forEachReportingItem (aYearMonth, aAccumulator::accept);

// 3. Build the report
EndUserStatisticsReportType aReport = EndUserStatisticsReport.builder ()
    .monthOf (aYearMonth)
    .reportingServiceProviderID (MY_SPID)
    .reportingItemAccumulator (aAccumulator)
    .build ();
```

**Example: paged TSR aggregation from your own storage**

```java
// 1. Create the accumulator
TSRReportingItemAccumulator aAccumulator = new TSRReportingItemAccumulator ();

// 2. Feed pages of items
int nPageSize = 1000;
int nPageIndex = 0;
List <PeppolReportingItem> aPage;
do {
  // your query
  aPage = myRepository.findByMonth (aYearMonth, nPageIndex, nPageSize);
  for (PeppolReportingItem aItem : aPage)
    aAccumulator.accept (aItem);
  nPageIndex++;
} while (!aPage.isEmpty ());

// 3. Build the report
TransactionStatisticsReportType aReport = TransactionStatisticsReport.builder ()
    .monthOf (aYearMonth)
    .reportingServiceProviderID (MY_SPID)
    .reportingItemAccumulator (aAccumulator)
    .build ();
```

The output produced by the accumulator-based approach is **functionally identical** to using `EndUserStatisticsReport.builder().reportingItemList(allItems).build()` or the equivalent TSR builder — all FullSet/Total counts and all Subset/Subtotal entries will match exactly.

### Sizing guidance

The accumulators avoid keeping the reporting items in memory, but they still keep the state of the reporting period in memory:
* `EUSRReportingItemAccumulator` keeps every distinct end user ID once, mapped to an int index, and the full set and each subset keep the indices of their end users.
  Its memory grows with the number of distinct end users.
* `TSRReportingItemAccumulator` keeps one counter per subtotal key, and each distinct string of the keys only once.
  Its memory grows with the number of distinct combinations of other service provider, document type, process and countries - not with the number of items.

The load test `LoadTestReportingItemAccumulator` in the `peppol-reporting` submodule measures this.
It is not part of the normal build and is run explicitly:

```
mvn test -pl peppol-reporting -Dtest=LoadTestReportingItemAccumulator -DargLine=-Xmx8g
```

Results on a MacBook (10 cores, OpenJDK 17, default G1 garbage collector) with 7 document types, 20 end user countries and 500 other service providers (see the class Javadoc for the exact data mix).
"Heap" is the retained heap of the accumulator after garbage collection.
The accumulation times include the creation of the test items, which is shown separately.
Like items read from a backend, every item carries new String instances for the end user ID, the other service provider ID, the document type ID and the process ID.

| Items per month | Distinct end users | Item creation only | EUSR heap | EUSR accumulation time | EUSR XML size | TSR heap | TSR accumulation time | TSR subtotals | TSR XML size |
|-----------------|--------------------|--------------------|-----------|------------------------|---------------|----------|-----------------------|---------------|--------------|
| 100 000         | 10 000             | 0.1 s              | 3 MB      | 0.1 s                  | 140 KB        | 3 MB     | 0.2 s                 | 19 578        | 10 MB        |
| 1 000 000       | 100 000            | 0.2 s              | 28 MB     | 0.5 s                  | 141 KB        | 6 MB     | 0.4 s                 | 48 694        | 25 MB        |
| 10 000 000      | 1 000 000          | 3.5 s              | 328 MB    | 6.6 s                  | 142 KB        | 9 MB     | 3.4 s                 | 70 708        | 37 MB        |

As a rule of thumb, the EUSR accumulator needs about 350 bytes heap per distinct end user (about 35 MB per 100 000 distinct end users), for end user IDs of 18 characters.
Before v5.0.1 it needed about 1.3 KB per distinct end user and was about 2.5 times slower.
The TSR accumulator memory is small in comparison (about 130 bytes per subtotal; before v5.0.1 about 540 bytes, because each key kept its own copies of the strings).
The TSR XML can become large if many combinations of service provider, document type and countries occur.

## Report XML Serialization

The JAXB generated domain model classes reside in the packages `com.helger.peppol.reporting.jaxb.eusr.v110` and `com.helger.peppol.reporting.jaxb.tsr.v101`.
This domain model can be read from and written to XML documents via the marshaller classes `EndUserStatisticsReport110Marshaller` and `TransactionStatisticsReport101Marshaller`.

## Report Validation

Additionally, the Schematron compatibility can be verified using the classes `EndUserStatisticsReportValidator` and `TransactionStatisticsReportValidator`.
All checks are performed against the default Schematrons provided by OpenPeppol.

# Glossary

* EUSR - End User Statistics Report
* TSR - Transaction Statistics Report
* Report - Document containing OpenPeppol reporting information
* Reporting - The process of transmitting a **Report** to OpenPeppol
* Reporting Period - The period for which reporting data is to be collected and transmitted to OpenPeppol

# Migration from v4 to v5

v5 replaces the stateful, singleton `IPeppolReportingBackendSPI` with a stateless provider SPI that creates closable backends.
The v4 API is still available, but deprecated for removal.
Code using only `PeppolReportingBackend.getBackendService ()` and `PeppolReportingBackend.withBackendDo (...)` compiles and works unchanged, with deprecation warnings.

## Using a backend

| v4 | v5 |
|----|----|
| `PeppolReportingBackend.getBackendService ()` + `initBackend (aConfig)` | `PeppolReportingBackend.createBackend (aConfig)` - the backend is ready to use when it is returned |
| `shutdownBackend ()` | `close ()` (or try-with-resources) |
| `isInitialized ()` | not needed - a backend exists only after a successful creation |
| `initBackend` returns `ESuccess.FAILURE` and logs the error | `createBackend` throws a `PeppolReportingBackendException` with the reason |
| `withBackendDo (aConfig, aBackend -> ...)` | `try (final IPeppolReportingBackend aBackend = PeppolReportingBackend.createBackend (aConfig)) { ... }` |
| `isBackendServiceConfigured ()` | `!PeppolReportingBackend.getAllBackendProviders ().isEmpty ()` |
| `setBackendService (aBackendService)` | `new XxxSPI ().createBackend (aConfig)` on the desired provider |
| `storeReportingItem (aReportingItem)` | `storeReportingItem (sItemID, aReportingItem)` with a stable item ID (e.g. the transaction ID) |
| `iterateReportingItems (...)` / `forEachReportingItem (...)` on the backend | the same methods on `IPeppolReportingItemReader`, which all local backends implement, but not the `httpclient` backend |

Before (v4):

```java
PeppolReportingBackend.withBackendDo (aConfig, aBackend -> {
  aBackend.storeReportingItem (aReportingItem);
  aBackend.forEachReportingItem (aYearMonth, aAccumulator::accept);
});
```

After (v5):

```java
try (final IPeppolReportingBackend aBackend = PeppolReportingBackend.createBackend (aConfig))
{
  aBackend.storeReportingItem (sTransactionID, aReportingItem);
  if (aBackend instanceof final IPeppolReportingItemReader aReader)
    aReader.forEachReportingItem (aYearMonth, aAccumulator::accept);
}
```

Long-running applications (e.g. an Access Point) should create the backend once at startup, keep it, and close it at shutdown, instead of calling `withBackendDo` for every item.
The backend is thread-safe.
`PeppolReportingBackendSingleton` does exactly that inside the global scope of ph-scopes:

```java
// At startup, after the global scope was created
PeppolReportingBackendSingleton.setConfig (aConfig);

// For every reporting item - the backend is created on the first call only
PeppolReportingBackendSingleton.getBackend ().storeReportingItem (sTransactionID, aReportingItem);

// The backend is closed when the global scope ends (ScopeManager.onGlobalEnd ())
```

## Configuration

* If more than one backend submodule is on the classpath, set **`peppol.reporting.backend`** to the ID of the backend to use (`csv`, `httpclient`, `inmemory`, `mongodb`, `redis` or `sql`).
  In v4 more than one backend on the classpath meant that no backend was available at all.
  The deprecated `initBackend` and `withBackendDo` also use this property.
* All backend-specific configuration properties are unchanged.

## Custom backend implementations

Custom implementations of `IPeppolReportingBackendSPI` are no longer loaded via SPI.
They can still be set with the deprecated `PeppolReportingBackend.setBackendService (...)`, but should be migrated:

1. Implement `IPeppolReportingBackendProviderSPI` (`getBackendID ()`, `getDisplayName ()` and `createBackend (IConfig)`) and annotate it with `@IsSPIImplementation`.
2. Rename the services file from `META-INF/services/com.helger.peppol.reporting.api.backend.IPeppolReportingBackendSPI` to `META-INF/services/com.helger.peppol.reporting.api.backend.IPeppolReportingBackendProviderSPI`.
3. Move the state that was set up in `initBackend` and released in `shutdownBackend` into a backend class created by `createBackend`.
   Extend `AbstractPeppolReportingBackendWithReader` (or `AbstractPeppolReportingBackend` if the backend can't read): implement `storeEligibleReportingItem`, `forEachReportingItemInRange` and optionally `onClose`.
   The base classes validate the arguments, skip document types that are not eligible for reporting and reject calls after closing.
4. Report configuration and connection errors in `createBackend` by throwing `PeppolReportingBackendException`.
5. Tests based on `AbstractPeppolReportingBackendSPITest` (submodule `peppol-reporting-test`) implement `createProvider ()` instead of `createBackend ()`.

## Subclasses of the provided backends

The `...SPI` class of each submodule (e.g. `PeppolReportingBackendSqlSPI`) is now the provider and no longer implements `IPeppolReportingBackendSPI`.
It keeps its configuration constants.
The storage logic moved to a new backend class (e.g. `PeppolReportingBackendSql`).
The overridable hooks changed like this:

* Redis: `createJedisPool (IConfig)` was renamed to `createRedisClient (IConfig)`
* MongoDB: `createDefaultClientWrapper (IConfig)` and `createClientWrapper (IConfig)` no longer return `null` but throw `PeppolReportingBackendException` on invalid configuration
* SQL: `createReportingDataSourceProvider (IJdbcConfiguration)` must not return `null`

## Changed behaviour

* MongoDB: a failed or not acknowledged insert now throws `PeppolReportingBackendException` instead of `IllegalStateException`
* SQL: a failed insert or Flyway migration now throws `PeppolReportingBackendException`
* CSV: configuration errors now throw `PeppolReportingBackendException` instead of being only logged
* Storing or reading on a closed backend throws `IllegalStateException`

# Maven usage

Add the following to your pom.xml to use this artifact, replacing `x.y.z` with the real version:

```xml
<dependency>
  <groupId>com.helger.peppol</groupId>
  <artifactId>peppol-reporting</artifactId>
  <version>x.y.z</version>
</dependency>
```

Usage as Maven BOM:

```xml
<dependency>
  <groupId>com.helger.peppol</groupId>
  <artifactId>peppol-reporting-bom</artifactId>
  <version>x.y.z</version>
  <type>pom</type>
  <scope>import</scope>
</dependency>
```

Note: all v1.x releases used the group ID `com.helger` only.

# News and Noteworthy

v5.1.0 - work in progress
* Added the global scope singleton `PeppolReportingBackendSingleton`, which creates the backend once from the configuration provided via `setConfig` and closes it when the global scope ends.
  `getBackendOrNull ()` returns the backend without creating it, e.g. for health checks.
  `peppol-reporting-api` now depends on `ph-scopes`
* Added `IPeppolReportingBackend.isReady (Duration)` to check if the backend can currently reach its storage, e.g. for readiness checks.
  Implemented for the SQL, MongoDB, Redis and CSV backends.
  See [#29](https://github.com/phax/peppol-reporting/issues/29)
* (SQL) Added the Flyway migration `V2`, which converts the MySQL table `peppol_reporting_item` to the character set `utf8mb4`, so that it no longer depends on the default collation of the database.
  For all other databases `V2` is empty.
  See [#30](https://github.com/phax/peppol-reporting/issues/30)
* (SQL) The Flyway migration `V2` adds the generated primary key column `id` to the table `peppol_reporting_item` for all databases, because MySQL Group Replication (InnoDB Cluster) rejects writes to tables without a primary key.
  On MySQL the table is rebuilt, which can take a while for a large table.
  See [#31](https://github.com/phax/peppol-reporting/issues/31)
* Added the class `CPeppolReportingApiVersion` and deprecated `PeppolReportingAPIVersion` for removal
* (HttpClient) The message of a failed parsing of the response of the remote collector is escaped before it is logged
* The forbidden-apis Maven plugin is now active for all modules
* Added the missing thread-safety annotations to the SPI implementations, the subtotal and subset keys, the accumulators and the backend base classes
* Added a hint to create the MySQL/MariaDB database with the character set `utf8mb4` to the README

v5.0.1 - 2026-12-16
* Requires at least ph-commons 12.9.2
* `PeppolReportingAPIVersion` now reads the version via `BuildVersionInfo` from ph-commons 12.9.2
* (MongoDB) Added `MongoClientWrapper.getMongoClient ()` and `getDatabase ()`
* (MongoDB) Added a `MongoClientWrapper` constructor that takes an existing `MongoClient`, which is not closed by the wrapper.
  See [#27](https://github.com/phax/peppol-reporting/issues/27)
* Added the load test `LoadTestReportingItemAccumulator` for the TSR and EUSR accumulators and added sizing guidance to the README.
  See [#28](https://github.com/phax/peppol-reporting/issues/28)
* `EUSRReportingItemAccumulator` now needs about 75% less heap and is about 2.5 times faster, by storing each end user ID only once and using int indices in the full set and the subsets.
  The created reports are unchanged
* `TSRReportingItemAccumulator` now needs about 75% less heap, by storing each distinct string of the subtotal keys only once.
  The created reports are unchanged

v5.0.0 - 2026-11-28
* The backends are now created by a factory: the new SPI interface `IPeppolReportingBackendProviderSPI` creates `IPeppolReportingBackend` instances via `PeppolReportingBackend.createBackend (IConfig)`, which must be closed after usage.
  This is incompatible for custom backend implementations
* Added the configuration property `peppol.reporting.backend` to select the backend, if more than one is on the classpath
* Reading reporting items moved to the separate interface `IPeppolReportingItemReader`, with `forEachReportingItem` as the method to implement and `iterateReportingItems` as default method
* Added the abstract base classes `AbstractPeppolReportingBackend` and `AbstractPeppolReportingBackendWithReader` for backend implementations
* Each backend submodule now contains a provider class (the previous `...SPI` class, keeping the configuration constants) and a backend class (e.g. `PeppolReportingBackendSql`)
* Configuration errors when creating a backend are now reported as `PeppolReportingBackendException` instead of being only logged
* Deprecated `IPeppolReportingBackendSPI`, `PeppolReportingBackend.getBackendService ()`, `setBackendService (...)`, `isBackendServiceConfigured ()` and `withBackendDo (...)` for removal - they still work on top of the new API
* Every reporting item is now stored together with a unique item ID via `IPeppolReportingBackend.storeReportingItem (String, PeppolReportingItem)`.
  The variant without item ID is deprecated for removal and uses a random UUID
* Added the default method `IPeppolReportingBackend.storeReportingItems (List <PeppolReportingItemWithID>)`
* (Redis) Renamed the method `createJedisPool` to `createRedisClient`
* Added new submodule `peppol-reporting-backend-httpclient` that submits reporting items to a remote reporting collector via HTTP, with retries using exponential back-off and jitter
* Added class `PeppolReportingItemWithID` to combine a `PeppolReportingItem` with a unique item ID
* Added the envelope classes `PeppolReportingEnvelope`, `PeppolReportingSubmissionResponse` and `PeppolReportingRejectedItem` together with their JSON serializations `PeppolReportingEnvelopeJsonHelper` and `PeppolReportingSubmissionResponseJsonHelper` in the new package `com.helger.peppol.reporting.api.envelope`
* Added `PeppolReportingItem.getReportingServiceProviderID ()`
* See the section "Migration from v4 to v5" for upgrading

v4.5.0 - 2026-11-16
* The SQL backend now overrides `forEachReportingItem` to pass each reporting item to the consumer while reading the result set, instead of collecting all items in a list first
* The default implementation of `IPeppolReportingBackendSPI.forEachReportingItem (YearMonth, Consumer)` now delegates to `forEachReportingItem (LocalDate, LocalDate, Consumer)`, so that backend specific implementations are used
* The InMemory backend now implements `forEachReportingItem` and `iterateReportingItems` collects via it.
  The consumer is invoked outside of the internal lock
* The MongoDB backend now implements `forEachReportingItem` explicitly, reading via a MongoDB cursor that is closed in all cases.
  `iterateReportingItems` stays lazy
* Added `reportingItemAccumulator (...)` to `EndUserStatisticsReport.Builder11` and `TransactionStatisticsReport.Builder10` to create reports from a filled `EUSRReportingItemAccumulator` or `TSRReportingItemAccumulator`.
  It is an alternative to `reportingItemList (...)` - the one called last is used

v4.4.2 - 2026-11-15
* Requires at least ph-commons 12.7.1
* Added new submodule `peppol-reporting-bom` as a dedicated Maven BOM for all peppol-reporting artifacts.
  Use it instead of `peppol-reporting-parent-pom` for importing

v4.4.1 - 2026-10-22
* Updated to ph-commons 12.5.2
* Added `isComplete (ILogHandler)` to `PeppolReportingItem.Builder`, `EndUserStatisticsReport.Builder11` and `TransactionStatisticsReport.Builder10` to get the missing fields reported to a custom sink instead of the logger.
  `isComplete (boolean)` is kept
* Added `logHandler (ILogHandler)` and `logHandler ()` to `PeppolReportingItem.Builder`, `EndUserStatisticsReport.Builder11` and `TransactionStatisticsReport.Builder10`.
  The handler is used by `isComplete (true)` and `build ()`; the default logs to the logger of the builder

v4.4.0 - 2026-09-23
* Updated to peppol-commons 13.0.0

v4.3.0 - 2026-09-06
* Added new enum `EPeppolReportType` to the `peppol-reporting-api` submodule
* Extended `PeppolReportingHelper.isDocumentTypeEligableForReporting` with new overloads that take the `EPeppolReportType` to check the eligibility for
* The existing `PeppolReportingHelper.isDocumentTypeEligableForReporting` overloads without a report type now check the eligibility for at least one of the report types - that is the check to be used when storing reporting items
* Moved the "MLS is not counted for EUSR" rule from `EUSRReportingItemAccumulator` into `PeppolReportingHelper`
* `TSRReportingItemAccumulator` now also ignores document types that are not eligible for TSR (backwards incompatible change)
* Added class `PeppolReportingJsonHelper` to convert `PeppolReportingItem` objects from and to a default JSON representation, containing a `version` field for extensibility
* The submodule `peppol-reporting-api` now depends on `ph-json`
* EUSR and TSR Schematron validation now uses precompiled XSLTs instead of compiling the Schematron at runtime, heavily improving the initialization time.
  The submodule `peppol-reporting` therefore depends on `ph-schematron-xslt` instead of `ph-schematron-isosch`.
  See [#22](https://github.com/phax/peppol-reporting/pull/22) - thx @gregjotau
* Removed the outdated EUSR 1.1.4 Schematron file from the resources
* (SQL) Reporting items are now created while iterating the open `ResultSet`, so no intermediate row objects are kept in memory.
  A failed query now throws a `PeppolReportingBackendException` instead of silently returning an empty list.
  See [#23](https://github.com/phax/peppol-reporting/pull/23) - thx @gregjotau

v4.2.0 - 2026-07-17
* Updated to ph-schematron v10.x

v4.1.6 - 2026-07-16
* (SQL) Added support for IBM DB2 as a database backend.
  See [#21](https://github.com/phax/peppol-reporting/pull/21) - thx @dmaus2018
* (SQL) Added support for Oracle as a database backend
* (SQL) All database-specific Flyway modules are now `optional` dependencies, so consumers only pull in the one matching their database engine

v4.1.5 - 2026-07-05
* Not counting MLS messages for EUSR (only for TSR)

v4.1.4 - 2026-05-20
* Removed OSGI bundling
* Added `EUSRReportingItemAccumulator` and `TSRReportingItemAccumulator` to support batched/streaming aggregation, preventing OOM errors when processing large datasets.
  See [#18](https://github.com/phax/peppol-reporting/pull/18) - thx @jaskiratsingh1792

v4.1.3 - 2026-04-12
* Added new submodule `peppol-reporting-test` containing shared SPI contract tests (`AbstractPeppolReportingBackendSPITest`) that all backend implementations can extend to ensure consistent behaviour
* (InMemory) `isInitialized()` now tracks real initialization state instead of always returning `true`; `shutdownBackend()` clears stored data and resets to uninitialized; store and query calls before `initBackend()` now throw `IllegalStateException`, consistent with all other backends
* (Redis) Fixed item ordering within a single day: changed `LPUSH` to `RPUSH` so that `LRANGE 0 -1` returns items in insertion order instead of reverse insertion order
* Replaced individual ad-hoc test classes with thin subclasses of the shared `AbstractPeppolReportingBackendSPITest`, providing extensive contract tests per backend covering lifecycle, validation, date-range semantics, non-eligible doctype filtering, and multiset store/retrieve consistency
* (SQL) `ReportingFlywayMigrator` now honours the `FlywayConfiguration` history table setting
* (SQL) Updated to ph-db 8.2.0, using the new shared `FlywayMigrationRunner` from `ph-db-flyway`

v4.1.2 - 2026-03-28
* (SQL) Updated Flyway to 12.2.0
* Added SQL Server to CI build pipeline

v4.1.1 - 2026-03-07
* (Redis) Updated to Jedis 7.2.0 and using `RedisClient` instead of `Jedis` and `JedisPool`
* (SQL) Added support for SQL Server as a database backend

v4.1.0 - 2025-11-16
* Updated to ph-commons 12.1.0
* Using JSpecify annotations

v4.0.1 - 2025-09-19
* (SQL) Updated to ph-db 8.0.1 to fix an error with schema name masking for MySQL
* (SQL) Removed `PeppolReportingBackendSqlSPI.getTableNamePrefix` in favour of `DBSystemHelper.getTableNamePrefix` (incompatible change)

v4.0.0 - 2025-08-27
* Requires Java 17 as the minimum version
* Updated to ph-commons 12.0.0
* Removed all code marked as deprecated for removal
* (SQL) Updated to Flyway 11.x

v3.1.0 - 2025-04-11
* (SQL) Requires ph-db 7.1.0
* (MongoDB) Extended `PeppolReportingBackendMongoDBSPI` API
* (SQL) Renamed class `EDatabaseType` to `EReportingDatabaseType` (internal backwards incompatible change)
* (SQL) Renamed class `FlywayMigrator` to `ReportingFlywayMigrator` (internal backwards incompatible change)
* (SQL) Removed class `ReportingFlywayConfiguration` in favour of `ReportingFlywayConfigurationBuilder`
* (SQL) Replaced class `EReportingDatabaseType` with `EDatabaseSystemType` from ph-db
* (SQL) Reworked class `ReportingJdbcConfiguration` to be based on a new shared class from ph-db

v3.0.3 - 2024-11-27
* Calling the `PeppolReportingHelper.isDocumentTypeEligableForReporting` method in all backends to avoid the need for outside filtering

v3.0.2 - 2024-10-31
* Added new method `PeppolReportingBackend.setBackendService(IPeppolReportingBackendSPI)` to explicitly set the backend
* (CSV) Added missing write locking in CSV backend

v3.0.1 - 2024-08-12
* Added new submodule `peppol-reporting-backend-sql` to support PostgreSQL and MySQL

v3.0.0 - 2024-06-28
* Extracted `peppol-reporting-datatypes` submodule
* Extracted `peppol-reporting-testfiles` submodule
* Changed the Java package names from `com.helper.*` to `com.helger.*` - LOL

v2.2.5 - 2024-03-29
* Updated to ph-commons 11.1.5
* Ensured Java 21 compatibility

v2.2.4 - 2024-03-21
* Added new submodule `peppol-reporting-backend-csv` that uses a CSV file as the backend to store reporting items

v2.2.3 - 2024-03-05
* Added the possibility to provide username and password via configuration for the Redis backend.
  See [PR #13](https://github.com/phax/peppol-reporting/pull/13) - thx @TaKO8Ki

v2.2.2 - 2024-01-29
* Moved the method `PeppolReportingItem.isValidCountryCode(String)` to class `PeppolReportingHelper`
* Added a constant `CPeppolReporting.REPLACEMENT_COUNTRY_CODE` for the `ZZ` code for invalid incoming country codes
* Added a constant `CPeppolReporting.OPENPEPPOL_PARTICIPANT_ID` for the default receiver PID

v2.2.1 - 2023-12-31
* Made the collection name customizable in the MongoDB backend
* Fixed an error in iterating in the "in-memory" backend when only entries from the last day of the period are present

v2.2.0 - 2023-12-07
* Modified classes `EUSRReportingItemList` and `TSRReportingItemList` so that the list is only iterated once and is based on `Iterable`.
  Backwards incompatible change.
* Extended class `IPeppolReportingBackendSPI` with method `iterateReportingItems` to be able to lazily iterate over a data source.
  See [#2](https://github.com/phax/peppol-reporting/issues/2) - thx @iansmirlis

v2.1.6 - 2023-11-10
* Updated EUSR Schematron to v1.1.4

v2.1.5 - 2023-11-02
* Updated EUSR Schematron to v1.1.3 and TSR Schematron to v1.0.4

v2.1.4 - 2023-10-12
* Updated EUSR Schematron to v1.1.2 and TSR Schematron to v1.0.3

v2.1.3 - 2023-09-21
* Updated EUSR Schematron to v1.1.1 and TSR Schematron to v1.0.2

v2.1.2 - 2023-09-12
* Added class `PeppolReportingHelper` with some generic helper methods

v2.1.1 - 2023-09-10
* Added new submodule `peppol-reporting-backend-inmemory` that uses memory persistence as the backend to store reporting items
* Added third party module descriptors
* Fixed the date time offset when storing to MongoDB

v2.1.0 - 2023-09-10
* Added new API package `com.helper.peppol.reporting.api.backend` to define a generic backend API
* Added new submodule `peppol-reporting-backend-mongodb` that uses MongoDB as the backend to store reporting items
* Added new submodule `peppol-reporting-backend-redis` that uses Redis as the backend to store reporting items

v2.0.0 - 2023-07-21
* Changed the Maven Group ID to be `com.helger.peppol` instead of `com.helger`
* Introduced the new submodule `peppol-reporting-api`
* Changed some of the package names introduced in v1.2.0 to reflect the submodule name
* Using Maven Bundle plugin to create OSGI bundles

v1.2.0 - 2023-07-20
* Added data models to easily build End User Statistics Reports v1.1.0 in code
* Added data models to easily build Transaction Statistics Reports v1.0.1 in code

v1.1.0 - 2023-07-02
* Updated to support EUSR 1.1.0

v1.0.0 - 2023-04-26
* Initial Version
* Supports EUSR 1.0.0 and TSR 1.0.1

---

My personal [Coding Styleguide](https://github.com/phax/meta/blob/master/CodingStyleguide.md) |
It is appreciated if you star the GitHub project if you like it.
