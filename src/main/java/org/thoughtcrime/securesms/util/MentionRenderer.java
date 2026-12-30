package org.thoughtcrime.securesms.util;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.Spannable;
import android.text.Spanned;
// import android.text.TextPaint;
import android.text.style.ReplacementSpan;
import com.b44t.messenger.DcContact;
import com.b44t.messenger.DcContext;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.thoughtcrime.securesms.connect.DcHelper;

/** Renders raw @fingerprint tokens as local @contact-name. */
public final class MentionRenderer {
  private static final Pattern MENTION_PATTERN =
      Pattern.compile(
          "(?<![A-Za-z0-9])@([0-9A-Fa-f]{40}(?:[0-9A-Fa-f]{24})?)(?![0-9A-Fa-f])");

  private MentionRenderer() {}

  public static void apply(
      Context context, DcContext dcContext, Spannable text, boolean clickable) {
    MentionDisplaySpan[] displaySpans = text.getSpans(0, text.length(), MentionDisplaySpan.class);
    for (MentionDisplaySpan span : displaySpans) text.removeSpan(span);
    ContactMentionSpan[] clickSpans = text.getSpans(0, text.length(), ContactMentionSpan.class);
    for (ContactMentionSpan span : clickSpans) text.removeSpan(span);

    Matcher matcher = MENTION_PATTERN.matcher(text);
    while (matcher.find()) {
      String fingerprint = matcher.group(1);
      int contactId = dcContext.lookupContactIdByFingerprint(fingerprint);
      String name = contactId > 0 ? getContactDisplayName(dcContext, contactId) : null;
      if (name == null || name.trim().isEmpty()) {
        name = context.getString(org.thoughtcrime.securesms.R.string.unknown);
      }
      int start = matcher.start();
      int end = matcher.end();
      text.setSpan(
          new MentionDisplaySpan("@" + name), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
      if (clickable && contactId > 0) {
        text.setSpan(
            new ContactMentionSpan(fingerprint), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
      }
    }
  }

  public static String getContactDisplayName(DcContext dcContext, int contactId) {
    if (contactId == DcContact.DC_CONTACT_ID_SELF) {
      String displayName = dcContext.getConfig(DcHelper.CONFIG_DISPLAY_NAME);
      if (displayName != null && !displayName.trim().isEmpty()) return displayName;

      return dcContext.getContact(contactId).getDisplayName();
    }
    return dcContext.getContact(contactId).getDisplayName();
  }

  public static boolean containsMention(String text, String fingerprint) {
    if (text == null || fingerprint == null || fingerprint.isEmpty()) return false;
    Matcher matcher = MENTION_PATTERN.matcher(text);
    while (matcher.find()) {
      if (fingerprint.equalsIgnoreCase(matcher.group(1))) return true;
    }
    return false;
  }

  private static final class MentionDisplaySpan extends ReplacementSpan
      implements MentionSpanMarker {
    private final String displayText;

    private MentionDisplaySpan(String displayText) {
      this.displayText = displayText;
    }

    @Override
    public int getSize(
        Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt fontMetrics) {
      return Math.round(paint.measureText(displayText));
    }

    @Override
    public void draw(
        Canvas canvas,
        CharSequence text,
        int start,
        int end,
        float x,
        int top,
        int y,
        int bottom,
        Paint paint) {
      int previousColor = paint.getColor();
      boolean previousUnderline = paint.isUnderlineText();
      // if (paint instanceof TextPaint && ((TextPaint) paint).linkColor != 0) {
      //   paint.setColor(((TextPaint) paint).linkColor);
      // }
      paint.setUnderlineText(true);
      canvas.drawText(displayText, x, y, paint);
      paint.setUnderlineText(previousUnderline);
      // paint.setColor(previousColor);
    }
  }
}
