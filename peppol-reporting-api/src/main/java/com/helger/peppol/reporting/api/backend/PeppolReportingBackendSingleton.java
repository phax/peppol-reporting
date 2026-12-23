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

import java.util.concurrent.atomic.AtomicBoolean;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.helger.annotation.concurrent.ThreadSafe;
import com.helger.annotation.style.UsedViaReflection;
import com.helger.base.enforce.ValueEnforcer;
import com.helger.base.exception.InitializationException;
import com.helger.config.IConfig;
import com.helger.scope.IScope;
import com.helger.scope.singleton.AbstractGlobalSingleton;

/**
 * Global scope singleton that holds the one Peppol Reporting backend of an application. The backend
 * is created once, when the singleton is first used, shared by all threads and closed when the
 * global scope ends. This avoids creating a backend (and e.g. opening a database connection) for
 * every reporting item to be stored.<br>
 * The configuration must be provided via {@link #setConfig(IConfig)} before the singleton is used
 * for the first time:
 *
 * <pre>
 * // At startup, after the global scope was created
 * PeppolReportingBackendSingleton.setConfig (aConfig);
 *
 * // Anywhere in the application
 * PeppolReportingBackendSingleton.getBackend ().storeReportingItem (sItemID, aReportingItem);
 *
 * // At shutdown the backend is closed automatically, when the global scope ends
 * ScopeManager.onGlobalEnd ();
 * </pre>
 *
 * @author Philip Helger
 * @since 5.1.0
 */
@ThreadSafe
public final class PeppolReportingBackendSingleton extends AbstractGlobalSingleton
{
  private static final Logger LOGGER = LoggerFactory.getLogger (PeppolReportingBackendSingleton.class);
  private static final AtomicBoolean INITED = new AtomicBoolean (false);

  /** The configuration used to create the backend. */
  private static volatile IConfig s_aConfig;

  private IPeppolReportingBackend m_aBackend;

  /**
   * @deprecated Only called via reflection
   */
  @Deprecated (forRemoval = false)
  @UsedViaReflection
  public PeppolReportingBackendSingleton ()
  {}

  /**
   * @return <code>true</code> if the backend of this singleton was already created and the global
   *         scope did not end yet, <code>false</code> if not.
   */
  public static boolean isAlreadyInitialized ()
  {
    return INITED.get ();
  }

  /**
   * @return The configuration used to create the backend. May be <code>null</code> if
   *         {@link #setConfig(IConfig)} was not yet called.
   */
  @Nullable
  public static IConfig getConfig ()
  {
    return s_aConfig;
  }

  /**
   * Set the configuration used to create the backend via
   * {@link PeppolReportingBackend#createBackend(IConfig)}. This must be called before the singleton
   * is used for the first time. Calls after that have no effect, until the global scope ended.
   *
   * @param aConfig
   *        The configuration to use. May not be <code>null</code>.
   */
  public static void setConfig (@NonNull final IConfig aConfig)
  {
    ValueEnforcer.notNull (aConfig, "Config");
    if (isAlreadyInitialized ())
    {
      LOGGER.error ("Setting the PeppolReportingBackendSingleton configuration after initialization has no effect and is ignored!");
    }
    else
    {
      s_aConfig = aConfig;
    }
  }

  @Override
  protected void onAfterInstantiation (@NonNull final IScope aScope)
  {
    final IConfig aConfig = s_aConfig;
    if (aConfig == null)
      throw new InitializationException ("No configuration was provided for the Peppol Reporting backend - call PeppolReportingBackendSingleton.setConfig first");

    try
    {
      m_aBackend = PeppolReportingBackend.createBackend (aConfig);
    }
    catch (final PeppolReportingBackendException ex)
    {
      throw new InitializationException ("Failed to init the Peppol Reporting backend", ex);
    }

    INITED.set (true);
    LOGGER.info ("Initialized Peppol Reporting " + m_aBackend.getDisplayName () + " backend");
  }

  @Override
  protected void onBeforeDestroy (@NonNull final IScope aScopeToBeDestroyed)
  {
    final IPeppolReportingBackend aBackend = m_aBackend;
    if (aBackend != null)
      aBackend.close ();
  }

  @Override
  protected void onDestroy (@NonNull final IScope aScopeInDestruction)
  {
    INITED.set (false);
  }

  /**
   * @return The global singleton instance. Creates the backend on the first call. Never
   *         <code>null</code>.
   * @throws InitializationException
   *         On the first call, if no configuration was set or if the backend could not be created
   */
  @NonNull
  public static PeppolReportingBackendSingleton getInstance ()
  {
    return getGlobalSingleton (PeppolReportingBackendSingleton.class);
  }

  /**
   * Get the shared backend, if the singleton was already successfully instantiated in the current
   * global scope. Contrary to {@link #getBackend()} this never creates the backend and never throws
   * an exception, so it is e.g. suitable for health checks.
   *
   * @return The shared backend or <code>null</code> if there is no global scope, the singleton was
   *         not yet (successfully) instantiated or the global scope is ending. It must not be closed
   *         by the caller.
   */
  @Nullable
  public static IPeppolReportingBackend getBackendOrNull ()
  {
    final PeppolReportingBackendSingleton aInstance = getGlobalSingletonIfInstantiated (PeppolReportingBackendSingleton.class);
    return aInstance == null ? null : aInstance.m_aBackend;
  }

  /**
   * @return The shared backend. Never <code>null</code>. It must not be closed by the caller - it
   *         is closed when the global scope ends.
   * @throws InitializationException
   *         On the first call, if no configuration was set or if the backend could not be created
   * @throws IllegalStateException
   *         If the backend could not be created on an earlier call
   */
  @NonNull
  public static IPeppolReportingBackend getBackend ()
  {
    final PeppolReportingBackendSingleton aInstance = getInstance ();
    final IPeppolReportingBackend ret = aInstance.m_aBackend;
    if (ret == null)
      throw new IllegalStateException ("The Peppol Reporting backend could not be initialized");
    return ret;
  }
}
