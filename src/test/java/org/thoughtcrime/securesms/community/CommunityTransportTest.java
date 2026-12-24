package org.thoughtcrime.securesms.community;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class CommunityTransportTest {
  private static final String PROFILE = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";

  @Test
  public void directUpdateRoundTrips() throws Exception {
    assertEquals(
        "token",
        CommunityTransport.parse(CommunityTransport.BADGE + "token", PROFILE, false).get(0).data);
    String wire =
        CommunityTransport.updates(
            Arrays.asList(
                new CommunityTransport.Item("rotation", "handover"),
                new CommunityTransport.Item("badge", "token")));
    assertEquals(2, CommunityTransport.parse(wire, PROFILE, false).size());
  }

  @Test
  public void syncRequiresOwnChatAndMatchingProfile() throws Exception {
    String wire =
        CommunityTransport.syncBatches(
                PROFILE, Arrays.asList(new CommunityTransport.Item("badge", "token")))
            .get(0);
    assertThrows(Exception.class, () -> CommunityTransport.parse(wire, PROFILE, false));
    assertThrows(
        Exception.class,
        () -> CommunityTransport.parse(wire, "BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB", true));
    assertEquals(1, CommunityTransport.parse(wire, PROFILE.toLowerCase(), true).size());
  }

  @Test
  public void splitsAtCountAndSizeLimits() throws Exception {
    List<CommunityTransport.Item> items = new ArrayList<>();
    for (int i = 0; i < 65; i++) items.add(new CommunityTransport.Item("badge", "token"));
    List<String> batches = CommunityTransport.syncBatches(PROFILE, items);
    assertEquals(3, batches.size());
    int count = 0;
    for (String batch : batches) count += CommunityTransport.parse(batch, PROFILE, true).size();
    assertEquals(65, count);
    items.clear();
    for (int i = 0; i < 9; i++)
      items.add(
          new CommunityTransport.Item("badge", new String(new char[8000]).replace('\0', 'x')));
    batches = CommunityTransport.syncBatches(PROFILE, items);
    assertTrue(batches.size() > 1);
    for (String batch : batches) assertTrue(batch.length() <= CommunityTransport.MAX_BATCH);
  }

  @Test
  public void rejectsTrustAndKeyPayloadsAndUnknownFields() {
    assertThrows(Exception.class, () -> new CommunityTransport.Item("trust", "card"));
    assertThrows(Exception.class, () -> new CommunityTransport.Item("key", "private"));
    assertThrows(
        Exception.class,
        () ->
            CommunityTransport.parse(
                CommunityTransport.UPDATES + "{\"v\":1,\"items\":[],\"trust\":true}",
                PROFILE,
                false));
  }

  @Test
  public void oversizedMessagesAndItemsRejected() {
    assertThrows(
        Exception.class, () -> new CommunityTransport.Item("badge", new String(new char[8193])));
    assertThrows(
        Exception.class,
        () ->
            CommunityTransport.parse(
                CommunityTransport.SYNC + new String(new char[48000]), PROFILE, true));
    assertFalse(CommunityTransport.isControl("ordinary text"));
    assertFalse(CommunityTransport.isControl(null));
  }
}
