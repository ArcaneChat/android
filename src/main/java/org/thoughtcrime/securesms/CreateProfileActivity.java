package org.thoughtcrime.securesms;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.widget.SwitchCompat;
import androidx.loader.app.LoaderManager;
import chat.delta.rpc.Rpc;
import chat.delta.rpc.RpcException;
import com.b44t.messenger.DcContext;
import com.b44t.messenger.DcContact;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.request.target.SimpleTarget;
import com.bumptech.glide.request.transition.Transition;
import com.google.android.material.textfield.TextInputLayout;
import java.io.File;
import java.io.IOException;
import java.security.SecureRandom;
import org.thoughtcrime.securesms.accounts.DeleteProfileDialog;
import org.thoughtcrime.securesms.components.AvatarSelector;
import org.thoughtcrime.securesms.components.InputAwareLayout;
import org.thoughtcrime.securesms.components.SupporterBadgeCache;
import org.thoughtcrime.securesms.connect.AccountManager;
import org.thoughtcrime.securesms.connect.DcHelper;
import org.thoughtcrime.securesms.contacts.avatars.ResourceContactPhoto;
import org.thoughtcrime.securesms.mms.AttachmentManager;
import org.thoughtcrime.securesms.mms.GlideApp;
import org.thoughtcrime.securesms.permissions.Permissions;
import org.thoughtcrime.securesms.profiles.AvatarHelper;
import org.thoughtcrime.securesms.scribbles.ScribbleActivity;
import org.thoughtcrime.securesms.util.Prefs;
import org.thoughtcrime.securesms.util.ScreenLockUtil;
import org.json.JSONObject;
import org.thoughtcrime.securesms.util.ViewUtil;

@SuppressLint("StaticFieldLeak")
public class CreateProfileActivity extends BaseActionBarActivity {

  private static final String TAG = "CreateProfileActivity";

  private static final int REQUEST_CODE_AVATAR = 1;

  private InputAwareLayout container;
  private ImageView avatar;
  private EditText name;
  private EditText statusView;
  private SwitchCompat advertiseBadgeSwitch;
  private ImageView ownBadgeLabel;
  private ImageView ownBadgeIcon;
  private LinearLayout badgeSettingsRow;
  private int ownBadgeDrawableId;

  private boolean avatarChanged;
  private boolean imageLoaded;
  private ScreenLockUtil.AuthorizedRunner authorizedRunner;

  private Bitmap avatarBmp;
  private AttachmentManager attachmentManager;

  @Override
  public void onCreate(Bundle bundle) {
    super.onCreate(bundle);
    authorizedRunner = new ScreenLockUtil.AuthorizedRunner(this);

    setContentView(R.layout.profile_create_activity);

    DcContext dcContext = DcHelper.getContext(this);
    getSupportActionBar()
        .setTitle(
            dcContext.isTeamProfile()
                ? R.string.team_profile
                : R.string.pref_profile_info_headline);
    getSupportActionBar().setDisplayHomeAsUpEnabled(true);
    getSupportActionBar().setHomeAsUpIndicator(R.drawable.ic_close_white_24dp);

    attachmentManager = new AttachmentManager(this, () -> {});
    avatarChanged = false;
    initializeResources();
    initializeProfileName();
    initializeProfileAvatar();
    initializeStatusText();
    initializeBadgeAdvertisement();

    getOnBackPressedDispatcher()
        .addCallback(
            this,
            new OnBackPressedCallback(true) {
              @Override
              public void handleOnBackPressed() {
                if (container.isInputOpen()) {
                  container.hideCurrentInput(name);
                } else {
                  setEnabled(false);
                  getOnBackPressedDispatcher().onBackPressed();
                }
              }
            });
  }

  @Override
  public boolean onPrepareOptionsMenu(Menu menu) {
    MenuInflater inflater = this.getMenuInflater();
    inflater.inflate(R.menu.preferences_create_profile_menu, menu);
    return true;
  }

  @Override
  public boolean onOptionsItemSelected(MenuItem item) {
    super.onOptionsItemSelected(item);
    int itemId = item.getItemId();
    if (itemId == android.R.id.home) {
      getOnBackPressedDispatcher().onBackPressed();
      return true;
    } else if (itemId == R.id.menu_create_profile) {
      updateProfile();
    }

    return false;
  }

