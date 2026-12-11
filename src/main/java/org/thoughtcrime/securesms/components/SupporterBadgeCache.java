package org.thoughtcrime.securesms.components;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import chat.delta.rpc.Rpc;
import chat.delta.rpc.types.Contact;
import com.b44t.messenger.DcContact;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.json.JSONObject;
import org.thoughtcrime.securesms.R;
import org.thoughtcrime.securesms.connect.DcHelper;
import org.thoughtcrime.securesms.util.Util;

/** Loads badge objects from contact JSON and keeps only those parsed objects in memory. */
public final class SupporterBadgeCache {
  private static final String TAG = "SupporterBadgeCache";
  private static final Map<String, Badge> CACHE = new ConcurrentHashMap<>();

  private SupporterBadgeCache() {}

  public static void request(Context context, int accountId, int contactId, ImageView view) {
    final Object binding = new Object();
    view.setTag(R.id.supporter_badge_binding, binding);
    applyImageBadge(view, accountId, contactId, null);

    load(context, accountId, contactId, badge -> {
      if (view.getTag(R.id.supporter_badge_binding) != binding) return;
      applyImageBadge(view, accountId, contactId, badge);
      scheduleImageExpiry(view, accountId, contactId, binding, badge);
    });
  }

  public static void requestNameBadge(
      Context context, int accountId, int contactId, TextView nameView, boolean verifiedAccount) {
    forgetNameBadge(nameView);
    if (verifiedAccount || contactId < 0) return;

    final Object binding = new Object();
    nameView.setTag(R.id.supporter_badge_binding, binding);
    applyNameBadge(nameView, null);

    load(context, accountId, contactId, badge -> {
      if (nameView.getTag(R.id.supporter_badge_binding) != binding) return;
      applyNameBadge(nameView, badge);
      scheduleNameExpiry(nameView, binding, badge);
    });
  }

  /** Invalidates a contact's parsed badge after its profile JSON or visibility changes. */
  public static void invalidate(Context context, int accountId, int contactId) {
    CACHE.remove(key(accountId, contactId));
  }

  /** Clears the view binding so a late response cannot update a recycled avatar. */
  static void unregister(int accountId, int contactId, ImageView view) {
    view.setTag(R.id.supporter_badge_binding, null);
  }

  /** Clears the view binding so a late response cannot update a recycled name row. */
  public static void forgetNameBadge(TextView nameView) {
    nameView.setTag(R.id.supporter_badge_binding, null);
  }

  private static void load(Context context, int accountId, int contactId, BadgeCallback callback) {
    final String key = key(accountId, contactId);
    final Badge cached = CACHE.get(key);
    final boolean isSelf = contactId == DcContact.DC_CONTACT_ID_SELF;
    if (!isSelf && cached != null && !cached.isExpired()) {
      callback.onLoaded(cached);
      return;
    }
    if (cached != null && cached.isExpired()) CACHE.remove(key, cached);

    Context appContext = context.getApplicationContext();
    Util.runOnAnyBackgroundThread(
        () -> {
          Badge badge = null;
          try {
            Rpc rpc = DcHelper.getRpc(appContext);
            if (!isSelf || isAdvertisingEnabled(rpc, accountId)) {
              Contact contact = rpc.getContact(accountId, contactId);
              badge = Badge.fromJson(contact.badge);
            }
          } catch (Exception e) {
            Log.w(TAG, "Could not load contact badge", e);
          }

          if (badge != null && !badge.isExpired()) CACHE.put(key, badge);
          else CACHE.remove(key);
          Badge result = badge != null && !badge.isExpired() ? badge : null;
          Util.runOnMain(() -> callback.onLoaded(result));
        });
  }

  private static boolean isAdvertisingEnabled(Rpc rpc, int accountId) throws Exception {
    String value = rpc.getConfig(accountId, DcHelper.CONFIG_ADVERTISE_BADGE);
    return value == null || !"0".equals(value);
  }

