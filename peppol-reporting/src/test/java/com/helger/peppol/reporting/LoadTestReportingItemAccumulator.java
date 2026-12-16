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
package com.helger.peppol.reporting;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Consumer;

import org.jspecify.annotations.NonNull;
import org.junit.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.w3c.dom.Document;

import com.helger.base.string.StringHelper;
import com.helger.base.string.StringHex;
import com.helger.peppol.reporting.api.PeppolReportingItem;
import com.helger.peppol.reporting.eusr.EndUserStatisticsReport;
import com.helger.peppol.reporting.eusr.EndUserStatisticsReportValidator;
import com.helger.peppol.reporting.eusr.model.EUSRReportingItemAccumulator;
import com.helger.peppol.reporting.jaxb.eusr.EndUserStatisticsReport110Marshaller;
import com.helger.peppol.reporting.jaxb.eusr.v110.EndUserStatisticsReportType;
import com.helger.peppol.reporting.jaxb.tsr.TransactionStatisticsReport101Marshaller;
import com.helger.peppol.reporting.jaxb.tsr.v101.TransactionStatisticsReportType;
import com.helger.peppol.reporting.tsr.TransactionStatisticsReport;
import com.helger.peppol.reporting.tsr.TransactionStatisticsReportValidator;
import com.helger.peppol.reporting.tsr.model.TSRReportingItemAccumulator;
import com.helger.peppolid.peppol.doctype.EPredefinedDocumentTypeIdentifier;
import com.helger.peppolid.peppol.process.EPredefinedProcessIdentifier;
import com.helger.schematron.svrl.SVRLHelper;
import com.helger.schematron.svrl.jaxb.SchematronOutputType;

/**
 * Load test for {@link EUSRReportingItemAccumulator} and {@link TSRReportingItemAccumulator} with
 * large item counts (see issue #28). It feeds generated {@link PeppolReportingItem}s through each
 * accumulator, creates the report and records the retained heap of the accumulator (after GC), the
 * duration and the size of the resulting XML.
 * <p>
 * This class is intentionally not named <code>*Test</code>, so that it is not part of the normal
 * build. Run it explicitly, with enough heap for the largest scenario:
 *
 * <pre>
 * mvn test -pl peppol-reporting -Dtest=LoadTestReportingItemAccumulator -DargLine=-Xmx8g
 * mvn test -pl peppol-reporting -Dtest=LoadTestReportingItemAccumulator#testLoad100k
 * </pre>
 * <p>
 * The items are generated one by one and are never kept in a list, so that only the accumulator
 * state is measured. The generation is deterministic (fixed random seed), so the EUSR run and the
 * TSR run see identical items. The data mix:
 * <ul>
 * <li>Every end user is used at least once, so the number of distinct end users is exact. The
 * remaining items are skewed towards a small number of very active end users.</li>
 * <li>Each end user has one fixed country, chosen from a weighted mix of 20 countries.</li>
 * <li>Document types and processes are chosen from a weighted mix of 7 combinations (mostly
 * invoices).</li>
 * <li>Half of the items are sent, half are received. The other service provider is chosen from a
 * skewed pool of 500 service providers. Each of them has one fixed country, used as the sender
 * country (C1) of received items.</li>
 * <li>Each end user ID is a new String instance per item (like an item read from a backend) and
 * looks like a participant identifier value (e.g. <code>0088:0000000012345</code>). The same
 * applies to the other service provider ID, the document type ID and the process ID.</li>
 * </ul>
 *
 * @author Philip Helger
 */
public final class LoadTestReportingItemAccumulator
{
  private static final class DocTypeMix
  {
    private final EPredefinedDocumentTypeIdentifier m_eDocTypeID;
    private final EPredefinedProcessIdentifier m_eProcessID;
    private final int m_nWeight;

    DocTypeMix (@NonNull final EPredefinedDocumentTypeIdentifier eDocTypeID,
                @NonNull final EPredefinedProcessIdentifier eProcessID,
                final int nWeight)
    {
      m_eDocTypeID = eDocTypeID;
      m_eProcessID = eProcessID;
      m_nWeight = nWeight;
    }
  }

  private static final class CountryMix
  {
    private final String m_sCountryCode;
    private final int m_nWeight;

    CountryMix (@NonNull final String sCountryCode, final int nWeight)
    {
      m_sCountryCode = sCountryCode;
      m_nWeight = nWeight;
    }
  }

