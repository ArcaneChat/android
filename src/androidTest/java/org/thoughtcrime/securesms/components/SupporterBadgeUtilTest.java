package org.thoughtcrime.securesms.components;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.view.ContextThemeWrapper;
import android.widget.TextView;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.b44t.messenger.DcContact;
import com.b44t.messenger.DcContext;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.thoughtcrime.securesms.R;
import org.thoughtcrime.securesms.connect.DcHelper;

@RunWith(AndroidJUnit4.class)
public class SupporterBadgeUtilTest {
  @Test
  public void nameBadgeUsesItsAccountSettingsAndClearsOnRebind() {
    InstrumentationRegistry.getInstrumentation()
        .runOnMainSync(
            () -> {
              Context context = ApplicationProvider.getApplicationContext();
              TextView name =
                  new TextView(new ContextThemeWrapper(context, R.style.TextSecure_LightTheme));
              ColorDrawable muted = new ColorDrawable();
              name.setCompoundDrawables(muted, null, null, null);
              DcContact self = new FakeContact();

              SupporterBadgeUtil.setNameBadge(name, new FakeContext("1"), self);
              assertNotNull(name.getCompoundDrawables()[2]);
              assertSame(muted, name.getCompoundDrawables()[0]);

              SupporterBadgeUtil.setNameBadge(name, new FakeContext("0"), self);
              assertNull(name.getCompoundDrawables()[2]);
              assertSame(muted, name.getCompoundDrawables()[0]);

              SupporterBadgeUtil.setNameBadge(name, new FakeContext("1"), self);
              SupporterBadgeUtil.setNameBadge(name, new FakeContext("1"), null);
              assertNull(name.getCompoundDrawables()[2]);
            });
  }

  private static class FakeContext extends DcContext {
    private final String advertise;

    FakeContext(String advertise) {
      super(0);
      this.advertise = advertise;
    }

    @Override
    public String getConfig(String key) {
      return DcHelper.CONFIG_ADVERTISE_BADGE.equals(key) ? advertise : null;
    }
  }

  private static class FakeContact extends DcContact {
    FakeContact() {
      super(0);
    }

    @Override
    public int getId() {
      return DC_CONTACT_ID_SELF;
    }

    @Override
    public String getProfileBadge() {
      return "{\"payload\":\"{\\\"tier\\\":\\\"gold\\\",\\\"expires_at\\\":4102444800}\"}";
    }

    @Override
    protected void finalize() {}
  }
}
