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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;

/**
 * Test class for class {@link MongoClientWrapper}. No running MongoDB is needed, because the
 * client connects lazily.
 *
 * @author Philip Helger
 */
public final class MongoClientWrapperTest
{
  private static final String CONNECTION_STRING = "mongodb://localhost";
  private static final String DB_NAME = "peppol-reporting-test";

  @Test
  public void testOwnedClient ()
  {
    try (final MongoClientWrapper aWrapper = new MongoClientWrapper (CONNECTION_STRING, DB_NAME))
    {
      assertTrue (aWrapper.isOwningMongoClient ());
      assertNotNull (aWrapper.getMongoClient ());
      assertEquals (DB_NAME, aWrapper.getDatabase ().getName ());
    }
  }

  @Test
  public void testExistingClient ()
  {
    try (final MongoClient aRealClient = MongoClients.create (CONNECTION_STRING))
    {
      // Delegate everything to the real client, but record calls to close
      final AtomicInteger aCloseCount = new AtomicInteger (0);
      final MongoClient aMongoClient = (MongoClient) Proxy.newProxyInstance (MongoClient.class.getClassLoader (),
                                                                             new Class <?> [] { MongoClient.class },
                                                                             (aProxy, aMethod, aArgs) -> {
                                                                               if ("close".equals (aMethod.getName ()))
                                                                                 aCloseCount.incrementAndGet ();
                                                                               return aMethod.invoke (aRealClient,
                                                                                                      aArgs);
                                                                             });

      final MongoClientWrapper aWrapper = new MongoClientWrapper (aMongoClient, DB_NAME);
      assertFalse (aWrapper.isOwningMongoClient ());
      assertSame (aMongoClient, aWrapper.getMongoClient ());
      assertEquals (DB_NAME, aWrapper.getDatabase ().getName ());
      assertEquals ("test", aWrapper.getCollection ("test").getNamespace ().getCollectionName ());

      // Does not block, even if no MongoDB is running
      aWrapper.isDBWritable ();

      // Must not close the existing client
      aWrapper.close ();
      assertEquals (0, aCloseCount.get ());
    }
  }
}
