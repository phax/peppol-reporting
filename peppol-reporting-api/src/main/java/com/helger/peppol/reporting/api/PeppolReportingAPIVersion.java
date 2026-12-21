/*
 * Copyright (C) 2023-2026 Philip Helger
 * philip[at]helger[dot]com
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *         http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.helger.peppol.reporting.api;

import com.helger.annotation.concurrent.Immutable;

/**
 * Contains the version number of the Peppol Reporting API.
 *
 * @author Philip Helger
 * @since 2.0.0
 * @deprecated Use {@link CPeppolReportingApiVersion} instead
 */
@Immutable
@Deprecated (forRemoval = true, since = "5.1.0")
public final class PeppolReportingAPIVersion
{
  /** Current version - from properties file */
  public static final String BUILD_VERSION = CPeppolReportingApiVersion.BUILD_VERSION;
  /** Build timestamp - from properties file */
  public static final String BUILD_TIMESTAMP = CPeppolReportingApiVersion.BUILD_TIMESTAMP;

  private PeppolReportingAPIVersion ()
  {}
}
