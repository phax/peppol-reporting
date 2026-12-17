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
package com.helger.peppol.reporting.backend.mongodb;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.time.Duration;

import org.junit.Test;

/**
 * Test class for class {@link PeppolReportingBackendMongoDB} that does not need a running MongoDB.
 *
 * @author Philip Helger
 */
public final class PeppolReportingBackendMongoDBTest
{
  @Test
  public void testNotReadyIfMongoDBIsNotReachable ()
  {
    // Nothing listens on port 1
    try (final PeppolReportingBackendMongoDB aBackend = new PeppolReportingBackendMongoDB (new MongoClientWrapper ("mongodb://localhost:1",
                                                                                                                 "peppol-reporting-test"),
                                                                                         "reporting-items"))
    {
      final long nStart = System.nanoTime ();
      assertFalse (aBackend.isReady (Duration.ofSeconds (1)));

      // The timeout must also bound the server selection, which is 10 or 30 seconds by default
      final long nDurationMillis = (System.nanoTime () - nStart) / 1_000_000L;
      assertTrue ("Took " + nDurationMillis + " ms", nDurationMillis < 5_000L);
    }
  }
}
