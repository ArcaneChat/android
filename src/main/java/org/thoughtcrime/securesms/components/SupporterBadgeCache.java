package org.thoughtcrime.securesms.components;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.Log;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import chat.delta.rpc.Rpc;
import chat.delta.rpc.types.Contact;
import com.b44t.messenger.DcContact;
import com.b44t.messenger.DcContext;
import com.b44t.messenger.DcEvent;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONObject;
import org.thoughtcrime.securesms.connect.DcEventCenter;
import org.thoughtcrime.securesms.connect.DcHelper;
import org.thoughtcrime.securesms.util.Util;

/** Loads supporter badge tiers once per contact and updates visible avatar and name views. */
public final class SupporterBadgeCache {
  private static final String TAG = "SupporterBadgeCache";
  private static final long CACHE_MILLIS = 20_000;

  private static final Map<String, Entry> CACHE = new ConcurrentHashMap<>();
  private static final Map<String, List<WeakReference<ImageView>>> WATCHERS =
      new ConcurrentHashMap<>();
  private static final Map<ImageView, String> IMAGE_VIEW_KEYS = new WeakHashMap<>();
  private static final Map<String, Boolean> PENDING = new ConcurrentHashMap<>();
  private static final Map<String, List<WeakReference<TextView>>> NAME_WATCHERS =
      new ConcurrentHashMap<>();
  private static final Map<TextView, String> NAME_VIEW_KEYS = new WeakHashMap<>();
  private static final AtomicBoolean OBSERVER_REGISTERED = new AtomicBoolean();
  private static volatile Context applicationContext;
  private static final DcEventCenter.DcEventDelegate CONTACTS_CHANGED_OBSERVER =
      new DcEventCenter.DcEventDelegate() {
        @Override
        public void handleEvent(DcEvent event) {
          refreshVisibleBadges();
        }

        @Override
        public boolean runOnMain() {
          return false;
        }
      };

  private SupporterBadgeCache() {}

  public static void request(Context context, int accountId, int contactId, ImageView view) {
    ensureObserver(context);
    String key = key(accountId, contactId);
    register(key, view);
    applyImageBadge(view, accountId, contactId, null);

    if (!isSelfBadgeVisible(context, accountId, contactId)) {
      CACHE.put(key, new Entry(null, System.currentTimeMillis()));
      notifyWatchers(key, accountId, contactId, null);
      return;
    }
    Entry entry = CACHE.get(key);
    if (entry != null && System.currentTimeMillis() - entry.loadedAt < CACHE_MILLIS) {
      applyImageBadge(view, accountId, contactId, entry.tier);
      return;
    }
    CACHE.remove(key);
    load(context.getApplicationContext(), accountId, contactId, key);
  }

  public static void requestNameBadge(
      Context context, int accountId, int contactId, TextView nameView, boolean verifiedAccount) {
    forgetNameBadge(nameView);
    if (verifiedAccount || contactId < 0) {
      return;
    }
    ensureObserver(context);
    String key = key(accountId, contactId);
    synchronized (NAME_VIEW_KEYS) {
      NAME_VIEW_KEYS.put(nameView, key);
    }
    List<WeakReference<TextView>> views = NAME_WATCHERS.get(key);
    if (views == null) {
      List<WeakReference<TextView>> newViews = new ArrayList<>();
      List<WeakReference<TextView>> existing = NAME_WATCHERS.putIfAbsent(key, newViews);
      views = existing == null ? newViews : existing;
    }
    synchronized (views) {
      views.add(new WeakReference<>(nameView));
    }

    if (!isSelfBadgeVisible(context, accountId, contactId)) {
      CACHE.put(key, new Entry(null, System.currentTimeMillis()));
      applyNameBadge(nameView, null);
      return;
    }
    Entry entry = CACHE.get(key);
    if (entry != null && System.currentTimeMillis() - entry.loadedAt < CACHE_MILLIS) {
      applyNameBadge(nameView, entry.tier);
      return;
    }
    applyNameBadge(nameView, null);
    CACHE.remove(key);
    load(context.getApplicationContext(), accountId, contactId, key);
  }

  public static void forgetNameBadge(TextView nameView) {
    String key;
    synchronized (NAME_VIEW_KEYS) {
      key = NAME_VIEW_KEYS.remove(nameView);
    }
    if (key == null) {
      return;
    }
    List<WeakReference<TextView>> views = NAME_WATCHERS.get(key);
    if (views == null) {
      return;
    }
    synchronized (views) {
      for (int i = views.size() - 1; i >= 0; i--) {
        TextView watched = views.get(i).get();
        if (watched == null || watched == nameView) {
          views.remove(i);
        }
      }
      if (views.isEmpty()) {
        NAME_WATCHERS.remove(key, views);
      }
    }
  }

