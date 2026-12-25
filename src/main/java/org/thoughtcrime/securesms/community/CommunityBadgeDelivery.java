package org.thoughtcrime.securesms.community;

import android.content.Context;
import android.os.Build;
import android.util.Log;
import com.b44t.messenger.DcAccounts;
import com.b44t.messenger.DcChatlist;
import com.b44t.messenger.DcContact;
import com.b44t.messenger.DcContext;
import com.b44t.messenger.DcEvent;
import com.b44t.messenger.DcMsg;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.thoughtcrime.securesms.connect.DcEventCenter;

/** Public, independently verified updates only. Never imports trust lists or private keys. */
public final class CommunityBadgeDelivery implements DcEventCenter.DcEventDelegate {
  private static CommunityBadgeDelivery instance;
  private final Context context;
  private final DcAccounts accounts;
  private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();

  private static final class Pending {
    boolean full;
    final Set<Integer> ids = new HashSet<>();
  }

  private final Map<Integer, Pending> scans = new HashMap<>();
  private final Map<Integer, byte[]> published = new HashMap<>();
  private final Map<Integer, Integer> failures = new HashMap<>();
  private final Map<Integer, ScheduledFuture<?>> retries = new HashMap<>();

  private CommunityBadgeDelivery(Context context, DcAccounts accounts) {
    this.context = context.getApplicationContext();
    this.accounts = accounts;
  }

  public static synchronized void install(
      Context context, DcAccounts accounts, DcEventCenter events) {
    if (Build.VERSION.SDK_INT < 26 || instance != null) return;
    instance = new CommunityBadgeDelivery(context, accounts);
    events.addMultiAccountObserver(DcContext.DC_EVENT_INCOMING_MSG, instance);
    events.addMultiAccountObserver(DcContext.DC_EVENT_MSGS_CHANGED, instance);
    for (int id : accounts.getAll()) instance.scheduleScan(id);
  }

  /** Called after local acceptance, emission, migration or an explicit rescan request. */
  public static synchronized void refresh(Context context, int accountId) {
    if (instance != null) {
      CommunityBadgeDelivery delivery = instance;
      delivery.worker.execute(
          () -> {
            delivery.resetRetry(accountId);
            delivery.scheduleScan(accountId);
          });
    }
  }

  /** Retry outboxes after reconnecting, without scanning every chat again. */
  public static synchronized void networkAvailable() {
    if (instance == null) return;
    CommunityBadgeDelivery delivery = instance;
    delivery.worker.execute(
        () -> {
          for (int id : delivery.accounts.getAll()) {
            delivery.resetRetry(id);
            delivery.schedule(id, -1);
          }
        });
  }

  /** Runs on the same serial executor as foreground delivery: no competing outbox drain. */
  static synchronized Future<Boolean> drainPending(int accountId, String expectedViewer) {
    if (instance == null) throw new IllegalStateException("Delivery is not initialized");
    CommunityBadgeDelivery delivery = instance;
    return delivery.worker.submit(
        () -> {
          // Account IDs can be reused after deletion. Never route a stale job to another profile.
          if (!contains(delivery.accounts.getAll(), accountId)) return true;
          DcContext account = delivery.accounts.getAccount(accountId);
          if (!account.isEnabled()) return true;
          String actual =
              CommunityBadgeProtocol.fingerprint(
                  account.getContact(DcContact.DC_CONTACT_ID_SELF).getFingerprint());
          if (!expectedViewer.equals(actual)) return true;
          CommunityBadgeStore store = new CommunityBadgeStore(delivery.context, actual);
          if (!store.autoDeliveryEnabled() || store.issuerFrozen()) return true;
          boolean failed = delivery.flush(account, store, actual);
          return !failed && store.pendingUpdates().isEmpty();
        });
  }

  @Override
  public boolean runOnMain() {
    return false;
  }

  @Override
  public void handleEvent(DcEvent event) {
    schedule(event.getAccountId(), event.getData2Int());
  }

  private void scheduleScan(int accountId) {
    schedule(accountId, 0);
  }

