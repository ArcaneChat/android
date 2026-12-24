package org.thoughtcrime.securesms;

import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.text.InputType;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.Toolbar;
import com.b44t.messenger.DcContact;
import com.b44t.messenger.DcContext;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import org.thoughtcrime.securesms.community.CommunityBadgeDelivery;
import org.thoughtcrime.securesms.community.CommunityBadgeProtocol;
import org.thoughtcrime.securesms.community.CommunityBadgeProtocol.Authority;
import org.thoughtcrime.securesms.community.CommunityBadgeProtocol.Statement;
import org.thoughtcrime.securesms.community.CommunityBadgeStore;
import org.thoughtcrime.securesms.community.CommunityIssuerKeys;
import org.thoughtcrime.securesms.community.CommunityMigration;
import org.thoughtcrime.securesms.community.CommunityTransport;
import org.thoughtcrime.securesms.connect.DcHelper;
import org.thoughtcrime.securesms.util.DynamicNoActionBarTheme;
import org.thoughtcrime.securesms.util.ScreenLockUtil;
import org.thoughtcrime.securesms.util.ViewUtil;

public class CommunityBadgesActivity extends PassphraseRequiredActionBarActivity {

  public static final String CONTACT_ID = "community_contact_id";
  public static final String ACCOUNT_ID = "community_account_id";
  private final ExecutorService worker = Executors.newSingleThreadExecutor();
  private final Handler handler = new Handler(Looper.getMainLooper());
  private final Runnable refreshTask = this::refresh;
  private ScreenLockUtil.AuthorizedRunner authorizedRunner;
  private DcContext account;
  private CommunityBadgeStore store;
  private LinearLayout content;
  private View progress;
  private String self;
  private String subject;
  private int contactId;
  private boolean busy;
  private boolean authorizing;
  private boolean resumed;

  @Override
  protected void onPreCreate() {
    dynamicTheme = new DynamicNoActionBarTheme();
    super.onPreCreate();
  }