  public static void invalidate(Context context, int accountId, int contactId) {
    ensureObserver(context);
    String key = key(accountId, contactId);
    CACHE.remove(key);
    if (!isSelfBadgeVisible(context, accountId, contactId)) {
      CACHE.put(key, new Entry(null, System.currentTimeMillis()));
      notifyWatchers(key, accountId, contactId, null);
      return;
    }
    load(context.getApplicationContext(), accountId, contactId, key);
  }

  static void unregister(int accountId, int contactId, ImageView view) {
    String key = null;
    synchronized (IMAGE_VIEW_KEYS) {
      String mappedKey = IMAGE_VIEW_KEYS.get(view);
      if (mappedKey != null) {
        key = IMAGE_VIEW_KEYS.remove(view);
      }
    }
    if (key == null && accountId >= 0 && contactId >= 0) {
      key = key(accountId, contactId);
    }
    if (key != null) {
      removeWatcher(key, view);
    }
  }

  private static void removeWatcher(String key, ImageView view) {
    List<WeakReference<ImageView>> views = WATCHERS.get(key);
    if (views == null) {
      return;
    }
    synchronized (views) {
      for (int i = views.size() - 1; i >= 0; i--) {
        ImageView watched = views.get(i).get();
        if (watched == null || watched == view) {
          views.remove(i);
        }
      }
      if (views.isEmpty()) {
        WATCHERS.remove(key, views);
      }
    }
  }

  private static void ensureObserver(Context context) {
    if (OBSERVER_REGISTERED.compareAndSet(false, true)) {
      applicationContext = context.getApplicationContext();
      DcHelper.getEventCenter(context)
          .addMultiAccountObserver(DcContext.DC_EVENT_CONTACTS_CHANGED, CONTACTS_CHANGED_OBSERVER);
    }
  }

  private static void refreshVisibleBadges() {
    Context context = applicationContext;
    if (context == null) {
      return;
    }
    CACHE.clear();
    Set<String> keys = new java.util.HashSet<>(WATCHERS.keySet());
    keys.addAll(NAME_WATCHERS.keySet());
    for (String key : keys) {
      String[] ids = key.split(":", 2);
      if (ids.length == 2) {
        try {
          int accountId = Integer.parseInt(ids[0]);
          int contactId = Integer.parseInt(ids[1]);
          load(context, accountId, contactId, key);
        } catch (NumberFormatException e) {
          Log.w(TAG, "Invalid badge cache key", e);
        }
      }
    }
  }

  private static boolean isSelfBadgeVisible(Context context, int accountId, int contactId) {
    if (contactId != DcContact.DC_CONTACT_ID_SELF) {
      return true;
    }
    try {
      String value = DcHelper.getRpc(context).getConfig(accountId, DcHelper.CONFIG_ADVERTISE_BADGE);
      return value == null || !"0".equals(value);
    } catch (Exception e) {
      Log.w(TAG, "Could not read supporter badge advertisement config", e);
      return false;
    }
  }

  private static void load(Context context, int accountId, int contactId, String key) {
    if (!isSelfBadgeVisible(context, accountId, contactId)) {
      CACHE.put(key, new Entry(null, System.currentTimeMillis()));
      Util.runOnMain(() -> notifyWatchers(key, accountId, contactId, null));
      return;
    }
    if (PENDING.putIfAbsent(key, Boolean.TRUE) != null) {
      return;
    }
    Util.runOnAnyBackgroundThread(
        () -> {
          String tier = null;
          try {
            Rpc rpc = DcHelper.getRpc(context);
            Contact contact = rpc.getContact(accountId, contactId);
            tier = extractUnexpiredTier(contact.badge);
          } catch (Exception e) {
            Log.w(TAG, "Could not load contact badge", e);
          }
          CACHE.put(key, new Entry(tier, System.currentTimeMillis()));
          PENDING.remove(key);
          final String result = tier;
          Util.runOnMain(() -> notifyWatchers(key, accountId, contactId, result));
        });
  }

  @Nullable
  private static String extractUnexpiredTier(@Nullable String envelopeJson) {
    if (TextUtils.isEmpty(envelopeJson)) {
      return null;
    }
    try {
      JSONObject envelope = new JSONObject(envelopeJson);
      JSONObject payload = new JSONObject(envelope.optString("payload", "{}"));
      long expiresAt = payload.optLong("expires_at", 0);
      if (expiresAt <= System.currentTimeMillis() / 1000L) {
        return null;
      }
      String tier = payload.optString("tier", "").toLowerCase(java.util.Locale.ROOT);
      if (isSupportedTier(tier)) {
        return tier;
      }
    } catch (Exception e) {
      Log.w(TAG, "Invalid badge envelope in contact profile", e);
    }
    return null;
  }

