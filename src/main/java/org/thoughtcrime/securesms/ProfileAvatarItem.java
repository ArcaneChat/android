package org.thoughtcrime.securesms;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import com.b44t.messenger.DcChat;
import com.b44t.messenger.DcContact;
import org.thoughtcrime.securesms.components.AvatarView;
import org.thoughtcrime.securesms.components.SupporterBadgeCache;
import org.thoughtcrime.securesms.connect.DcHelper;
import org.thoughtcrime.securesms.mms.GlideRequests;
import org.thoughtcrime.securesms.recipients.Recipient;
import org.thoughtcrime.securesms.recipients.RecipientModifiedListener;
import org.thoughtcrime.securesms.util.DateUtils;
import org.thoughtcrime.securesms.util.Util;
import org.thoughtcrime.securesms.util.ViewUtil;

public class ProfileAvatarItem extends LinearLayout implements RecipientModifiedListener {

  private AvatarView avatarView;
  private TextView nameView;
  private TextView subtitleView;

  private Recipient recipient;
  private GlideRequests glideRequests;

  public ProfileAvatarItem(Context context) {
    super(context);
  }

  public ProfileAvatarItem(Context context, AttributeSet attrs) {
    super(context, attrs);
  }

  @Override
  protected void onFinishInflate() {
    super.onFinishInflate();
    avatarView = findViewById(R.id.avatar);
    nameView = findViewById(R.id.name);
    subtitleView = findViewById(R.id.subtitle);

    ViewUtil.setTextViewGravityStart(nameView, getContext());
  }

  public void set(
      @NonNull GlideRequests glideRequests,
      @Nullable DcChat dcChat,
      @Nullable DcContact dcContact,
      @Nullable int[] members,
      boolean isVerified) {
    this.glideRequests = glideRequests;
    SupporterBadgeCache.forgetNameBadge(nameView);
    int memberCount = members != null ? members.length : 0;

    String name = "";
    String subtitle = null;
    if (dcChat != null) {
      recipient = new Recipient(getContext(), dcChat);
      name = dcChat.getName();

      if (dcChat.isMailingList()) {
        subtitle = dcChat.getMailinglistAddr();
      } else if (dcChat.isOutBroadcast()) {
        subtitle =
            getContext()
                .getResources()
                .getQuantityString(R.plurals.n_recipients, memberCount, memberCount);
      } else if (dcChat.getType() == DcChat.DC_CHAT_TYPE_GROUP) {
        if (memberCount > 1 || Util.contains(members, DcContact.DC_CONTACT_ID_SELF)) {
          subtitle =
              getContext()
                  .getResources()
                  .getQuantityString(R.plurals.n_members, memberCount, memberCount);
        }
      } else if (dcContact != null && !dcChat.isSelfTalk() && !dcChat.isDeviceTalk()) {
        subtitle = DateUtils.getStatusLine(getContext(), dcContact, false);
      }
    } else if (dcContact != null) {
      recipient = new Recipient(getContext(), dcContact);
      name = dcContact.getDisplayName();
      subtitle = DateUtils.getStatusLine(getContext(), dcContact, false);
    }

    recipient.addListener(this);
    avatarView.setAvatar(glideRequests, recipient, false);

    nameView.setText(name);
    Drawable rightDrawable = null;
    if (isVerified) {
      rightDrawable = ContextCompat.getDrawable(getContext(), R.drawable.ic_verified);
      if (rightDrawable != null) {
        int iconSize = (int) nameView.getTextSize();
        rightDrawable.setBounds(0, 0, iconSize, iconSize);
      }
    }
    nameView.setCompoundDrawables(null, null, rightDrawable, null);
    if (recipient != null && recipient.getDcContact() != null) {
      int accountId = DcHelper.getContext(getContext()).getAccountId();
      SupporterBadgeCache.requestNameBadge(
          getContext(), accountId, recipient.getDcContact().getId(), nameView, isVerified);
    }

    if (subtitle != null) {
      subtitleView.setVisibility(View.VISIBLE);
      subtitleView.setText(subtitle);
    } else {
      subtitleView.setVisibility(View.GONE);
    }
  }

  public void setAvatarClickListener(OnClickListener listener) {
    avatarView.setAvatarClickListener(listener);
  }

  public void unbind(GlideRequests glideRequests) {
    if (recipient != null) {
      recipient.removeListener(this);
      recipient = null;
    }

    avatarView.clear(glideRequests);
  }

  @Override
  public void onModified(final Recipient recipient) {
    if (this.recipient == recipient) {
      Util.runOnMain(
          () -> {
            avatarView.setAvatar(glideRequests, recipient, false);
            DcContact contact = recipient.getDcContact();
            nameView.setText(recipient.toShortString());
          });
    }
  }
}
