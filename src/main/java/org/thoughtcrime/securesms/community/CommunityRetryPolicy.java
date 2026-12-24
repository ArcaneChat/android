package org.thoughtcrime.securesms.community;

/** Bounded retries while this process is alive; persisted state survives process termination. */
public final class CommunityRetryPolicy {
  private static final long[] DELAYS = {5000L, 30000L, 120000L, 300000L, 900000L};

  private CommunityRetryPolicy() {}

  public static long delayMillis(int failures) {
    return failures >= 0 && failures < DELAYS.length ? DELAYS[failures] : -1;
  }
}