  private static final Logger LOGGER = LoggerFactory.getLogger (LoadTestReportingItemAccumulator.class);
  private static final String MY_SPID = "PDE000001";
  private static final YearMonth REPORTING_PERIOD = YearMonth.of (2026, 10);
  private static final long RANDOM_SEED = 20261203L;
  private static final int OTHER_SP_COUNT = 500;
  private static final double MB = 1024d * 1024d;

  private static final DocTypeMix [] DOC_TYPE_MIX = { new DocTypeMix (EPredefinedDocumentTypeIdentifier.INVOICE_EN16931_PEPPOL_V30,
                                                                      EPredefinedProcessIdentifier.BIS3_BILLING,
                                                                      70),
                                                      new DocTypeMix (EPredefinedDocumentTypeIdentifier.CREDITNOTE_EN16931_PEPPOL_V30,
                                                                      EPredefinedProcessIdentifier.BIS3_BILLING,
                                                                      10),
                                                      new DocTypeMix (EPredefinedDocumentTypeIdentifier.ORDER_FDC_PEPPOL_EU_POACC_TRNS_ORDER_3,
                                                                      EPredefinedProcessIdentifier.BIS3_ORDERING,
                                                                      7),
                                                      new DocTypeMix (EPredefinedDocumentTypeIdentifier.ORDERRESPONSE_FDC_PEPPOL_EU_POACC_TRNS_ORDER_RESPONSE_3,
                                                                      EPredefinedProcessIdentifier.BIS3_ORDERING,
                                                                      5),
                                                      new DocTypeMix (EPredefinedDocumentTypeIdentifier.DESPATCHADVICE_FDC_PEPPOL_EU_POACC_TRNS_DESPATCH_ADVICE_3,
                                                                      EPredefinedProcessIdentifier.BIS3_DESPATCH_ADVICE,
                                                                      4),
                                                      new DocTypeMix (EPredefinedDocumentTypeIdentifier.urn_oasis_names_specification_ubl_schema_xsd_ApplicationResponse_2__ApplicationResponse__urn_fdc_peppol_eu_poacc_trns_invoice_response_3__2_1,
                                                                      EPredefinedProcessIdentifier.BIS3_INVOICE_RESPONSE,
                                                                      3),
                                                      new DocTypeMix (EPredefinedDocumentTypeIdentifier.urn_oasis_names_specification_ubl_schema_xsd_ApplicationResponse_2__ApplicationResponse__urn_fdc_peppol_eu_poacc_trns_mlr_3__2_1,
                                                                      EPredefinedProcessIdentifier.BIS3_MLR,
                                                                      1) };

  private static final CountryMix [] COUNTRY_MIX = { new CountryMix ("DE", 20),
                                                     new CountryMix ("NO", 10),
                                                     new CountryMix ("BE", 10),
                                                     new CountryMix ("NL", 8),
                                                     new CountryMix ("SE", 8),
                                                     new CountryMix ("FR", 6),
                                                     new CountryMix ("IT", 5),
                                                     new CountryMix ("AT", 5),
                                                     new CountryMix ("DK", 5),
                                                     new CountryMix ("FI", 4),
                                                     new CountryMix ("PL", 3),
                                                     new CountryMix ("ES", 3),
                                                     new CountryMix ("AU", 3),
                                                     new CountryMix ("IE", 2),
                                                     new CountryMix ("NZ", 2),
                                                     new CountryMix ("SG", 2),
                                                     new CountryMix ("JP", 2),
                                                     new CountryMix ("LU", 1),
                                                     new CountryMix ("PT", 1),
                                                     new CountryMix ("EE", 1) };

  private static int _getTotalWeight (@NonNull final int [] aWeights)
  {
    int ret = 0;
    for (final int n : aWeights)
      ret += n;
    return ret;
  }

  /**
   * Pick an index according to the provided weights.
   *
   * @param aRandom
   *        Random source. May not be <code>null</code>.
   * @param aWeights
   *        The weight of each index. May not be <code>null</code>.
   * @param nTotalWeight
   *        The sum of all weights.
   * @return The chosen index.
   */
  private static int _pickWeighted (@NonNull final Random aRandom,
                                    @NonNull final int [] aWeights,
                                    final int nTotalWeight)
  {
    int nValue = aRandom.nextInt (nTotalWeight);
    for (int i = 0; i < aWeights.length; ++i)
    {
      nValue -= aWeights[i];
      if (nValue < 0)
        return i;
    }
    throw new IllegalStateException ("Weights are inconsistent");
  }