  private static void register(String key, ImageView view) {
    String previousKey;
    synchronized (IMAGE_VIEW_KEYS) {
      previousKey = IMAGE_VIEW_KEYS.put(view, key);
    }
    if (previousKey != null && !previousKey.equals(key)) {
      removeWatcher(previousKey, view);
    }
    List<WeakReference<ImageView>> views = WATCHERS.get(key);
    if (views == null) {
      List<WeakReference<ImageView>> newViews = new ArrayList<>();
      List<WeakReference<ImageView>> existing = WATCHERS.putIfAbsent(key, newViews);
      views = existing == null ? newViews : existing;
    }
    synchronized (views) {
      boolean alreadyRegistered = false;
      for (int i = views.size() - 1; i >= 0; i--) {
        ImageView watched = views.get(i).get();
        if (watched == null) {
          views.remove(i);
        } else if (watched == view) {
          alreadyRegistered = true;
        }
      }
      if (!alreadyRegistered) {
        views.add(new WeakReference<>(view));
      }
    }
  }

  private static void notifyWatchers(
      String key, int accountId, int contactId, @Nullable String tier) {
    List<WeakReference<ImageView>> views = WATCHERS.get(key);
    if (views != null) {
      synchronized (views) {
        for (int i = views.size() - 1; i >= 0; i--) {
          ImageView view = views.get(i).get();
          String currentKey;
          synchronized (IMAGE_VIEW_KEYS) {
            currentKey = view == null ? null : IMAGE_VIEW_KEYS.get(view);
          }
          if (view == null || !key.equals(currentKey)) {
            views.remove(i);
          } else {
            applyImageBadge(view, accountId, contactId, tier);
          }
        }
        if (views.isEmpty()) {
          WATCHERS.remove(key, views);
        }
      }
    }
    notifyNameWatchers(key, tier);
  }

  private static void notifyNameWatchers(String key, @Nullable String tier) {
    List<WeakReference<TextView>> views = NAME_WATCHERS.get(key);
    if (views == null) {
      return;
    }
    synchronized (views) {
      for (int i = views.size() - 1; i >= 0; i--) {
        TextView view = views.get(i).get();
        if (view == null) {
          views.remove(i);
        } else {
          String currentKey;
          synchronized (NAME_VIEW_KEYS) {
            currentKey = NAME_VIEW_KEYS.get(view);
          }
          if (key.equals(currentKey)) {
            applyNameBadge(view, tier);
          } else {
            views.remove(i);
          }
        }
      }
      if (views.isEmpty()) {
        NAME_WATCHERS.remove(key, views);
      }
    }
  }

  private static void applyImageBadge(
      ImageView view, int accountId, int contactId, @Nullable String tier) {
    if (view instanceof AvatarImageView) {
      ((AvatarImageView) view).setBadgeTierForContact(accountId, contactId, tier);
      return;
    }
    int drawableId = drawableForTier(tier);
    if (drawableId == 0) {
      view.setImageDrawable(null);
      view.setVisibility(android.view.View.GONE);
    } else {
      view.setImageResource(drawableId);
      view.setVisibility(android.view.View.VISIBLE);
    }
  }

  private static void applyNameBadge(TextView view, @Nullable String tier) {
    int drawableId = drawableForTier(tier);
    Drawable badge =
        drawableId == 0 ? null : ContextCompat.getDrawable(view.getContext(), drawableId);
    if (badge != null) {
      int iconSize = (int) view.getTextSize();
      badge.setBounds(0, 0, iconSize, iconSize);
    }
    Drawable[] existing = view.getCompoundDrawables();
    view.setCompoundDrawables(existing[0], existing[1], badge, existing[3]);
  }

  private static boolean isSupportedTier(@Nullable String tier) {
    return "bronze".equals(tier)
        || "silver".equals(tier)
        || "gold".equals(tier)
        || "purple".equals(tier)
        || "rainbow".equals(tier)
        || "black".equals(tier)
        || "green".equals(tier)
        || "transgender".equals(tier);
  }

  private static int drawableForTier(@Nullable String tier) {
    if ("bronze".equals(tier)) return org.thoughtcrime.securesms.R.drawable.badge_bronze;
    if ("silver".equals(tier)) return org.thoughtcrime.securesms.R.drawable.badge_silver;
    if ("gold".equals(tier)) return org.thoughtcrime.securesms.R.drawable.badge_gold;
    if ("purple".equals(tier)) return org.thoughtcrime.securesms.R.drawable.badge_purple;
    if ("rainbow".equals(tier)) return org.thoughtcrime.securesms.R.drawable.badge_rainbow;
    if ("black".equals(tier)) return org.thoughtcrime.securesms.R.drawable.badge_black;
    if ("green".equals(tier)) return org.thoughtcrime.securesms.R.drawable.badge_green;
    if ("transgender".equals(tier)) return org.thoughtcrime.securesms.R.drawable.badge_transgender;
    return 0;
  }

  private static String key(int accountId, int contactId) {
    return accountId + ":" + contactId;
  }

  private static final class Entry {
    final @Nullable String tier;
    final long loadedAt;

    Entry(@Nullable String tier, long loadedAt) {
      this.tier = tier;
      this.loadedAt = loadedAt;
    }
  }
}
