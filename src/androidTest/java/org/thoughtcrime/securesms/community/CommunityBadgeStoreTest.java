package org.thoughtcrime.securesms.community;

import static org.junit.Assert.*;

import android.content.Context;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.thoughtcrime.securesms.community.CommunityBadgeProtocol.Authority;
import org.thoughtcrime.securesms.community.CommunityBadgeProtocol.Statement;

@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 26)
public class CommunityBadgeStoreTest {

  private static final String VIEWER = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";
  private static final String OTHER = "BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB";
  private static final long NOW = 1700000000L;
  private Context context;
  private CommunityBadgeStore store;
  private Authority authority;
  private KeyPair keys;

  @Before
  public void setup() throws Exception {
    context = ApplicationProvider.getApplicationContext();
    clean();
    store = new CommunityBadgeStore(context, VIEWER);
    KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
    generator.initialize(2048);
    keys = generator.generateKeyPair();
    authority = CommunityBadgeProtocol.authority("Test community", OTHER, keys.getPublic());
  }

  @After
  public void clean() {
    for (String profile : new String[] {VIEWER, OTHER}) {
      context
          .getSharedPreferences("community_badges_v1_" + profile, Context.MODE_PRIVATE)
          .edit()
          .clear()
          .commit();
    }
  }

  private String grant(long seq) throws Exception {
    return CommunityBadgeProtocol.issue(
        authority, keys.getPrivate(), VIEWER, "member", false, seq, NOW, NOW + 3600);
  }

  @Test
  public void identityConfigurationDoesNotOptInToTrust() throws Exception {
    store.configureIssuer(
        CommunityBadgeProtocol.authority("Local test community", VIEWER, keys.getPublic()));
    assertFalse(store.isTrusted(authority.id));
    assertThrows(IllegalArgumentException.class, () -> store.accept(grant(1), NOW));
  }

  @Test
  public void issuerConfigurationMustBelongToViewerProfile() {
    assertThrows(IllegalArgumentException.class, () -> store.configureIssuer(authority));
  }

  @Test
  public void trustIsPerViewerProfile() throws Exception {
    store.trust(authority);
    assertTrue(store.isTrusted(authority.id));
    assertFalse(new CommunityBadgeStore(context, OTHER).isTrusted(authority.id));
  }

  @Test
  public void acceptedCredentialsSurviveStoreRecreation() throws Exception {
    store.trust(authority);
    store.accept(grant(1), NOW);
    CommunityBadgeStore reopened = new CommunityBadgeStore(context, VIEWER);
    assertEquals(1, reopened.statement(authority, VIEWER, NOW).sequence);
  }

  @Test
  public void distrustDoesNotEraseUpdateOrdering() throws Exception {
    store.trust(authority);
    String old = grant(1);
    store.accept(grant(2), NOW);
    store.distrust(authority.id);
    assertTrue(store.authorities().isEmpty());
    store.trust(authority);
    assertEquals(2, store.accept(old, NOW).sequence);
  }

  @Test
  public void withdrawalSurvivesRecreationAndRepeatedImport() throws Exception {
    store.trust(authority);
    String old = grant(1);
    store.accept(old, NOW);
    String withdrawal =
        CommunityBadgeProtocol.issue(authority, keys.getPrivate(), VIEWER, "", true, 2, NOW, 0);
    store.accept(withdrawal, NOW);
    CommunityBadgeStore reopened = new CommunityBadgeStore(context, VIEWER);
    Statement latest = reopened.accept(old, NOW + 3601);
    assertTrue(latest.revoked);
    assertEquals(2, latest.sequence);
  }

  @Test
  public void sequenceReservationPersistsAndIsSharedBetweenInstances() throws Exception {
    assertEquals(1, store.reserveSequence());
    assertEquals(2, new CommunityBadgeStore(context, VIEWER).reserveSequence());
    assertEquals(3, store.reserveSequence());
  }

  @Test
  public void identityMetadataCannotChangeSilentlyAfterConsent() throws Exception {
    store.trust(authority);
    Authority changed = CommunityBadgeProtocol.authority("Different name", OTHER, keys.getPublic());
    assertThrows(IllegalArgumentException.class, () -> store.trust(changed));
  }

  @Test
  public void lastIssuedCredentialIsRecoverableWithoutAutoTrust() throws Exception {
    Statement statement = CommunityBadgeProtocol.verify(grant(1), authority, NOW);
    store.configureIssuer(
        CommunityBadgeProtocol.authority("Local test community", VIEWER, keys.getPublic()));
    store.rememberIssued(statement);
    assertEquals(statement.token, new CommunityBadgeStore(context, VIEWER).issued(VIEWER));
    assertFalse(store.isTrusted(authority.id));
  }

  private String rotation(Authority successor, KeyPair nextKeys, long now) throws Exception {
    String request = CommunityMigration.request(authority, successor, nextKeys.getPrivate(), now);
    return CommunityMigration.approve(authority, keys.getPrivate(), request, 10, now);
  }

  private KeyPair nextKeys() throws Exception {
    KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
    generator.initialize(2048);
    return generator.generateKeyPair();
  }

