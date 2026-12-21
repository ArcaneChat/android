package org.thoughtcrime.securesms.components;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.util.AttributeSet;
import android.view.View;
import android.widget.ImageView;
import androidx.annotation.ColorInt;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.constraintlayout.widget.ConstraintLayout;
import com.amulyakhare.textdrawable.TextDrawable;
import com.b44t.messenger.DcContext;
import org.thoughtcrime.securesms.R;
import org.thoughtcrime.securesms.components.SupporterBadgeUtil.Badge;
import org.thoughtcrime.securesms.connect.DcHelper;
import org.thoughtcrime.securesms.mms.GlideRequests;
import org.thoughtcrime.securesms.recipients.Recipient;
import org.thoughtcrime.securesms.util.ViewUtil;

public class AvatarView extends ConstraintLayout {

  private AvatarImageView avatarImage;
  private ImageView badgeImage;
  private @Nullable Badge badge;

  public AvatarView(Context context) {
    super(context);
    init();
  }

  public AvatarView(Context context, @Nullable AttributeSet attrs) {
    super(context, attrs);
    init();
  }

  public AvatarView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
    super(context, attrs, defStyleAttr);
    init();
  }

  private void init() {
    inflate(getContext(), R.layout.avatar_view, this);

    avatarImage = findViewById(R.id.avatar_image);
    badgeImage = findViewById(R.id.badge_image);
  }

  public void setAvatar(
      @NonNull GlideRequests requestManager,
      @Nullable Recipient recipient,
      boolean quickContactEnabled) {
    setAvatar(requestManager, recipient, quickContactEnabled, true);
  }

  public void setAvatar(
      @NonNull GlideRequests requestManager,
      @Nullable Recipient recipient,
      boolean quickContactEnabled,
      boolean supporterBadgeEnabled) {
    avatarImage.setAvatar(requestManager, recipient, quickContactEnabled);
    if (supporterBadgeEnabled) {
      setBadge(
          recipient == null || recipient.isSelfTalkRecipient()
              ? null
              : SupporterBadgeUtil.visibleBadge(
                  DcHelper.getContext(getContext()), recipient.getDcContact()));
    }
  }

  public void setImageDrawable(@Nullable Drawable drawable) {
    setBadge(null);
    avatarImage.setImageDrawable(drawable);
  }

  public ImageView getImageView() {
    return avatarImage;
  }

  public void setAvatarClickListener(OnClickListener listener) {
    avatarImage.setOnClickListener(listener);
  }

  public void setBadge(@Nullable Badge badge) {
    this.badge = badge;
    badgeImage.setImageResource(badge == null ? 0 : badge.getDrawable());
    badgeImage.setVisibility(badge == null ? View.GONE : View.VISIBLE);
  }

  public void setBadgeClickListener(@Nullable OnClickListener listener) {
    badgeImage.setOnClickListener(
        view -> {
          if (badge != null && listener != null) {
            listener.onClick(view);
          }
        });
  }

  /*
  public void setSeenRecently(boolean enabled) {
    if (enabled) {
      badgeImage.setImageDrawable(
          AppCompatResources.getDrawable(getContext(), R.drawable.ic_circle_status_online));
    }
    badgeImage.setVisibility(enabled ? View.VISIBLE : View.GONE);
  }
  */

  public void setConnectivity(int connectivity) {
    final int id;
    String text = "";
    if (connectivity >= DcContext.DC_CONNECTIVITY_CONNECTED) {
      id = R.color.status_dot_online;
    } else if (connectivity >= DcContext.DC_CONNECTIVITY_WORKING) {
      text = "⇅";
      id = R.color.status_dot_online;
    } else if (connectivity >= DcContext.DC_CONNECTIVITY_CONNECTING) {
      id = R.color.status_dot_connecting;
    } else {
      id = R.color.status_dot_offline;
    }
    int size = ViewUtil.dpToPx(getContext(), 24);
    badgeImage.setImageDrawable(
        TextDrawable.builder()
            .beginConfig()
            .width(size)
            .height(size)
            .textColor(Color.WHITE)
            .fontSize(ViewUtil.dpToPx(getContext(), 23))
            .bold()
            .endConfig()
            .buildRound(text, getResources().getColor(id)));
    badgeImage.setVisibility(View.VISIBLE);
  }

  public void setBadge(@DrawableRes int iconRes, @ColorInt int color) {
    int size = ViewUtil.dpToPx(getContext(), 24);
    Drawable dot = TextDrawable.builder().buildRound(" ", color);
    Drawable icon = AppCompatResources.getDrawable(getContext(), iconRes).mutate();
    LayerDrawable badge = new LayerDrawable(new Drawable[] {dot, icon});
    int inset = size / 4;
    badge.setLayerInset(1, inset, inset, inset, inset);
    badgeImage.setImageDrawable(badge);
    badgeImage.setVisibility(View.VISIBLE);
  }

  public void hideBadge() {
    badgeImage.setVisibility(View.GONE);
  }

  public void clear(@NonNull GlideRequests glideRequests) {
    avatarImage.clear(glideRequests);
    setBadge(null);
  }
}
