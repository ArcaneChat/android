package org.thoughtcrime.securesms.community;

import static org.thoughtcrime.securesms.community.CommunityBadgeProtocol.*;

import java.security.PrivateKey;
import java.util.UUID;
import org.json.JSONObject;
import org.thoughtcrime.securesms.community.CommunityBadgeProtocol.Authority;

public final class CommunityMigration {
  private static final String REQUEST_TYPE = "community-badge-migration-request+jwt";
  private static final String ROTATION_TYPE = "community-badge-rotation+jwt";
  public static final long REQUEST_LIFETIME = 86400L;

  private CommunityMigration() {}

  public static final class Request {
    public final Authority successor;
    public final long issuedAt;
    public final long expiresAt;
    public final String token;

    private Request(Authority successor, long issuedAt, long expiresAt, String token) {
      this.successor = successor;
      this.issuedAt = issuedAt;
      this.expiresAt = expiresAt;
      this.token = token;
    }
  }

  public static final class Rotation {
    public final String previous;
    public final Authority successor;
    public final long cutoff;
    public final String request;
    public final String token;

    private Rotation(
        String previous, Authority successor, long cutoff, String request, String token) {
      this.previous = previous;
      this.successor = successor;
      this.cutoff = cutoff;
      this.request = request;
      this.token = token;
    }
  }

  public static String request(
      Authority previous, Authority successor, PrivateKey successorKey, long now) throws Exception {
    require(now >= 0 && now <= MAX_SEQUENCE - REQUEST_LIFETIME, "time");
    JSONObject claims =
        new JSONObject()
            .put("v", 1)
            .put("iss", successor.id)
            .put("from", previous.id)
            .put("authority", successor.exportCard())
            .put("nonce", UUID.randomUUID().toString())
            .put("iat", now)
            .put("exp", now + REQUEST_LIFETIME);
    String token = sign(REQUEST_TYPE, claims, successorKey);
    verifyRequest(token, previous, now, true);
    return token;
  }

  public static Request verifyRequest(String token, Authority previous, long now, boolean fresh)
      throws Exception {
    JSONObject peek = unverifiedPayload(token, 4096);
    Authority successor = importAuthority(text(peek, "authority"));
    JSONObject claims = verifySigned(REQUEST_TYPE, token, successor.key, 4096);
    fields(claims, "v", "iss", "from", "authority", "nonce", "iat", "exp");
    require(
        number(claims, "v") == 1
            && successor.id.equals(text(claims, "iss"))
            && previous.id.equals(text(claims, "from")),
        "migration scope");
    require(
        !successor.id.equals(previous.id)
            && successor.name.equals(previous.name)
            && successor.profile.equals(previous.profile),
        "successor identity");
    require(text(claims, "nonce").matches("[0-9a-f-]{36}"), "nonce");
    long issued = number(claims, "iat");
    long expires = number(claims, "exp");
    require(
        issued >= 0
            && issued <= MAX_SEQUENCE - REQUEST_LIFETIME
            && expires == issued + REQUEST_LIFETIME,
        "request time");
    if (fresh) require(issued <= now && now < expires, "request expired or future");
    return new Request(successor, issued, expires, token);
  }

  public static String approve(
      Authority previous, PrivateKey previousKey, String request, long cutoff, long now)
      throws Exception {
    verifyRequest(request, previous, now, true);
    require(cutoff >= 0 && cutoff <= MAX_SEQUENCE, "cutoff");
    JSONObject claims =
        new JSONObject()
            .put("v", 1)
            .put("iss", previous.id)
            .put("request", request)
            .put("cutoff", cutoff)
            .put("iat", now);
    String token = sign(ROTATION_TYPE, claims, previousKey);
    verifyRotation(token, previous, now);
    return token;
  }

  public static String previousForLookup(String rotation) throws Exception {
    return text(unverifiedPayload(rotation, 8192), "iss");
  }

  public static Rotation verifyRotation(String token, Authority previous, long now)
      throws Exception {
    JSONObject claims = verifySigned(ROTATION_TYPE, token, previous.key, 8192);
    fields(claims, "v", "iss", "request", "cutoff", "iat");
    require(number(claims, "v") == 1 && previous.id.equals(text(claims, "iss")), "rotation issuer");
    String request = text(claims, "request");
    Request parsed = verifyRequest(request, previous, now, false);
    long issued = number(claims, "iat");
    require(
        issued >= parsed.issuedAt
            && issued < parsed.expiresAt
            && (issued <= now || issued - now <= 300),
        "rotation time");
    long cutoff = number(claims, "cutoff");
    require(cutoff >= 0 && cutoff <= MAX_SEQUENCE, "cutoff");
    return new Rotation(previous.id, parsed.successor, cutoff, request, token);
  }
}