  @Test
  public void acceptedHandoverRetiresOldCredentialsAndInheritsConsent() throws Exception {
    store.trust(authority);
    store.accept(grant(5), NOW);
    KeyPair next = nextKeys();
    Authority successor =
        CommunityBadgeProtocol.authority(authority.name, authority.profile, next.getPublic());
    String token = rotation(successor, next, NOW);
    store.applyRotation(token, NOW);
    assertTrue(store.isRetired(authority.id));
    assertFalse(store.isTrusted(authority.id));
    assertTrue(store.isTrusted(successor.id));
    assertEquals(successor.id, store.authorities().get(0).id);
    assertThrows(Exception.class, () -> store.accept(grant(6), NOW));
    assertThrows(Exception.class, () -> store.trust(authority));
    String newGrant =
        CommunityBadgeProtocol.issue(
            successor, next.getPrivate(), VIEWER, "member", false, 1, NOW, NOW + 60);
    assertEquals(1, store.accept(newGrant, NOW).sequence);
    assertTrue(new CommunityBadgeStore(context, VIEWER).isRetired(authority.id));
  }

  @Test
  public void repeatedHandoverDoesNotUndoLocalOptOut() throws Exception {
    store.trust(authority);
    KeyPair next = nextKeys();
    Authority successor =
        CommunityBadgeProtocol.authority(authority.name, authority.profile, next.getPublic());
    String token = rotation(successor, next, NOW);
    store.applyRotation(token, NOW);
    store.distrust(successor.id);
    store.applyRotation(token, NOW);
    assertFalse(store.isTrusted(successor.id));
  }

  @Test
  public void handoverDoesNotOverridePreviouslyRejectedSuccessor() throws Exception {
    store.trust(authority);
    KeyPair next = nextKeys();
    Authority successor =
        CommunityBadgeProtocol.authority(authority.name, authority.profile, next.getPublic());
    store.trust(successor);
    store.distrust(successor.id);
    store.applyRotation(rotation(successor, next, NOW), NOW);
    assertFalse(store.isTrusted(successor.id));
  }

  @Test
  public void unacceptedHandoverDoesNotCreateTrust() throws Exception {
    KeyPair next = nextKeys();
    Authority successor =
        CommunityBadgeProtocol.authority(authority.name, authority.profile, next.getPublic());
    String token = rotation(successor, next, NOW);
    assertThrows(Exception.class, () -> store.applyRotation(token, NOW));
    assertFalse(store.isTrusted(successor.id));
    assertFalse(store.isRetired(authority.id));
  }

  @Test
  public void conflictingHandoversAreRejected() throws Exception {
    store.trust(authority);
    KeyPair next = nextKeys(), other = nextKeys();
    Authority successor =
        CommunityBadgeProtocol.authority(authority.name, authority.profile, next.getPublic());
    Authority alternative =
        CommunityBadgeProtocol.authority(authority.name, authority.profile, other.getPublic());
    store.applyRotation(rotation(successor, next, NOW), NOW);
    String conflict = rotation(alternative, other, NOW);
    assertThrows(Exception.class, () -> store.applyRotation(conflict, NOW));
    assertFalse(store.isTrusted(alternative.id));
  }

  @Test
  public void syncDefaultsOffAndDoesNotContainTrustChoices() throws Exception {
    assertFalse(store.syncEnabled());
    store.trust(authority);
    store.accept(grant(4), NOW);
    store.enableSync(true);
    assertTrue(new CommunityBadgeStore(context, VIEWER).syncEnabled());
    assertEquals(1, store.syncItems().size());
    assertEquals("badge", store.syncItems().get(0).kind);
    CommunityBadgeStore other = new CommunityBadgeStore(context, OTHER);
    assertFalse(other.syncEnabled());
    store.enableSync(false);
    assertFalse(store.syncEnabled());
  }

  @Test
  public void automaticBatchAppliesHandoverBeforeSuccessorGrant() throws Exception {
    store.trust(authority);
    KeyPair next = nextKeys();
    Authority successor =
        CommunityBadgeProtocol.authority(authority.name, authority.profile, next.getPublic());
    String update =
        CommunityBadgeProtocol.issue(
            successor, next.getPrivate(), VIEWER, "supporter", false, 1, NOW, NOW + 60);
    java.util.List<CommunityTransport.Item> items =
        java.util.Arrays.asList(
            new CommunityTransport.Item("badge", update),
            new CommunityTransport.Item("badge", "invalid"),
            new CommunityTransport.Item("rotation", rotation(successor, next, NOW)));
    assertTrue(CommunityBadgeDelivery.apply(store, items, NOW));
    assertEquals("supporter", store.statement(successor, VIEWER, NOW).badge);
    assertFalse(CommunityBadgeDelivery.apply(store, items, NOW));
  }

  @Test
  public void automaticBatchNeverAcceptsAnUnknownCommunity() throws Exception {
    java.util.List<CommunityTransport.Item> items =
        java.util.Arrays.asList(new CommunityTransport.Item("badge", grant(1)));
    CommunityBadgeDelivery.apply(store, items, NOW);
    assertFalse(store.isTrusted(authority.id));
    assertNull(store.statement(authority, VIEWER, NOW));
  }

