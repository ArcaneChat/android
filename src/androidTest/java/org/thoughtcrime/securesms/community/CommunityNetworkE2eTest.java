package org.thoughtcrime.securesms.community;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.os.SystemClock;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.LargeTest;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;
import chat.delta.rpc.Rpc;
import chat.delta.rpc.types.EnteredLoginParam;
import com.b44t.messenger.DcContact;
import com.b44t.messenger.DcContext;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.thoughtcrime.securesms.community.CommunityBadgeProtocol.Authority;
import org.thoughtcrime.securesms.community.CommunityBadgeProtocol.Statement;
import org.thoughtcrime.securesms.connect.DcHelper;

/** Opt-in network integration on disposable beta installations, never on a release package. */
@RunWith(AndroidJUnit4.class)
@LargeTest
@SdkSuppress(minSdkVersion = 26)
public class CommunityNetworkE2eTest {
  private static final String RELAY = "ci-chatmail.testrun.org";
  private static final long TIMEOUT = 90000L;
  private final List<Integer> createdAccounts = new ArrayList<>();
  private final List<CommunityBadgeStore> stores = new ArrayList<>();
  private final List<String> profiles = new ArrayList<>();
  private Context context;
  private Rpc rpc;
  private Integer previouslySelected;
  private String keyAlias;

  @Before
  public void requireDisposableNetworkRun() {
    assumeTrue(
        "Explicit network opt-in required",
        "true".equals(InstrumentationRegistry.getArguments().getString("communityNetworkE2e")));
    context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    assertEquals(
        "Run only the Foss debug beta package", "chat.delta.lite.beta", context.getPackageName());
    rpc = DcHelper.getRpc(context);
  }

  private DcContext createProfile(String role) throws Exception {
    if (previouslySelected == null) previouslySelected = rpc.getSelectedAccountId();
    int id = rpc.addAccount();
    createdAccounts.add(id); // Track before configuration, so partial failures are cleaned too.
    rpc.setConfig(id, "displayname", "Community E2E " + role + " " + UUID.randomUUID());
    rpc.setConfig(id, "test_relay_set", RELAY);
    rpc.initTransports(id, "dcaccount:" + RELAY);
    assertTrue("Test profile must be configured", rpc.isConfigured(id));
    List<EnteredLoginParam> transports = rpc.listTransports(id);
    assertEquals("Only the test relay is permitted", 1, transports.size());
    assertTrue(
        "Unexpected transport domain; do not use production accounts",
        transports.get(0).addr != null && transports.get(0).addr.endsWith("@" + RELAY));
    rpc.startIo(id);
    return DcHelper.getAccounts(context).getAccount(id);
  }

  private String fingerprint(DcContext account) {
    return CommunityBadgeProtocol.fingerprint(
        account.getContact(DcContact.DC_CONTACT_ID_SELF).getFingerprint());
  }

  private CommunityBadgeStore store(DcContext account) {
    String profile = fingerprint(account);
    profiles.add(profile);
    CommunityBadgeStore store = new CommunityBadgeStore(context, profile);
    stores.add(store);
    return store;
  }

  private int importPeer(DcContext destination, DcContext peer) throws Exception {
    List<Integer> contacts =
        rpc.importVcardContents(
            destination.getAccountId(),
            rpc.makeVcard(
                peer.getAccountId(), Collections.singletonList(DcContact.DC_CONTACT_ID_SELF)));
    assertEquals("One peer public identity expected", 1, contacts.size());
    int contact = contacts.get(0);
    assertTrue(contact > DcContact.DC_CONTACT_ID_LAST_SPECIAL);
    assertEquals(
        fingerprint(peer),
        CommunityBadgeProtocol.fingerprint(destination.getContact(contact).getFingerprint()));
    return contact;
  }

  private interface Condition {
    boolean ready() throws Exception;
  }

  private void await(String phase, Condition condition) throws Exception {
    long deadline = SystemClock.elapsedRealtime() + TIMEOUT;
    while (SystemClock.elapsedRealtime() < deadline) {
      if (condition.ready()) return;
      SystemClock.sleep(250);
    }
    fail(
        "Timeout during "
            + phase
            + "; no credentials or account addresses are included in this report");
  }

  private int countWire(DcContext account, int chat, String wire) {
    int count = 0;
    for (int id : account.getChatMsgs(chat, 0, 0))
      if (wire.equals(account.getMsg(id).getText())) count++;
    return count;
  }

  private Statement current(CommunityBadgeStore receiver, Authority authority, String subject)
      throws Exception {
    return receiver.statement(authority, subject, System.currentTimeMillis() / 1000L);
  }

