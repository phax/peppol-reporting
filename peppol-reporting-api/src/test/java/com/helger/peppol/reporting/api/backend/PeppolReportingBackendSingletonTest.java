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
package com.helger.peppol.reporting.api.backend;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.time.OffsetDateTime;
import java.util.Map;

import org.jspecify.annotations.NonNull;
import org.junit.Test;

import com.helger.base.exception.InitializationException;
import com.helger.config.Config;
import com.helger.config.IConfig;
import com.helger.config.source.appl.ConfigurationSourceFunction;
import com.helger.peppol.reporting.api.PeppolReportingItem;
import com.helger.peppolid.peppol.doctype.EPredefinedDocumentTypeIdentifier;
import com.helger.peppolid.peppol.process.EPredefinedProcessIdentifier;
import com.helger.scope.mgr.ScopeManager;

/**
 * Test class for class {@link PeppolReportingBackendSingleton}.
 *
 * @author Philip Helger
 */
public final class PeppolReportingBackendSingletonTest
{
  @NonNull
  private static IConfig _createConfig (@NonNull final Map <String, String> aSettings)
  {
    return new Config (new ConfigurationSourceFunction (aSettings::get));
  }

  @NonNull
  private static PeppolReportingItem _createItem ()
  {
    return PeppolReportingItem.builder ()
                              .exchangeDateTime (OffsetDateTime.parse ("2026-03-15T10:00:00Z"))
                              .directionSending ()
                              .c2ID ("PAT000001")
                              .c3ID ("POP000002")
                              .docTypeID (EPredefinedDocumentTypeIdentifier.INVOICE_EN16931_PEPPOL_V30)
                              .processID (EPredefinedProcessIdentifier.BIS3_BILLING)
                              .transportProtocolPeppolAS4v2 ()
                              .c1CountryCode ("FI")
                              .endUserID ("abc")
                              .build ();
  }

  @Test
  public void testLifecycle () throws Exception
  {
    final IConfig aConfig = _createConfig (Map.of (PeppolReportingBackend.CONFIG_PEPPOL_REPORTING_BACKEND, "mock-a"));
    PeppolReportingBackendSingleton.setConfig (aConfig);
    assertFalse (PeppolReportingBackendSingleton.isAlreadyInitialized ());

    // No global scope
    assertNull (PeppolReportingBackendSingleton.getBackendOrNull ());

    ScopeManager.onGlobalBegin ("test");
    final IPeppolReportingBackend aBackend;
    try
    {
      // Not yet created
      assertNull (PeppolReportingBackendSingleton.getBackendOrNull ());

      aBackend = PeppolReportingBackendSingleton.getBackend ();
      assertTrue (PeppolReportingBackendSingleton.isAlreadyInitialized ());
      assertEquals ("MockA", aBackend.getDisplayName ());

      // Always the same backend
      assertSame (aBackend, PeppolReportingBackendSingleton.getBackend ());
      assertSame (aBackend, PeppolReportingBackendSingleton.getBackendOrNull ());
      aBackend.storeReportingItem ("id1", _createItem ());

      // Ignored after initialization
      PeppolReportingBackendSingleton.setConfig (_createConfig (Map.of ()));
      assertSame (aConfig, PeppolReportingBackendSingleton.getConfig ());
    }
    finally
    {
      ScopeManager.onGlobalEnd ();
    }

    // Closed with the global scope
    assertFalse (PeppolReportingBackendSingleton.isAlreadyInitialized ());
    assertTrue (((AbstractPeppolReportingBackend) aBackend).isClosed ());
    assertNull (PeppolReportingBackendSingleton.getBackendOrNull ());
  }

  @Test
  public void testInitFailure ()
  {
    // No backend selected with two providers on the classpath
    PeppolReportingBackendSingleton.setConfig (_createConfig (Map.of ()));

    ScopeManager.onGlobalBegin ("test");
    try
    {
      PeppolReportingBackendSingleton.getBackend ();
      fail ();
    }
    catch (final InitializationException ex)
    {
      assertTrue (ex.getCause () instanceof PeppolReportingBackendException);
      // Not usable after the failure
      assertNull (PeppolReportingBackendSingleton.getBackendOrNull ());
    }
    finally
    {
      ScopeManager.onGlobalEnd ();
    }
    assertFalse (PeppolReportingBackendSingleton.isAlreadyInitialized ());
  }
}
