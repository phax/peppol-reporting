/*
 * Copyright (C) 2026 Philip Helger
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
package com.helger.peppol.reporting.testbackend;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.helger.collection.commons.CommonsArrayList;
import com.helger.collection.commons.CommonsHashSet;
import com.helger.collection.commons.ICommonsList;
import com.helger.collection.commons.ICommonsSet;
import com.helger.config.Config;
import com.helger.config.ConfigFactory;
import com.helger.config.IConfig;
import com.helger.config.source.appl.ConfigurationSourceFunction;
import com.helger.datetime.helper.PDTFactory;
import com.helger.peppol.reporting.api.PeppolReportingItem;
import com.helger.peppol.reporting.api.PeppolReportingItemWithID;
import com.helger.peppol.reporting.api.backend.IPeppolReportingBackend;
import com.helger.peppol.reporting.api.backend.IPeppolReportingBackendProviderSPI;
import com.helger.peppol.reporting.api.backend.IPeppolReportingItemReader;
import com.helger.peppol.reporting.api.backend.PeppolReportingBackend;
import com.helger.peppol.reporting.api.backend.PeppolReportingBackendException;

/**
 * Abstract JUnit 4 base class containing the contract tests every Peppol Reporting backend that
 * stores and reads reporting items must satisfy. Concrete subclasses provide the backend provider
 * via {@link #createProvider()} and optionally override {@link #getConfig()} to supply a
 * backend-specific configuration.
 * <p>
 * The base class manages the backend lifecycle: a fresh backend is created before each test and
 * closed afterwards. A cheap connectivity probe is issued in {@link #setUp()} so that DB-backed
 * tests skip cleanly (via {@link Assume}) when the underlying server is not reachable, instead of
 * failing the build.
 * <p>
 * The contract tests deliberately do <b>not</b> assert any ordering of items returned by
 * <code>iterateReportingItems</code> / <code>forEachReportingItem</code>: per the Javadoc the
 * ordering is unspecified, so assertions use multiset (set + count) equality.
 *
 * @author Philip Helger
 */
public abstract class AbstractPeppolReportingBackendSPITest
{
  private static final Logger LOGGER = LoggerFactory.getLogger (AbstractPeppolReportingBackendSPITest.class);

  protected IPeppolReportingBackendProviderSPI m_aProvider;
  protected IPeppolReportingBackend m_aBackend;
  protected IPeppolReportingItemReader m_aReader;

  /**
   * Stable per-test "base date" used by all queries within a single test method. Computed once in
   * {@link #setUp()} and never mutated, so multiple calls to {@link #testRunBaseDate()} within one
   * test see the same value.
   */
  private LocalDate m_aTestRunBaseDate;

  /**
   * @return A new backend provider to test. Called once per test method.
   */
  @NonNull
  protected abstract IPeppolReportingBackendProviderSPI createProvider ();

  /**
   * @return The configuration to create the backend with. Default is
   *         {@link ConfigFactory#getDefaultConfig()} which loads
   *         <code>application.properties</code> from the classpath.
   */
  @NonNull
  protected IConfig getConfig ()
  {
    return ConfigFactory.getDefaultConfig ();
  }

