package org.thoughtcrime.securesms.community;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.thoughtcrime.securesms.community.CommunityBadgeProtocol.Authority;
import org.thoughtcrime.securesms.community.CommunityBadgeProtocol.Statement;

public final class CommunityBadgeStore {

  private static final Object LOCK = new Object();
  private final SharedPreferences prefs;
  private final String viewer;

  public CommunityBadgeStore(Context context, String viewerFingerprint) {
    viewer = CommunityBadgeProtocol.fingerprint(viewerFingerprint);
    prefs = context.getSharedPreferences("community_badges_v1_" + viewer, Context.MODE_PRIVATE);
  }

  public Authority issuer() throws Exception {
    String card = prefs.getString("issuer", null);
    return card == null ? null : CommunityBadgeProtocol.importAuthority(card);
  }

  public void configureIssuer(Authority authority) throws Exception {
    synchronized (LOCK) {
      if (!viewer.equals(authority.profile)) {
        throw new IllegalArgumentException("Issuer belongs to a different profile");
      }
      Authority previous = issuer();
      if (previous != null && !previous.exportCard().equals(authority.exportCard())) {
        throw new IllegalStateException("Issuer is already configured");
      }
      save(prefs.edit().putString("issuer", authority.exportCard()));
    }
  }

  public void trust(Authority authority) throws Exception {
    synchronized (LOCK) {
      if (isRetired(authority.id)) throw new IllegalStateException("Issuer retired");
      String saved = prefs.getString("authority." + authority.id, null);
      if (saved != null && !saved.equals(authority.exportCard())) {
        throw new IllegalArgumentException("Authority metadata changed");
      }
      save(
          prefs
              .edit()
              .putString("authority." + authority.id, authority.exportCard())
              .putBoolean("trusted." + authority.id, true));
    }
  }

  public boolean isTrusted(String id) {
    return prefs.getBoolean("trusted." + id, false) && !isRetired(id);
  }

  public void distrust(String id) throws IOException {
    synchronized (LOCK) {
      save(prefs.edit().putBoolean("trusted." + id, false));
    }
  }

  public List<Authority> authorities() throws Exception {
    List<String> keys = new ArrayList<>(prefs.getAll().keySet());
    Collections.sort(keys);
    List<Authority> result = new ArrayList<>();
    for (String key : keys) {
      if (key.startsWith("authority.")) {
        Authority authority = CommunityBadgeProtocol.importAuthority(prefs.getString(key, ""));
        if (isTrusted(authority.id)) result.add(authority);
      }
    }
    return result;
  }

  public Statement accept(String token, long now) throws Exception {
    synchronized (LOCK) {
      String issuerId = CommunityBadgeProtocol.issuerForLookup(token);
      if (!isTrusted(issuerId)) throw new IllegalArgumentException("Authority not accepted");
      String card = prefs.getString("authority." + issuerId, null);
      if (card == null) throw new IllegalStateException("Authority missing");
      Authority authority = CommunityBadgeProtocol.importAuthority(card);
      Statement incoming = CommunityBadgeProtocol.verify(token, authority, now);
      Statement current = statement(authority, incoming.subject, now);
      Statement latest = CommunityBadgeProtocol.latest(current, incoming);
      if (latest != current) save(prefs.edit().putString(stateKey(latest), latest.token));
      return latest;
    }
  }

  public Statement statement(Authority authority, String subject, long now) throws Exception {
    String token =
        prefs.getString(
            "state." + authority.id + "." + CommunityBadgeProtocol.fingerprint(subject), null);
    return token == null ? null : CommunityBadgeProtocol.verify(token, authority, now);
  }

  public long reserveSequence() throws IOException {
    synchronized (LOCK) {
      if (prefs.getBoolean("issuer.frozen", false))
        throw new IllegalStateException("Issuer retired");
      long current = prefs.getLong("sequence", 0);
      if (current >= CommunityBadgeProtocol.MAX_SEQUENCE) {
        throw new IllegalStateException("Sequence exhausted");
      }
      save(prefs.edit().putLong("sequence", current + 1));
      return current + 1;
    }
  }

  public void rememberIssued(Statement statement) throws Exception {
    rememberIssuedForContact(statement, 0);
  }

  public void rememberIssuedForContact(Statement statement, int contactId) throws Exception {
    synchronized (LOCK) {
      Authority configured = issuer();
      if (issuerFrozen() || configured == null || !configured.id.equals(statement.issuer))
        throw new IllegalArgumentException("Issuer is not configured for this profile");
      CommunityBadgeProtocol.verify(statement.token, configured, statement.issuedAt);
      String previous = issued(statement.subject);
      if (previous != null) {
        Statement current = CommunityBadgeProtocol.verify(previous, configured, statement.issuedAt);
        if (CommunityBadgeProtocol.latest(current, statement) == current) return;
      }
      SharedPreferences.Editor editor =
          prefs.edit().putString("issued." + statement.subject, statement.token);
      // Persist emission and its destination together; a newer state replaces a pending older one.
      if (autoDeliveryEnabled() && contactId > 0) {
        if (contactId != 1 && contactId <= 9) throw new IllegalArgumentException("Invalid contact");
        editor
            .putString("delivery.token." + statement.subject, statement.token)
            .putInt("delivery.contact." + statement.subject, contactId);
      } else {
        editor
            .remove("delivery.token." + statement.subject)
            .remove("delivery.contact." + statement.subject);
      }
      save(editor);
    }
  }

