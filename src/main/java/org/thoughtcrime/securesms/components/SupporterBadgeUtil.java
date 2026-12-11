package org.thoughtcrime.securesms.components;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.DrawableRes;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import chat.delta.rpc.Rpc;
import chat.delta.rpc.RpcException;
import com.b44t.messenger.DcContact;
import com.b44t.messenger.DcContext;
import java.util.Locale;
import org.json.JSONException;
import org.json.JSONObject;
import org.thoughtcrime.securesms.R;
import org.thoughtcrime.securesms.connect.DcHelper;

public final class SupporterBadgeUtil {
  private static final String TAG = "SupporterBadgeUtil";

  public enum Badge {
    BRONZE(R.drawable.badge_bronze),
    SILVER(R.drawable.badge_silver),
    GOLD(R.drawable.badge_gold),
    PURPLE(R.drawable.badge_purple),
    RAINBOW(R.drawable.badge_rainbow),
    BLACK(R.drawable.badge_black),
    GREEN(R.drawable.badge_green),
    TRANSGENDER(R.drawable.badge_transgender);

    @DrawableRes private final int drawable;

    Badge(@DrawableRes int drawable) {
      this.drawable = drawable;
    }

    @DrawableRes
    public int getDrawable() {
      return drawable;
    }

    @Nullable
    public static Badge fromTier(@Nullable String tier) {
      if (tier == null) return null;
      for (Badge badge : values()) {
        if (badge.name().equalsIgnoreCase(tier)) return badge;
      }
      return null;
    }
  }

  private SupporterBadgeUtil() {}

  @Nullable
  public static Badge badgeForContact(@Nullable DcContact contact) {
    if (contact == null) return null;
    String badge = contact.getProfileBadge();
    if (TextUtils.isEmpty(badge)) return null;
    try {
      JSONObject envelope = new JSONObject(badge);
      JSONObject payload = new JSONObject(envelope.optString("payload", "{}"));
      if (payload.optLong("expires_at", 0) <= System.currentTimeMillis() / 1000L) return null;
      return Badge.fromTier(payload.optString("tier", ""));
    } catch (JSONException e) {
      Log.w(TAG, "Invalid badge JSON in contact profile", e);
      return null;
    }
  }

  @Nullable
  public static Badge visibleBadge(DcContext context, @Nullable DcContact contact) {
    if (contact != null
        && contact.getId() == DcContact.DC_CONTACT_ID_SELF
        && "0".equals(context.getConfig(DcHelper.CONFIG_ADVERTISE_BADGE))) return null;
    return badgeForContact(contact);
  }

  public static void setNameBadge(TextView view, @Nullable DcContact contact) {
    setNameBadge(view, DcHelper.getContext(view.getContext()), contact);
  }

  public static void setNameBadge(TextView view, DcContext dcContext, @Nullable DcContact contact) {
    Badge badge = visibleBadge(dcContext, contact);
    Drawable drawable =
        badge == null ? null : ContextCompat.getDrawable(view.getContext(), badge.getDrawable());
    if (drawable != null) {
      int size = Math.max(1, (int) view.getTextSize());
      int width = Math.max(1, size * drawable.getIntrinsicWidth() / drawable.getIntrinsicHeight());
      drawable.setBounds(0, 0, width, size);
    }
    Drawable[] existing = view.getCompoundDrawables();
    view.setCompoundDrawables(existing[0], existing[1], drawable, existing[3]);
  }

  private static boolean isOfficialIssuerAccount(Rpc rpc) {
    try {
      int accountId = rpc.getSelectedAccountId();
      String fingerprint = rpc.getContactFingerprint(accountId, DcContact.DC_CONTACT_ID_SELF);
      return "0A45953086F0C166D3BAF1D4BB2025496E4C2704".equalsIgnoreCase(fingerprint);
    } catch (RpcException e) {
      Log.w(TAG, "Could not identify the active profile fingerprint", e);
      return false;
    }
  }

  public static boolean canGiveBadge(Rpc rpc, int contactId) {
    if (!isOfficialIssuerAccount(rpc)) {
      return false;
    }
    try {
      int accountId = rpc.getSelectedAccountId();
      return !TextUtils.isEmpty(rpc.getContactFingerprint(accountId, contactId));
    } catch (RpcException e) {
      Log.w(TAG, "Could not identify the profile fingerprint", e);
      return false;
    }
  }

  private static View createBadgeTierRow(Context context, String tier, boolean dropdown) {
    LinearLayout row = new LinearLayout(context);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    if (dropdown) {
      int horizontalPadding = Math.round(12 * context.getResources().getDisplayMetrics().density);
      row.setPadding(horizontalPadding, 0, horizontalPadding, 0);
    }

    int iconSize =
        Math.round((dropdown ? 32 : 28) * context.getResources().getDisplayMetrics().density);
    ImageView icon = new ImageView(context);
    Badge badge = Badge.fromTier(tier);
    icon.setImageResource(badge == null ? 0 : badge.getDrawable());
    icon.setContentDescription(tier);
    row.addView(icon, new LinearLayout.LayoutParams(iconSize, iconSize));

    TextView label = new TextView(context);
    label.setText(tier);
    int labelMargin = Math.round(8 * context.getResources().getDisplayMetrics().density);
    LinearLayout.LayoutParams labelParams =
        new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    labelParams.leftMargin = labelMargin;
    row.addView(label, labelParams);
    return row;
  }

