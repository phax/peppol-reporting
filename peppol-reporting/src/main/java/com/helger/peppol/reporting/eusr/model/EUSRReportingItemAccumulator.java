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
package com.helger.peppol.reporting.eusr.model;

import java.util.Map;

import org.jspecify.annotations.NonNull;

import com.helger.annotation.Nonempty;
import com.helger.annotation.concurrent.NotThreadSafe;
import com.helger.base.numeric.BigHelper;
import com.helger.collection.commons.CommonsHashMap;
import com.helger.collection.commons.CommonsTreeMap;
import com.helger.collection.commons.ICommonsMap;
import com.helger.collection.map.IntIntMap;
import com.helger.peppol.reporting.api.EPeppolReportType;
import com.helger.peppol.reporting.api.PeppolReportingHelper;
import com.helger.peppol.reporting.api.PeppolReportingItem;
import com.helger.peppol.reporting.jaxb.eusr.v110.EndUserStatisticsReportType;
import com.helger.peppol.reporting.jaxb.eusr.v110.FullSetType;
import com.helger.peppol.reporting.jaxb.eusr.v110.SubsetKeyType;
import com.helger.peppol.reporting.jaxb.eusr.v110.SubsetType;

/**
 * Accumulator for EUSR reporting items that supports batched (streaming) input.
 * <p>
 * Use {@link #accept(PeppolReportingItem)} to feed items one by one (potentially across many
 * batches), then call {@link #fillReport(EndUserStatisticsReportType)} to populate the report.
 * </p>
 * <p>
 * Each distinct end user ID is stored only once and mapped to an int index. The full set and each
 * subset only keep the indices of their end users, together with the information whether the end
 * user was sending, receiving or both.
 * </p>
 * <p>
 * <strong>Thread-safety:</strong> This class is <em>not</em> thread-safe. Callers must not share an
 * instance across threads without external synchronisation.
 * </p>
 *
 * @author Philip Helger
 * @since 4.1.4
 */
@NotThreadSafe
public class EUSRReportingItemAccumulator
{
  private static final int FLAG_SENDING = 1;
  private static final int FLAG_RECEIVING = 2;

  private static final class EndUserCounter
  {
    // Maps the end user index to a combination of FLAG_SENDING and FLAG_RECEIVING
    private final IntIntMap m_aFlags = new IntIntMap ();
    private int m_nSenders = 0;
    private int m_nReceivers = 0;

    public void inc (final int nEndUserIndex, final int nFlag)
    {
      // 0 (IntIntMap.NO_VALUE) means the end user is not contained yet
      final int nOldFlags = m_aFlags.get (nEndUserIndex);
      if ((nOldFlags & nFlag) == 0)
      {
        m_aFlags.put (nEndUserIndex, nOldFlags | nFlag);
        if (nFlag == FLAG_SENDING)
          m_nSenders++;
        else
          m_nReceivers++;
      }
    }

    public void fillCounts (@NonNull final FullSetType aFullSet)
    {
      aFullSet.setSendingEndUsers (BigHelper.toBigInteger (m_nSenders));
      aFullSet.setReceivingEndUsers (BigHelper.toBigInteger (m_nReceivers));
      aFullSet.setSendingOrReceivingEndUsers (BigHelper.toBigInteger (m_aFlags.size ()));
    }

    public void fillCounts (@NonNull final SubsetType aSubset)
    {
      aSubset.setSendingEndUsers (BigHelper.toBigInteger (m_nSenders));
      aSubset.setReceivingEndUsers (BigHelper.toBigInteger (m_nReceivers));
      aSubset.setSendingOrReceivingEndUsers (BigHelper.toBigInteger (m_aFlags.size ()));
    }
  }

  /**
   * All counters that are affected by a single combination of document type, process and end user
   * country. This avoids looking up each subset map for every item.
   */
  private static final class SubsetCounters
  {
    private final EndUserCounter m_aDT_PR;
    private final EndUserCounter m_aEUC;
    private final EndUserCounter m_aDT_EUC;
    private final EndUserCounter m_aDT_PR_EUC = new EndUserCounter ();

    SubsetCounters (@NonNull final EndUserCounter aDT_PR,
                    @NonNull final EndUserCounter aEUC,
                    @NonNull final EndUserCounter aDT_EUC)
    {
      m_aDT_PR = aDT_PR;
      m_aEUC = aEUC;
      m_aDT_EUC = aDT_EUC;
    }

    public void inc (final int nEndUserIndex, final int nFlag)
    {
      m_aDT_PR.inc (nEndUserIndex, nFlag);
      m_aEUC.inc (nEndUserIndex, nFlag);
      m_aDT_EUC.inc (nEndUserIndex, nFlag);
      m_aDT_PR_EUC.inc (nEndUserIndex, nFlag);
    }
  }

