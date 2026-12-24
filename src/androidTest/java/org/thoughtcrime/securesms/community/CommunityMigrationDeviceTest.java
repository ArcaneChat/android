package org.thoughtcrime.securesms.community;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeFalse;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Collections;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.thoughtcrime.securesms.community.CommunityBadgeProtocol.Authority;

/** Two isolated preference stores simulate devices; real Android Keystore is still required. */
@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 26)
public class CommunityMigrationDeviceTest {
  private static final String PROFILE = "EEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEE";
  private static final String SUBJECT = "FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF";
  private static final String ALIAS = "community-badge-v1-" + PROFILE;
  private static final long NOW = 1700000000L;
  private final ArrayList<String> preferenceFiles = new ArrayList<>();
  private KeyStore keys;
  private Context context;
  private boolean created;

  private Context device(String name) {
    return new ContextWrapper(context) {
      @Override
      public SharedPreferences getSharedPreferences(String file, int mode) {
        String isolated = "test_migration_" + name + "_" + file;
        preferenceFiles.add(isolated);
        return super.getSharedPreferences(isolated, mode);
      }
    };
  }

  @Before
  public void setup() throws Exception {
    context = ApplicationProvider.getApplicationContext();
    keys = KeyStore.getInstance("AndroidKeyStore");
    keys.load(null);
    for (String alias : Collections.list(keys.aliases())) assumeFalse(alias.startsWith(ALIAS));
  }

  @After
  public void clean() throws Exception {
    if (created)
      for (String alias : Collections.list(keys.aliases()))
        if (alias.startsWith(ALIAS)) keys.deleteEntry(alias);
    if (context != null)
      for (String file : preferenceFiles)
        context.getSharedPreferences(file, Context.MODE_PRIVATE).edit().clear().commit();
  }

  @Test
  public void handoverPersistsFreezesOldIssuerAndActivatesOnlyPreparedSuccessor() throws Exception {
    created = true;
    Context oldDevice = device("old"), newDevice = device("new");
    CommunityBadgeStore oldStore = new CommunityBadgeStore(oldDevice, PROFILE);
    CommunityBadgeStore newStore = new CommunityBadgeStore(newDevice, PROFILE);
    Authority previous = CommunityIssuerKeys.create("Device migration test", PROFILE);
    oldStore.configureIssuer(previous);
    oldStore.enableAutoDelivery(true);
    oldStore.issueForContact(SUBJECT, 42, "member", false, NOW, NOW + 60);
    assertEquals(1, oldStore.pendingUpdates().size());
    String request = newStore.prepareMigration(previous, NOW);
    assertEquals(
        request, new CommunityBadgeStore(newDevice, PROFILE).prepareMigration(previous, NOW));
    assertNull(newStore.issuer());
    String rotation = oldStore.approveMigration(request, NOW + 1);
    assertTrue(new CommunityBadgeStore(oldDevice, PROFILE).issuerFrozen());
    assertFalse(oldStore.autoDeliveryEnabled());
    assertTrue(oldStore.pendingUpdates().isEmpty());
    assertThrows(
        Exception.class, () -> oldStore.issue(SUBJECT, "member", false, NOW + 2, NOW + 60));
    assertEquals(rotation, oldStore.approveMigration(request, NOW + 2));
    newStore.applyRotation(rotation, NOW + 2);
    Authority successor = new CommunityBadgeStore(newDevice, PROFILE).issuer();
    assertNotEquals(previous.id, successor.id);
    assertFalse(newStore.issuerFrozen());
    assertFalse(newStore.autoDeliveryEnabled());
    assertFalse(newStore.isTrusted(successor.id));
    assertThrows(
        Exception.class,
        () ->
            newStore.issueForContact(previous.id, SUBJECT, 42, "member", false, NOW + 2, NOW + 60));
    String credential = newStore.issue(SUBJECT, "supporter", false, NOW + 2, NOW + 60);
    assertEquals(1, CommunityBadgeProtocol.verify(credential, successor, NOW + 2).sequence);
    for (String alias : Collections.list(keys.aliases()))
      if (alias.startsWith(ALIAS)) assertNull(keys.getKey(alias, null).getEncoded());
  }
}
