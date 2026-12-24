package org.thoughtcrime.securesms.community;

import static org.junit.Assert.*;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import org.json.JSONObject;
import org.junit.BeforeClass;
import org.junit.Test;
import org.thoughtcrime.securesms.community.CommunityBadgeProtocol.Authority;
import org.thoughtcrime.securesms.community.CommunityBadgeProtocol.Statement;

public class CommunityBadgeProtocolTest {

  private static final String PROFILE = "1111111111111111111111111111111111111111";
  private static final String SUBJECT = "2222222222222222222222222222222222222222";
  private static final long NOW = 1700000000L;
  private static KeyPair keys;
  private static Authority authority;

  @BeforeClass
  public static void setup() throws Exception {
    KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
    generator.initialize(2048);
    keys = generator.generateKeyPair();
    authority = CommunityBadgeProtocol.authority("Example community", PROFILE, keys.getPublic());
  }

  private String grant(long sequence, long issuedAt, long expiry) throws Exception {
    return CommunityBadgeProtocol.issue(
        authority, keys.getPrivate(), SUBJECT, "member", false, sequence, issuedAt, expiry);
  }

  @Test
  public void publicIdentityRoundTripsWithoutPrivateMaterial() throws Exception {
    String card = authority.exportCard();
    Authority imported = CommunityBadgeProtocol.importAuthority(card);
    assertEquals(authority.id, imported.id);
    assertEquals(authority.name, imported.name);
    assertArrayEquals(authority.key.getEncoded(), imported.key.getEncoded());
    assertEquals(6, new JSONObject(card).length());
  }

  @Test
  public void grantRoundTrips() throws Exception {
    String token = grant(1, NOW, NOW + 86400);
    Statement statement = CommunityBadgeProtocol.verify(token, authority, NOW);
    assertEquals(SUBJECT, statement.subject);
    assertEquals(authority.id, statement.issuer);
    assertEquals("member", statement.badge);
    assertEquals(1, statement.sequence);
    assertTrue(statement.isVisible(NOW));
    assertEquals(authority.id, CommunityBadgeProtocol.issuerForLookup(token));
  }

  @Test
  public void allDocumentedRolesRoundTrip() throws Exception {
    for (String badge : CommunityBadgeProtocol.BADGES) {
      String token =
          CommunityBadgeProtocol.issue(
              authority, keys.getPrivate(), SUBJECT, badge, false, 1, NOW, NOW + 60);
      assertEquals(badge, CommunityBadgeProtocol.verify(token, authority, NOW).badge);
    }
  }

  @Test
  public void fingerprintsAreCanonicalAndSupportTwoLengths() {
    assertEquals(
        "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
        CommunityBadgeProtocol.fingerprint("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"));
    assertEquals(
        64,
        CommunityBadgeProtocol.fingerprint(new String(new char[64]).replace('\0', 'a')).length());
    assertThrows(
        IllegalArgumentException.class, () -> CommunityBadgeProtocol.fingerprint("account-1"));
    assertThrows(IllegalArgumentException.class, () -> CommunityBadgeProtocol.fingerprint(null));
  }

  @Test
  public void expiryIsExclusiveAndExpiredStatementsRemainImportable() throws Exception {
    String token = grant(1, NOW, NOW + 60);
    Statement statement = CommunityBadgeProtocol.verify(token, authority, NOW + 61);
    assertTrue(statement.isVisible(NOW + 59));
    assertFalse(statement.isVisible(NOW + 60));
    assertFalse(statement.isVisible(NOW - 1));
  }

  @Test
  public void lifetimeIsBounded() {
    assertThrows(IllegalArgumentException.class, () -> grant(1, NOW, NOW));
    assertThrows(
        IllegalArgumentException.class,
        () -> grant(1, NOW, NOW + CommunityBadgeProtocol.MAX_LIFETIME + 1));
  }

  @Test
  public void nearFutureStatementIsStoredButNotDisplayed() throws Exception {
    String token = grant(1, NOW + 300, NOW + 600);
    Statement statement = CommunityBadgeProtocol.verify(token, authority, NOW);
    assertFalse(statement.isVisible(NOW));
    assertTrue(statement.isVisible(NOW + 300));
    assertThrows(
        IllegalArgumentException.class,
        () -> CommunityBadgeProtocol.verify(token, authority, NOW - 1));
  }

  @Test
  public void sequenceIsPositiveAndInteroperableAsJsonInteger() {
    assertThrows(IllegalArgumentException.class, () -> grant(0, NOW, NOW + 60));
    assertThrows(
        IllegalArgumentException.class,
        () -> grant(CommunityBadgeProtocol.MAX_SEQUENCE + 1, NOW, NOW + 60));
  }

  @Test
  public void maximumSequenceAndLifetimeAreSupported() throws Exception {
    String token =
        grant(CommunityBadgeProtocol.MAX_SEQUENCE, NOW, NOW + CommunityBadgeProtocol.MAX_LIFETIME);
    assertEquals(
        CommunityBadgeProtocol.MAX_SEQUENCE,
        CommunityBadgeProtocol.verify(token, authority, NOW).sequence);
  }

  @Test
  public void updateOrderingUsesSequenceNotExpiry() throws Exception {
    Statement older = CommunityBadgeProtocol.verify(grant(1, NOW, NOW + 600), authority, NOW);
    Statement newer = CommunityBadgeProtocol.verify(grant(2, NOW, NOW + 60), authority, NOW);
    assertSame(newer, CommunityBadgeProtocol.latest(older, newer));
    assertSame(newer, CommunityBadgeProtocol.latest(newer, older));
  }