  // Maps each distinct end user ID to its index
  private final ICommonsMap <String, Integer> m_aEndUserIndex = new CommonsHashMap <> ();

  // Full-set counter
  private final EndUserCounter m_aFullSet = new EndUserCounter ();

  // Subset maps - sorted only when filling the report
  private final ICommonsMap <SubsetKeyDT_PR, EndUserCounter> m_aMapDT_PR = new CommonsHashMap <> ();
  private final ICommonsMap <SubsetKeyEUC, EndUserCounter> m_aMapEUC = new CommonsHashMap <> ();
  private final ICommonsMap <SubsetKeyDT_EUC, EndUserCounter> m_aMapDT_EUC = new CommonsHashMap <> ();
  private final ICommonsMap <SubsetKeyDT_PR_EUC, SubsetCounters> m_aMapDT_PR_EUC = new CommonsHashMap <> ();

  public EUSRReportingItemAccumulator ()
  {}

  @NonNull
  private SubsetCounters _createSubsetCounters (@NonNull final SubsetKeyDT_PR_EUC aKeyDT_PR_EUC)
  {
    final SubsetKeyDT_PR aKeyDT_PR = new SubsetKeyDT_PR (aKeyDT_PR_EUC.getDocTypeIDScheme (),
                                                         aKeyDT_PR_EUC.getDocTypeIDValue (),
                                                         aKeyDT_PR_EUC.getProcessIDScheme (),
                                                         aKeyDT_PR_EUC.getProcessIDValue ());
    final SubsetKeyEUC aKeyEUC = new SubsetKeyEUC (aKeyDT_PR_EUC.getEndUserCountryCode ());
    final SubsetKeyDT_EUC aKeyDT_EUC = new SubsetKeyDT_EUC (aKeyDT_PR_EUC.getDocTypeIDScheme (),
                                                            aKeyDT_PR_EUC.getDocTypeIDValue (),
                                                            aKeyDT_PR_EUC.getEndUserCountryCode ());
    return new SubsetCounters (m_aMapDT_PR.computeIfAbsent (aKeyDT_PR, x -> new EndUserCounter ()),
                               m_aMapEUC.computeIfAbsent (aKeyEUC, x -> new EndUserCounter ()),
                               m_aMapDT_EUC.computeIfAbsent (aKeyDT_EUC, x -> new EndUserCounter ()));
  }

  private int _getEndUserIndex (@NonNull final String sEndUserID)
  {
    Integer aIndex = m_aEndUserIndex.get (sEndUserID);
    if (aIndex == null)
    {
      aIndex = Integer.valueOf (m_aEndUserIndex.size ());
      m_aEndUserIndex.put (sEndUserID, aIndex);
    }
    return aIndex.intValue ();
  }

  /**
   * Accept a single {@link PeppolReportingItem} and accumulate its data into the internal state.
   * May be called multiple times, across multiple batches, before {@link #fillReport}.
   *
   * @param aItem
   *        The reporting item; must not be {@code null}.
   */
  public void accept (@NonNull final PeppolReportingItem aItem)
  {
    // Explicitly avoid counting e.g. MLS messages for EUSR (see SPOG on MLS)
    if (PeppolReportingHelper.isDocumentTypeEligableForReporting (EPeppolReportType.EUSR_V11,
                                                                  aItem.getDocTypeIDScheme (),
                                                                  aItem.getDocTypeIDValue ()))
    {
      final SubsetKeyDT_PR_EUC aKeyDT_PR_EUC = new SubsetKeyDT_PR_EUC (aItem.getDocTypeIDScheme (),
                                                                       aItem.getDocTypeIDValue (),
                                                                       aItem.getProcessIDScheme (),
                                                                       aItem.getProcessIDValue (),
                                                                       aItem.getEndUserCountryCode ());
      SubsetCounters aCounters = m_aMapDT_PR_EUC.get (aKeyDT_PR_EUC);
      if (aCounters == null)
      {
        aCounters = _createSubsetCounters (aKeyDT_PR_EUC);
        m_aMapDT_PR_EUC.put (aKeyDT_PR_EUC, aCounters);
      }

      final int nEndUserIndex = _getEndUserIndex (aItem.getEndUserID ());
      final int nFlag = aItem.isSending () ? FLAG_SENDING : FLAG_RECEIVING;
      aCounters.inc (nEndUserIndex, nFlag);
      m_aFullSet.inc (nEndUserIndex, nFlag);
    }
  }