  /**
   * Pick an index in the range 0 (incl.) to nCount (excl.), where low indices are much more likely
   * than high indices.
   *
   * @param aRandom
   *        Random source. May not be <code>null</code>.
   * @param nCount
   *        The number of available indices. Must be &gt; 0.
   * @return The chosen index.
   */
  private static int _pickSkewed (@NonNull final Random aRandom, final int nCount)
  {
    final double d = aRandom.nextDouble ();
    return (int) (d * d * d * nCount);
  }

  /**
   * @param s
   *        Source string. May not be <code>null</code>.
   * @return A new String instance with the same content, like when reading from a backend.
   */
  @NonNull
  private static String _newInstance (@NonNull final String s)
  {
    return new String (s.toCharArray ());
  }

  @NonNull
  private static String _getEndUserID (final int nEndUser)
  {
    // Always create a new String instance, like when reading from a backend
    return "0088:" + StringHelper.getLeadingZero (nEndUser, 13);
  }

  /**
   * Create reporting items and pass each of them to the provided consumer, without keeping them in
   * a list. For the same parameters, the same items are created in the same order.
   *
   * @param nItemCount
   *        The number of items to create. Must be &ge; nEndUserCount.
   * @param nEndUserCount
   *        The number of distinct end users. Must be &gt; 0.
   * @param aConsumer
   *        The consumer to be invoked for each created item. May not be <code>null</code>.
   */
  private static void _forEachReportingItem (final int nItemCount,
                                             final int nEndUserCount,
                                             @NonNull final Consumer <? super PeppolReportingItem> aConsumer)
  {
    final Random aRandom = new Random (RANDOM_SEED);

    final int [] aCountryWeights = new int [COUNTRY_MIX.length];
    for (int i = 0; i < COUNTRY_MIX.length; ++i)
      aCountryWeights[i] = COUNTRY_MIX[i].m_nWeight;
    final int nCountryTotalWeight = _getTotalWeight (aCountryWeights);

    final int [] aDocTypeWeights = new int [DOC_TYPE_MIX.length];
    for (int i = 0; i < DOC_TYPE_MIX.length; ++i)
      aDocTypeWeights[i] = DOC_TYPE_MIX[i].m_nWeight;
    final int nDocTypeTotalWeight = _getTotalWeight (aDocTypeWeights);

    // Fixed country per end user (1 byte per end user)
    final byte [] aEndUserCountry = new byte [nEndUserCount];
    for (int i = 0; i < nEndUserCount; ++i)
      aEndUserCountry[i] = (byte) _pickWeighted (aRandom, aCountryWeights, nCountryTotalWeight);

    // Fixed home country per other service provider, used as sender country (C1)
    final String [] aOtherSPIDs = new String [OTHER_SP_COUNT];
    final String [] aOtherSPCountry = new String [OTHER_SP_COUNT];
    for (int i = 0; i < OTHER_SP_COUNT; ++i)
    {
      aOtherSPIDs[i] = "POP" + StringHelper.getLeadingZero (i + 2, 6);
      aOtherSPCountry[i] = COUNTRY_MIX[_pickWeighted (aRandom, aCountryWeights, nCountryTotalWeight)].m_sCountryCode;
    }

    final int nDaysOfMonth = REPORTING_PERIOD.lengthOfMonth ();
    for (int i = 0; i < nItemCount; ++i)
    {
      // Every end user is used once, the rest is skewed
      final int nEndUser = i < nEndUserCount ? i : _pickSkewed (aRandom, nEndUserCount);
      final String sEndUserCountry = COUNTRY_MIX[aEndUserCountry[nEndUser]].m_sCountryCode;
      final DocTypeMix aDocType = DOC_TYPE_MIX[_pickWeighted (aRandom, aDocTypeWeights, nDocTypeTotalWeight)];
      final int nOtherSP = _pickSkewed (aRandom, OTHER_SP_COUNT);
      final String sOtherSPID = _newInstance (aOtherSPIDs[nOtherSP]);
      final OffsetDateTime aExchangeDT = REPORTING_PERIOD.atDay (1 + i % nDaysOfMonth)
                                                         .atTime (i % 24, i % 60)
                                                         .atOffset (ZoneOffset.UTC);

      final PeppolReportingItem.Builder aBuilder = PeppolReportingItem.builder ()
                                                                      .exchangeDateTime (aExchangeDT)
                                                                      .docTypeIDScheme (_newInstance (aDocType.m_eDocTypeID.getScheme ()))
                                                                      .docTypeIDValue (_newInstance (aDocType.m_eDocTypeID.getValue ()))
                                                                      .processIDScheme (_newInstance (aDocType.m_eProcessID.getScheme ()))
                                                                      .processIDValue (_newInstance (aDocType.m_eProcessID.getValue ()))
                                                                      .transportProtocolPeppolAS4v2 ()
                                                                      .endUserID (_getEndUserID (nEndUser));
      if (aRandom.nextBoolean ())
      {
        // End user is the sender (C1)
        aBuilder.directionSending ().c2ID (MY_SPID).c3ID (sOtherSPID).c1CountryCode (sEndUserCountry);
      }
      else
      {
        // End user is the receiver (C4)
        aBuilder.directionReceiving ()
                .c2ID (sOtherSPID)
                .c3ID (MY_SPID)
                .c1CountryCode (aOtherSPCountry[nOtherSP])
                .c4CountryCode (sEndUserCountry);
      }
      aConsumer.accept (aBuilder.build ());
    }
  }

