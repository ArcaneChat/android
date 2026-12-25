package org.thoughtcrime.securesms.community;

import static org.junit.Assert.*;

import android.content.Context;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.work.WorkInfo;
import androidx.work.WorkManager;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.thoughtcrime.securesms.community.CommunityBadgeProtocol.Authority;
import org.thoughtcrime.securesms.connect.DcHelper;

@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 26)
public class CommunityBadgeWorkerTest {
  private static final String PROFILE = "CCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCC";
  private static final String SUBJECT = "DDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDD";
  private static final int ABSENT_ACCOUNT = Integer.MAX_VALUE;
  private static final String WORK = "community-outbox-v1-" + ABSENT_ACCOUNT + "-" + PROFILE;
  private Context context;
  private CommunityBadgeStore store;

  @Before
  public void setup() throws Exception {
    context = ApplicationProvider.getApplicationContext();
    clean();
    store = new CommunityBadgeStore(context, PROFILE);
    KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
    generator.initialize(2048);
    KeyPair keys = generator.generateKeyPair();
    Authority authority =
        CommunityBadgeProtocol.authority("Worker fixture", PROFILE, keys.getPublic());
    store.configureIssuer(authority);
    store.enableAutoDelivery(true);
    long now = System.currentTimeMillis() / 1000L;
    String token =
        CommunityBadgeProtocol.issue(
            authority, keys.getPrivate(), SUBJECT, "member", false, 1, now, now + 3600);
    store.rememberIssuedForContact(CommunityBadgeProtocol.verify(token, authority, now), 10);
  }

  @After
  public void clean() throws Exception {
    if (context == null) return;
    WorkManager.getInstance(context).cancelUniqueWork(WORK).getResult().get(15, TimeUnit.SECONDS);
    context
        .getSharedPreferences("community_badges_v1_" + PROFILE, Context.MODE_PRIVATE)
        .edit()
        .clear()
        .commit();
  }

  @Test
  public void repeatedSchedulingKeepsOneDurableRequestAndStoredOutbox() throws Exception {
    CommunityBadgeWorker.reconcile(context, ABSENT_ACCOUNT, PROFILE, store)
        .getResult()
        .get(15, TimeUnit.SECONDS);
    CommunityBadgeWorker.reconcile(
            context, ABSENT_ACCOUNT, PROFILE, new CommunityBadgeStore(context, PROFILE))
        .getResult()
        .get(15, TimeUnit.SECONDS);
    List<WorkInfo> work =
        WorkManager.getInstance(context).getWorkInfosForUniqueWork(WORK).get(15, TimeUnit.SECONDS);
    assertEquals(1, work.size());
    assertEquals(WorkInfo.State.ENQUEUED, work.get(0).getState());
    assertEquals(1, new CommunityBadgeStore(context, PROFILE).pendingUpdates().size());
  }

  @Test
  public void disablingCancelsDurableWakeupWithoutReenablingConsent() throws Exception {
    CommunityBadgeWorker.reconcile(context, ABSENT_ACCOUNT, PROFILE, store)
        .getResult()
        .get(15, TimeUnit.SECONDS);
    store.enableAutoDelivery(false);
    CommunityBadgeWorker.reconcile(context, ABSENT_ACCOUNT, PROFILE, store)
        .getResult()
        .get(15, TimeUnit.SECONDS);
    for (WorkInfo work :
        WorkManager.getInstance(context).getWorkInfosForUniqueWork(WORK).get(15, TimeUnit.SECONDS))
      assertTrue(work.getState().isFinished());
    assertFalse(new CommunityBadgeStore(context, PROFILE).autoDeliveryEnabled());
    assertTrue(store.pendingUpdates().isEmpty());
  }

  @Test
  public void staleJobForDeletedAccountDoesNotDrainAnotherProfile() throws Exception {
    CommunityBadgeDelivery.install(
        context, DcHelper.getAccounts(context), DcHelper.getEventCenter(context));
    assertTrue(
        CommunityBadgeDelivery.drainPending(ABSENT_ACCOUNT, PROFILE).get(15, TimeUnit.SECONDS));
    assertEquals(1, store.pendingUpdates().size());
  }
}