  @Before
  public void setUp ()
  {
    // Stable per-test base date. 1900-01-01 is well before any real Peppol
    // data and the random offset reduces collisions across separate test
    // runs that share a backend (e.g. a real database).
    final long nOffset = (System.nanoTime () & 0x7fffffffL) % 1000L;
    m_aTestRunBaseDate = LocalDate.of (1900, 1, 1).plusDays (nOffset);

    m_aProvider = createProvider ();
    assertNotNull ("createProvider() returned null", m_aProvider);

    // Creating the backend fails e.g. for SQL/Flyway when the database server
    // is not reachable. Skip the suite cleanly via Assume so the build doesn't
    // fail when an optional dependency isn't running.
    try
    {
      m_aBackend = m_aProvider.createBackend (getConfig ());
    }
    catch (final PeppolReportingBackendException | RuntimeException ex)
    {
      LOGGER.info ("Backend " +
                   m_aProvider.getDisplayName () +
                   " could not be created, skipping: " +
                   ex.getMessage ());
      Assume.assumeNoException ("Backend creation failed, treating as not available", ex);
      return; // unreachable, Assume aborts
    }
    assertNotNull ("createBackend() returned null", m_aBackend);
    assertTrue ("The backend must be able to read reporting items", m_aBackend instanceof IPeppolReportingItemReader);
    m_aReader = (IPeppolReportingItemReader) m_aBackend;

    // Cheap connectivity probe: issue a single-day query for today. For
    // DB-backed backends whose creation does not eagerly connect (Mongo,
    // Redis), this surfaces "DB not running" so the suite is skipped cleanly
    // via Assume rather than reported as a failure.
    try
    {
      final LocalDate aToday = PDTFactory.getCurrentLocalDate ();
      m_aReader.iterateReportingItems (aToday, aToday).forEach (x -> {});
    }
    catch (final RuntimeException | PeppolReportingBackendException ex)
    {
      LOGGER.info ("Backend " +
                   m_aBackend.getDisplayName () +
                   " not available for testing, skipping: " +
                   ex.getMessage ());
      Assume.assumeNoException ("Backend not reachable", ex);
    }
  }

  @After
  public void tearDown ()
  {
    if (m_aBackend != null)
      m_aBackend.close ();
    m_aBackend = null;
    m_aReader = null;
  }

  /**
   * @return The stable base date for the current test method. Always returns the same value within
   *         one test, so it is safe to call multiple times when constructing items and queries.
   */
  @NonNull
  protected final LocalDate testRunBaseDate ()
  {
    return m_aTestRunBaseDate;
  }

  /**
   * Store a reporting item with a new random item ID.
   */
  private void _store (@NonNull final PeppolReportingItem aItem) throws PeppolReportingBackendException
  {
    m_aBackend.storeReportingItem (UUID.randomUUID ().toString (), aItem);
  }

  /**
   * Drain an {@link Iterable} into a multiset-friendly collection (a Set of items, since
   * {@link PeppolReportingItem} implements equals/hashCode and the test items are all distinct by
   * end user ID + timestamp).
   */
  @NonNull
  private static ICommonsSet <PeppolReportingItem> _drainToSet (@Nullable final Iterable <PeppolReportingItem> aIterable)
  {
    final ICommonsSet <PeppolReportingItem> ret = new CommonsHashSet <> ();
    if (aIterable != null)
      for (final PeppolReportingItem aItem : aIterable)
        ret.add (aItem);
    return ret;
  }

  @Test
  public void testProviderIsRegistered () throws PeppolReportingBackendException
  {
    final String sBackendID = m_aProvider.getBackendID ();
    assertTrue (sBackendID.length () > 0);
    assertEquals (m_aProvider.getDisplayName (), m_aBackend.getDisplayName ());

    // The provider must be found via SPI
    assertTrue ("The provider is not registered via SPI",
                PeppolReportingBackend.getAllBackendProviders ()
                                      .containsAny (x -> x.getClass ().equals (m_aProvider.getClass ())));

    // And it must be selectable by its ID, ignoring the case
    final IConfig aSelectConfig = new Config (new ConfigurationSourceFunction (Map.of (PeppolReportingBackend.CONFIG_PEPPOL_REPORTING_BACKEND,
                                                                                       sBackendID.toUpperCase (Locale.ROOT))::get));
    assertSame (m_aProvider.getClass (), PeppolReportingBackend.getBackendProvider (aSelectConfig).getClass ());
  }

  @Test
  public void testCloseIsIdempotent ()
  {
    m_aBackend.close ();
    m_aBackend.close ();
  }

  @Test
  public void testIsReady ()
  {
    // setUp ensured that the storage is reachable
    assertTrue (m_aBackend.isReady (Duration.ofSeconds (5)));
    // Also with a timeout below the granularity of the backends
    assertTrue (m_aBackend.isReady (Duration.ofMillis (500)));
  }