  @Test
  public void repeatedImportIsIdempotent() throws Exception {
    String token = grant(1, NOW, NOW + 60);
    Statement first = CommunityBadgeProtocol.verify(token, authority, NOW);
    Statement repeated = CommunityBadgeProtocol.verify(token, authority, NOW);
    assertSame(first, CommunityBadgeProtocol.latest(first, repeated));
  }

  @Test
  public void conflictingVersionIsNotSilentlyApplied() throws Exception {
    Statement first = CommunityBadgeProtocol.verify(grant(1, NOW, NOW + 60), authority, NOW);
    Statement different = CommunityBadgeProtocol.verify(grant(1, NOW, NOW + 120), authority, NOW);
    assertThrows(
        IllegalArgumentException.class, () -> CommunityBadgeProtocol.latest(first, different));
  }

  @Test
  public void withdrawalPersistsAsLatestState() throws Exception {
    Statement grant = CommunityBadgeProtocol.verify(grant(1, NOW, NOW + 86400), authority, NOW);
    String token =
        CommunityBadgeProtocol.issue(
            authority, keys.getPrivate(), SUBJECT, "", true, 2, NOW + 1, 0);
    Statement withdrawal = CommunityBadgeProtocol.verify(token, authority, NOW + 86401);
    assertTrue(withdrawal.revoked);
    assertFalse(withdrawal.isVisible(NOW + 86401));
    assertSame(withdrawal, CommunityBadgeProtocol.latest(withdrawal, grant));
  }

  @Test
  public void newGrantAfterWithdrawalRequiresNewerSequence() throws Exception {
    Statement withdrawal =
        CommunityBadgeProtocol.verify(
            CommunityBadgeProtocol.issue(
                authority, keys.getPrivate(), SUBJECT, "", true, 2, NOW, 0),
            authority,
            NOW);
    Statement renewed = CommunityBadgeProtocol.verify(grant(3, NOW, NOW + 60), authority, NOW);
    assertSame(renewed, CommunityBadgeProtocol.latest(withdrawal, renewed));
  }

  @Test
  public void updatesHaveSeparateSubjects() throws Exception {
    Statement a = CommunityBadgeProtocol.verify(grant(1, NOW, NOW + 60), authority, NOW);
    Statement b =
        CommunityBadgeProtocol.verify(
            CommunityBadgeProtocol.issue(
                authority, keys.getPrivate(), PROFILE, "member", false, 2, NOW, NOW + 60),
            authority,
            NOW);
    assertThrows(IllegalArgumentException.class, () -> CommunityBadgeProtocol.latest(a, b));
  }

  @Test
  public void unsupportedRoleAndEmptyNameAreNotIssued() {
    assertThrows(
        IllegalArgumentException.class,
        () ->
            CommunityBadgeProtocol.issue(
                authority,
                keys.getPrivate(),
                SUBJECT,
                "arcanechat-official",
                false,
                1,
                NOW,
                NOW + 60));
    assertThrows(
        IllegalArgumentException.class,
        () -> CommunityBadgeProtocol.authority(" ", PROFILE, keys.getPublic()));
    assertThrows(
        IllegalArgumentException.class,
        () -> CommunityBadgeProtocol.authority("Name\nOther", PROFILE, keys.getPublic()));
  }

  @Test
  public void authorityMetadataAndVersionAreValidated() throws Exception {
    JSONObject card = new JSONObject(authority.exportCard());
    card.put("v", 2);
    assertThrows(
        IllegalArgumentException.class,
        () -> CommunityBadgeProtocol.importAuthority(card.toString()));
    card.put("v", 1).put("id", "different-community");
    assertThrows(
        IllegalArgumentException.class,
        () -> CommunityBadgeProtocol.importAuthority(card.toString()));
  }

  @Test
  public void inputSizesAndTransportShapeAreBounded() {
    assertThrows(
        IllegalArgumentException.class,
        () -> CommunityBadgeProtocol.issuerForLookup(new String(new char[8193])));
    assertThrows(
        IllegalArgumentException.class,
        () -> CommunityBadgeProtocol.issuerForLookup("not-a-credential"));
    assertThrows(
        IllegalArgumentException.class, () -> CommunityBadgeProtocol.importAuthority("{} {}"));
  }

  @Test
  public void independentPythonJwsGrantAndWithdrawalAreCompatible() throws Exception {
    Authority fixture = CommunityBadgeProtocol.importAuthority(resource("authority.json"));
    Statement grant = CommunityBadgeProtocol.verify(resource("grant.jws").trim(), fixture, NOW);
    Statement revoked =
        CommunityBadgeProtocol.verify(resource("withdrawal.jws").trim(), fixture, NOW);
    assertEquals("member", grant.badge);
    assertTrue(grant.isVisible(NOW));
    assertTrue(revoked.revoked);
    assertSame(revoked, CommunityBadgeProtocol.latest(grant, revoked));
  }

  private static String resource(String name) throws Exception {
    try (InputStream input =
        CommunityBadgeProtocolTest.class.getResourceAsStream("/community/" + name)) {
      assertNotNull(input);
      ByteArrayOutputStream data = new ByteArrayOutputStream();
      byte[] buffer = new byte[1024];
      int count;
      while ((count = input.read(buffer)) != -1) data.write(buffer, 0, count);
      return new String(data.toByteArray(), StandardCharsets.UTF_8);
    }
  }
}