  @NonNull
  private static SubsetKeyType _createSubsetKey (@NonNull @Nonempty final String sMetaSchemeID,
                                                 @NonNull @Nonempty final String sSchemeID,
                                                 @NonNull @Nonempty final String sValue)
  {
    final SubsetKeyType ret = new SubsetKeyType ();
    ret.setMetaSchemeID (sMetaSchemeID);
    ret.setSchemeID (sSchemeID);
    ret.setValue (sValue);
    return ret;
  }

  /**
   * Write the accumulated data as FullSet and Subsets into the given report. Call this after all
   * {@link #accept} calls have been made.
   *
   * @param aReport
   *        The report to populate; must not be {@code null}.
   */
  public void fillReport (@NonNull final EndUserStatisticsReportType aReport)
  {
    // Add full set
    {
      final FullSetType aFullSet = new FullSetType ();
      m_aFullSet.fillCounts (aFullSet);
      aReport.setFullSet (aFullSet);
    }

    // DT+PR subsets
    for (final Map.Entry <SubsetKeyDT_PR, EndUserCounter> e : new CommonsTreeMap <> (m_aMapDT_PR).entrySet ())
    {
      final SubsetKeyDT_PR aKey = e.getKey ();

      final SubsetType aSubset = new SubsetType ();
      aSubset.setType (SubsetKeyDT_PR.TYPE);
      aSubset.addKey (_createSubsetKey (CEUSR.EUSR_METASCHEME_DT,
                                        aKey.getDocTypeIDScheme (),
                                        aKey.getDocTypeIDValue ()));
      aSubset.addKey (_createSubsetKey (CEUSR.EUSR_METASCHEME_PR,
                                        aKey.getProcessIDScheme (),
                                        aKey.getProcessIDValue ()));
      e.getValue ().fillCounts (aSubset);
      aReport.addSubset (aSubset);
    }

    // EUC subsets
    for (final Map.Entry <SubsetKeyEUC, EndUserCounter> e : new CommonsTreeMap <> (m_aMapEUC).entrySet ())
    {
      final SubsetKeyEUC aKey = e.getKey ();

      final SubsetType aSubset = new SubsetType ();
      aSubset.setType (SubsetKeyEUC.TYPE);
      aSubset.addKey (_createSubsetKey (CEUSR.EUSR_METASCHEME_CC,
                                        CEUSR.EUSR_SCHEME_CC_END_USER_COUNTRY,
                                        aKey.getEndUserCountryCode ()));
      e.getValue ().fillCounts (aSubset);
      aReport.addSubset (aSubset);
    }

    // DT+EUC subsets
    for (final Map.Entry <SubsetKeyDT_EUC, EndUserCounter> e : new CommonsTreeMap <> (m_aMapDT_EUC).entrySet ())
    {
      final SubsetKeyDT_EUC aKey = e.getKey ();

      final SubsetType aSubset = new SubsetType ();
      aSubset.setType (SubsetKeyDT_EUC.TYPE);
      aSubset.addKey (_createSubsetKey (CEUSR.EUSR_METASCHEME_DT,
                                        aKey.getDocTypeIDScheme (),
                                        aKey.getDocTypeIDValue ()));
      aSubset.addKey (_createSubsetKey (CEUSR.EUSR_METASCHEME_CC,
                                        CEUSR.EUSR_SCHEME_CC_END_USER_COUNTRY,
                                        aKey.getEndUserCountryCode ()));
      e.getValue ().fillCounts (aSubset);
      aReport.addSubset (aSubset);
    }

    // DT+PR+EUC subsets
    for (final Map.Entry <SubsetKeyDT_PR_EUC, SubsetCounters> e : new CommonsTreeMap <> (m_aMapDT_PR_EUC).entrySet ())
    {
      final SubsetKeyDT_PR_EUC aKey = e.getKey ();

      final SubsetType aSubset = new SubsetType ();
      aSubset.setType (SubsetKeyDT_PR_EUC.TYPE);
      aSubset.addKey (_createSubsetKey (CEUSR.EUSR_METASCHEME_DT,
                                        aKey.getDocTypeIDScheme (),
                                        aKey.getDocTypeIDValue ()));
      aSubset.addKey (_createSubsetKey (CEUSR.EUSR_METASCHEME_PR,
                                        aKey.getProcessIDScheme (),
                                        aKey.getProcessIDValue ()));
      aSubset.addKey (_createSubsetKey (CEUSR.EUSR_METASCHEME_CC,
                                        CEUSR.EUSR_SCHEME_CC_END_USER_COUNTRY,
                                        aKey.getEndUserCountryCode ()));
      e.getValue ().m_aDT_PR_EUC.fillCounts (aSubset);
      aReport.addSubset (aSubset);
    }
  }
}
