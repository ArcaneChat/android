package org.thoughtcrime.securesms.components;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.widget.ImageView;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.thoughtcrime.securesms.R;
import org.thoughtcrime.securesms.components.SupporterBadgeUtil.Badge;

@RunWith(AndroidJUnit4.class)
public class AvatarViewTest {
  @Test
  public void indicatorPrioritizesStatusAndRestoresBadge() {
    InstrumentationRegistry.getInstrumentation()
        .runOnMainSync(
            () -> {
              Context context = ApplicationProvider.getApplicationContext();
              AvatarView avatar =
                  new AvatarView(new ContextThemeWrapper(context, R.style.TextSecure_LightTheme));
              ImageView indicator = avatar.findViewById(R.id.status_indicator);

              avatar.setBadge(Badge.GOLD);
              assertEquals(View.VISIBLE, indicator.getVisibility());
              assertNotNull(indicator.getDrawable());
              Bitmap gold = render(indicator.getDrawable());

              avatar.setSeenRecently(true);
              assertEquals(View.VISIBLE, indicator.getVisibility());
              assertFalse(gold.sameAs(render(indicator.getDrawable())));

              avatar.setBadge(Badge.SILVER);
              avatar.setSeenRecently(false);
              assertEquals(View.VISIBLE, indicator.getVisibility());
              assertFalse(gold.sameAs(render(indicator.getDrawable())));
              Bitmap silver = render(indicator.getDrawable());
              avatar.setBadge(Badge.SILVER);
              assertTrue(silver.sameAs(render(indicator.getDrawable())));

              avatar.setSeenRecently(true);
              avatar.setBadge(null);
              assertEquals(View.VISIBLE, indicator.getVisibility());
              avatar.setSeenRecently(false);
              assertEquals(View.GONE, indicator.getVisibility());

              avatar.setBadge(Badge.GOLD);
              avatar.setImageDrawable(null);
              assertEquals(View.GONE, indicator.getVisibility());
              assertNull(indicator.getDrawable());
            });
  }

  @Test
  public void badgeNamesAreCaseInsensitiveAndRejectUnknownValues() {
    assertEquals(Badge.TRANSGENDER, Badge.fromTier("Transgender"));
    assertNull(Badge.fromTier("unknown"));
    assertNull(Badge.fromTier(null));
  }

  private static Bitmap render(Drawable drawable) {
    Bitmap bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
    drawable.setBounds(0, 0, 64, 64);
    drawable.draw(new Canvas(bitmap));
    return bitmap;
  }
}
