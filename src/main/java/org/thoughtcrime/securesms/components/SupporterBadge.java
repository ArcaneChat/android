package org.thoughtcrime.securesms.components;

import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.Log;
import android.widget.TextView;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import com.b44t.messenger.DcContact;
import com.b44t.messenger.DcContext;
import java.util.Locale;
import org.json.JSONException;
import org.json.JSONObject;
import org.thoughtcrime.securesms.R;
import org.thoughtcrime.securesms.connect.DcHelper;

public final class SupporterBadge {
  private SupporterBadge() {}

  public static int drawableForContact(@Nullable DcContact contact) {
    if (contact == null) return 0;
    String badge = contact.getProfileBadge();
    if (TextUtils.isEmpty(badge)) return 0;
    try {
      JSONObject envelope = new JSONObject(badge);
      JSONObject payload = new JSONObject(envelope.optString("payload", "{}"));
      if (payload.optLong("expires_at", 0) <= System.currentTimeMillis() / 1000L) return 0;
      return drawableForTier(payload.optString("tier", "").toLowerCase(Locale.ROOT));
    } catch (JSONException e) {
      Log.w("SupporterBadge", "Invalid badge JSON in contact profile", e);
      return 0;
    }
  }

  public static int visibleDrawable(DcContext context, @Nullable DcContact contact) {
    if (contact != null
        && contact.getId() == DcContact.DC_CONTACT_ID_SELF
        && "0".equals(context.getConfig(DcHelper.CONFIG_ADVERTISE_BADGE))) return 0;
    return drawableForContact(contact);
  }

  public static void setNameBadge(TextView view, @Nullable DcContact contact) {
    int id = visibleDrawable(DcHelper.getContext(view.getContext()), contact);
    Drawable drawable = id == 0 ? null : ContextCompat.getDrawable(view.getContext(), id);
    if (drawable != null) {
      int size = Math.max(1, (int) view.getTextSize());
      drawable.setBounds(0, 0, size, size);
    }
    Drawable[] existing = view.getCompoundDrawables();
    view.setCompoundDrawables(existing[0], existing[1], drawable, existing[3]);
  }

  public static int drawableForTier(@Nullable String tier) {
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
}
