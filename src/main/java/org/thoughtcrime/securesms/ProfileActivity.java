package org.thoughtcrime.securesms;

import android.app.Activity;
import android.content.Intent;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.Toolbar;
import chat.delta.rpc.Rpc;
import chat.delta.rpc.RpcException;
import com.b44t.messenger.DcChat;
import com.b44t.messenger.DcContact;
import com.b44t.messenger.DcContext;
import com.b44t.messenger.DcEvent;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import org.json.JSONObject;
import org.thoughtcrime.securesms.components.SupporterBadgeCache;
import org.thoughtcrime.securesms.connect.DcEventCenter;
import org.thoughtcrime.securesms.connect.DcHelper;
import org.thoughtcrime.securesms.providers.PersistentBlobProvider;
import org.thoughtcrime.securesms.qr.QrShowView;
import org.thoughtcrime.securesms.util.DynamicNoActionBarTheme;
import org.thoughtcrime.securesms.util.Prefs;
import org.thoughtcrime.securesms.util.ShareUtil;
import org.thoughtcrime.securesms.util.Util;
import org.thoughtcrime.securesms.util.ViewUtil;

public class ProfileActivity extends PassphraseRequiredActionBarActivity
    implements DcEventCenter.DcEventDelegate {

  private static final String TAG = "ProfileActivity";

  public static final String CHAT_ID_EXTRA = "chat_id";
  public static final String CONTACT_ID_EXTRA = "contact_id";

  private static final int REQUEST_CODE_PICK_RINGTONE = 1;

  private DcContext dcContext;
  private Rpc rpc;
  private int chatId;
  private boolean isAdmin = true;
  private boolean chatIsMultiUser;
  private boolean chatIsDeviceTalk;
  private boolean chatIsMailingList;
  private boolean chatIsOutBroadcast;
  private boolean chatIsInBroadcast;
  private int contactId;
  private boolean contactIsBot;
  private Toolbar toolbar;

  @Override
  protected void onPreCreate() {
    dynamicTheme = new DynamicNoActionBarTheme();
    super.onPreCreate();
    dcContext = DcHelper.getContext(this);
    rpc = DcHelper.getRpc(this);
  }

  @Override
  protected void onCreate(Bundle bundle, boolean ready) {
    setContentView(R.layout.profile_activity);

    initializeResources();

    setSupportActionBar(this.toolbar);
    ActionBar supportActionBar = getSupportActionBar();
    if (supportActionBar != null) {
      String title = getString(R.string.profile);
      if (chatIsMailingList) {
        title = getString(R.string.mailing_list);
      } else if (chatIsOutBroadcast || chatIsInBroadcast) {
        title = getString(R.string.channel);
      } else if (chatIsMultiUser) {
        title = getString(R.string.tab_group);
      } else if (contactIsBot) {
        title = getString(R.string.bot);
      } else if (!chatIsDeviceTalk && !isSelfProfile()) {
        title = getString(R.string.contact);
      }

      supportActionBar.setDisplayHomeAsUpEnabled(true);
      supportActionBar.setTitle(title);
    }

    Bundle args = new Bundle();
    args.putInt(ProfileFragment.CHAT_ID_EXTRA, (chatId == 0) ? -1 : chatId);
    args.putInt(ProfileFragment.CONTACT_ID_EXTRA, (contactId == 0) ? -1 : contactId);
    initFragment(R.id.fragment_container, new ProfileFragment(), args);

    DcEventCenter eventCenter = DcHelper.getEventCenter(this);
    eventCenter.addObserver(DcContext.DC_EVENT_CHAT_MODIFIED, this);
    eventCenter.addObserver(DcContext.DC_EVENT_CONTACTS_CHANGED, this);
  }

  @Override
  public boolean onCreateOptionsMenu(Menu menu) {
    if (!isSelfProfile()) {
      getMenuInflater().inflate(R.menu.profile_common, menu);
      MenuItem giveBadge = menu.findItem(R.id.give_badge);
      giveBadge.setVisible(
          isContactProfile() && contactId != DcContact.DC_CONTACT_ID_SELF && canGiveBadge());
      boolean canReceive = true;

      if (chatId != 0) {
        DcChat dcChat = dcContext.getChat(chatId);
        menu.findItem(R.id.menu_clone)
            .setVisible(
                chatIsMultiUser && !chatIsInBroadcast && !chatIsOutBroadcast && !chatIsMailingList);
        if (chatIsDeviceTalk) {
          menu.findItem(R.id.edit_name).setVisible(false);
          menu.findItem(R.id.show_encr_info).setVisible(false);
          menu.findItem(R.id.share).setVisible(false);
        } else if (chatIsMultiUser) {
          // menu.findItem(R.id.edit_name).setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER);
          menu.findItem(R.id.edit_name).setVisible(isAdmin);
          if (chatIsOutBroadcast) {
            canReceive = false;
          } else {
            if (!dcChat.isEncrypted() || !dcChat.canSend() || chatIsMailingList) {
              menu.findItem(R.id.edit_name).setVisible(false);
            }
          }
          menu.findItem(R.id.share).setVisible(false);
        }
      } else {
        menu.findItem(R.id.menu_clone).setVisible(false);
        canReceive = false;
      }

      if (chatId != 0 && chatIsMultiUser && !chatIsInBroadcast && !chatIsMailingList) {
        DcChat dcChat = dcContext.getChat(chatId);
        if (dcChat.canSend() && dcChat.isEncrypted()) {
          menu.add(Menu.NONE, R.id.withdraw, Menu.NONE, R.string.withdraw_qr_code);
          Util.redMenuItem(menu, R.id.withdraw);
        }
      }

      if (!canReceive) {
        menu.findItem(R.id.menu_mute_notifications).setVisible(false);
        menu.findItem(R.id.menu_sound).setVisible(false);
        menu.findItem(R.id.menu_vibrate).setVisible(false);
      }

      if (isContactProfile()) {
        menu.findItem(R.id.edit_name).setTitle(R.string.menu_edit_name);
      }

      if (!isContactProfile() || chatIsDeviceTalk) {
        menu.findItem(R.id.block_contact).setVisible(false);
      }
    }

    super.onCreateOptionsMenu(menu);
    return true;
  }

  @Override
  public boolean onPrepareOptionsMenu(Menu menu) {
    MenuItem item = menu.findItem(R.id.block_contact);
    if (item != null) {
      item.setTitle(
          dcContext.getContact(contactId).isBlocked()
              ? R.string.menu_unblock_contact
              : R.string.menu_block_contact);
      Util.redMenuItem(menu, R.id.block_contact);
    }

    item = menu.findItem(R.id.menu_mute_notifications);
    if (item != null) {
      item.setTitle(
          dcContext.getChat(chatId).isMuted() ? R.string.menu_unmute : R.string.menu_mute);
    }

    super.onPrepareOptionsMenu(menu);
    return true;
  }

  @Override
  public void onDestroy() {
    DcHelper.getEventCenter(this).removeObservers(this);
    super.onDestroy();
  }

  @Override
  public void handleEvent(@NonNull DcEvent event) {}

  private void initializeResources() {
    chatId = getIntent().getIntExtra(CHAT_ID_EXTRA, 0);
    contactId = getIntent().getIntExtra(CONTACT_ID_EXTRA, 0);
    contactIsBot = false;
    chatIsMultiUser = false;
    chatIsDeviceTalk = false;
    chatIsMailingList = false;
    chatIsInBroadcast = false;
    chatIsOutBroadcast = false;

    if (contactId != 0) {
      DcContact dcContact = dcContext.getContact(contactId);
      chatId = dcContext.getChatIdByContactId(contactId);
      contactIsBot = dcContact.isBot();
    }

    if (chatId != 0) {
      DcChat dcChat = dcContext.getChat(chatId);

      try {
        Integer adminId = rpc.getFullChatById(dcContext.getAccountId(), chatId).groupAdminId;
        isAdmin = adminId == null || adminId == DcContact.DC_CONTACT_ID_SELF;
      } catch (RpcException e) {
        Log.e(TAG, "RPC failed", e);
      }

      chatIsMultiUser = dcChat.isMultiUser();
      chatIsDeviceTalk = dcChat.isDeviceTalk();
      chatIsMailingList = dcChat.isMailingList();
      chatIsInBroadcast = dcChat.isInBroadcast();
      chatIsOutBroadcast = dcChat.isOutBroadcast();
      if (!chatIsMultiUser) {
        final int[] members = dcContext.getChatContacts(chatId);
        contactId = members.length >= 1 ? members[0] : 0;
      }
    }

    this.toolbar = ViewUtil.findById(this, R.id.toolbar);
  }

  private boolean isContactProfile() {
    // contact-profiles are profiles without a chat or with a one-to-one chat
    return contactId != 0 && (chatId == 0 || !chatIsMultiUser);
  }

  private boolean isSelfProfile() {
    return isContactProfile() && contactId == DcContact.DC_CONTACT_ID_SELF;
  }

  // handle events
  // =========================================================================

  @Override
  public boolean onOptionsItemSelected(@NonNull MenuItem item) {
    super.onOptionsItemSelected(item);

    int itemId = item.getItemId();
    if (itemId == android.R.id.home) {
      finish();
      return true;
    } else if (itemId == R.id.give_badge) {
      onGiveBadge();
      return true;
    } else if (itemId == R.id.menu_mute_notifications) {
      onNotifyOnOff();
    } else if (itemId == R.id.menu_sound) {
      onSoundSettings();
    } else if (itemId == R.id.menu_vibrate) {
      onVibrateSettings();
    } else if (itemId == R.id.edit_name) {
      onEditName();
    } else if (itemId == R.id.share) {
      onShare();
    } else if (itemId == R.id.show_encr_info) {
      onEncrInfo();
    } else if (itemId == R.id.block_contact) {
      onBlockContact();
    } else if (itemId == R.id.menu_clone) {
      onClone();
    } else if (itemId == R.id.withdraw) {
      QrShowView.showWithdrawDialog(this, chatId, null);
    }

    return false;
  }

  private boolean isOfficialIssuerAccount() {
    try {
      int accountId = rpc.getSelectedAccountId();
      String fingerprint = rpc.getContactFingerprint(accountId, DcContact.DC_CONTACT_ID_SELF);
      return "0A45953086F0C166D3BAF1D4BB2025496E4C2704".equalsIgnoreCase(fingerprint);
    } catch (RpcException e) {
      Log.w(TAG, "Could not identify the active profile fingerprint", e);
      return false;
    }
  }

  private boolean canGiveBadge() {
    if (!isOfficialIssuerAccount()) {
      return false;
    }
    try {
      int accountId = rpc.getSelectedAccountId();
      return !TextUtils.isEmpty(rpc.getContactFingerprint(accountId, contactId));
    } catch (RpcException e) {
      Log.w(TAG, "Could not identify the profile fingerprint", e);
      return false;
    }
  }

  private int badgeDrawableForTier(String tier) {
    if ("bronze".equals(tier)) return R.drawable.badge_bronze;
    if ("silver".equals(tier)) return R.drawable.badge_silver;
    if ("gold".equals(tier)) return R.drawable.badge_gold;
    if ("purple".equals(tier)) return R.drawable.badge_purple;
    if ("rainbow".equals(tier)) return R.drawable.badge_rainbow;
    if ("transgender".equals(tier)) return R.drawable.badge_transgender;
    if ("black".equals(tier)) return R.drawable.badge_black;
    if ("green".equals(tier)) return R.drawable.badge_green;
    return 0;
  }

  private int badgeTierLabelResource(String tier) {
    if ("bronze".equals(tier)) return R.string.badge_tier_bronze;
    if ("silver".equals(tier)) return R.string.badge_tier_silver;
    if ("gold".equals(tier)) return R.string.badge_tier_gold;
    if ("purple".equals(tier)) return R.string.badge_tier_purple;
    if ("rainbow".equals(tier)) return R.string.badge_tier_rainbow;
    if ("transgender".equals(tier)) return R.string.badge_tier_transgender;
    if ("black".equals(tier)) return R.string.badge_tier_black;
    if ("green".equals(tier)) return R.string.badge_tier_green;
    return R.string.badge_tier_bronze;
  }

  private View createBadgeTierRow(String tier, boolean dropdown) {
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    if (dropdown) {
      int horizontalPadding = Math.round(12 * getResources().getDisplayMetrics().density);
      row.setPadding(horizontalPadding, 0, horizontalPadding, 0);
    }

    int iconSize = Math.round((dropdown ? 32 : 28) * getResources().getDisplayMetrics().density);
    ImageView icon = new ImageView(this);
    icon.setImageResource(badgeDrawableForTier(tier));
    icon.setContentDescription(tier);
    row.addView(icon, new LinearLayout.LayoutParams(iconSize, iconSize));

    TextView label = new TextView(this);
    label.setText(badgeTierLabelResource(tier));
    int labelMargin = Math.round(8 * getResources().getDisplayMetrics().density);
    LinearLayout.LayoutParams labelParams =
        new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    labelParams.leftMargin = labelMargin;
    row.addView(label, labelParams);
    return row;
  }

  private void onGiveBadge() {
    String initialTier = "bronze";
    int initialDurationDays = 365;
    try {
      Rpc lookupRpc = DcHelper.getRpc(this);
      int accountId = lookupRpc.getSelectedAccountId();
      String currentBadge = lookupRpc.getContact(accountId, contactId).badge;
      if (!TextUtils.isEmpty(currentBadge)) {
        JSONObject envelope = new JSONObject(currentBadge);
        JSONObject payload = new JSONObject(envelope.optString("payload", "{}"));
        String tier = payload.optString("tier", "").toLowerCase(java.util.Locale.ROOT);
        long expiresAt = payload.optLong("expires_at", 0);
        long now = System.currentTimeMillis() / 1000L;
        if (("bronze".equals(tier)
                || "silver".equals(tier)
                || "gold".equals(tier)
                || "purple".equals(tier)
                || "rainbow".equals(tier)
                || "black".equals(tier)
                || "green".equals(tier)
                || "transgender".equals(tier))
            && expiresAt > now) {
          initialTier = tier;
          long remainingDays = (expiresAt - now + 86399L) / 86400L;
          initialDurationDays = (int) Math.min(36500L, Math.max(1L, remainingDays));
        }
      }
    } catch (Exception e) {
      Log.w(TAG, "Could not prefill the current badge grant", e);
    }

    final Spinner tierSelector = new Spinner(this);
    String[] tierNames = getResources().getStringArray(R.array.badge_tiers);
    ArrayAdapter<String> tierAdapter =
        new ArrayAdapter<String>(this, 0, tierNames) {
          @Override
          public View getView(int position, View convertView, ViewGroup parent) {
            return createBadgeTierRow(getItem(position), false);
          }

          @Override
          public View getDropDownView(int position, View convertView, ViewGroup parent) {
            return createBadgeTierRow(getItem(position), true);
          }
        };
    tierSelector.setAdapter(tierAdapter);
    tierSelector.setSelection(Math.max(0, tierAdapter.getPosition(initialTier)));
    tierSelector.setPrompt(getString(R.string.badge_tier_hint));

    final EditText durationInput = new EditText(this);
    durationInput.setSingleLine(true);
    durationInput.setInputType(InputType.TYPE_CLASS_NUMBER);
    durationInput.setHint(R.string.badge_duration_hint);
    durationInput.setText(String.valueOf(initialDurationDays));

    LinearLayout form = new LinearLayout(this);
    form.setOrientation(LinearLayout.VERTICAL);
    float density = getResources().getDisplayMetrics().density;
    int pad = Math.round(24 * density);
    form.setPadding(pad, Math.round(16 * density), pad, 0);
    LinearLayout tierRow = new LinearLayout(this);
    tierRow.setOrientation(LinearLayout.HORIZONTAL);
    tierRow.setGravity(Gravity.CENTER_VERTICAL);
    TextView tierLabel = new TextView(this);
    tierLabel.setText(R.string.badge_tier_hint);
    tierRow.addView(
        tierLabel,
        new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    LinearLayout.LayoutParams spinnerParams =
        new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    spinnerParams.leftMargin = Math.round(12 * density);
    tierRow.addView(tierSelector, spinnerParams);
    form.addView(tierRow);
    LinearLayout.LayoutParams durationParams =
        new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    durationParams.topMargin = Math.round(8 * density);
    form.addView(durationInput, durationParams);

    new AlertDialog.Builder(this)
        .setTitle(R.string.badge_give_title)
        .setView(form)
        .setNegativeButton(android.R.string.cancel, null)
        .setPositiveButton(
            android.R.string.ok,
            (dialog, which) -> {
              String tier = tierSelector.getSelectedItem().toString();
              try {
                int durationDays = Integer.parseInt(durationInput.getText().toString().trim());
                if (tier.isEmpty() || durationDays < 1 || durationDays > 36500) {
                  Toast.makeText(this, R.string.badge_give_error, Toast.LENGTH_LONG).show();
                  return;
                }
                Rpc badgeRpc = DcHelper.getRpc(this);
                int accountId = badgeRpc.getSelectedAccountId();
                String recipientFingerprint = badgeRpc.getContactFingerprint(accountId, contactId);
                if (TextUtils.isEmpty(recipientFingerprint)) {
                  Toast.makeText(this, R.string.badge_give_error, Toast.LENGTH_LONG).show();
                  return;
                }
                long expiresAt = System.currentTimeMillis() / 1000L + durationDays * 86400L;
                JSONObject payload = new JSONObject();
                payload.put("id", recipientFingerprint);
                payload.put("tier", tier);
                payload.put("expires_at", expiresAt);
                badgeRpc.sendBadge(accountId, contactId, payload.toString());
                SupporterBadgeCache.invalidate(this, accountId, contactId);
                Toast.makeText(this, R.string.badge_give_sent, Toast.LENGTH_LONG).show();
              } catch (Exception e) {
                Log.e(TAG, "Could not issue supporter badge", e);
                Toast.makeText(this, R.string.badge_give_error, Toast.LENGTH_LONG).show();
              }
            })
        .show();
  }

  private void onNotifyOnOff() {
    if (dcContext.getChat(chatId).isMuted()) {
      setMuted(0);
    } else {
      MuteDialog.show(this, this::setMuted);
    }
  }

  private void setMuted(final long duration) {
    if (chatId != 0) {
      dcContext.setChatMuteDuration(chatId, duration);
    }
  }

  private void onSoundSettings() {
    Uri current = Prefs.getChatRingtone(this, dcContext.getAccountId(), chatId);
    Uri defaultUri = Prefs.getNotificationRingtone(this);

    if (current == null) current = Settings.System.DEFAULT_NOTIFICATION_URI;
    else if (current.toString().isEmpty()) current = null;

    Intent intent = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER);
    intent.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true);
    intent.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true);
    intent.putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, defaultUri);
    intent.putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION);
    intent.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, current);

    startActivityForResult(intent, REQUEST_CODE_PICK_RINGTONE);
  }

  private void onVibrateSettings() {
    int checkedItem = Prefs.getChatVibrate(this, dcContext.getAccountId(), chatId).getId();
    int[] selectedChoice = new int[] {checkedItem};
    new AlertDialog.Builder(this)
        .setTitle(R.string.pref_vibrate)
        .setSingleChoiceItems(
            R.array.recipient_vibrate_entries,
            checkedItem,
            (dialog, which) -> selectedChoice[0] = which)
        .setPositiveButton(
            R.string.ok,
            (dialog, which) ->
                Prefs.setChatVibrate(
                    this,
                    dcContext.getAccountId(),
                    chatId,
                    Prefs.VibrateState.fromId(selectedChoice[0])))
        .setNegativeButton(R.string.cancel, null)
        .show();
  }

  public void onEnlargeAvatar() {
    String profileImagePath;
    String title;
    Uri profileImageUri;
    boolean enlargeAvatar = true;
    if (chatId != 0) {
      DcChat dcChat = dcContext.getChat(chatId);
      profileImagePath = dcChat.getProfileImage();
      title = dcChat.getName();
      enlargeAvatar = dcChat.isEncrypted() && !dcChat.isSelfTalk() && !dcChat.isDeviceTalk();
    } else {
      DcContact dcContact = dcContext.getContact(contactId);
      profileImagePath = dcContact.getProfileImage();
      title = dcContact.getDisplayName();
    }

    File file = new File(profileImagePath);

    if (enlargeAvatar && file.exists()) {
      profileImageUri = Uri.fromFile(file);
      String type = "image/" + profileImagePath.substring(profileImagePath.lastIndexOf(".") + 1);

      Intent intent = new Intent(this, MediaPreviewActivity.class);
      intent.setDataAndType(profileImageUri, type);
      intent.putExtra(MediaPreviewActivity.ACTIVITY_TITLE_EXTRA, title);
      intent.putExtra( // show edit-button, if the user is allowed to edit the name/avatar
          MediaPreviewActivity.EDIT_AVATAR_CHAT_ID,
          (isAdmin && chatIsMultiUser && !chatIsInBroadcast && !chatIsMailingList) ? chatId : 0);
      startActivity(intent);
    } else if (chatIsMultiUser) {
      onEditName();
    }
  }

  private void onEditName() {
    if (chatIsMultiUser) {
      DcChat dcChat = dcContext.getChat(chatId);
      if (chatIsMailingList || dcChat.canSend()) {
        Intent intent = new Intent(this, GroupCreateActivity.class);
        intent.putExtra(GroupCreateActivity.EDIT_GROUP_CHAT_ID, chatId);
        startActivity(intent);
      }
    } else {
      int accountId = dcContext.getAccountId();
      DcContact dcContact = dcContext.getContact(contactId);

      String authName = dcContact.getAuthName();
      if (TextUtils.isEmpty(authName)) {
        authName = getString(R.string.unnamed);
      }

      View gl = View.inflate(this, R.layout.single_line_input, null);
      EditText inputField = gl.findViewById(R.id.input_field);
      inputField.setText(dcContact.getName());
      inputField.setSelection(inputField.getText().length());
      inputField.setHint(getString(R.string.edit_name_placeholder, authName));

      new AlertDialog.Builder(this)
          .setTitle(R.string.menu_edit_name)
          .setMessage(getString(R.string.edit_name_explain, authName))
          .setView(gl)
          .setPositiveButton(
              android.R.string.ok,
              (dialog, whichButton) -> {
                String newName = inputField.getText().toString();
                try {
                  rpc.changeContactName(accountId, contactId, newName);
                } catch (RpcException e) {
                  e.printStackTrace();
                }
              })
          .setNegativeButton(android.R.string.cancel, null)
          .setCancelable(false)
          .show();
    }
  }

  private void onShare() {
    Intent composeIntent = new Intent();
    DcContact dcContact = dcContext.getContact(contactId);
    if (dcContact.isKeyContact()) {
      try {
        byte[] vcard =
            rpc.makeVcard(rpc.getSelectedAccountId(), Collections.singletonList(contactId))
                .getBytes();
        Uri vcardUri =
            PersistentBlobProvider.getInstance().create(this, vcard, "text/vcard", "contact.vcf");
        ArrayList<Uri> uris = new ArrayList<>();
        uris.add(vcardUri);
        ShareUtil.setSharedUris(composeIntent, uris);
      } catch (RpcException e) {
        Log.e(TAG, "Failed to create vCard for sharing contactId=" + contactId, e);
      }
    } else {
      ShareUtil.setSharedText(composeIntent, dcContact.getAddr());
    }
    ConversationListRelayingActivity.start(this, composeIntent);
  }

  private void onEncrInfo() {
    String infoStr =
        isContactProfile()
            ? dcContext.getContactEncrInfo(contactId)
            : dcContext.getChatEncrInfo(chatId);
    AlertDialog dialog =
        new AlertDialog.Builder(this)
            .setMessage(infoStr)
            .setPositiveButton(android.R.string.ok, null)
            .show();
    TextView messageView = dialog.findViewById(android.R.id.message);
    if (messageView != null) {
      messageView.setTextIsSelectable(true);
    }
  }

  private void onBlockContact() {
    DcContact dcContact = dcContext.getContact(contactId);
    if (dcContact.isBlocked()) {
      new AlertDialog.Builder(this)
          .setMessage(R.string.ask_unblock_contact)
          .setCancelable(true)
          .setNegativeButton(android.R.string.cancel, null)
          .setPositiveButton(
              R.string.menu_unblock_contact,
              (dialog, which) -> {
                dcContext.blockContact(contactId, 0);
              })
          .show();
    } else {
      AlertDialog dialog =
          new AlertDialog.Builder(this)
              .setMessage(R.string.ask_block_contact)
              .setCancelable(true)
              .setNegativeButton(android.R.string.cancel, null)
              .setPositiveButton(
                  R.string.menu_block_contact,
                  (d, which) -> {
                    dcContext.blockContact(contactId, 1);
                  })
              .show();
      Util.redPositiveButton(dialog);
    }
  }

  private void onClone() {
    Intent intent = new Intent(this, GroupCreateActivity.class);
    intent.putExtra(GroupCreateActivity.CLONE_CHAT_EXTRA, chatId);
    startActivity(intent);
  }

  @Override
  public void onActivityResult(int requestCode, int resultCode, Intent data) {
    super.onActivityResult(requestCode, resultCode, data);
    if (requestCode == REQUEST_CODE_PICK_RINGTONE
        && resultCode == Activity.RESULT_OK
        && data != null) {
      Uri value = data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
      Uri defaultValue = Prefs.getNotificationRingtone(this);

      if (defaultValue.equals(value)) value = null;
      else if (value == null) value = Uri.EMPTY;

      Prefs.setChatRingtone(this, dcContext.getAccountId(), chatId, value);
    }
  }
}
