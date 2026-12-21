# CLAUDE.md

## Build

- The forbidden-apis plugin runs on main and test code of all modules (`ph-forbidden-apis` signatures, activated in
  the root POM). `System.out`, `new ByteArrayOutputStream`, `String.split` and similar fail the build; use the
  ph-commons replacements.
- The runtime version is `CPeppolReportingApiVersion` in `peppol-reporting-api`; `PeppolReportingAPIVersion` is
  deprecated for removal.

## SQL backend (Flyway)

- Migrations live in `peppol-reporting-backend-sql/src/main/resources/db/reporting-<db>` for `db2`, `mysql`,
  `oracle`, `postgresql` and `sqlserver`. Keep the version numbers aligned: when a change is needed for one
  database only, add a comment-only migration with the same version for all the others.
- Every new MySQL table must be created with `ENGINE=InnoDB DEFAULT CHARSET=utf8mb4`, and a charset change
  on an existing table is done with `ALTER TABLE … CONVERT TO CHARACTER SET utf8mb4`.
- The right collation is the default collation of `utf8mb4`, so never write an explicit `COLLATE`:
  - Without table options a table gets the default collation of the *database* (e.g. `utf8mb4_unicode_ci`),
    and comparing its columns with those of tables created with `DEFAULT CHARSET=utf8mb4`
    (`utf8mb4_0900_ai_ci`) fails with "Illegal mix of collations".
  - Hard-coding `utf8mb4_0900_ai_ci` is wrong too: MariaDB has a different default collation for `utf8mb4`,
    so the mismatch would come back there. Naming only the charset gives a consistent collation on MySQL and
    MariaDB alike.
  - In a phoss-ap installation the tables of phoss-ap, peppol-ap-support and this project live in one
    database, so all of them must follow the same rule.
  - Background: phax/phoss-ap#151 (fixed by phoss-ap migration `V10`), issue #30 here (fixed by
    `V2__TableCharset-MySQL.sql`).
- Every table has a primary key on every database (a generated surrogate key `id` if there is no natural one):
  MySQL Group Replication (InnoDB Cluster) rejects writes to tables without one (`ERROR 3098`).
  `peppol_reporting_item` got its key in `V2` (issue #31, phax/phoss-ap#153).