  @Test
  public void testIsReadyAfterClose ()
  {
    m_aBackend.close ();
    assertFalse (m_aBackend.isReady (Duration.ofSeconds (5)));
  }

  @Test
  public void testStoreAfterCloseRejected ()
  {
    m_aBackend.close ();
    try
    {
      _store (PeppolReportingTestItems.sendingItem (testRunBaseDate (), 0));
      fail ("storeReportingItem on a closed backend must throw IllegalStateException");
    }
    catch (final IllegalStateException ex)
    {
      // expected
    }
    catch (final PeppolReportingBackendException ex)
    {
      fail ("Expected IllegalStateException but got PeppolReportingBackendException: " + ex.getMessage ());
    }
  }

  @Test
  public void testQueryAfterCloseRejected ()
  {
    m_aBackend.close ();
    final LocalDate aDate = testRunBaseDate ();
    try
    {
      m_aReader.iterateReportingItems (aDate, aDate).forEach (x -> {});
      fail ("iterateReportingItems on a closed backend must throw IllegalStateException");
    }
    catch (final IllegalStateException ex)
    {
      // expected
    }
    catch (final PeppolReportingBackendException ex)
    {
      fail ("Expected IllegalStateException but got PeppolReportingBackendException: " + ex.getMessage ());
    }
  }

  @Test
  @SuppressWarnings ("removal")
  public void testDeprecatedStoreWithoutItemID () throws PeppolReportingBackendException
  {
    final LocalDate aDate = testRunBaseDate ();
    final PeppolReportingItem aItem = PeppolReportingTestItems.sendingItem (aDate, 2);

    m_aBackend.storeReportingItem (aItem);

    assertTrue (_drainToSet (m_aReader.iterateReportingItems (aDate, aDate)).contains (aItem));
  }

  // ---------------------------------------------------------------------
  // Argument validation
  // ---------------------------------------------------------------------

  @Test
  public void testNullArgumentsRejected () throws PeppolReportingBackendException
  {
    final LocalDate aDate = testRunBaseDate ();

    try
    {
      m_aBackend.storeReportingItem ("id", null);
      fail ("storeReportingItem(id, null) must throw");
    }
    catch (final NullPointerException ex)
    {
      // expected (ValueEnforcer.notNull throws NullPointerException)
    }

    try
    {
      m_aBackend.storeReportingItem (null, PeppolReportingTestItems.sendingItem (aDate, 0));
      fail ("storeReportingItem(null, item) must throw");
    }
    catch (final NullPointerException ex)
    {
      // expected (ValueEnforcer.notEmpty throws NullPointerException)
    }

    try
    {
      m_aBackend.storeReportingItem ("", PeppolReportingTestItems.sendingItem (aDate, 0));
      fail ("storeReportingItem(\"\", item) must throw");
    }
    catch (final IllegalArgumentException ex)
    {
      // expected (ValueEnforcer.notEmpty throws IllegalArgumentException)
    }

    try
    {
      m_aReader.iterateReportingItems (null, aDate);
      fail ("iterateReportingItems(null, end) must throw");
    }
    catch (final NullPointerException ex)
    {
      // expected
    }

    try
    {
      m_aReader.iterateReportingItems (aDate, null);
      fail ("iterateReportingItems(start, null) must throw");
    }
    catch (final NullPointerException ex)
    {
      // expected
    }

    try
    {
      m_aReader.forEachReportingItem (aDate, aDate, (Consumer <? super PeppolReportingItem>) null);
      fail ("forEachReportingItem(_, _, null) must throw");
    }
    catch (final NullPointerException ex)
    {
      // expected
    }
  }

  @Test
  public void testReversedRangeRejected () throws PeppolReportingBackendException
  {
    final LocalDate aStart = testRunBaseDate ().plusDays (5);
    final LocalDate aEnd = aStart.minusDays (1);
    try
    {
      m_aReader.iterateReportingItems (aStart, aEnd);
      fail ("iterateReportingItems with end < start must throw");
    }
    catch (final IllegalArgumentException ex)
    {
      // expected
    }
  }