  private Statement localEmission(long sequence, boolean revoke) throws Exception {
    Authority local = CommunityBadgeProtocol.authority("Local", VIEWER, keys.getPublic());
    store.configureIssuer(local);
    String token =
        CommunityBadgeProtocol.issue(
            local,
            keys.getPrivate(),
            OTHER,
            revoke ? "" : "member",
            revoke,
            sequence,
            NOW,
            revoke ? 0 : NOW + 60);
    return CommunityBadgeProtocol.verify(token, local, NOW);
  }

  @Test
  public void automaticDeliveryIsExplicitAndNotRetroactive() throws Exception {
    Statement statement = localEmission(1, false);
    assertFalse(store.autoDeliveryEnabled());
    store.rememberIssuedForContact(statement, 42);
    assertTrue(store.pendingUpdates().isEmpty());
    store.enableAutoDelivery(true);
    assertTrue(store.pendingUpdates().isEmpty());
    assertFalse(new CommunityBadgeStore(context, OTHER).autoDeliveryEnabled());
  }

  @Test
  public void outboxPersistsAndAcknowledgesOnlyAfterQueuingInChat() throws Exception {
    Statement statement = localEmission(1, false);
    store.enableAutoDelivery(true);
    store.rememberIssuedForContact(statement, 42);
    CommunityBadgeStore reopened = new CommunityBadgeStore(context, VIEWER);
    CommunityBadgeStore.PendingUpdate pending = reopened.pendingUpdates().get(0);
    assertEquals(OTHER, pending.subject);
    assertEquals(42, pending.contactId);
    int[] sends = {0};
    assertTrue(
        reopened.dispatch(
            pending,
            NOW,
            update -> {
              sends[0]++;
              assertEquals(statement.token, update.token);
            }));
    assertEquals(1, sends[0]);
    assertTrue(store.pendingUpdates().isEmpty());
    assertFalse(store.dispatch(pending, NOW, update -> fail("Duplicate dispatch")));
    assertEquals(statement.token, store.issued(OTHER));
  }

  @Test
  public void failedDeliveryRetainsOutboxAndRetriesSameSignedToken() throws Exception {
    Statement statement = localEmission(1, false);
    store.enableAutoDelivery(true);
    store.rememberIssuedForContact(statement, 42);
    CommunityBadgeStore.PendingUpdate pending = store.pendingUpdates().get(0);
    assertThrows(
        Exception.class,
        () ->
            store.dispatch(
                pending,
                NOW,
                update -> {
                  throw new java.io.IOException("Offline");
                }));
    assertEquals(
        statement.token, new CommunityBadgeStore(context, VIEWER).pendingUpdates().get(0).token);
    assertTrue(store.dispatch(pending, NOW, update -> {}));
    assertTrue(store.pendingUpdates().isEmpty());
  }

  @Test
  public void newerWithdrawalReplacesPendingGrantAndRejectsStaleWork() throws Exception {
    Statement grant = localEmission(1, false);
    store.enableAutoDelivery(true);
    store.rememberIssuedForContact(grant, 42);
    CommunityBadgeStore.PendingUpdate stale = store.pendingUpdates().get(0);
    Statement revoke = localEmission(2, true);
    store.rememberIssuedForContact(revoke, 42);
    store.rememberIssuedForContact(grant, 42);
    assertEquals(revoke.token, store.issued(OTHER));
    assertFalse(store.dispatch(stale, NOW, update -> fail("Stale grant")));
    assertEquals(revoke.token, store.pendingUpdates().get(0).token);
  }

  @Test
  public void disablingCancelsOnlyUnsentOutboxAndDoesNotForgetIssuance() throws Exception {
    Statement statement = localEmission(1, false);
    store.enableAutoDelivery(true);
    store.rememberIssuedForContact(statement, 42);
    CommunityBadgeStore.PendingUpdate pending = store.pendingUpdates().get(0);
    store.enableAutoDelivery(false);
    assertTrue(store.pendingUpdates().isEmpty());
    assertFalse(store.dispatch(pending, NOW, update -> fail("Disabled")));
    store.enableAutoDelivery(true);
    assertTrue(store.pendingUpdates().isEmpty());
    assertEquals(statement.token, store.issued(OTHER));
  }

  @Test
  public void automaticDeliveryRequiresLocalIssuerAndValidContact() throws Exception {
    assertThrows(Exception.class, () -> store.enableAutoDelivery(true));
    Statement statement = localEmission(1, false);
    store.enableAutoDelivery(true);
    assertThrows(Exception.class, () -> store.rememberIssuedForContact(statement, 2));
    assertTrue(store.pendingUpdates().isEmpty());
  }

  @Test
  public void outboxDoesNotSynchronizeContactIdsOrAutomaticDeliveryConsent() throws Exception {
    Statement statement = localEmission(1, false);
    store.enableAutoDelivery(true);
    store.rememberIssuedForContact(statement, 42);
    assertEquals(1, store.syncItems().size());
    assertEquals("badge", store.syncItems().get(0).kind);
    assertEquals(statement.token, store.syncItems().get(0).data);
  }
}