  public static void onGiveBadge(Context context, int contactId) {
    String initialTier = "bronze";
    int initialDurationDays = 365;
    try {
      Rpc lookupRpc = DcHelper.getRpc(context);
      int accountId = lookupRpc.getSelectedAccountId();
      String currentBadge = lookupRpc.getContact(accountId, contactId).badge;
      if (!TextUtils.isEmpty(currentBadge)) {
        JSONObject envelope = new JSONObject(currentBadge);
        JSONObject payload = new JSONObject(envelope.optString("payload", "{}"));
        String tier = payload.optString("tier", "").toLowerCase(Locale.ROOT);
        long expiresAt = payload.optLong("expires_at", 0);
        long now = System.currentTimeMillis() / 1000L;
        if (Badge.fromTier(tier) != null && expiresAt > now) {
          initialTier = tier;
          long remainingDays = (expiresAt - now + 86399L) / 86400L;
          initialDurationDays = (int) Math.min(36500L, Math.max(1L, remainingDays));
        }
      }
    } catch (Exception e) {
      Log.w(TAG, "Could not prefill the current badge grant", e);
    }

    final Spinner tierSelector = new Spinner(context);
    String[] tierNames = context.getResources().getStringArray(R.array.badge_tiers);
    ArrayAdapter<String> tierAdapter =
        new ArrayAdapter<String>(context, 0, tierNames) {
          @Override
          public View getView(int position, View convertView, ViewGroup parent) {
            return createBadgeTierRow(context, getItem(position), false);
          }

          @Override
          public View getDropDownView(int position, View convertView, ViewGroup parent) {
            return createBadgeTierRow(context, getItem(position), true);
          }
        };
    tierSelector.setAdapter(tierAdapter);
    tierSelector.setSelection(Math.max(0, tierAdapter.getPosition(initialTier)));
    tierSelector.setPrompt(context.getString(R.string.badge_tier_hint));

    final EditText durationInput = new EditText(context);
    durationInput.setSingleLine(true);
    durationInput.setInputType(InputType.TYPE_CLASS_NUMBER);
    durationInput.setHint(R.string.badge_duration_hint);
    durationInput.setText(String.valueOf(initialDurationDays));

    LinearLayout form = new LinearLayout(context);
    form.setOrientation(LinearLayout.VERTICAL);
    float density = context.getResources().getDisplayMetrics().density;
    int pad = Math.round(24 * density);
    form.setPadding(pad, Math.round(16 * density), pad, 0);
    LinearLayout tierRow = new LinearLayout(context);
    tierRow.setOrientation(LinearLayout.HORIZONTAL);
    tierRow.setGravity(Gravity.CENTER_VERTICAL);
    TextView tierLabel = new TextView(context);
    tierLabel.setText(R.string.badge_tier_hint);
    tierRow.addView(
        tierLabel,
        new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    LinearLayout.LayoutParams spinnerParams =
        new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    spinnerParams.leftMargin = Math.round(12 * density);
    tierRow.addView(tierSelector, spinnerParams);
    form.addView(tierRow);
    LinearLayout.LayoutParams durationParams =
        new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    durationParams.topMargin = Math.round(8 * density);
    form.addView(durationInput, durationParams);

    new AlertDialog.Builder(context)
        .setTitle(R.string.badge_give_title)
        .setView(form)
        .setNegativeButton(android.R.string.cancel, null)
        .setPositiveButton(
            android.R.string.ok,
            (dialog, which) -> {
              String tier = tierSelector.getSelectedItem().toString();
              try {
                int durationDays = Integer.parseInt(durationInput.getText().toString().trim());
                if (tier.isEmpty() || durationDays < 1 || durationDays > 36500) {
                  Toast.makeText(context, R.string.badge_give_error, Toast.LENGTH_LONG).show();
                  return;
                }
                Rpc badgeRpc = DcHelper.getRpc(context);
                int accountId = badgeRpc.getSelectedAccountId();
                String recipientFingerprint = badgeRpc.getContactFingerprint(accountId, contactId);
                if (TextUtils.isEmpty(recipientFingerprint)) {
                  Toast.makeText(context, R.string.badge_give_error, Toast.LENGTH_LONG).show();
                  return;
                }
                long expiresAt = System.currentTimeMillis() / 1000L + durationDays * 86400L;
                JSONObject payload = new JSONObject();
                payload.put("id", recipientFingerprint);
                payload.put("tier", tier);
                payload.put("expires_at", expiresAt);
                badgeRpc.sendBadge(accountId, contactId, payload.toString());
                Toast.makeText(context, R.string.badge_give_sent, Toast.LENGTH_LONG).show();
              } catch (Exception e) {
                Log.e(TAG, "Could not issue supporter badge", e);
                Toast.makeText(context, R.string.badge_give_error, Toast.LENGTH_LONG).show();
              }
            })
        .show();
  }
}
