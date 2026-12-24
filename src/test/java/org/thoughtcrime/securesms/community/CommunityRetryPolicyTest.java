package org.thoughtcrime.securesms.community;

import static org.junit.Assert.*;

import org.junit.Test;

public class CommunityRetryPolicyTest {
  @Test
  public void retriesAreBoundedAndIncreasing() {
    long previous = 0;
    for (int i = 0; i < 5; i++) {
      long delay = CommunityRetryPolicy.delayMillis(i);
      assertTrue(delay > previous);
      previous = delay;
    }
    assertEquals(-1, CommunityRetryPolicy.delayMillis(5));
    assertEquals(-1, CommunityRetryPolicy.delayMillis(Integer.MAX_VALUE));
  }

  @Test
  public void invalidAttemptsDoNotRetryImmediately() {
    assertEquals(-1, CommunityRetryPolicy.delayMillis(-1));
    assertEquals(5000, CommunityRetryPolicy.delayMillis(0));
  }
}