  /**
   * @return The used heap in bytes, after several explicit garbage collections. Note that
   *         {@link System#gc()} is only a hint for the JVM.
   * @throws InterruptedException
   *         If interrupted while waiting
   */
  private static long _getUsedHeapAfterGC () throws InterruptedException
  {
    final MemoryMXBean aMemoryBean = ManagementFactory.getMemoryMXBean ();
    for (int i = 0; i < 3; ++i)
    {
      System.gc ();
      Thread.sleep (200);
    }
    return aMemoryBean.getHeapMemoryUsage ().getUsed ();
  }

  @NonNull
  private static String _getMB (final long nBytes)
  {
    return String.format (Locale.ROOT, "%.1f MB", Double.valueOf (nBytes / MB));
  }

  @NonNull
  private static String _getSHA256 (final byte @NonNull [] aBytes) throws Exception
  {
    return StringHex.getHexEncoded (MessageDigest.getInstance ("SHA-256").digest (aBytes));
  }

  private static long _getMillis (final long nStartNanos)
  {
    return (System.nanoTime () - nStartNanos) / 1_000_000;
  }

  private static void _runEUSR (final int nItemCount, final int nEndUserCount) throws Exception
  {
    final long nHeapBefore = _getUsedHeapAfterGC ();

    long nStart = System.nanoTime ();
    final EUSRReportingItemAccumulator aAccumulator = new EUSRReportingItemAccumulator ();
    _forEachReportingItem (nItemCount, nEndUserCount, aAccumulator::accept);
    final long nAccumulateMillis = _getMillis (nStart);

    final long nHeapAccumulator = _getUsedHeapAfterGC () - nHeapBefore;

    nStart = System.nanoTime ();
    final EndUserStatisticsReportType aReport = EndUserStatisticsReport.builder ()
                                                                       .monthOf (REPORTING_PERIOD)
                                                                       .reportingServiceProviderID (MY_SPID)
                                                                       .reportingItemAccumulator (aAccumulator)
                                                                       .build ();
    final long nBuildMillis = _getMillis (nStart);

    nStart = System.nanoTime ();
    final byte [] aXML = new EndUserStatisticsReport110Marshaller ().getAsBytes (aReport);
    final long nMarshalMillis = _getMillis (nStart);
    assertNotNull (aXML);

    nStart = System.nanoTime ();
    final Document aDoc = new EndUserStatisticsReport110Marshaller ().getAsDocument (aReport);
    assertNotNull (aDoc);
    final SchematronOutputType aSVRL = EndUserStatisticsReportValidator.getSchematronEUSR_11 ()
                                                                       .applySchematronValidationToSVRL (aDoc, null);
    final long nValidateMillis = _getMillis (nStart);
    assertEquals (0, SVRLHelper.getAllFailedAssertionsAndSuccessfulReports (aSVRL).size ());

    // Every end user was used at least once
    assertEquals (nEndUserCount, aReport.getFullSet ().getSendingOrReceivingEndUsers ().intValueExact ());

    LOGGER.info ("EUSR: " +
                 nItemCount +
                 " items, " +
                 nEndUserCount +
                 " distinct end users (" +
                 aReport.getFullSet ().getSendingEndUsers () +
                 " sending, " +
                 aReport.getFullSet ().getReceivingEndUsers () +
                 " receiving), " +
                 aReport.getSubsetCount () +
                 " subsets");
    LOGGER.info ("EUSR: accumulator heap after GC " +
                 _getMB (nHeapAccumulator) +
                 " (" +
                 (nHeapAccumulator / nEndUserCount) +
                 " bytes per distinct end user)");
    LOGGER.info ("EUSR: accumulate " +
                 nAccumulateMillis +
                 " ms, build " +
                 nBuildMillis +
                 " ms, marshal " +
                 nMarshalMillis +
                 " ms, validate " +
                 nValidateMillis +
                 " ms, XML size " +
                 aXML.length +
                 " bytes, XML SHA-256 " +
                 _getSHA256 (aXML));
  }