  @Override
  protected void onCreate(Bundle state, boolean ready) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
      Toast.makeText(this, R.string.cb_requires_android, Toast.LENGTH_LONG).show();
      finish();
      return;
    }
    authorizedRunner = new ScreenLockUtil.AuthorizedRunner(this);
    account = DcHelper.getContext(this);
    if (getIntent().getIntExtra(ACCOUNT_ID, account.getAccountId()) != account.getAccountId()) {
      finish();
      return;
    }
    contactId = getIntent().getIntExtra(CONTACT_ID, DcContact.DC_CONTACT_ID_SELF);
    if (contactId != DcContact.DC_CONTACT_ID_SELF
        && contactId <= DcContact.DC_CONTACT_ID_LAST_SPECIAL) {
      finish();
      return;
    }
    setContentView(R.layout.community_badges_activity);
    setSupportActionBar((Toolbar) findViewById(R.id.toolbar));
    if (getSupportActionBar() != null) {
      getSupportActionBar().setTitle(R.string.cb_title);
      getSupportActionBar().setDisplayHomeAsUpEnabled(true);
    }
    content = findViewById(R.id.community_content);
    progress = findViewById(R.id.community_progress);
    ViewUtil.applyWindowInsets(findViewById(R.id.community_scroll));
    work(
        () -> {
          self =
              CommunityBadgeProtocol.fingerprint(
                  account.getContact(DcContact.DC_CONTACT_ID_SELF).getFingerprint());
          subject =
              CommunityBadgeProtocol.fingerprint(account.getContact(contactId).getFingerprint());
          store = new CommunityBadgeStore(getApplicationContext(), self);
          return snapshot();
        },
        this::render);
  }

  @Override
  public boolean onSupportNavigateUp() {
    finish();
    return true;
  }

  @Override
  protected void onResume() {
    super.onResume();
    resumed = true;
    if (account != null && !sameAccount()) {
      finish();
      return;
    }
    refresh();
  }

  @Override
  protected void onPause() {
    resumed = false;
    handler.removeCallbacks(refreshTask);
    super.onPause();
  }

  @Override
  protected void onDestroy() {
    handler.removeCallbacksAndMessages(null);
    worker.shutdown();
    super.onDestroy();
  }

  private boolean sameAccount() {
    return account != null && DcHelper.getContext(this).getAccountId() == account.getAccountId();
  }

  private void checkSession() {
    if (!sameAccount()) throw new IllegalStateException("Profile changed");
    if (self != null
        && !self.equals(
            CommunityBadgeProtocol.fingerprint(
                account.getContact(DcContact.DC_CONTACT_ID_SELF).getFingerprint()))) {
      throw new IllegalStateException("Profile identity changed");
    }
    if (subject != null
        && !subject.equals(
            CommunityBadgeProtocol.fingerprint(account.getContact(contactId).getFingerprint()))) {
      throw new IllegalStateException("Contact identity changed");
    }
  }

  private <T> void work(Callable<T> operation, Consumer<T> success) {
    if (busy || isFinishing() || isDestroyed()) return;
    busy = true;
    progress.setVisibility(View.VISIBLE);
    worker.execute(
        () -> {
          try {
            checkSession();
            T value = operation.call();
            handler.post(
                () -> {
                  busy = false;
                  if (isFinishing() || isDestroyed()) return;
                  progress.setVisibility(View.GONE);
                  if (!sameAccount()) {
                    finish();
                    return;
                  }
                  success.accept(value);
                });
          } catch (Exception e) {
            handler.post(
                () -> {
                  busy = false;
                  if (isFinishing() || isDestroyed()) return;
                  progress.setVisibility(View.GONE);
                  if (!sameAccount()) {
                    finish();
                    return;
                  }
                  Toast.makeText(this, R.string.cb_operation_failed, Toast.LENGTH_LONG).show();
                });
          }
        });
  }

  private void authorize(Runnable action) {
    if (busy || authorizing) return;
    authorizing = true;
    authorizedRunner.run(
        getString(R.string.cb_title),
        getString(R.string.cb_authorize),
        () -> {
          authorizing = false;
          action.run();
        },
        () -> authorizing = false);
  }

  private static final class Entry {

    Authority authority;
    Statement statement;
  }

  private static final class Snapshot {

    boolean syncEnabled;
    boolean autoDelivery;
    int pendingDelivery;
    boolean frozen;
    String lastRotation;

    String contactName;
    Authority issuer;
    String lastIssued;
    List<Entry> entries = new ArrayList<>();
  }

  private Snapshot snapshot() throws Exception {
    checkSession();
    Snapshot value = new Snapshot();
    value.contactName = account.getContact(contactId).getDisplayName();
    value.issuer = store.issuer();
    value.syncEnabled = store.syncEnabled();
    value.autoDelivery = store.autoDeliveryEnabled();
    value.pendingDelivery = store.pendingUpdates().size();
    value.frozen = store.issuerFrozen();
    value.lastRotation = store.lastRotation();
    value.lastIssued = store.issued(subject);
    long now = System.currentTimeMillis() / 1000L;
    for (Authority authority : store.authorities()) {
      Entry entry = new Entry();
      entry.authority = authority;
      entry.statement = store.statement(authority, subject, now);
      value.entries.add(entry);
    }
    return value;
  }

  private void refresh() {
    handler.removeCallbacks(refreshTask);
    if (store != null && content != null && resumed) work(this::snapshot, this::render);
  }

  private void render(Snapshot value) {
    content.removeAllViews();
    text(content, getString(R.string.cb_experimental));
    text(content, getString(R.string.cb_scope));
    text(content, value.contactName);
    text(content, subject).setTextIsSelectable(true);
    button(content, R.string.cb_import_authority, this::importAuthority);
    button(content, R.string.cb_import_statement, this::importStatement);
    text(content, getString(R.string.cb_auto_updates));
    button(
        content,
        R.string.cb_rescan,
        () -> {
          CommunityBadgeDelivery.refresh(this, account.getAccountId());
          Toast.makeText(this, R.string.cb_scan_queued, Toast.LENGTH_LONG).show();
        });
    button(
        content,
        value.syncEnabled ? R.string.cb_sync_disable : R.string.cb_sync_enable,
        () ->
            new AlertDialog.Builder(this)
                .setTitle(R.string.cb_sync_enable)
                .setMessage(R.string.cb_sync_warning)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(
                    android.R.string.ok,
                    (dialog, which) ->
                        work(
                            () -> {
                              store.enableSync(!value.syncEnabled);
                              CommunityBadgeDelivery.refresh(this, account.getAccountId());
                              return snapshot();
                            },
                            this::render))
                .show());
    button(content, R.string.cb_import_rotation, this::importRotation);
    if (self.equals(subject)) {
      if (value.issuer == null)
        button(content, R.string.cb_migration_prepare, this::prepareMigration);
      else if (!value.frozen)
        button(content, R.string.cb_migration_approve, this::approveMigration);
    }
    text(content, getString(R.string.cb_trusted_title));
    if (value.entries.isEmpty()) text(content, getString(R.string.cb_no_authorities));
    long now = System.currentTimeMillis() / 1000L;
    long delay = 60000L;
    for (Entry entry : value.entries) {
      Authority authority = entry.authority;
      text(content, getString(R.string.cb_accepted_community, authority.name));
      text(content, authority.id).setTextIsSelectable(true);
      Statement statement = entry.statement;
      if (statement == null) {
        text(content, getString(R.string.cb_no_statement));
      } else {
        int status =
            statement.revoked
                ? R.string.cb_revoked
                : statement.isVisible(now) ? R.string.cb_active : R.string.cb_inactive;
        text(content, getString(status));
        if (!statement.revoked) {
          text(
              content,
              getString(
                  R.string.cb_badge_details,
                  badgeLabel(statement.badge),
                  DateFormat.getDateTimeInstance().format(new Date(statement.expiresAt * 1000L))));
          long boundary = statement.issuedAt > now ? statement.issuedAt : statement.expiresAt;
          if (boundary > now) delay = Math.min(delay, (boundary - now) * 1000L);
        }
        button(content, R.string.cb_share_statement, () -> output(statement.token));
      }
      button(
          content,
          R.string.cb_export_authority,
          () -> {
            try {
              output(authority.exportCard());
            } catch (Exception e) {
              Toast.makeText(this, R.string.cb_operation_failed, Toast.LENGTH_LONG).show();
            }
          });
      button(
          content,
          R.string.cb_distrust,
          () ->
              new AlertDialog.Builder(this)
                  .setTitle(R.string.cb_distrust)
                  .setMessage(getString(R.string.cb_distrust_warning, authority.name))
                  .setNegativeButton(android.R.string.cancel, null)
                  .setPositiveButton(
                      android.R.string.ok,
                      (dialog, which) ->
                          work(
                              () -> {
                                store.distrust(authority.id);
                                return snapshot();
                              },
                              this::render))
                  .show());
    }
    text(content, getString(R.string.cb_issuer_title));
    if (value.issuer == null) {
      button(content, R.string.cb_configure_issuer, this::configureIssuer);
    } else {
      text(content, value.issuer.name);
      text(content, value.issuer.id).setTextIsSelectable(true);
      button(
          content,
          R.string.cb_export_authority,
          () -> {
            try {
              output(value.issuer.exportCard());
            } catch (Exception e) {
              Toast.makeText(this, R.string.cb_operation_failed, Toast.LENGTH_LONG).show();
            }
          });
      if (value.frozen) text(content, getString(R.string.cb_issuer_frozen));
      if (value.lastRotation != null)
        button(
            content,
            R.string.cb_export_rotation,
            () -> output(CommunityTransport.ROTATION + value.lastRotation));
      text(content, getString(R.string.cb_delivery_pending, value.pendingDelivery));
      if (!value.frozen) {
        button(
            content,
            value.autoDelivery ? R.string.cb_delivery_disable : R.string.cb_delivery_enable,
            () ->
                new AlertDialog.Builder(this)
                    .setTitle(R.string.cb_delivery_enable)
                    .setMessage(R.string.cb_delivery_warning)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(
                        android.R.string.ok,
                        (unused, which) ->
                            authorize(
                                () ->
                                    work(
                                        () -> {
                                          store.enableAutoDelivery(!value.autoDelivery);
                                          CommunityBadgeDelivery.refresh(
                                              this, account.getAccountId());
                                          return snapshot();
                                        },
                                        this::render)))
                    .show());
        button(content, R.string.cb_grant, () -> grant(value.issuer));
        button(
            content,
            R.string.cb_revoke,
            () ->
                new AlertDialog.Builder(this)
                    .setTitle(R.string.cb_revoke)
                    .setMessage(R.string.cb_revoke_warning)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(
                        android.R.string.ok,
                        (dialog, which) -> authorize(() -> issue(value.issuer, "", true, 0, null)))
                    .show());
      }
      if (value.lastIssued != null) {
        button(content, R.string.cb_last_issued, () -> output(value.lastIssued));
      }
    }
    if (resumed) handler.postDelayed(refreshTask, Math.max(1L, delay));
  }

  private String badgeLabel(String badge) {
    int position = CommunityBadgeProtocol.BADGES.indexOf(badge);
    return getResources().getStringArray(R.array.community_badge_labels)[position];
  }

  private void configureIssuer() {
    input(
        R.string.cb_configure_issuer,
        R.string.cb_setup_warning,
        60,
        (name, dialog) -> {
          if (name.trim().isEmpty()) return;
          authorize(
              () ->
                  work(
                      () -> {
                        Authority authority = CommunityIssuerKeys.create(name, self);
                        store.configureIssuer(authority);
                        return snapshot();
                      },
                      value -> {
                        dialog.dismiss();
                        render(value);
                      }));
        });
  }

  private void importAuthority() {
    input(
        R.string.cb_import_authority,
        R.string.cb_paste_authority,
        4096,
        (card, inputDialog) ->
            work(
                () -> CommunityBadgeProtocol.importAuthority(card.trim()),
                authority -> {
                  inputDialog.dismiss();
                  LinearLayout form = column();
                  text(
                      form,
                      getString(
                          R.string.cb_trust_warning,
                          authority.name,
                          authority.id,
                          authority.profile));
                  CheckBox compared = new CheckBox(this);
                  compared.setText(R.string.cb_compared);
                  form.addView(compared);
                  AlertDialog confirm =
                      new AlertDialog.Builder(this)
                          .setTitle(R.string.cb_accept_authority)
                          .setView(scroll(form))
                          .setNegativeButton(android.R.string.cancel, null)
                          .setPositiveButton(R.string.cb_accept_authority, null)
                          .create();
                  confirm.setOnShowListener(
                      unused ->
                          confirm
                              .getButton(AlertDialog.BUTTON_POSITIVE)
                              .setOnClickListener(
                                  v -> {
                                    if (!compared.isChecked()) {
                                      compared.setError(getString(R.string.cb_comparison_required));
                                      return;
                                    }
                                    work(
                                        () -> {
                                          store.trust(authority);
                                          CommunityBadgeDelivery.refresh(
                                              this, account.getAccountId());
                                          return snapshot();
                                        },
                                        value -> {
                                          confirm.dismiss();
                                          render(value);
                                        });
                                  }));
                  confirm.show();
                }));
  }

  private void importStatement() {
    input(
        R.string.cb_import_statement,
        R.string.cb_paste_statement,
        CommunityBadgeProtocol.MAX_WIRE_CHARS + CommunityTransport.BADGE.length(),
        (token, dialog) ->
            work(
                () -> {
                  String wire = token.trim();
                  if (wire.startsWith(CommunityTransport.BADGE))
                    wire = wire.substring(CommunityTransport.BADGE.length()).trim();
                  String issuer = CommunityBadgeProtocol.issuerForLookup(wire);
                  Authority authority = null;
                  for (Authority candidate : store.authorities()) {
                    if (candidate.id.equals(issuer)) authority = candidate;
                  }
                  if (authority == null)
                    throw new IllegalArgumentException("Authority not accepted");
                  Statement statement =
                      CommunityBadgeProtocol.verify(
                          wire, authority, System.currentTimeMillis() / 1000L);
                  if (!subject.equals(statement.subject))
                    throw new IllegalArgumentException("Different profile");
                  store.accept(wire, System.currentTimeMillis() / 1000L);
                  CommunityBadgeDelivery.refresh(this, account.getAccountId());
                  return snapshot();
                },
                value -> {
                  dialog.dismiss();
                  render(value);
                }));
  }

  private void grant(Authority authority) {
    LinearLayout form = column();
    text(form, getString(R.string.cb_grant_warning, authority.name));
    Spinner badge = new Spinner(this);
    badge.setAdapter(
        new ArrayAdapter<>(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            getResources().getStringArray(R.array.community_badge_labels)));
    form.addView(badge);
    EditText days = new EditText(this);
    days.setInputType(InputType.TYPE_CLASS_NUMBER);
    days.setHint(R.string.cb_days);
    days.setText("30");
    days.setFilters(new InputFilter[] {new InputFilter.LengthFilter(4)});
    form.addView(days);
    AlertDialog dialog =
        new AlertDialog.Builder(this)
            .setTitle(R.string.cb_grant)
            .setView(scroll(form))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.cb_grant, null)
            .create();
    dialog.setOnShowListener(
        unused ->
            dialog
                .getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(
                    v -> {
                      int duration;
                      try {
                        duration = Integer.parseInt(days.getText().toString());
                      } catch (NumberFormatException e) {
                        duration = 0;
                      }
                      if (duration < 1 || duration > 365) {
                        days.setError(getString(R.string.cb_days));
                        return;
                      }
                      int selectedDays = duration;
                      String selectedBadge =
                          CommunityBadgeProtocol.BADGES.get(badge.getSelectedItemPosition());
                      authorize(() -> issue(authority, selectedBadge, false, selectedDays, dialog));
                    }));
    dialog.show();
  }

  private static final class Emission {
    final String token;
    final boolean automatic;

    Emission(String token, boolean automatic) {
      this.token = token;
      this.automatic = automatic;
    }
  }

  private void issue(
      Authority authority, String badge, boolean revoke, int days, AlertDialog dialog) {
    work(
        () -> {
          long now = System.currentTimeMillis() / 1000L;
          String token =
              store.issueForContact(
                  authority.id, subject, contactId, badge, revoke, now, now + days * 86400L);
          CommunityBadgeDelivery.refresh(this, account.getAccountId());
          return new Emission(token, store.autoDeliveryEnabled());
        },
        result -> {
          if (dialog != null) dialog.dismiss();
          refresh();
          if (result.automatic) {
            Toast.makeText(this, R.string.cb_delivery_queued, Toast.LENGTH_LONG).show();
            return;
          }
          String token = result.token;
          new AlertDialog.Builder(this)
              .setTitle(R.string.cb_send_update)
              .setMessage(R.string.cb_send_warning)
              .setNegativeButton(R.string.cb_share, (unused, which) -> output(token))
              .setPositiveButton(
                  R.string.cb_send_update,
                  (unused, which) ->
                      work(
                          () -> {
                            CommunityBadgeDelivery.sendToContact(
                                account, contactId, subject, CommunityTransport.BADGE + token);
                            return snapshot();
                          },
                          this::render))
              .show();
        });
  }

  private void prepareMigration() {
    input(
        R.string.cb_migration_prepare,
        R.string.cb_migration_prepare_warning,
        4096,
        (wire, dialog) ->
            authorize(
                () ->
                    work(
                        () -> {
                          Authority previous = CommunityBadgeProtocol.importAuthority(wire.trim());
                          String request =
                              store.prepareMigration(previous, System.currentTimeMillis() / 1000L);
                          return CommunityMigration.verifyRequest(
                              request, previous, System.currentTimeMillis() / 1000L, true);
                        },
                        request -> {
                          dialog.dismiss();
                          output(CommunityTransport.REQUEST + request.token, request.successor.id);
                        })));
  }

  private void approveMigration() {
    input(
        R.string.cb_migration_approve,
        R.string.cb_migration_approve_warning,
        8192,
        (wire, dialog) ->
            work(
                () -> {
                  String request =
                      wire.startsWith(CommunityTransport.REQUEST)
                          ? wire.substring(CommunityTransport.REQUEST.length()).trim()
                          : wire.trim();
                  CommunityMigration.Request parsed =
                      CommunityMigration.verifyRequest(
                          request, store.issuer(), System.currentTimeMillis() / 1000L, true);
                  return parsed;
                },
                request ->
                    new AlertDialog.Builder(this)
                        .setTitle(R.string.cb_migration_approve)
                        .setMessage(getString(R.string.cb_migration_compare, request.successor.id))
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(
                            android.R.string.ok,
                            (unused, which) ->
                                authorize(
                                    () ->
                                        work(
                                            () -> {
                                              String token =
                                                  store.approveMigration(
                                                      request.token,
                                                      System.currentTimeMillis() / 1000L);
                                              CommunityBadgeDelivery.refresh(
                                                  this, account.getAccountId());
                                              return CommunityTransport.ROTATION + token;
                                            },
                                            token -> {
                                              dialog.dismiss();
                                              output(token);
                                              refresh();
                                            })))
                        .show()));
  }

  private void importRotation() {
    input(
        R.string.cb_import_rotation,
        R.string.cb_rotation_warning,
        16384,
        (wire, dialog) ->
            work(
                () -> {
                  String token =
                      wire.startsWith(CommunityTransport.ROTATION)
                          ? wire.substring(CommunityTransport.ROTATION.length()).trim()
                          : wire.trim();
                  store.applyRotation(token, System.currentTimeMillis() / 1000L);
                  CommunityBadgeDelivery.refresh(this, account.getAccountId());
                  return snapshot();
                },
                value -> {
                  dialog.dismiss();
                  render(value);
                }));
  }

  private interface InputAction {
    void submit(String value, AlertDialog dialog);
  }

  private void input(int title, int explanation, int maxLength, InputAction action) {
    LinearLayout form = column();
    text(form, getString(explanation));
    EditText input = new EditText(this);
    input.setHint(title);
    input.setInputType(
        InputType.TYPE_CLASS_TEXT
            | InputType.TYPE_TEXT_FLAG_MULTI_LINE
            | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
    input.setMaxLines(6);
    input.setFilters(new InputFilter[] {new InputFilter.LengthFilter(maxLength)});
    form.addView(input);
    AlertDialog dialog =
        new AlertDialog.Builder(this)
            .setTitle(title)
            .setView(scroll(form))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok, null)
            .create();
    dialog.setOnShowListener(
        unused ->
            dialog
                .getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> action.submit(input.getText().toString(), dialog)));
    dialog.show();
  }

  private void output(String data) {
    output(data, null);
  }

  private void output(String data, String identity) {
    String wire =
        data.startsWith("{") || data.startsWith("community-")
            ? data
            : CommunityTransport.BADGE + data;
    ScrollView scroll = new ScrollView(this);
    LinearLayout body = column();
    text(body, getString(R.string.cb_share_warning));
    if (identity != null) text(body, identity).setTextIsSelectable(true);
    TextView encoded = text(body, wire);
    encoded.setTextIsSelectable(true);
    scroll.addView(body);
    new AlertDialog.Builder(this)
        .setTitle(R.string.cb_export_title)
        .setView(scroll)
        .setNegativeButton(android.R.string.ok, null)
        .setPositiveButton(
            R.string.cb_share,
            (dialog, which) -> {
              Intent intent = new Intent(Intent.ACTION_SEND);
              intent.setType("text/plain");
              intent.putExtra(Intent.EXTRA_TEXT, wire);
              startActivity(Intent.createChooser(intent, getString(R.string.cb_share)));
            })
        .show();
  }

  private ScrollView scroll(View view) {
    ScrollView scroll = new ScrollView(this);
    scroll.addView(view);
    return scroll;
  }

  private LinearLayout column() {
    LinearLayout layout = new LinearLayout(this);
    layout.setOrientation(LinearLayout.VERTICAL);
    int padding = Math.round(16 * getResources().getDisplayMetrics().density);
    layout.setPadding(padding, padding, padding, padding);
    return layout;
  }

  private TextView text(LinearLayout parent, String value) {
    TextView view = new TextView(this);
    view.setText(value);
    view.setTextSize(16);
    view.setPadding(0, 8, 0, 8);
    parent.addView(view);
    return view;
  }

  private void button(LinearLayout parent, int title, Runnable action) {
    Button button = new Button(this);
    button.setText(title);
    button.setMinHeight(Math.round(48 * getResources().getDisplayMetrics().density));
    button.setOnClickListener(
        v -> {
          if (!busy) action.run();
        });
    parent.addView(button);
  }
}
