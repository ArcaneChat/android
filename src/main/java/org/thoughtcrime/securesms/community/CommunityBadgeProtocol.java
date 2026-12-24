package org.thoughtcrime.securesms.community;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

public final class CommunityBadgeProtocol {

  public static final int MAX_WIRE_CHARS = 8192;
  public static final long MAX_LIFETIME = 365L * 86400L;
  public static final long MAX_SEQUENCE = 9007199254740991L;
  public static final List<String> BADGES =
      Collections.unmodifiableList(Arrays.asList("member", "supporter", "moderator"));
  private static final String TYPE = "community-badge+jwt";

  private CommunityBadgeProtocol() {}

  public static final class Authority {

    public final String id;
    public final String name;
    public final String profile;
    public final PublicKey key;

    private Authority(String name, String profile, PublicKey key) throws Exception {
      String validatedName = communityName(name);
      require(key instanceof RSAPublicKey, "key");
      int bits = ((RSAPublicKey) key).getModulus().bitLength();
      require(bits >= 2048 && bits <= 4096, "key size");
      this.name = validatedName;
      this.profile = fingerprint(profile);
      this.key = key;
      this.id = "cb1-" + encode(MessageDigest.getInstance("SHA-256").digest(key.getEncoded()));
    }

    public String exportCard() throws JSONException {
      return new JSONObject()
          .put("type", "community-authority")
          .put("v", 1)
          .put("id", id)
          .put("name", name)
          .put("profile", profile)
          .put("spki", encode(key.getEncoded()))
          .toString();
    }
  }

  public static Authority authority(String name, String profile, PublicKey key) throws Exception {
    return new Authority(name, profile, key);
  }

  public static Authority importAuthority(String card) throws Exception {
    JSONObject obj = object(card, 4096);
    fields(obj, "type", "v", "id", "name", "profile", "spki");
    require("community-authority".equals(text(obj, "type")) && number(obj, "v") == 1, "version");
    PublicKey key =
        KeyFactory.getInstance("RSA")
            .generatePublic(new X509EncodedKeySpec(decode(text(obj, "spki"), 1024)));
    Authority authority = authority(text(obj, "name"), text(obj, "profile"), key);
    require(authority.id.equals(text(obj, "id")), "authority id");
    return authority;
  }

  public static final class Statement {

    public final String issuer;
    public final String subject;
    public final String badge;
    public final boolean revoked;
    public final long sequence;
    public final long issuedAt;
    public final long expiresAt;
    public final String token;

    private Statement(JSONObject obj, String token, long now) throws Exception {
      fields(obj, "v", "iss", "sub", "badge", "action", "seq", "iat", "exp");
      require(number(obj, "v") == 1, "version");
      issuer = text(obj, "iss");
      subject = fingerprint(text(obj, "sub"));
      badge = text(obj, "badge");
      String action = text(obj, "action");
      require("grant".equals(action) || "revoke".equals(action), "action");
      revoked = "revoke".equals(action);
      sequence = number(obj, "seq");
      issuedAt = number(obj, "iat");
      expiresAt = number(obj, "exp");
      require(sequence > 0 && sequence <= MAX_SEQUENCE, "sequence");
      require(issuedAt >= 0 && issuedAt <= MAX_SEQUENCE && now >= 0, "issued at");
      require(issuedAt <= now || issuedAt - now <= 300, "future statement");
      if (revoked) {
        require(badge.isEmpty() && expiresAt == 0, "revocation");
      } else {
        require(BADGES.contains(badge), "badge");
        require(expiresAt > issuedAt && expiresAt - issuedAt <= MAX_LIFETIME, "expiry");
      }
      this.token = token;
    }

    public boolean isVisible(long now) {
      return !revoked && issuedAt <= now && now < expiresAt;
    }
  }

  public static String issue(
      Authority authority,
      PrivateKey key,
      String subject,
      String badge,
      boolean revoke,
      long sequence,
      long now,
      long expiresAt)
      throws Exception {
    JSONObject claims =
        new JSONObject()
            .put("v", 1)
            .put("iss", authority.id)
            .put("sub", fingerprint(subject))
            .put("badge", revoke ? "" : badge)
            .put("action", revoke ? "revoke" : "grant")
            .put("seq", sequence)
            .put("iat", now)
            .put("exp", revoke ? 0 : expiresAt);
    new Statement(claims, "", now);
    String token = sign(TYPE, claims, key);
    verify(token, authority, now);
    return token;
  }

  public static String issuerForLookup(String token) throws Exception {
    String[] parts = split(token);
    return text(object(utf8(decode(parts[1], 2048)), 2048), "iss");
  }

