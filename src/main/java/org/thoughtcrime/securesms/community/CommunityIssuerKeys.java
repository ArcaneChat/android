package org.thoughtcrime.securesms.community;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.RSAKeyGenParameterSpec;
import org.thoughtcrime.securesms.community.CommunityBadgeProtocol.Authority;

public final class CommunityIssuerKeys {

  private CommunityIssuerKeys() {}

  public static Authority create(String name, String profile) throws Exception {
    name = CommunityBadgeProtocol.communityName(name);
    String alias = alias(profile);
    KeyStore store = load();
    if (store.containsAlias(alias)) {
      throw new IllegalStateException("An issuer key already exists; sequence must not be reset");
    }
    KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA", "AndroidKeyStore");
    generator.initialize(
        new KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
            .setAlgorithmParameterSpec(new RSAKeyGenParameterSpec(2048, RSAKeyGenParameterSpec.F4))
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
            .build());
    generator.generateKeyPair();
    PublicKey key = load().getCertificate(alias).getPublicKey();
    return CommunityBadgeProtocol.authority(name, profile, key);
  }

  public static String issue(
      Authority authority,
      String activeProfile,
      String subject,
      String badge,
      boolean revoke,
      long sequence,
      long now,
      long expiry)
      throws Exception {
    if (!authority.profile.equals(CommunityBadgeProtocol.fingerprint(activeProfile))) {
      throw new IllegalStateException("The dedicated issuer profile is not active");
    }
    PrivateKey key = key(authority, activeProfile);
    return CommunityBadgeProtocol.issue(
        authority, key, subject, badge, revoke, sequence, now, expiry);
  }

  public static void checkAvailable(Authority authority, String profile) throws Exception {
    key(authority, profile);
  }

  public static Authority prepareSuccessor(Authority previous) throws Exception {
    String alias = alias(previous.profile) + "-after-" + previous.id;
    KeyStore store = load();
    if (!store.containsAlias(alias)) {
      KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA", "AndroidKeyStore");
      generator.initialize(
          new KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
              .setAlgorithmParameterSpec(
                  new RSAKeyGenParameterSpec(2048, RSAKeyGenParameterSpec.F4))
              .setDigests(KeyProperties.DIGEST_SHA256)
              .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
              .build());
      generator.generateKeyPair();
    }
    Authority successor =
        CommunityBadgeProtocol.authority(
            previous.name, previous.profile, load().getCertificate(alias).getPublicKey());
    return successor;
  }

  public static String requestMigration(
      Authority previous, Authority successor, String profile, long now) throws Exception {
    PrivateKey key = (PrivateKey) load().getKey(alias(profile) + "-after-" + previous.id, null);
    return CommunityMigration.request(previous, successor, key, now);
  }

  public static String approveMigration(
      Authority previous, String profile, String request, long cutoff, long now) throws Exception {
    return CommunityMigration.approve(previous, key(previous, profile), request, cutoff, now);
  }

  private static PrivateKey key(Authority authority, String profile) throws Exception {
    if (!authority.profile.equals(CommunityBadgeProtocol.fingerprint(profile)))
      throw new IllegalStateException("Issuer profile mismatch");
    KeyStore store = load();
    // Supports the original alias and the successor aliases without exporting private material.
    java.util.Enumeration<String> aliases = store.aliases();
    while (aliases.hasMoreElements()) {
      String candidate = aliases.nextElement();
      if (candidate.startsWith(alias(profile))
          && store.getCertificate(candidate) != null
          && java.util.Arrays.equals(
              store.getCertificate(candidate).getPublicKey().getEncoded(),
              authority.key.getEncoded())) return (PrivateKey) store.getKey(candidate, null);
    }
    throw new IllegalStateException("Issuer key unavailable on this device");
  }

  private static KeyStore load() throws Exception {
    KeyStore store = KeyStore.getInstance("AndroidKeyStore");
    store.load(null);
    return store;
  }

  private static String alias(String profile) {
    return "community-badge-v1-" + CommunityBadgeProtocol.fingerprint(profile);
  }
}