  public String issued(String subject) {
    return prefs.getString("issued." + CommunityBadgeProtocol.fingerprint(subject), null);
  }

  public String issue(String subject, String badge, boolean revoke, long now, long expiry)
      throws Exception {
    return issueForContact(subject, 0, badge, revoke, now, expiry);
  }

  public String issueForContact(
      String subject, int contactId, String badge, boolean revoke, long now, long expiry)
      throws Exception {
    return issueForContact(null, subject, contactId, badge, revoke, now, expiry);
  }

  public String issueForContact(
      String expectedIssuer,
      String subject,
      int contactId,
      String badge,
      boolean revoke,
      long now,
      long expiry)
      throws Exception {
    synchronized (LOCK) {
      Authority authority = issuer();
      if (authority == null) throw new IllegalStateException("No local issuer");
      if (expectedIssuer != null && !expectedIssuer.equals(authority.id))
        throw new IllegalStateException("Issuer changed since confirmation");
      String token =
          CommunityIssuerKeys.issue(
              authority, viewer, subject, badge, revoke, reserveSequence(), now, expiry);
      rememberIssuedForContact(CommunityBadgeProtocol.verify(token, authority, now), contactId);
      return token;
    }
  }

  public boolean autoDeliveryEnabled() {
    return prefs.getBoolean("delivery.enabled", false);
  }

  public void enableAutoDelivery(boolean enabled) throws Exception {
    synchronized (LOCK) {
      if (enabled && (issuer() == null || issuerFrozen()))
        throw new IllegalStateException("No active local issuer");
      SharedPreferences.Editor editor = prefs.edit().putBoolean("delivery.enabled", enabled);
      if (!enabled) clearPending(editor);
      save(editor);
    }
  }

  public static final class PendingUpdate {
    public final String subject;
    public final int contactId;
    public final String token;

    private PendingUpdate(String subject, int contactId, String token) {
      this.subject = subject;
      this.contactId = contactId;
      this.token = token;
    }
  }

  public List<PendingUpdate> pendingUpdates() {
    synchronized (LOCK) {
      List<PendingUpdate> result = new ArrayList<>();
      List<String> keys = new ArrayList<>(prefs.getAll().keySet());
      Collections.sort(keys);
      for (String key : keys)
        if (key.startsWith("delivery.token.")) {
          String subject = key.substring("delivery.token.".length());
          result.add(
              new PendingUpdate(
                  subject,
                  prefs.getInt("delivery.contact." + subject, 0),
                  prefs.getString(key, "")));
        }
      return result;
    }
  }

  public interface DeliverySender {
    void send(PendingUpdate update) throws Exception;
  }

  public boolean dispatch(PendingUpdate update, long now, DeliverySender sender) throws Exception {
    synchronized (LOCK) {
      // Recheck after waiting for the worker: disable, renewal or handover may have intervened.
      if (!autoDeliveryEnabled()
          || issuerFrozen()
          || !update.token.equals(prefs.getString("delivery.token." + update.subject, null))
          || update.contactId != prefs.getInt("delivery.contact." + update.subject, 0))
        return false;
      Authority configured = issuer();
      if (configured == null) throw new IllegalStateException("No local issuer");
      Statement statement = CommunityBadgeProtocol.verify(update.token, configured, now);
      if (!statement.subject.equals(update.subject))
        throw new IllegalStateException("Destination mismatch");
      sender.send(update); // Native chat queue; does not imply remote delivery or application.
      save(
          prefs
              .edit()
              .remove("delivery.token." + update.subject)
              .remove("delivery.contact." + update.subject));
      return true;
    }
  }

  private void clearPending(SharedPreferences.Editor editor) {
    for (String key : prefs.getAll().keySet())
      if (key.startsWith("delivery.token.") || key.startsWith("delivery.contact."))
        editor.remove(key);
  }

  public boolean isRetired(String id) {
    return prefs.contains("rotation." + id);
  }

  public String lastRotation() {
    return prefs.getString("issuer.rotation", null);
  }

  public boolean issuerFrozen() {
    return prefs.getBoolean("issuer.frozen", false);
  }

  public void enableSync(boolean enabled) throws IOException {
    synchronized (LOCK) {
      save(prefs.edit().putBoolean("sync.enabled", enabled));
    }
  }

  public boolean syncEnabled() {
    return prefs.getBoolean("sync.enabled", false);
  }

