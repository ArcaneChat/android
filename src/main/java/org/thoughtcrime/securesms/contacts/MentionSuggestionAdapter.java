package org.thoughtcrime.securesms.contacts;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.b44t.messenger.DcContact;
import com.b44t.messenger.DcContext;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.thoughtcrime.securesms.R;
import org.thoughtcrime.securesms.connect.DcHelper;
import org.thoughtcrime.securesms.mms.GlideRequests;
import org.thoughtcrime.securesms.util.MentionRenderer;

/** Contact rows shown while composing an @mention. */
public final class MentionSuggestionAdapter extends BaseAdapter {
  private static final long FILTER_DEBOUNCE_MILLIS = 120;

  private DcContext dcContext;
  private final GlideRequests glideRequests;
  private final LayoutInflater inflater;
  private final Handler mainHandler = new Handler(Looper.getMainLooper());
  private final ScheduledExecutorService searchExecutor =
      Executors.newSingleThreadScheduledExecutor();
  private final AtomicInteger filterGeneration = new AtomicInteger();
  private final Object searchLock = new Object();
  private final List<Integer> shownContactIds = new ArrayList<>();
  private final Map<Integer, Boolean> mentionableContactCache = new HashMap<>();

  private int[] memberContactIds = new int[0];
  private Set<Integer> memberContactIdSet = new HashSet<>();
  @Nullable private ScheduledFuture<?> scheduledSearch;

  public MentionSuggestionAdapter(@NonNull Context context, @NonNull GlideRequests glideRequests) {
    this.dcContext = DcHelper.getContext(context);
    this.glideRequests = glideRequests;
    this.inflater = LayoutInflater.from(context);
  }

  /** Stores only the chat's member IDs; contact records are loaded lazily for visible rows. */
  public void setMemberContactIds(int[] contactIds, @NonNull DcContext dcContext) {
    this.dcContext = dcContext;
    memberContactIds = Arrays.copyOf(contactIds, contactIds.length);
    mentionableContactCache.clear();
    memberContactIdSet = new HashSet<>();
    for (int id : memberContactIds) {
      if (id > 0) memberContactIdSet.add(id);
    }
  }

  /**
   * Filters names through Delta Chat core, then intersects the results with this chat's members.
   */
  public void filter(@NonNull String query) {
    filter(query, null);
  }

  public void filter(@NonNull String query, @Nullable Runnable onComplete) {
    if (searchExecutor.isShutdown()) return;
    final String normalizedQuery = query.trim();
    final int generation = filterGeneration.incrementAndGet();
    final int[] memberIdsSnapshot = Arrays.copyOf(memberContactIds, memberContactIds.length);
    final Set<Integer> memberSetSnapshot = new HashSet<>(memberContactIdSet);

    synchronized (searchLock) {
      if (scheduledSearch != null) scheduledSearch.cancel(false);
      scheduledSearch =
          searchExecutor.schedule(
              () -> {
                List<Integer> results = new ArrayList<>();
                try {
                  if (normalizedQuery.isEmpty()) {
                    for (int id : memberIdsSnapshot) {
                      if (id > 0 && id != DcContact.DC_CONTACT_ID_SELF) results.add(id);
                    }
                  } else {
                    int[] matchingContactIds =
                        dcContext.getContacts(DcContext.DC_GCL_ADD_SELF, normalizedQuery);
                    for (int id : matchingContactIds) {
                      if (id != DcContact.DC_CONTACT_ID_SELF && memberSetSnapshot.contains(id)) {
                        results.add(id);
                      }
                    }
                  }
                } catch (RuntimeException ignored) {
                  // If core can't complete a query, leave the suggestion list empty.
                }

                mainHandler.post(
                    () -> {
                      if (generation != filterGeneration.get()) return;
                      shownContactIds.clear();
                      shownContactIds.addAll(results);
                      notifyDataSetChanged();
                      if (onComplete != null) onComplete.run();
                    });
              },
              FILTER_DEBOUNCE_MILLIS,
              TimeUnit.MILLISECONDS);
    }
  }

  public void cancelPendingFilter() {
    filterGeneration.incrementAndGet();
    synchronized (searchLock) {
      if (scheduledSearch != null) scheduledSearch.cancel(false);
      scheduledSearch = null;
    }
  }

  public void shutdown() {
    cancelPendingFilter();
    searchExecutor.shutdownNow();
  }

  public int getContactId(int position) {
    return shownContactIds.get(position);
  }

  @Override
  public int getCount() {
    return shownContactIds.size();
  }

  @Override
  public Integer getItem(int position) {
    return getContactId(position);
  }

  @Override
  public long getItemId(int position) {
    return getContactId(position);
  }

  @Override
  public boolean areAllItemsEnabled() {
    return false;
  }

  @Override
  public boolean isEnabled(int position) {
    return isMentionable(getContactId(position));
  }

  private boolean isMentionable(int contactId) {
    Boolean cachedValue = mentionableContactCache.get(contactId);
    if (cachedValue != null) return cachedValue;
    String fingerprint = dcContext.getContact(contactId).getFingerprint();
    boolean mentionable = fingerprint != null && !fingerprint.isEmpty();
    mentionableContactCache.put(contactId, mentionable);
    return mentionable;
  }

  @Override
  public View getView(int position, View convertView, ViewGroup parent) {
    ContactSelectionListItem row;
    if (convertView instanceof ContactSelectionListItem) {
      row = (ContactSelectionListItem) convertView;
      row.unbind(glideRequests);
    } else {
      row =
          (ContactSelectionListItem)
              inflater.inflate(R.layout.contact_selection_list_item, parent, false);
    }

    int contactId = getContactId(position);
    DcContact contact = dcContext.getContact(contactId);
    row.setContact(
        glideRequests,
        contact,
        false,
        MentionRenderer.getContactDisplayName(dcContext, contactId),
        true);
    String fingerprint = contact.getFingerprint();
    boolean mentionable = fingerprint != null && !fingerprint.isEmpty();
    mentionableContactCache.put(contactId, mentionable);
    row.setEnabled(mentionable);
    row.setClickable(false);
    row.setFocusable(false);
    return row;
  }
}