  // ---------------------------------------------------------------------
  // Store / retrieve contract
  // ---------------------------------------------------------------------

  @Test
  public void testStoreAndRetrieveSingleItem () throws PeppolReportingBackendException
  {
    final LocalDate aDate = testRunBaseDate ();
    final PeppolReportingItem aItem = PeppolReportingTestItems.sendingItem (aDate, 1);

    _store (aItem);

    final ICommonsSet <PeppolReportingItem> aFound = _drainToSet (m_aReader.iterateReportingItems (aDate, aDate));
    assertTrue ("Stored item must be returned by a single-day query: " + aFound, aFound.contains (aItem));
  }

  @Test
  public void testStoreMultipleAcrossDays () throws PeppolReportingBackendException
  {
    final LocalDate aBase = testRunBaseDate ();
    final PeppolReportingItem aDay0a = PeppolReportingTestItems.sendingItem (aBase, 100);
    final PeppolReportingItem aDay0b = PeppolReportingTestItems.receivingItem (aBase, 101);
    final PeppolReportingItem aDay1 = PeppolReportingTestItems.sendingItem (aBase.plusDays (1), 102);
    final PeppolReportingItem aDay2 = PeppolReportingTestItems.receivingItem (aBase.plusDays (2), 103);

    _store (aDay0a);
    _store (aDay0b);
    _store (aDay1);
    _store (aDay2);

    // Full range
    final ICommonsSet <PeppolReportingItem> aAll = _drainToSet (m_aReader.iterateReportingItems (aBase,
                                                                                                  aBase.plusDays (2)));
    assertTrue (aAll.contains (aDay0a));
    assertTrue (aAll.contains (aDay0b));
    assertTrue (aAll.contains (aDay1));
    assertTrue (aAll.contains (aDay2));

    // Day 0 only
    final ICommonsSet <PeppolReportingItem> aDay0 = _drainToSet (m_aReader.iterateReportingItems (aBase, aBase));
    assertTrue (aDay0.contains (aDay0a));
    assertTrue (aDay0.contains (aDay0b));
    assertFalse (aDay0.contains (aDay1));
    assertFalse (aDay0.contains (aDay2));

    // Days 1..2
    final ICommonsSet <PeppolReportingItem> aDay12 = _drainToSet (m_aReader.iterateReportingItems (aBase.plusDays (1),
                                                                                                    aBase.plusDays (2)));
    assertFalse (aDay12.contains (aDay0a));
    assertFalse (aDay12.contains (aDay0b));
    assertTrue (aDay12.contains (aDay1));
    assertTrue (aDay12.contains (aDay2));
  }

  @Test
  public void testStoreWithItemIDs () throws PeppolReportingBackendException
  {
    final LocalDate aDate = testRunBaseDate ();
    final PeppolReportingItem aSingle = PeppolReportingTestItems.sendingItem (aDate, 200);
    final PeppolReportingItem aBatch1 = PeppolReportingTestItems.sendingItem (aDate, 201);
    final PeppolReportingItem aBatch2 = PeppolReportingTestItems.receivingItem (aDate, 202);

    m_aBackend.storeReportingItem ("single", aSingle);
    m_aBackend.storeReportingItems (new CommonsArrayList <> (new PeppolReportingItemWithID ("batch1", aBatch1),
                                                             new PeppolReportingItemWithID ("batch2", aBatch2)));
    // An empty batch is fine
    m_aBackend.storeReportingItems (new CommonsArrayList <> ());

    final ICommonsSet <PeppolReportingItem> aFound = _drainToSet (m_aReader.iterateReportingItems (aDate, aDate));
    assertTrue (aFound.contains (aSingle));
    assertTrue (aFound.contains (aBatch1));
    assertTrue (aFound.contains (aBatch2));
  }