  private static void applyImageBadge(
      ImageView view, int accountId, int contactId, @Nullable Badge badge) {
    if (view instanceof AvatarImageView) {
      ((AvatarImageView) view)
          .setBadgeTierForContact(accountId, contactId, badge == null ? null : badge.tier);
      return;
    }
    int drawableId = drawableForTier(badge == null ? null : badge.tier);
    if (drawableId == 0) {
      view.setImageDrawable(null);
      view.setVisibility(View.GONE);
    } else {
      view.setImageResource(drawableId);
      view.setVisibility(View.VISIBLE);
    }
  }

  private static void applyNameBadge(TextView view, @Nullable Badge badge) {
    int drawableId = drawableForTier(badge == null ? null : badge.tier);
    Drawable drawable =
        drawableId == 0 ? null : ContextCompat.getDrawable(view.getContext(), drawableId);
    if (drawable != null) {
      int size = Math.max(1, (int) view.getTextSize());
      drawable.setBounds(0, 0, size, size);
    }
    Drawable[] existing = view.getCompoundDrawables();
    view.setCompoundDrawables(existing[0], existing[1], drawable, existing[3]);
  }

  private static void scheduleImageExpiry(
      ImageView view, int accountId, int contactId, Object binding, @Nullable Badge badge) {
    if (badge == null) return;
    long delay = badge.expiresAtMillis() - System.currentTimeMillis();
    if (delay <= 0) {
      applyImageBadge(view, accountId, contactId, null);
      CACHE.remove(key(accountId, contactId), badge);
      return;
    }
    view.postDelayed(
        () -> {
          if (view.getTag(R.id.supporter_badge_binding) == binding) {
            applyImageBadge(view, accountId, contactId, null);
            CACHE.remove(key(accountId, contactId), badge);
          }
        },
        delay);
  }

  private static void scheduleNameExpiry(TextView view, Object binding, @Nullable Badge badge) {
    if (badge == null) return;
    long delay = badge.expiresAtMillis() - System.currentTimeMillis();
    if (delay <= 0) {
      applyNameBadge(view, null);
      return;
    }
    view.postDelayed(
        () -> {
          if (view.getTag(R.id.supporter_badge_binding) == binding) applyNameBadge(view, null);
        },
        delay);
  }

  private static int drawableForTier(@Nullable String tier) {
    if ("bronze".equals(tier)) return R.drawable.badge_bronze;
    if ("silver".equals(tier)) return R.drawable.badge_silver;
    if ("gold".equals(tier)) return R.drawable.badge_gold;
    if ("purple".equals(tier)) return R.drawable.badge_purple;
    if ("rainbow".equals(tier)) return R.drawable.badge_rainbow;
    if ("black".equals(tier)) return R.drawable.badge_black;
    if ("green".equals(tier)) return R.drawable.badge_green;
    if ("transgender".equals(tier)) return R.drawable.badge_transgender;
    return 0;
  }

  private static String key(int accountId, int contactId) {
    return accountId + ":" + contactId;
  }

  private interface BadgeCallback {
    void onLoaded(@Nullable Badge badge);
  }

  /** Immutable fields parsed from the JSON payload stored in a contact profile. */
  private static final class Badge {
    final String tier;
    final long expiresAt;

    Badge(String tier, long expiresAt) {
      this.tier = tier;
      this.expiresAt = expiresAt;
    }

    boolean isExpired() {
      return expiresAt <= System.currentTimeMillis() / 1000L;
    }

    long expiresAtMillis() {
      return expiresAt * 1000L;
    }

    @Nullable
    static Badge fromJson(@Nullable String envelopeJson) {
      if (TextUtils.isEmpty(envelopeJson)) return null;
      try {
        JSONObject envelope = new JSONObject(envelopeJson);
        JSONObject payload = new JSONObject(envelope.optString("payload", "{}"));
        String tier = payload.optString("tier", "").toLowerCase(java.util.Locale.ROOT);
        long expiresAt = payload.optLong("expires_at", 0);
        if (drawableForTier(tier) == 0 || expiresAt <= System.currentTimeMillis() / 1000L) {
          return null;
        }
        return new Badge(tier, expiresAt);
      } catch (Exception e) {
        Log.w(TAG, "Invalid badge JSON in contact profile", e);
        return null;
      }
    }
  }
}