  @Override
  public void onRequestPermissionsResult(
      int requestCode, @NonNull String permissions[], @NonNull int[] grantResults) {
    Permissions.onRequestPermissionsResult(this, requestCode, permissions, grantResults);
  }

  @Override
  public void onActivityResult(int requestCode, int resultCode, Intent data) {
    super.onActivityResult(requestCode, resultCode, data);

    if (resultCode != Activity.RESULT_OK) {
      return;
    }

    switch (requestCode) {
      case REQUEST_CODE_AVATAR:
        Uri inputFile = (data != null ? data.getData() : null);
        onFileSelected(inputFile);
        break;

      case ScribbleActivity.SCRIBBLE_REQUEST_CODE:
        setAvatarView(data.getData());
        break;
    }
  }

  private void setAvatarView(Uri output) {
    GlideApp.with(this)
        .asBitmap()
        .load(output)
        .skipMemoryCache(true)
        .diskCacheStrategy(DiskCacheStrategy.NONE)
        .centerCrop()
        .override(AvatarHelper.AVATAR_SIZE, AvatarHelper.AVATAR_SIZE)
        .into(
            new SimpleTarget<Bitmap>() {
              @Override
              public void onResourceReady(
                  @NonNull Bitmap resource, Transition<? super Bitmap> transition) {
                avatarChanged = true;
                imageLoaded = true;
                avatarBmp = resource;
              }
            });
    GlideApp.with(this)
        .load(output)
        .circleCrop()
        .skipMemoryCache(true)
        .diskCacheStrategy(DiskCacheStrategy.NONE)
        .into(avatar);
  }

  private void onFileSelected(Uri inputFile) {
    if (inputFile == null) {
      inputFile = attachmentManager.getImageCaptureUri();
    }

    AvatarHelper.cropAvatar(this, inputFile);
  }

  private void initializeResources() {
    TextView loginSuccessText = ViewUtil.findById(this, R.id.login_success_text);
    this.avatar = ViewUtil.findById(this, R.id.avatar);
    this.ownBadgeIcon = ViewUtil.findById(this, R.id.own_badge_icon);
    this.name = ViewUtil.findById(this, R.id.name_text);
    this.container = ViewUtil.findById(this, R.id.container);
    this.statusView = ViewUtil.findById(this, R.id.status_text);
    View deleteProfileButton = ViewUtil.findById(this, R.id.delete_profile);
    deleteProfileButton.setVisibility(
        DcHelper.getContext(this).isConfigured() == 1 ? View.VISIBLE : View.GONE);
    deleteProfileButton.setOnClickListener(view -> showDeleteProfileDialog());

    // add padding to avoid content hidden behind system bars
    ViewUtil.applyWindowInsets(container);

    boolean isTeam = DcHelper.getContext(this).isTeamProfile();
    ((TextInputLayout) ViewUtil.findById(this, R.id.name))
        .setHint(isTeam ? R.string.team_name : R.string.pref_your_name);

    loginSuccessText.setVisibility(View.GONE);
  }

  private void initializeProfileName() {
    String profileName = DcHelper.get(this, DcHelper.CONFIG_DISPLAY_NAME);
    if (!TextUtils.isEmpty(profileName)) {
      name.setText(profileName);
      name.setSelection(profileName.length(), profileName.length());
    }
  }

  private void initializeProfileAvatar() {
    File avatarFile = AvatarHelper.getSelfAvatarFile(this);
    if (avatarFile.exists() && avatarFile.length() > 0) {
      imageLoaded = true;
      GlideApp.with(this).load(avatarFile).circleCrop().into(avatar);
    } else {
      imageLoaded = false;
      avatar.setImageDrawable(
          new ResourceContactPhoto(R.drawable.ic_camera_alt_24)
              .asDrawable(this, getResources().getColor(R.color.grey_400)));
    }
    avatar.setOnClickListener(
        view ->
            new AvatarSelector(
                    this,
                    LoaderManager.getInstance(this),
                    new AvatarSelectedListener(),
                    imageLoaded)
                .show(this, avatar));
  }