  @Test
  public void testInclusiveStartAndEndDate () throws PeppolReportingBackendException
  {
    final LocalDate aBase = testRunBaseDate ();
    final PeppolReportingItem aOnStart = PeppolReportingTestItems.sendingItem (aBase, 200);
    final PeppolReportingItem aOnEnd = PeppolReportingTestItems.receivingItem (aBase.plusDays (3), 201);

    _store (aOnStart);
    _store (aOnEnd);

    final ICommonsSet <PeppolReportingItem> aFound = _drainToSet (m_aReader.iterateReportingItems (aBase,
                                                                                                    aBase.plusDays (3)));
    assertTrue ("Item exactly on start date must be inclusive: " + aFound, aFound.contains (aOnStart));
    assertTrue ("Item exactly on end date must be inclusive: " + aFound, aFound.contains (aOnEnd));
  }

  @Test
  public void testSingleDayRange () throws PeppolReportingBackendException
  {
    final LocalDate aDate = testRunBaseDate ();
    final PeppolReportingItem aItem = PeppolReportingTestItems.sendingItem (aDate, 300);
    _store (aItem);

    // start == end is legal
    final ICommonsSet <PeppolReportingItem> aFound = _drainToSet (m_aReader.iterateReportingItems (aDate, aDate));
    assertTrue (aFound.contains (aItem));
  }

  @Test
  public void testEmptyResultRange () throws PeppolReportingBackendException
  {
    // Pick a far-future date that we never store anything on. The iterable
    // must be non-null and produce no items.
    final LocalDate aFuture = LocalDate.of (2999, 1, 1);
    final Iterable <PeppolReportingItem> aIt = m_aReader.iterateReportingItems (aFuture, aFuture.plusDays (10));
    assertNotNull ("iterateReportingItems must never return null", aIt);
    int nCount = 0;
    for (final PeppolReportingItem aItem : aIt)
    {
      // Should not iterate anything for an empty range, but tolerate items
      // that other tests on the same shared backend might have stored.
      if (!aItem.getExchangeDTUTC ().toLocalDate ().isBefore (aFuture) &&
          !aItem.getExchangeDTUTC ().toLocalDate ().isAfter (aFuture.plusDays (10)))
        nCount++;
    }
    assertEquals ("Future-only range must produce zero items", 0, nCount);
  }

  @Test
  public void testQueryYearMonthOverloadMatchesDateRange () throws PeppolReportingBackendException
  {
    final YearMonth aYM = YearMonth.of (1900, 1);
    // Items in this YearMonth — using deterministic dates that won't collide
    // with testRunBaseDate's offset window cleanly, but YearMonth = 1900-01
    // covers all of testRunBaseDate's possible days.
    final PeppolReportingItem a1 = PeppolReportingTestItems.sendingItem (aYM.atDay (1), 400);
    final PeppolReportingItem a2 = PeppolReportingTestItems.receivingItem (aYM.atEndOfMonth (), 401);

    _store (a1);
    _store (a2);

    final ICommonsSet <PeppolReportingItem> aViaYM = _drainToSet (m_aReader.iterateReportingItems (aYM));
    final ICommonsSet <PeppolReportingItem> aViaRange = _drainToSet (m_aReader.iterateReportingItems (aYM.atDay (1),
                                                                                                       aYM.atEndOfMonth ()));
    assertEquals ("YearMonth overload must return the same items as the equivalent date range", aViaRange, aViaYM);
    assertTrue (aViaYM.contains (a1));
    assertTrue (aViaYM.contains (a2));
  }

  @Test
  public void testForEachMatchesIterate () throws PeppolReportingBackendException
  {
    final LocalDate aBase = testRunBaseDate ();
    _store (PeppolReportingTestItems.sendingItem (aBase, 500));
    _store (PeppolReportingTestItems.receivingItem (aBase, 501));
    _store (PeppolReportingTestItems.sendingItem (aBase.plusDays (1), 502));

    final ICommonsSet <PeppolReportingItem> aViaIterate = _drainToSet (m_aReader.iterateReportingItems (aBase,
                                                                                                         aBase.plusDays (1)));

    final ICommonsSet <PeppolReportingItem> aViaForEach = new CommonsHashSet <> ();
    m_aReader.forEachReportingItem (aBase, aBase.plusDays (1), aViaForEach::add);

    assertEquals ("forEachReportingItem must return the same multiset as iterateReportingItems",
                  aViaIterate,
                  aViaForEach);
  }