  @Test(timeout = 480000L)
  public void twoRealProfilesAutomaticallyDeliverGrantRenewalWithdrawalAndRejectReplay()
      throws Exception {
    DcContext issuerAccount = createProfile("issuer");
    DcContext receiverAccount = createProfile("receiver");
    int receiverContact = importPeer(issuerAccount, receiverAccount);
    int issuerContact = importPeer(receiverAccount, issuerAccount);
    int receiverChat = receiverAccount.createChatByContactId(issuerContact);
    receiverAccount.acceptChat(receiverChat);
    CommunityBadgeStore issuer = store(issuerAccount);
    CommunityBadgeStore receiver = store(receiverAccount);
    String issuerProfile = fingerprint(issuerAccount);
    String subject = fingerprint(receiverAccount);
    keyAlias = "community-badge-v1-" + issuerProfile;
    Authority authority = CommunityIssuerKeys.create("Disposable network E2E", issuerProfile);
    issuer.configureIssuer(authority);
    issuer.enableAutoDelivery(true);
    long now = System.currentTimeMillis() / 1000L;
    String grant =
        issuer.issueForContact(
            authority.id, subject, receiverContact, "member", false, now, now + 3600);
    CommunityBadgeDelivery.refresh(context, issuerAccount.getAccountId());
    String wire = CommunityTransport.BADGE + grant;
    await("first network receipt", () -> countWire(receiverAccount, receiverChat, wire) > 0);
    assertFalse(receiver.isTrusted(authority.id));
    assertNull(current(receiver, authority, subject));
    // Explicit test consent. No manual credential import is used below.
    receiver.trust(authority);
    CommunityBadgeDelivery.refresh(context, receiverAccount.getAccountId());
    await(
        "automatic grant import after acceptance",
        () -> {
          Statement state = current(receiver, authority, subject);
          return state != null
              && state.sequence == 1
              && state.isVisible(System.currentTimeMillis() / 1000L);
        });
    issuer.issueForContact(
        authority.id, subject, receiverContact, "supporter", false, now, now + 3600);
    CommunityBadgeDelivery.refresh(context, issuerAccount.getAccountId());
    await(
        "automatic renewal",
        () -> {
          Statement state = current(receiver, authority, subject);
          return state != null && state.sequence == 2 && "supporter".equals(state.badge);
        });
    issuer.issueForContact(authority.id, subject, receiverContact, "", true, now, 0);
    CommunityBadgeDelivery.refresh(context, issuerAccount.getAccountId());
    await(
        "automatic withdrawal",
        () -> {
          Statement state = current(receiver, authority, subject);
          return state != null && state.sequence == 3 && state.revoked;
        });
    await("native queue acknowledgement", () -> issuer.pendingUpdates().isEmpty());
    int earlierCopies = countWire(receiverAccount, receiverChat, wire);
    CommunityBadgeDelivery.sendToContact(issuerAccount, receiverContact, subject, wire);
    await(
        "older grant delivered again",
        () -> countWire(receiverAccount, receiverChat, wire) > earlierCopies);
    SystemClock.sleep(3000); // Allow the production receiver's two-second event coalescing.
    Statement retained = current(new CommunityBadgeStore(context, subject), authority, subject);
    assertEquals(3, retained.sequence);
    assertTrue(retained.revoked);
    assertThrows(
        Exception.class,
        () ->
            CommunityBadgeDelivery.sendToContact(
                issuerAccount, receiverContact, issuerProfile, wire));
  }

  @After
  public void removeDisposableLocalProfilesAndKeys() throws Exception {
    if (rpc == null) return; // Opt-in was not enabled.
    Exception failure = null;
    for (CommunityBadgeStore store : stores) {
      try {
        store.enableAutoDelivery(false);
        store.enableSync(false);
      } catch (Exception e) {
        if (failure == null) failure = e;
        else failure.addSuppressed(e);
      }
    }
    for (Integer id : createdAccounts) {
      try {
        rpc.stopIo(id);
      } catch (Exception e) {
        if (failure == null) failure = e;
        else failure.addSuppressed(e);
      }
      try {
        rpc.removeAccount(id);
      } catch (Exception e) {
        if (failure == null) failure = e;
        else failure.addSuppressed(e);
      }
    }
    if (previouslySelected != null) {
      try {
        rpc.selectAccount(previouslySelected);
      } catch (Exception e) {
        if (failure == null) failure = e;
        else failure.addSuppressed(e);
      }
    }
    for (String profile : profiles)
      if (!context
          .getSharedPreferences("community_badges_v1_" + profile, Context.MODE_PRIVATE)
          .edit()
          .clear()
          .commit()) {
        if (failure == null) failure = new Exception("Test preference cleanup failed");
      }
    if (keyAlias != null) {
      KeyStore keys = KeyStore.getInstance("AndroidKeyStore");
      keys.load(null);
      keys.deleteEntry(keyAlias);
    }
    // Removing local profiles is NOT remote relay-account deletion.
    if (failure != null) throw failure;
  }
}
