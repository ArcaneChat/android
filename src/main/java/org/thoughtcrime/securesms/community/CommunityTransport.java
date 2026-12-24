package org.thoughtcrime.securesms.community;

import static org.thoughtcrime.securesms.community.CommunityBadgeProtocol.*;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

public final class CommunityTransport {
  public static final String BADGE = "community-badge:v1\n";
  public static final String ROTATION = "community-rotation:v1\n";
  public static final String REQUEST = "community-migration-request:v1\n";
  public static final String UPDATES = "community-updates:v1\n";
  public static final String SYNC = "community-sync:v1\n";
  public static final int MAX_BATCH = 48000;
  public static final int MAX_ITEMS = 32;

  private CommunityTransport() {}

  public static final class Item {
    public final String kind;
    public final String data;

    public Item(String kind, String data) {
      require("badge".equals(kind) || "rotation".equals(kind), "item kind");
      require(
          data != null && data.length() <= ("badge".equals(kind) ? MAX_WIRE_CHARS : 16384),
          "item size");
      this.kind = kind;
      this.data = data;
    }
  }

  public static boolean isControl(String text) {
    return text != null
        && (text.startsWith(BADGE)
            || text.startsWith(ROTATION)
            || text.startsWith(UPDATES)
            || text.startsWith(SYNC));
  }

  public static List<Item> parse(String wire, String viewer, boolean selfChat) throws Exception {
    require(wire != null && wire.length() <= MAX_BATCH, "wire size");
    List<Item> result = new ArrayList<>();
    if (wire.startsWith(BADGE))
      result.add(new Item("badge", wire.substring(BADGE.length()).trim()));
    else if (wire.startsWith(ROTATION))
      result.add(new Item("rotation", wire.substring(ROTATION.length()).trim()));
    else {
      boolean sync = wire.startsWith(SYNC);
      require(sync || wire.startsWith(UPDATES), "wire type");
      require(!sync || selfChat, "sync requires own chat");
      JSONObject obj = object(wire.substring(sync ? SYNC.length() : UPDATES.length()), MAX_BATCH);
      if (sync) {
        fields(obj, "v", "profile", "items");
        require(fingerprint(viewer).equals(fingerprint(text(obj, "profile"))), "sync profile");
      } else fields(obj, "v", "items");
      require(number(obj, "v") == 1, "version");
      Object array = obj.get("items");
      require(array instanceof JSONArray && ((JSONArray) array).length() <= MAX_ITEMS, "items");
      for (int i = 0; i < ((JSONArray) array).length(); i++) {
        JSONObject item = ((JSONArray) array).getJSONObject(i);
        fields(item, "kind", "data");
        result.add(new Item(text(item, "kind"), text(item, "data")));
      }
    }
    return result;
  }

  public static String updates(List<Item> items) throws Exception {
    require(items.size() <= MAX_ITEMS, "items");
    String result = UPDATES + payload(items, null).toString();
    require(result.length() <= MAX_BATCH, "batch size");
    return result;
  }

  public static List<String> syncBatches(String viewer, List<Item> items) throws Exception {
    List<String> batches = new ArrayList<>();
    List<Item> pending = new ArrayList<>();
    for (Item item : items) {
      pending.add(item);
      if (pending.size() > MAX_ITEMS
          || SYNC.length() + payload(pending, viewer).toString().length() > MAX_BATCH) {
        pending.remove(pending.size() - 1);
        require(!pending.isEmpty(), "single item size");
        batches.add(SYNC + payload(pending, viewer).toString());
        pending.clear();
        pending.add(item);
      }
    }
    if (!pending.isEmpty()) batches.add(SYNC + payload(pending, viewer).toString());
    return batches;
  }

  private static JSONObject payload(List<Item> items, String viewer) throws Exception {
    JSONArray array = new JSONArray();
    for (Item item : items)
      array.put(new JSONObject().put("kind", item.kind).put("data", item.data));
    JSONObject obj = new JSONObject().put("v", 1).put("items", array);
    if (viewer != null) obj.put("profile", fingerprint(viewer));
    return obj;
  }
}
