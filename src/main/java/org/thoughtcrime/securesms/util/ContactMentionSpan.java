package org.thoughtcrime.securesms.util;

import android.app.Activity;
import android.content.Intent;
import android.view.View;
import android.widget.Toast;
import com.b44t.messenger.DcContext;
import org.thoughtcrime.securesms.ProfileActivity;
import org.thoughtcrime.securesms.R;
import org.thoughtcrime.securesms.connect.DcHelper;

/** Click action for a rendered contact mention. */
public final class ContactMentionSpan extends LongClickCopySpan {
  private final String fingerprint;

  public ContactMentionSpan(String fingerprint) {
    super("@" + fingerprint);
    this.fingerprint = fingerprint;
  }

  @Override
  public void onClick(View widget) {
    Activity activity = (Activity) widget.getContext();
    DcContext dcContext = DcHelper.getContext(activity);
    int contactId = dcContext.lookupContactIdByFingerprint(fingerprint);
    if (contactId <= 0) {
      Toast.makeText(activity, R.string.unknown, Toast.LENGTH_SHORT).show();
      return;
    }

    Intent intent = new Intent(activity, ProfileActivity.class);
    intent.putExtra(ProfileActivity.CONTACT_ID_EXTRA, contactId);
    activity.startActivity(intent);
  }
}
