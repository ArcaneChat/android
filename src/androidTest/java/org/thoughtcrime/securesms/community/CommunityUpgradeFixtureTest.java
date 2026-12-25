package org.thoughtcrime.securesms.community;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.preference.PreferenceManager;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;
import java.security.KeyStore;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.thoughtcrime.securesms.community.CommunityBadgeProtocol.Authority;
import org.thoughtcrime.securesms.community.CommunityBadgeProtocol.Statement;

/** Two phases run WITHOUT orchestrator/data clearing, only on a disposable beta emulator. */
@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 26)
public class CommunityUpgradeFixtureTest {
  private static final String PROFILE = "EEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEE";
  private static final String SUBJECT = "FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF";
  private static final String MARKER = "community_upgrade_fixture";

  private Context context() {
    assumeTrue(
        "Explicit upgrade-fixture opt-in required",
        "true".equals(InstrumentationRegistry.getArguments().getString("communityUpgradeFixture")));
    Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    assertEquals(
        "Only the disposable Foss debug beta", "chat.delta.lite.beta", context.getPackageName());
    return context;
  }

  private SharedPreferences fixture(Context context) {
    return context.getSharedPreferences(MARKER, Context.MODE_PRIVATE);
  }

  @Test
  public void prepareBaseline() throws Exception {
    Context context = context();
    assertFalse(
        "Use a fresh fixture; do not overwrite existing keys",
        fixture(context).contains("authority"));
    Authority authority = CommunityIssuerKeys.create("Upgrade fixture", PROFILE);
    CommunityBadgeStore store = new CommunityBadgeStore(context, PROFILE);
    store.configureIssuer(authority);
    store.trust(authority); // Explicit fixture consent, never inferred by the candidate.
    long now = System.currentTimeMillis() / 1000L;
    String token = store.issueForContact(SUBJECT, 10, "member", false, now, now + 86400);
    store.accept(token, now);
    // Simulate the v1 schema before optional automation/sync fields existed.
    assertTrue(
        context
            .getSharedPreferences("community_badges_v1_" + PROFILE, Context.MODE_PRIVATE)
            .edit()
            .remove("delivery.enabled")
            .remove("sync.enabled")
            .putString("future.fixture", "preserve")
            .commit());
    assertTrue(
        PreferenceManager.getDefaultSharedPreferences(context)
            .edit()
            .putString(MARKER, "keep-existing-settings")
            .commit());
    assertTrue(
        fixture(context)
            .edit()
            .putString("authority", authority.exportCard())
            .putString("token", token)
            .commit());
  }

  @Test
  public void verifyAfterUpgrade() throws Exception {
    Context context = context();
    String card = fixture(context).getString("authority", null);
    assertNotNull("The baseline fixture must survive install -r", card);
    Authority authority = CommunityBadgeProtocol.importAuthority(card);
    CommunityBadgeStore store = new CommunityBadgeStore(context, PROFILE);
    long now = System.currentTimeMillis() / 1000L;
    assertEquals(
        "keep-existing-settings",
        PreferenceManager.getDefaultSharedPreferences(context).getString(MARKER, null));
    assertEquals(card, store.issuer().exportCard());
    assertTrue(store.isTrusted(authority.id));
    assertFalse("Missing legacy option must not opt in", store.autoDeliveryEnabled());
    assertFalse("Missing legacy option must not opt in", store.syncEnabled());
    assertTrue(store.pendingUpdates().isEmpty());
    Statement previous = store.statement(authority, SUBJECT, now);
    assertNotNull(previous);
    assertEquals(fixture(context).getString("token", null), previous.token);
    assertEquals(
        "preserve",
        context
            .getSharedPreferences("community_badges_v1_" + PROFILE, Context.MODE_PRIVATE)
            .getString("future.fixture", null));
    // Signing a new statement proves the original nonexportable key and sequence survived.
    String renewed = store.issueForContact(SUBJECT, 10, "supporter", false, now, now + 86400);
    Statement next = CommunityBadgeProtocol.verify(renewed, authority, now);
    assertTrue(next.sequence > previous.sequence);
    assertEquals("supporter", store.accept(renewed, now).badge);
    assertTrue(store.pendingUpdates().isEmpty());
    // Remove only these synthetic fixture records, after all assertions succeeded.
    context
        .getSharedPreferences("community_badges_v1_" + PROFILE, Context.MODE_PRIVATE)
        .edit()
        .clear()
        .commit();
    fixture(context).edit().clear().commit();
    PreferenceManager.getDefaultSharedPreferences(context).edit().remove(MARKER).commit();
    KeyStore keys = KeyStore.getInstance("AndroidKeyStore");
    keys.load(null);
    keys.deleteEntry("community-badge-v1-" + PROFILE);
  }
}
