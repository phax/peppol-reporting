--
-- Copyright (C) 2023-2026 Philip Helger
-- philip[at]helger[dot]com
--
-- Licensed under the Apache License, Version 2.0 (the "License");
-- you may not use this file except in compliance with the License.
-- You may obtain a copy of the License at
--
--         http://www.apache.org/licenses/LICENSE-2.0
--
-- Unless required by applicable law or agreed to in writing, software
-- distributed under the License is distributed on an "AS IS" BASIS,
-- WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
-- See the License for the specific language governing permissions and
-- limitations under the License.
--

-- Issue #30: "peppol_reporting_item" (V1) was created without table options, so it got the default
-- collation of the database. If that differs from the collation of other tables in the same database
-- (e.g. tables created with "DEFAULT CHARSET=utf8mb4"), comparing their columns fails with
-- "Illegal mix of collations".
-- Converting to the character set without an explicit collation gives the default collation of
-- utf8mb4, on MySQL as well as on MariaDB.
-- Every new MySQL table must be created with "ENGINE=InnoDB DEFAULT CHARSET=utf8mb4".

-- Issue #31: add a generated primary key, because MySQL Group Replication (InnoDB Cluster) rejects
-- writes to tables without one; existing rows get a value
-- Both changes are done in one statement, so that the table is rebuilt only once.

ALTER TABLE peppol_reporting_item
  CONVERT TO CHARACTER SET utf8mb4,
  ADD COLUMN id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY FIRST;
