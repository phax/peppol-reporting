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

-- Issue #30: MySQL only - nothing to do for the table charset

-- Issue #31: add a generated primary key, because MySQL Group Replication (InnoDB Cluster) rejects
-- writes to tables without one; existing rows get a value
ALTER TABLE peppol_reporting_item ADD id bigint IDENTITY(1,1) NOT NULL CONSTRAINT peppol_reporting_item_pk PRIMARY KEY;