  private void initializeStatusText() {
    String status = DcHelper.get(this, DcHelper.CONFIG_SELF_STATUS);
    statusView.setText(status);
  }

  private void initializeBadgeAdvertisement() {
    advertiseBadgeSwitch = ViewUtil.findById(this, R.id.advertise_badge_switch);
    ownBadgeLabel = ViewUtil.findById(this, R.id.own_badge_label);
    badgeSettingsRow = ViewUtil.findById(this, R.id.badge_settings_row);
    refreshOwnBadgeLabel();
    Rpc rpc = DcHelper.getRpc(this);
    int accountId = DcHelper.getContext(this).getAccountId();
    advertiseBadgeSwitch.setChecked(isBadgeAdvertisementEnabled(rpc, accountId));
    advertiseBadgeSwitch.setOnCheckedChangeListener(
        (button, advertise) -> setBadgeAdvertisement(advertise));
  }
  private void refreshOwnBadgeLabel() {
    try {
      Rpc rpc = DcHelper.getRpc(this);
      int accountId = rpc.getSelectedAccountId();
      String envelopeJson = rpc.getContact(accountId, DcContact.DC_CONTACT_ID_SELF).badge;
      if (TextUtils.isEmpty(envelopeJson)) {
        badgeSettingsRow.setVisibility(View.GONE);
        ownBadgeIcon.setVisibility(View.GONE);
        return;
      }
      JSONObject envelope = new JSONObject(envelopeJson);
      JSONObject payload = new JSONObject(envelope.optString("payload", "{}"));
      String tier = payload.optString("tier", "").toLowerCase(java.util.Locale.ROOT);
      long expiresAt = payload.optLong("expires_at", 0);
      ownBadgeDrawableId = badgeDrawableForTier(tier);
      if (ownBadgeDrawableId == 0 || expiresAt <= System.currentTimeMillis() / 1000L) {
        ownBadgeDrawableId = 0;
        badgeSettingsRow.setVisibility(View.GONE);
        ownBadgeIcon.setVisibility(View.GONE);
        return;
      }
      ownBadgeLabel.setImageResource(ownBadgeDrawableId);
      badgeSettingsRow.setVisibility(View.VISIBLE);
      ownBadgeIcon.setImageResource(ownBadgeDrawableId);
      boolean advertise = isBadgeAdvertisementEnabled(rpc, accountId);
      ownBadgeIcon.setVisibility(advertise ? View.VISIBLE : View.GONE);
    } catch (Exception e) {
      Log.w(TAG, "Could not read the account's supporter badge", e);
      ownBadgeDrawableId = 0;
      badgeSettingsRow.setVisibility(View.GONE);
      ownBadgeIcon.setVisibility(View.GONE);
    }
  }

  private int badgeDrawableForTier(String tier) {
    if ("bronze".equals(tier)) return R.drawable.badge_bronze;
    if ("silver".equals(tier)) return R.drawable.badge_silver;
    if ("gold".equals(tier)) return R.drawable.badge_gold;
    if ("purple".equals(tier)) return R.drawable.badge_purple;
    if ("rainbow".equals(tier)) return R.drawable.badge_rainbow;
    if ("black".equals(tier)) return R.drawable.badge_black;
    if ("green".equals(tier)) return R.drawable.badge_green;
    if ("transgender".equals(tier)) return R.drawable.badge_transgender;
    return 0;
  }

  private boolean isBadgeAdvertisementEnabled(Rpc rpc, int accountId) {
    try {
      String value = rpc.getConfig(accountId, DcHelper.CONFIG_ADVERTISE_BADGE);
      return value == null || !"0".equals(value);
    } catch (RpcException e) {
      Log.w(TAG, "Could not read supporter badge advertisement config", e);
      return true;
    }
  }