  private static void _runTSR (final int nItemCount, final int nEndUserCount) throws Exception
  {
    final long nHeapBefore = _getUsedHeapAfterGC ();

    long nStart = System.nanoTime ();
    final TSRReportingItemAccumulator aAccumulator = new TSRReportingItemAccumulator ();
    _forEachReportingItem (nItemCount, nEndUserCount, aAccumulator::accept);
    final long nAccumulateMillis = _getMillis (nStart);

    final long nHeapAccumulator = _getUsedHeapAfterGC () - nHeapBefore;

    nStart = System.nanoTime ();
    final TransactionStatisticsReportType aReport = TransactionStatisticsReport.builder ()
                                                                               .monthOf (REPORTING_PERIOD)
                                                                               .reportingServiceProviderID (MY_SPID)
                                                                               .reportingItemAccumulator (aAccumulator)
                                                                               .build ();
    final long nBuildMillis = _getMillis (nStart);

    nStart = System.nanoTime ();
    final byte [] aXML = new TransactionStatisticsReport101Marshaller ().getAsBytes (aReport);
    final long nMarshalMillis = _getMillis (nStart);
    assertNotNull (aXML);

    nStart = System.nanoTime ();
    final Document aDoc = new TransactionStatisticsReport101Marshaller ().getAsDocument (aReport);
    assertNotNull (aDoc);
    final SchematronOutputType aSVRL = TransactionStatisticsReportValidator.getSchematronTSR_10 ()
                                                                           .applySchematronValidationToSVRL (aDoc,
                                                                                                             null);
    final long nValidateMillis = _getMillis (nStart);
    assertEquals (0, SVRLHelper.getAllFailedAssertionsAndSuccessfulReports (aSVRL).size ());

    // All document types are eligible for TSR
    assertEquals (nItemCount,
                  aReport.getTotal ().getIncoming ().longValueExact () +
                              aReport.getTotal ().getOutgoing ().longValueExact ());

    LOGGER.info ("TSR: " + nItemCount + " items, " + aReport.getSubtotalCount () + " subtotals");
    LOGGER.info ("TSR: accumulator heap after GC " + _getMB (nHeapAccumulator));
    LOGGER.info ("TSR: accumulate " +
                 nAccumulateMillis +
                 " ms, build " +
                 nBuildMillis +
                 " ms, marshal " +
                 nMarshalMillis +
                 " ms, validate " +
                 nValidateMillis +
                 " ms, XML size " +
                 aXML.length +
                 " bytes, XML SHA-256 " +
                 _getSHA256 (aXML));
  }

  private static void _run (final int nItemCount, final int nEndUserCount) throws Exception
  {
    LOGGER.info ("Starting load test with " +
                 nItemCount +
                 " items and " +
                 nEndUserCount +
                 " distinct end users; max heap " +
                 _getMB (Runtime.getRuntime ().maxMemory ()));

    // Item creation alone, to separate it from the accumulation time
    final long nStart = System.nanoTime ();
    final LongAdder aSum = new LongAdder ();
    _forEachReportingItem (nItemCount, nEndUserCount, x -> aSum.add (x.getEndUserID ().length ()));
    LOGGER.info ("Item creation only: " + _getMillis (nStart) + " ms (checksum " + aSum.sum () + ")");

    _runEUSR (nItemCount, nEndUserCount);
    _runTSR (nItemCount, nEndUserCount);
  }

  @Test
  public void testLoad100k () throws Exception
  {
    _run (100_000, 10_000);
  }

  @Test
  public void testLoad1M () throws Exception
  {
    _run (1_000_000, 100_000);
  }

  @Test
  public void testLoad10M () throws Exception
  {
    _run (10_000_000, 1_000_000);
  }
}
