package org.thoughtcrime.securesms.webxdc;

import android.content.Context;
import android.util.Log;
import com.b44t.messenger.DcContact;
import com.b44t.messenger.DcContext;
import com.b44t.messenger.DcMsg;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import org.thoughtcrime.securesms.connect.DcHelper;
import org.thoughtcrime.securesms.util.MediaUtil;

public final class InitialWebxdcApps {
  private static final String TAG = "InitialWebxdcApps";
  private static final String ASSET_DIRECTORY = "webxdc";

  // Each file must exist under src/main/assets/webxdc/.
  private static final String[] APP_FILENAMES = {"calendar.xdc", "notepad.xdc", "tasks.xdc"};

  private InitialWebxdcApps() {}

  public static void addAppsToSavedMessages(Context context) {
    DcContext dcContext = DcHelper.getContext(context);
    int selfChatId = dcContext.getChatIdByContactId(DcContact.DC_CONTACT_ID_SELF);
    if (selfChatId <= 0) {
      selfChatId = dcContext.createChatByContactId(DcContact.DC_CONTACT_ID_SELF);
    }
    if (selfChatId <= 0) {
      Log.e(TAG, "Could not open or create Saved Messages chat.");
      return;
    }

    for (String filename : APP_FILENAMES) {
      File tempFile = null;
      try {
        tempFile = copyAssetToCache(context, filename);
        DcMsg message = new DcMsg(dcContext, DcMsg.DC_MSG_WEBXDC);
        message.setFileAndDeduplicate(tempFile.getAbsolutePath(), filename, MediaUtil.WEBXDC);
        int messageId = dcContext.sendMsg(selfChatId, message);
        if (messageId <= 0) {
          Log.e(TAG, "Could not add starter WebXDC to Saved Messages: " + filename);
        } else {
          Log.i(TAG, "Added starter WebXDC to Saved Messages: " + filename);
        }
      } catch (IOException | RuntimeException e) {
        Log.e(TAG, "Failed to add starter WebXDC to Saved Messages: " + filename, e);
      } finally {
        if (tempFile != null && !tempFile.delete()) {
          Log.w(TAG, "Could not remove temporary WebXDC file: " + tempFile);
        }
      }
    }
  }

  private static File copyAssetToCache(Context context, String filename) throws IOException {
    File tempFile = File.createTempFile("app", ".xdc", context.getCacheDir());
    try (InputStream input = context.getAssets().open(ASSET_DIRECTORY + "/" + filename);
        FileOutputStream output = new FileOutputStream(tempFile)) {
      byte[] buffer = new byte[16 * 1024];
      int count;
      while ((count = input.read(buffer)) != -1) {
        output.write(buffer, 0, count);
      }
    } catch (IOException e) {
      tempFile.delete();
      throw e;
    }
    return tempFile;
  }
}