  private synchronized void schedule(int accountId, int messageId) {
    Pending pending = scans.get(accountId);
    boolean enqueue = pending == null;
    if (pending == null) {
      pending = new Pending();
      scans.put(accountId, pending);
    }
    if (messageId == 0 || pending.ids.size() >= 512) {
      pending.full = true;
      pending.ids.clear();
    } else if (messageId > 0 && !pending.full) pending.ids.add(messageId);
    if (enqueue) worker.schedule(() -> scan(accountId), 2, TimeUnit.SECONDS);
  }

  private void scan(int accountId) {
    Pending pending;
    synchronized (this) {
      pending = scans.remove(accountId);
    }
    if (pending == null) return;
    try {
      if (!contains(accounts.getAll(), accountId)) return;
      DcContext account = accounts.getAccount(accountId);
      if (!account.isEnabled()) {
        resetRetry(accountId);
        return;
      }
      String viewer =
          CommunityBadgeProtocol.fingerprint(
              account.getContact(DcContact.DC_CONTACT_ID_SELF).getFingerprint());
      CommunityBadgeStore store = new CommunityBadgeStore(context, viewer);
      if (pending.full) {
        Set<Integer> messages = history(account);
        // Resolve handovers across batches even if history is delivered in reverse order.
        // Each productive pass retires at least one previously active issuer.
        for (int pass = 0; pass <= messages.size(); pass++) {
          boolean rotated = false;
          for (int id : messages) rotated |= receive(account, store, viewer, id);
          if (!rotated) break;
        }
      } else {
        boolean rotated = false;
        for (int id : pending.ids) rotated |= receive(account, store, viewer, id);
        if (rotated) scheduleScan(accountId);
      }
      // Persist a wake-up before trying the native queue; it survives this process dying.
      try {
        CommunityBadgeWorker.reconcile(context, accountId, viewer, store);
      } catch (RuntimeException ignored) {
        Log.w("CommunityBadges", "Background scheduling unavailable; outbox remains stored");
      }
      boolean failed = flush(account, store, viewer);
      try {
        publish(account, store, viewer);
      } catch (Exception e) {
        failed = true;
      }
      if (failed) retry(accountId);
      else resetRetry(accountId);
    } catch (Exception e) {
      Log.w("CommunityBadges", "Update work unavailable; bounded retry scheduled if possible");
      retry(accountId);
    }
  }

  private boolean flush(DcContext account, CommunityBadgeStore store, String viewer) {
    boolean failed = false;
    for (CommunityBadgeStore.PendingUpdate update : store.pendingUpdates()) {
      try {
        store.dispatch(
            update,
            System.currentTimeMillis() / 1000L,
            item -> {
              checkViewer(account, viewer);
              sendToContact(
                  account, item.contactId, item.subject, CommunityTransport.BADGE + item.token);
            });
      } catch (Exception e) {
        failed = true;
      }
    }
    return failed;
  }

  private void retry(int accountId) {
    if (retries.containsKey(accountId)) return;
    int count = failures.containsKey(accountId) ? failures.get(accountId) : 0;
    long delay = CommunityRetryPolicy.delayMillis(count);
    if (delay < 0) return;
    failures.put(accountId, count + 1);
    retries.put(
        accountId,
        worker.schedule(
            () -> {
              retries.remove(accountId);
              schedule(
                  accountId, -1); // Retry delivery/publication without rescanning the full history.
            },
            delay,
            TimeUnit.MILLISECONDS));
  }

  private void resetRetry(int accountId) {
    failures.remove(accountId);
    ScheduledFuture<?> future = retries.remove(accountId);
    if (future != null) future.cancel(false);
  }

  private Set<Integer> history(DcContext account) {
    Set<Integer> messages = new LinkedHashSet<>();
    // Global search is capped at 1000 in the core. Per-chat search has no such cap.
    // Include archived chats, but keep the core's blocked-chat filtering.
    for (int flags :
        new int[] {
          DcContext.DC_GCL_NO_SPECIALS,
          DcContext.DC_GCL_NO_SPECIALS | DcContext.DC_GCL_ARCHIVED_ONLY
        }) {
      DcChatlist chats = account.getChatlist(flags, null, 0);
      for (int i = 0; i < chats.getCnt(); i++) {
        int chat = chats.getChatId(i);
        if (chat <= 9) continue;
        for (int id : account.searchMsgs(chat, "community-")) messages.add(id);
      }
    }
    return messages;
  }

