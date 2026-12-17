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
package com.helger.peppol.reporting.backend.redis;

import static org.junit.Assert.assertFalse;

import java.time.Duration;

import org.junit.Test;

import redis.clients.jedis.RedisClient;

/**
 * Test class for class {@link PeppolReportingBackendRedis} that does not need a running Redis.
 *
 * @author Philip Helger
 */
public final class PeppolReportingBackendRedisTest
{
  @Test
  public void testNotReadyIfRedisIsNotReachable ()
  {
    // Nothing listens on port 1, so the connection is refused immediately
    try (final PeppolReportingBackendRedis aBackend = new PeppolReportingBackendRedis (RedisClient.create ("localhost",
                                                                                                         1)))
    {
      assertFalse (aBackend.isReady (Duration.ofSeconds (2)));
    }
  }
}