  public static Statement verify(String token, Authority authority, long now) throws Exception {
    require(token != null && token.length() <= MAX_WIRE_CHARS, "size");
    Statement statement = new Statement(verifySigned(TYPE, token, authority.key, 2048), token, now);
    require(authority.id.equals(statement.issuer), "issuer");
    return statement;
  }

  static String sign(String type, JSONObject payload, PrivateKey key) throws Exception {
    String header = new JSONObject().put("alg", "RS256").put("typ", type).toString();
    String input =
        encode(header.getBytes(StandardCharsets.UTF_8))
            + "."
            + encode(payload.toString().getBytes(StandardCharsets.UTF_8));
    Signature signer = Signature.getInstance("SHA256withRSA");
    signer.initSign(key);
    signer.update(input.getBytes(StandardCharsets.US_ASCII));
    return input + "." + encode(signer.sign());
  }

  static JSONObject unverifiedPayload(String token, int maxBytes) throws Exception {
    require(token != null && token.length() <= 32768, "size");
    String[] parts = token.split("\\.", -1);
    require(parts.length == 3, "compact JWS");
    return object(utf8(decode(parts[1], maxBytes)), maxBytes);
  }

  static JSONObject verifySigned(String type, String token, PublicKey key, int maxBytes)
      throws Exception {
    require(token != null && token.length() <= 32768, "size");
    String[] parts = token.split("\\.", -1);
    require(parts.length == 3, "compact JWS");
    JSONObject header = object(utf8(decode(parts[0], 256)), 256);
    fields(header, "alg", "typ");
    require("RS256".equals(text(header, "alg")) && type.equals(text(header, "typ")), "header");
    byte[] payload = decode(parts[1], maxBytes);
    Signature verifier = Signature.getInstance("SHA256withRSA");
    verifier.initVerify(key);
    verifier.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
    require(verifier.verify(decode(parts[2], 512)), "signature");
    return object(utf8(payload), maxBytes);
  }

  public static Statement latest(Statement current, Statement incoming) {
    if (current == null) return incoming;
    require(
        current.issuer.equals(incoming.issuer) && current.subject.equals(incoming.subject),
        "scope");
    require(
        current.sequence != incoming.sequence || current.token.equals(incoming.token),
        "sequence conflict");
    return incoming.sequence > current.sequence ? incoming : current;
  }

  public static String communityName(String name) {
    require(name != null && !name.trim().isEmpty() && name.length() <= 60, "name");
    for (int i = 0; i < name.length(); i++) {
      require(
          !Character.isISOControl(name.charAt(i))
              && Character.getType(name.charAt(i)) != Character.FORMAT,
          "name");
    }
    return name.trim();
  }

  public static String fingerprint(String value) {
    require(
        value != null && value.matches("(?i)([0-9a-f]{40}|[0-9a-f]{64})"), "profile fingerprint");
    return value.toUpperCase(Locale.ROOT);
  }

  private static String[] split(String token) {
    require(token != null && token.length() <= MAX_WIRE_CHARS, "size");
    String[] parts = token.split("\\.", -1);
    require(parts.length == 3, "compact JWS");
    return parts;
  }

  static JSONObject object(String text, int max) throws JSONException {
    require(text != null && text.length() <= max, "size");
    JSONTokener reader = new JSONTokener(text);
    Object value = reader.nextValue();
    require(value instanceof JSONObject && reader.nextClean() == 0, "JSON object");
    return (JSONObject) value;
  }

  static void fields(JSONObject obj, String... names) {
    Set<String> expected = new HashSet<>(Arrays.asList(names));
    require(obj.length() == expected.size(), "fields");
    for (String name : expected) require(obj.has(name), "missing field");
  }

  static String text(JSONObject obj, String name) throws JSONException {
    Object value = obj.get(name);
    require(value instanceof String, "string");
    return (String) value;
  }

  static long number(JSONObject obj, String name) throws JSONException {
    Object value = obj.get(name);
    require(value instanceof Integer || value instanceof Long, "integer");
    return ((Number) value).longValue();
  }

  private static String utf8(byte[] data) throws CharacterCodingException {
    return StandardCharsets.UTF_8
        .newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(data))
        .toString();
  }

  private static String encode(byte[] data) {
    return Base64.getUrlEncoder().withoutPadding().encodeToString(data);
  }

  private static byte[] decode(String value, int maxBytes) {
    require(
        value != null
            && !value.isEmpty()
            && value.matches("[A-Za-z0-9_-]+")
            && value.length() <= (maxBytes * 4 + 2) / 3,
        "base64url");
    byte[] decoded = Base64.getUrlDecoder().decode(value);
    require(decoded.length <= maxBytes && encode(decoded).equals(value), "base64url encoding");
    return decoded;
  }

  static void require(boolean valid, String field) {
    if (!valid) throw new IllegalArgumentException("Invalid community badge " + field);
  }
}