  private boolean receive(DcContext account, CommunityBadgeStore store, String viewer, int id) {
    try {
      DcMsg msg = account.getMsg(id);
      if (!msg.isOk() || msg.isInfo()) return false;
      String text = msg.getText();
      if (!CommunityTransport.isControl(text)) return false;
      boolean selfChat = !msg.isForwarded() && account.getChat(msg.getChatId()).isSelfTalk();
      if (text.startsWith(CommunityTransport.SYNC) && !store.syncEnabled()) return false;
      List<CommunityTransport.Item> items = CommunityTransport.parse(text, viewer, selfChat);
      return apply(store, items, System.currentTimeMillis() / 1000L);
    } catch (Exception ignored) {
      // Malformed, untrusted, conflicting or out-of-scope input changes no trust decision.
      return false;
    }
  }

  public static boolean apply(
      CommunityBadgeStore store, List<CommunityTransport.Item> items, long now) {
    boolean anyRotation = false;
    // At most 32 items. Resolve a handover chain regardless of batch item order.
    for (int pass = 0; pass < items.size(); pass++) {
      boolean changed = false;
      for (CommunityTransport.Item item : items) {
        if (!"rotation".equals(item.kind)) continue;
        try {
          String id = CommunityMigration.previousForLookup(item.data);
          boolean wasRetired = store.isRetired(id);
          store.applyRotation(item.data, now);
          changed |= !wasRetired;
        } catch (Exception ignored) {
        }
      }
      anyRotation |= changed;
      if (!changed) break;
    }
    for (CommunityTransport.Item item : items) {
      if (!"badge".equals(item.kind)) continue;
      try {
        store.accept(item.data, now);
      } catch (Exception ignored) {
      }
    }
    return anyRotation;
  }

  private void publish(DcContext account, CommunityBadgeStore store, String viewer)
      throws Exception {
    if (!store.syncEnabled()) {
      published.remove(account.getAccountId());
      return;
    }
    List<String> batches = CommunityTransport.syncBatches(viewer, store.syncItems());
    byte[] digest =
        MessageDigest.getInstance("SHA-256")
            .digest(batches.toString().getBytes(StandardCharsets.UTF_8));
    if (Arrays.equals(digest, published.get(account.getAccountId()))) return;
    checkViewer(account, viewer);
    // Self-talk is encrypted by the existing core (mimefactory::from_msg self-talk branch).
    // No authenticity of envelope metadata is assumed; each update is verified independently.
    int chat = account.createChatByContactId(DcContact.DC_CONTACT_ID_SELF);
    if (!account.getChat(chat).isSelfTalk()) throw new IllegalStateException("Not own chat");
    for (String batch : batches) {
      checkViewer(account, viewer);
      if (account.sendTextMsg(chat, batch) == 0)
        throw new IllegalStateException("Could not queue sync");
    }
    published.put(account.getAccountId(), digest);
  }

  public static void sendToContact(
      DcContext account, int contactId, String expectedFingerprint, String wire) throws Exception {
    String actual =
        CommunityBadgeProtocol.fingerprint(account.getContact(contactId).getFingerprint());
    if (!actual.equals(CommunityBadgeProtocol.fingerprint(expectedFingerprint)))
      throw new IllegalStateException("Contact identity changed");
    int chat = account.createChatByContactId(contactId);
    if (chat <= 9 || account.sendTextMsg(chat, wire) == 0)
      throw new IllegalStateException("Could not queue update");
  }

  private static void checkViewer(DcContext account, String viewer) {
    String actual =
        CommunityBadgeProtocol.fingerprint(
            account.getContact(DcContact.DC_CONTACT_ID_SELF).getFingerprint());
    if (!viewer.equals(actual)) throw new IllegalStateException("Account identity changed");
  }

  private static boolean contains(int[] values, int expected) {
    for (int value : values) if (value == expected) return true;
    return false;
  }
}
