package org.thoughtcrime.securesms.community;

import static org.junit.Assert.*;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import org.junit.BeforeClass;
import org.junit.Test;
import org.thoughtcrime.securesms.community.CommunityBadgeProtocol.Authority;

public class CommunityMigrationTest {
  private static final String PROFILE = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";
  private static final long NOW = 1700000000L;
  private static KeyPair oldKey, newKey;
  private static Authority previous, successor;

  @BeforeClass
  public static void setup() throws Exception {
    KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
    generator.initialize(2048);
    oldKey = generator.generateKeyPair();
    newKey = generator.generateKeyPair();
    previous = CommunityBadgeProtocol.authority("Example", PROFILE, oldKey.getPublic());
    successor = CommunityBadgeProtocol.authority("Example", PROFILE, newKey.getPublic());
  }

  private String request() throws Exception {
    return CommunityMigration.request(previous, successor, newKey.getPrivate(), NOW);
  }

  @Test
  public void twoDeviceHandoverRoundTripsAndRemainsVerifiableAfterRequestExpiry() throws Exception {
    String request = request();
    String token = CommunityMigration.approve(previous, oldKey.getPrivate(), request, 99, NOW + 20);
    CommunityMigration.Rotation parsed =
        CommunityMigration.verifyRotation(token, previous, NOW + 864000);
    assertEquals(previous.id, CommunityMigration.previousForLookup(token));
    assertEquals(successor.id, parsed.successor.id);
    assertEquals(99, parsed.cutoff);
    assertEquals(request, parsed.request);
  }

  @Test
  public void wrongRequestKeyCannotProduceValidRequest() {
    assertThrows(
        Exception.class,
        () -> CommunityMigration.request(previous, successor, oldKey.getPrivate(), NOW));
  }

  @Test
  public void wrongApproverCannotAuthorizeHandover() {
    assertThrows(
        Exception.class,
        () -> CommunityMigration.approve(previous, newKey.getPrivate(), request(), 0, NOW));
  }

  @Test
  public void approvalRequiresFreshRequest() throws Exception {
    String request = request();
    assertThrows(
        Exception.class,
        () -> CommunityMigration.approve(previous, oldKey.getPrivate(), request, 0, NOW + 86400));
    assertThrows(
        Exception.class,
        () -> CommunityMigration.approve(previous, oldKey.getPrivate(), request, 0, NOW - 1));
  }

  @Test
  public void cannotMigrateToSameKeyOrDifferentProfileOrName() throws Exception {
    Authority otherProfile =
        CommunityBadgeProtocol.authority(
            "Example", "BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB", newKey.getPublic());
    Authority otherName = CommunityBadgeProtocol.authority("Other", PROFILE, newKey.getPublic());
    for (Authority invalid : new Authority[] {previous, otherProfile, otherName}) {
      assertThrows(
          Exception.class,
          () -> CommunityMigration.request(previous, invalid, newKey.getPrivate(), NOW));
    }
  }

  @Test
  public void purposeSeparatedTokensCannotBeUsedAsCredentials() throws Exception {
    String token = CommunityMigration.approve(previous, oldKey.getPrivate(), request(), 0, NOW);
    assertThrows(Exception.class, () -> CommunityBadgeProtocol.verify(token, previous, NOW));
    assertThrows(
        Exception.class, () -> CommunityMigration.verifyRotation(request(), previous, NOW));
  }

  @Test
  public void cutoffAndTimeAreBounded() throws Exception {
    String request = request();
    assertThrows(
        Exception.class,
        () -> CommunityMigration.approve(previous, oldKey.getPrivate(), request, -1, NOW));
    assertThrows(
        Exception.class,
        () ->
            CommunityMigration.approve(
                previous,
                oldKey.getPrivate(),
                request,
                CommunityBadgeProtocol.MAX_SEQUENCE + 1,
                NOW));
    assertThrows(
        Exception.class,
        () -> CommunityMigration.request(previous, successor, newKey.getPrivate(), Long.MAX_VALUE));
  }

  @Test
  public void wrongPredecessorRejected() throws Exception {
    String token = CommunityMigration.approve(previous, oldKey.getPrivate(), request(), 0, NOW);
    assertThrows(Exception.class, () -> CommunityMigration.verifyRotation(token, successor, NOW));
  }

  private String fixture(String name) throws Exception {
    try (java.io.InputStream input =
        getClass().getResourceAsStream("/community/rotation/" + name)) {
      java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
      byte[] buffer = new byte[1024];
      int count;
      while ((count = input.read(buffer)) != -1) out.write(buffer, 0, count);
      return new String(out.toByteArray(), java.nio.charset.StandardCharsets.UTF_8).trim();
    }
  }

  @Test
  public void publicJavaToNodeHandoverFixtureRemainsCompatible() throws Exception {
    Authority previous = CommunityBadgeProtocol.importAuthority(fixture("previous.json"));
    Authority successor = CommunityBadgeProtocol.importAuthority(fixture("successor.json"));
    CommunityMigration.Rotation rotation =
        CommunityMigration.verifyRotation(fixture("rotation.jws"), previous, NOW + 100000);
    assertEquals(successor.id, rotation.successor.id);
    assertEquals(fixture("request.jws"), rotation.request);
    assertEquals(42, rotation.cutoff);
  }
}
