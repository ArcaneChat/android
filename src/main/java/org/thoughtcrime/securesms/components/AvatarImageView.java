package org.thoughtcrime.securesms.components;

import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatImageView;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.b44t.messenger.DcContact;
import com.b44t.messenger.DcContext;
import org.thoughtcrime.securesms.ProfileActivity;
import org.thoughtcrime.securesms.R;
import org.thoughtcrime.securesms.connect.DcHelper;
import org.thoughtcrime.securesms.contacts.avatars.ContactPhoto;
import org.thoughtcrime.securesms.contacts.avatars.GeneratedContactPhoto;
import org.thoughtcrime.securesms.mms.GlideRequests;
import org.thoughtcrime.securesms.recipients.Recipient;
import org.thoughtcrime.securesms.util.ThemeUtil;

public class AvatarImageView extends AppCompatImageView {

  private OnClickListener listener = null;
  private int badgeAccountId = -1;
  private int badgeContactId = -1;
  private int badgeAccountIdOverride = -1;
  private Drawable supporterBadgeDrawable;

  public AvatarImageView(Context context) {
    super(context);
    setScaleType(ScaleType.CENTER_CROP);
  }

  public AvatarImageView(Context context, AttributeSet attrs) {
    super(context, attrs);
    setScaleType(ScaleType.CENTER_CROP);
  }

  @Override
  public void setOnClickListener(OnClickListener listener) {
    this.listener = listener;
    super.setOnClickListener(listener);
  }

  public void setAvatar(
      @NonNull GlideRequests requestManager,
      @Nullable Recipient recipient,
      boolean quickContactEnabled) {
    int accountIdOverride = badgeAccountIdOverride;
    badgeAccountIdOverride = -1;
    clearSupporterBadge();
    if (recipient != null) {
      DcContact dcContact = recipient.getDcContact();
      if (dcContact != null && !recipient.isSelfTalkRecipient()) {
        badgeContactId = dcContact.getId();
        DcContext dcContext = DcHelper.getContext(getContext());
        badgeAccountId = accountIdOverride >= 0 ? accountIdOverride : dcContext.getAccountId();
        SupporterBadgeCache.request(getContext(), badgeAccountId, badgeContactId, this);
      }
      ContactPhoto contactPhoto = recipient.getContactPhoto(getContext());
      requestManager
          .load(contactPhoto)
          .error(recipient.getFallbackAvatarDrawable(getContext()))
          .diskCacheStrategy(DiskCacheStrategy.NONE)
          .circleCrop()
          .into(this);
      if (quickContactEnabled) {
        setAvatarClickHandler(recipient);
      }
    } else {
      setImageDrawable(
          new GeneratedContactPhoto("+")
              .asDrawable(getContext(), ThemeUtil.getDummyContactColor(getContext())));
      if (listener != null) super.setOnClickListener(listener);
    }
  }

  public void clear(@NonNull GlideRequests glideRequests) {
    glideRequests.clear(this);
    clearSupporterBadge();
  }

  void setBadgeTierForContact(int accountId, int contactId, @Nullable String tier) {
    if (badgeAccountId != accountId || badgeContactId != contactId) {
      return;
    }
    int drawableId = 0;
    if ("bronze".equals(tier)) {
      drawableId = R.drawable.badge_bronze;
    } else if ("silver".equals(tier)) {
      drawableId = R.drawable.badge_silver;
    } else if ("gold".equals(tier)) {
      drawableId = R.drawable.badge_gold;
    } else if ("purple".equals(tier)) {
      drawableId = R.drawable.badge_purple;
    } else if ("rainbow".equals(tier)) {
      drawableId = R.drawable.badge_rainbow;
    } else if ("black".equals(tier)) {
      drawableId = R.drawable.badge_black;
    } else if ("green".equals(tier)) {
      drawableId = R.drawable.badge_green;
    } else if ("transgender".equals(tier)) {
      drawableId = R.drawable.badge_transgender;
    }
    supporterBadgeDrawable = drawableId == 0 ? null : getContext().getDrawable(drawableId);
    invalidate();
  }

  public void setBadgeAccountIdOverride(int accountId) {
    badgeAccountIdOverride = accountId;
  }

  public void clearBadgeOverlay() {
    clearSupporterBadge();
  }

  private void clearSupporterBadge() {
    SupporterBadgeCache.unregister(badgeAccountId, badgeContactId, this);
    badgeAccountId = -1;
    badgeContactId = -1;
    supporterBadgeDrawable = null;
    invalidate();
  }

  @Override
  protected void onDraw(Canvas canvas) {
    super.onDraw(canvas);
    if (supporterBadgeDrawable != null && getWidth() > 0 && getHeight() > 0) {
      int avatarSize = Math.min(getWidth(), getHeight());
      int size = Math.round(avatarSize * 0.36f);
      int left = getWidth() - size;
      int top = getHeight() - size;
      supporterBadgeDrawable.setBounds(left, top, getWidth(), getHeight());
      supporterBadgeDrawable.draw(canvas);
    }
  }

  private void setAvatarClickHandler(final Recipient recipient) {
    if (!recipient.isMultiUserRecipient()) {
      super.setOnClickListener(
          v -> {
            if (recipient.getAddress().isDcContact()) {
              Intent intent = new Intent(getContext(), ProfileActivity.class);
              intent.putExtra(
                  ProfileActivity.CONTACT_ID_EXTRA, recipient.getAddress().getDcContactId());
              getContext().startActivity(intent);
            }
          });
    } else {
      super.setOnClickListener(listener);
    }
  }
}