  @Test
  public void testForEachYearMonthMatchesIterate () throws PeppolReportingBackendException
  {
    final YearMonth aYM = YearMonth.of (1900, 1);
    _store (PeppolReportingTestItems.sendingItem (aYM.atDay (1), 510));
    _store (PeppolReportingTestItems.receivingItem (aYM.atEndOfMonth (), 511));

    final ICommonsSet <PeppolReportingItem> aViaIterate = _drainToSet (m_aReader.iterateReportingItems (aYM));

    final ICommonsSet <PeppolReportingItem> aViaForEach = new CommonsHashSet <> ();
    m_aReader.forEachReportingItem (aYM, aViaForEach::add);

    assertEquals ("forEachReportingItem(YearMonth) must return the same multiset as iterateReportingItems(YearMonth)",
                  aViaIterate,
                  aViaForEach);
  }

  @Test
  public void testForEachConsumerExceptionPropagated () throws PeppolReportingBackendException
  {
    final LocalDate aDate = testRunBaseDate ();
    _store (PeppolReportingTestItems.sendingItem (aDate, 520));
    _store (PeppolReportingTestItems.receivingItem (aDate, 521));

    final IllegalStateException aConsumerEx = new IllegalStateException ("Consumer failure for testing");
    final ICommonsList <PeppolReportingItem> aConsumed = new CommonsArrayList <> ();
    try
    {
      m_aReader.forEachReportingItem (aDate, aDate, x -> {
        aConsumed.add (x);
        throw aConsumerEx;
      });
      fail ("The exception of the consumer must be propagated");
    }
    catch (final IllegalStateException ex)
    {
      assertSame ("The original exception of the consumer must be propagated", aConsumerEx, ex);
    }
    assertEquals ("The iteration must stop after the consumer threw an exception", 1, aConsumed.size ());
  }

  @Test
  public void testNonEligibleDocTypeFiltered () throws PeppolReportingBackendException
  {
    final LocalDate aDate = testRunBaseDate ();
    final PeppolReportingItem aDropped = PeppolReportingTestItems.nonEligibleItem (aDate);

    // Must not throw — non-eligible items are silently filtered out.
    _store (aDropped);

    final ICommonsSet <PeppolReportingItem> aFound = _drainToSet (m_aReader.iterateReportingItems (aDate, aDate));
    assertFalse ("Non-eligible doctype items must be silently filtered and not stored: " + aFound,
                 aFound.contains (aDropped));
  }

  @NonNull
  private static ICommonsSet <PeppolReportingItem> _missing (@NonNull final ICommonsSet <PeppolReportingItem> aExpected,
                                                             @NonNull final ICommonsSet <PeppolReportingItem> aActual)
  {
    final ICommonsSet <PeppolReportingItem> ret = new CommonsHashSet <> (aExpected);
    ret.removeAll (aActual);
    return ret;
  }

  @Test
  public void testStoreManyAndRetrieveAllRegardlessOfOrder () throws PeppolReportingBackendException
  {
    final LocalDate aBase = testRunBaseDate ();
    final ICommonsSet <PeppolReportingItem> aStored = new CommonsHashSet <> ();
    for (int i = 0; i < 50; i++)
    {
      final PeppolReportingItem aItem = (i % 2 == 0) ? PeppolReportingTestItems.sendingItem (aBase, 600 + i)
                                                     : PeppolReportingTestItems.receivingItem (aBase.plusDays (1),
                                                                                               600 + i);
      _store (aItem);
      aStored.add (aItem);
    }

    final ICommonsSet <PeppolReportingItem> aRetrieved = _drainToSet (m_aReader.iterateReportingItems (aBase,
                                                                                                        aBase.plusDays (1)));
    // Subset check (other test runs in a shared backend may have left noise).
    assertTrue ("All stored items must be retrievable, regardless of ordering. Missing: " +
                _missing (aStored, aRetrieved),
                aRetrieved.containsAll (aStored));
  }
}
