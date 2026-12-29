package org.thoughtcrime.securesms.contacts;

import android.content.Context;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.b44t.messenger.DcContact;
import com.b44t.messenger.DcContext;
import org.thoughtcrime.securesms.R;
import org.thoughtcrime.securesms.components.AvatarView;
import org.thoughtcrime.securesms.components.SupporterBadgeUtil;
import org.thoughtcrime.securesms.connect.DcHelper;
import org.thoughtcrime.securesms.contacts.avatars.ResourceContactPhoto;
import org.thoughtcrime.securesms.mms.GlideRequests;
import org.thoughtcrime.securesms.recipients.Recipient;
import org.thoughtcrime.securesms.recipients.RecipientModifiedListener;
import org.thoughtcrime.securesms.search.QrInviteData;
import org.thoughtcrime.securesms.util.DateUtils;
import org.thoughtcrime.securesms.util.ThemeUtil;
import org.thoughtcrime.securesms.util.Util;
import org.thoughtcrime.securesms.util.ViewUtil;

public class ContactSelectionListItem extends LinearLayout {

  private AvatarView avatar;
  private View subtitleContainer;
  private TextView subtitleView;
  private TextView nameView;
  private CheckBox checkBox;

  private int specialId;
  private @Nullable Recipient recipient;
  private @Nullable RecipientModifiedListener recipientListener;

  public ContactSelectionListItem(Context context) {
    super(context);
  }

  public ContactSelectionListItem(Context context, AttributeSet attrs) {
    super(context, attrs);
  }

  @Override
  protected void onFinishInflate() {
    super.onFinishInflate();
    this.avatar = findViewById(R.id.avatar);
    this.subtitleContainer = findViewById(R.id.subtitle_container);
    this.subtitleView = findViewById(R.id.subtitle);
    this.nameView = findViewById(R.id.name);
    this.checkBox = findViewById(R.id.check_box);

    ViewUtil.setTextViewGravityStart(this.nameView, getContext());
  }

  public void setContact(
      @NonNull GlideRequests glideRequests, @NonNull DcContact contact, boolean multiSelect) {
    setContact(glideRequests, contact, multiSelect, null, false);
  }

  public void setContact(
      @NonNull GlideRequests glideRequests,
      @NonNull DcContact contact,
      boolean multiSelect,
      @Nullable String displayNameOverride,
      boolean compactMode) {
    this.specialId = contact.getId();
    String name = displayNameOverride == null ? contact.getDisplayName() : displayNameOverride;

    this.recipient = new Recipient(getContext(), contact);
    this.recipientListener =
        (recipient) -> {
          if (this.recipient == recipient) {
            Util.runOnMain(
                () -> {
                  avatar.setAvatar(glideRequests, recipient, false);
                  nameView.setText(
                      displayNameOverride == null
                          ? recipient.toShortString()
                          : displayNameOverride);
                });
          }
        };
    this.recipient.addListener(recipientListener);
    if (displayNameOverride == null && this.recipient.getName() != null) {
      name = this.recipient.getName();
    }

    if (compactMode) setCompactMode();
    this.avatar.setAvatar(glideRequests, recipient, false);

    this.nameView.setTypeface(null, Typeface.NORMAL);
    String subtitle = compactMode ? null : DateUtils.getStatusLine(getContext(), contact, true);
    setText(name, subtitle);
    nameView.setCompoundDrawablesWithIntrinsicBounds(
        0, 0, contact.isVerified() ? R.drawable.ic_verified : 0, 0);
    if (!contact.isVerified()) SupporterBadgeUtil.setNameBadge(nameView, contact);

    if (multiSelect) this.checkBox.setVisibility(View.VISIBLE);
    else this.checkBox.setVisibility(View.GONE);
  }

  public void setSpecial(
      @NonNull GlideRequests glideRequests, int specialId, @NonNull String title) {
    this.nameView.setCompoundDrawables(null, null, null, null);
    this.specialId = specialId;
    this.recipientListener = null;
    this.recipient = null;

    if (specialId == DcContact.DC_CONTACT_ID_QR_INVITE) {
      this.avatar.setImageDrawable(
          new ResourceContactPhoto(R.drawable.ic_qr_code_24)
              .asDrawable(getContext(), ThemeUtil.getDummyContactColor(getContext())));
    } else {
      this.avatar.setAvatar(glideRequests, null, false);
    }

    this.nameView.setTypeface(null, Typeface.BOLD);
    setText(title, null);

    this.checkBox.setVisibility(View.GONE);
  }

  public void setQrInviteData(
      @NonNull QrInviteData inviteData, int specialId, @NonNull GlideRequests glideRequests) {
    this.nameView.setCompoundDrawables(null, null, null, null);
    this.specialId = specialId;

    if (inviteData.getContactId() > 0) {
      DcContext dcContext = DcHelper.getContext(getContext());
      DcContact dcContact = dcContext.getContact(inviteData.getContactId());
      this.recipient = new Recipient(getContext(), dcContact);
    } else {
      this.recipient = null;
    }
    this.recipientListener = null;
    this.avatar.setAvatar(glideRequests, recipient, false);

    this.nameView.setTypeface(null, Typeface.NORMAL);
    setText(inviteData.getDisplayTitle(), inviteData.getDisplaySubtitle());
    this.checkBox.setVisibility(View.GONE);
  }

  public void setChecked(boolean selected) {
    this.checkBox.setChecked(selected);
  }

  public void unbind(GlideRequests glideRequests) {
    if (recipientListener != null && recipient != null) {
      recipient.removeListener(recipientListener);
    }

    avatar.clear(glideRequests);
  }

  private void setCompactMode() {
    ViewGroup.LayoutParams itemLayoutParams = getLayoutParams();
    if (itemLayoutParams != null) {
      itemLayoutParams.height =
          getResources().getDimensionPixelSize(R.dimen.compact_contact_item_height);
      setLayoutParams(itemLayoutParams);
    }

    int avatarSize = getResources().getDimensionPixelSize(R.dimen.compact_contact_avatar_size);
    ViewGroup.LayoutParams avatarLayoutParams = avatar.getLayoutParams();
    avatarLayoutParams.width = avatarSize;
    avatarLayoutParams.height = avatarSize;
    avatar.setLayoutParams(avatarLayoutParams);
  }

  private void setText(String name, String subtitle) {
    this.nameView.setEnabled(true);
    this.nameView.setText(name == null ? "#" : name);

    if (subtitle != null) {
      this.subtitleView.setText(subtitle);
      this.subtitleContainer.setVisibility(View.VISIBLE);
    } else {
      this.subtitleContainer.setVisibility(View.GONE);
    }
  }

  public int getSpecialId() {
    return specialId;
  }

  public DcContact getDcContact() {
    return recipient == null ? null : recipient.getDcContact();
  }

  public int getContactId() {
    if (recipient != null && recipient.getAddress().isDcContact()) {
      return recipient.getAddress().getDcContactId();
    } else {
      return -1;
    }
  }
}
