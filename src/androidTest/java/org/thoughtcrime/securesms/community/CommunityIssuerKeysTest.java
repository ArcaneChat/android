package org.thoughtcrime.securesms.community;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeFalse;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import java.security.KeyStore;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.thoughtcrime.securesms.community.CommunityBadgeProtocol.Authority;

@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 26)
public class CommunityIssuerKeysTest {

  private static final String PROFILE = "CCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCC";
  private static final String SUBJECT = "DDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDD";
  private static final String ALIAS = "community-badge-v1-" + PROFILE;
  private KeyStore keys;
  private boolean created;

  @Before
  public void setup() throws Exception {
    keys = KeyStore.getInstance("AndroidKeyStore");
    keys.load(null);
    assumeFalse(keys.containsAlias(ALIAS));
  }

  @After
  public void clean() throws Exception {
    if (created) keys.deleteEntry(ALIAS);
  }

  @Test
  public void deviceKeyIssuesPortableCredentialWithoutExportingPrivateKey() throws Exception {
    created = true;
    Authority authority = CommunityIssuerKeys.create("Device test community", PROFILE);
    assertNull(keys.getKey(ALIAS, null).getEncoded());
    String token =
        CommunityIssuerKeys.issue(
            authority, PROFILE, SUBJECT, "member", false, 1, 1700000000L, 1700003600L);
    assertEquals(SUBJECT, CommunityBadgeProtocol.verify(token, authority, 1700000000L).subject);
    assertThrows(
        IllegalStateException.class,
        () -> CommunityIssuerKeys.create("Device test community", PROFILE));
  }

  @Test
  public void signingIsBoundToDedicatedProfile() throws Exception {
    created = true;
    Authority authority = CommunityIssuerKeys.create("Device test community", PROFILE);
    assertThrows(
        IllegalStateException.class,
        () ->
            CommunityIssuerKeys.issue(
                authority, SUBJECT, PROFILE, "member", false, 1, 1700000000L, 1700003600L));
  }
}
