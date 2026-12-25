package org.thoughtcrime.securesms.community;

import android.content.Context;
import android.os.Build;
import androidx.annotation.NonNull;
import androidx.work.BackoffPolicy;
import androidx.work.Constraints;
import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.Operation;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.thoughtcrime.securesms.connect.DcHelper;

/** Durable wake-up for an already consented outbox, never an automatic issuer or trust importer. */
public final class CommunityBadgeWorker extends Worker {
  private static final String ACCOUNT = "account";
  private static final String PROFILE = "profile";
  private static final int MAX_ATTEMPTS = 5;

  public CommunityBadgeWorker(@NonNull Context context, @NonNull WorkerParameters parameters) {
    super(context, parameters);
  }

  static Operation reconcile(
      Context context, int accountId, String profile, CommunityBadgeStore store) {
    if (Build.VERSION.SDK_INT < 26) return null;
    String name = "community-outbox-v1-" + accountId + "-" + profile;
    WorkManager manager = WorkManager.getInstance(context);
    if (!store.autoDeliveryEnabled() || store.issuerFrozen() || store.pendingUpdates().isEmpty()) {
      return manager.cancelUniqueWork(name);
    }
    // Input contains only local routing identity. Tokens, keys and consent stay in their store.
    Data input = new Data.Builder().putInt(ACCOUNT, accountId).putString(PROFILE, profile).build();
    OneTimeWorkRequest request =
        new OneTimeWorkRequest.Builder(CommunityBadgeWorker.class)
            .setInputData(input)
            .setConstraints(
                new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInitialDelay(10, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build();
    return manager.enqueueUniqueWork(name, ExistingWorkPolicy.KEEP, request);
  }

  @Override
  public @NonNull Result doWork() {
    if (Build.VERSION.SDK_INT < 26) return Result.success();
    int accountId = getInputData().getInt(ACCOUNT, 0);
    String profile = getInputData().getString(PROFILE);
    try {
      if (accountId <= 0 || !CommunityBadgeProtocol.fingerprint(profile).equals(profile))
        return Result.failure();
    } catch (IllegalArgumentException e) {
      return Result.failure();
    }
    Future<Boolean> work = null;
    try {
      Context context = getApplicationContext();
      CommunityBadgeDelivery.install(
          context, DcHelper.getAccounts(context), DcHelper.getEventCenter(context));
      work = CommunityBadgeDelivery.drainPending(accountId, profile);
      if (work.get(2, TimeUnit.MINUTES)) return Result.success();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    } catch (Exception ignored) {
      // Do not expose account data or native exceptions through WorkManager diagnostics.
    } finally {
      if (work != null && !work.isDone()) work.cancel(true);
    }
    return getRunAttemptCount() + 1 < MAX_ATTEMPTS ? Result.retry() : Result.failure();
  }
}