  public String prepareMigration(Authority previous, long now) throws Exception {
    synchronized (LOCK) {
      if (!previous.profile.equals(viewer) || issuer() != null)
        throw new IllegalStateException("Use an unconfigured linked issuer device");
      String saved = prefs.getString("migration.request", null);
      if (saved != null) {
        CommunityMigration.Request parsed =
            CommunityMigration.verifyRequest(saved, previous, now, false);
        if (parsed.issuedAt <= now && now < parsed.expiresAt) return saved;
      }
      Authority successor = CommunityIssuerKeys.prepareSuccessor(previous);
      String request = CommunityIssuerKeys.requestMigration(previous, successor, viewer, now);
      save(
          prefs
              .edit()
              .putString("migration.request", request)
              .putString("authority." + previous.id, previous.exportCard()));
      return request;
    }
  }

  public String approveMigration(String request, long now) throws Exception {
    synchronized (LOCK) {
      String existing = prefs.getString("issuer.rotation", null);
      Authority previous = issuer();
      if (previous == null) throw new IllegalStateException("Issuer missing");
      if (existing != null) {
        CommunityMigration.Rotation rotation =
            CommunityMigration.verifyRotation(existing, previous, now);
        if (!rotation.request.equals(request)) throw new IllegalStateException("Already migrated");
        applyRotation(existing, now, true);
        return existing;
      }
      if (issuerFrozen()) throw new IllegalStateException("Issuer frozen");
      String rotation =
          CommunityIssuerKeys.approveMigration(
              previous, viewer, request, prefs.getLong("sequence", 0), now);
      // Persist the terminal handover before releasing any signed authorization.
      SharedPreferences.Editor terminal =
          prefs
              .edit()
              .putBoolean("issuer.frozen", true)
              .putBoolean("delivery.enabled", false)
              .putString("issuer.rotation", rotation);
      clearPending(terminal);
      save(terminal);
      applyRotation(rotation, now, true);
      return rotation;
    }
  }

  public void applyRotation(String token, long now) throws Exception {
    applyRotation(token, now, false);
  }

  private void applyRotation(String token, long now, boolean locallyApproved) throws Exception {
    synchronized (LOCK) {
      String id = CommunityMigration.previousForLookup(token);
      String existing = prefs.getString("rotation." + id, null);
      if (existing != null) {
        if (!existing.equals(token)) throw new IllegalArgumentException("Conflicting rotation");
        return; // Never restore trust after a local opt-out.
      }
      String card = prefs.getString("authority." + id, null);
      Authority local = issuer();
      if (card == null && local != null && local.id.equals(id)) card = local.exportCard();
      if (card == null) throw new IllegalArgumentException("Unknown predecessor");
      Authority previous = CommunityBadgeProtocol.importAuthority(card);
      CommunityMigration.Rotation rotation =
          CommunityMigration.verifyRotation(token, previous, now);
      boolean pending = rotation.request.equals(prefs.getString("migration.request", null));
      boolean trusted = isTrusted(id);
      if (!trusted && !pending && !locallyApproved)
        throw new IllegalArgumentException("Predecessor not accepted");
      if (isRetired(rotation.successor.id)) throw new IllegalArgumentException("Retired successor");
      String successorCard = rotation.successor.exportCard();
      String saved = prefs.getString("authority." + rotation.successor.id, null);
      if (saved != null && !saved.equals(successorCard))
        throw new IllegalArgumentException("Successor metadata conflict");
      SharedPreferences.Editor editor =
          prefs
              .edit()
              .putString("rotation." + id, token)
              .putString("authority." + id, previous.exportCard())
              .putString("authority." + rotation.successor.id, successorCard);
      // Consent follows an accepted issuer's signed handover, but never overrides a prior opt-out.
      if (trusted && !prefs.contains("trusted." + rotation.successor.id))
        editor.putBoolean("trusted." + rotation.successor.id, true);
      if (local != null && local.id.equals(id)) {
        editor.putBoolean("issuer.frozen", true).putBoolean("delivery.enabled", false);
        clearPending(editor);
      }
      if (pending) {
        CommunityIssuerKeys.checkAvailable(rotation.successor, viewer);
        editor.putBoolean("delivery.enabled", false);
        clearPending(editor);
        editor
            .putString("issuer", successorCard)
            .putBoolean("issuer.frozen", false)
            .putLong("sequence", 0)
            .remove("migration.request")
            .remove("issuer.rotation");
        for (String key : prefs.getAll().keySet())
          if (key.startsWith("issued.")) editor.remove(key);
      }
      save(editor);
    }
  }

  public List<CommunityTransport.Item> syncItems() {
    synchronized (LOCK) {
      List<String> keys = new ArrayList<>(prefs.getAll().keySet());
      Collections.sort(keys);
      List<CommunityTransport.Item> result = new ArrayList<>();
      // Handovers must precede successor credentials. Repeat passes on receive handle chain order.
      for (String key : keys)
        if (key.startsWith("rotation."))
          result.add(new CommunityTransport.Item("rotation", prefs.getString(key, "")));
      for (String key : keys)
        if (key.startsWith("state.") || key.startsWith("issued."))
          result.add(new CommunityTransport.Item("badge", prefs.getString(key, "")));
      return result;
    }
  }

  private static String stateKey(Statement statement) {
    return "state." + statement.issuer + "." + statement.subject;
  }

  private static void save(SharedPreferences.Editor editor) throws IOException {
    if (!editor.commit()) throw new IOException("Could not persist community badge state");
  }
}