  private void setBadgeAdvertisement(boolean advertise) {
    int accountId = DcHelper.getContext(this).getAccountId();
    boolean previous = true;
    try {
      Rpc rpc = DcHelper.getRpc(this);
      previous = isBadgeAdvertisementEnabled(rpc, accountId);
      rpc.setConfig(
          accountId,
          DcHelper.CONFIG_ADVERTISE_BADGE,
          advertise ? "1" : "0");
      ownBadgeIcon.setVisibility(
          advertise && ownBadgeDrawableId != 0 ? View.VISIBLE : View.GONE);
      SupporterBadgeCache.invalidate(this, accountId, DcContact.DC_CONTACT_ID_SELF);
    } catch (RpcException e) {
      Log.e(TAG, "Could not update badge advertisement preference", e);
      advertiseBadgeSwitch.setOnCheckedChangeListener(null);
      advertiseBadgeSwitch.setChecked(previous);
      advertiseBadgeSwitch.setOnCheckedChangeListener(
          (button, checked) -> setBadgeAdvertisement(checked));
      Toast.makeText(this, R.string.error, Toast.LENGTH_LONG).show();
    }
  }

  private void updateProfile() {
    if (TextUtils.isEmpty(this.name.getText())) {
      Toast.makeText(this, R.string.please_enter_name, Toast.LENGTH_LONG).show();
      return;
    }
    final String name = this.name.getText().toString();

    new AsyncTask<Void, Void, Boolean>() {
      @Override
      protected Boolean doInBackground(Void... params) {
        Context context = CreateProfileActivity.this;
        DcHelper.set(context, DcHelper.CONFIG_DISPLAY_NAME, name);
        setStatusText();

        if (avatarChanged) {
          try {
            AvatarHelper.setSelfAvatar(CreateProfileActivity.this, avatarBmp);
            Prefs.setProfileAvatarId(CreateProfileActivity.this, new SecureRandom().nextInt());
          } catch (IOException e) {
            Log.w(TAG, e);
            return false;
          }
        }

        return true;
      }

      @Override
      public void onPostExecute(Boolean result) {
        super.onPostExecute(result);

        if (result) {
          attachmentManager.cleanup();
          finish();
        } else {
          Toast.makeText(CreateProfileActivity.this, R.string.error, Toast.LENGTH_LONG).show();
        }
      }
    }.executeOnExecutor(AsyncTask.THREAD_POOL_EXECUTOR);
  }

  private void setStatusText() {
    String newStatus = statusView.getText().toString().trim();
    DcHelper.set(this, DcHelper.CONFIG_SELF_STATUS, newStatus);
  }

  private void showDeleteProfileDialog() {
    final int profileId = DcHelper.getContext(this).getAccountId();
    Runnable deleteWithAuth =
        () ->
            authorizedRunner.run(
                getString(R.string.delete_account),
                getString(R.string.enter_system_secret_to_continue),
                () -> deleteProfile(profileId));
    DeleteProfileDialog.show(this, profileId, deleteWithAuth, null);
  }

  private void deleteProfile(int profileId) {
    AccountManager accountManager = AccountManager.getInstance();
    if (!accountManager.removeAccountData(this, profileId)) {
      Toast.makeText(this, R.string.error, Toast.LENGTH_LONG).show();
      return;
    }

    DcContext selectedAccount = DcHelper.getAccounts(this).getSelectedAccount();
    int nextAccountId = selectedAccount.isOk() ? selectedAccount.getAccountId() : 0;
    accountManager.switchAccountAndStartActivity(this, nextAccountId);
  }

  private class AvatarSelectedListener implements AvatarSelector.AttachmentClickedListener {
    @Override
    public void onClick(int type) {
      switch (type) {
        case AvatarSelector.ADD_GALLERY:
          AttachmentManager.selectImage(CreateProfileActivity.this, REQUEST_CODE_AVATAR);
          break;
        case AvatarSelector.REMOVE_PHOTO:
          avatarBmp = null;
          imageLoaded = false;
          avatarChanged = true;
          avatar.setImageDrawable(
              new ResourceContactPhoto(R.drawable.ic_camera_alt_24)
                  .asDrawable(
                      CreateProfileActivity.this, getResources().getColor(R.color.grey_400)));
          break;
        case AvatarSelector.TAKE_PHOTO:
          attachmentManager.capturePhoto(CreateProfileActivity.this, REQUEST_CODE_AVATAR);
          break;
      }
    }

    @Override
    public void onQuickAttachment(Uri inputFile) {
      onFileSelected(inputFile);
    }
  }
}
