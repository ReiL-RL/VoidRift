package me.reil.voidrift;

import static org.junit.Assert.*;

import me.reil.voidrift.event.RandomEventPool;
import me.reil.voidrift.loot.BossDamage;

import org.junit.Test;

import java.util.*;

public class BossDamageTest {
    @Test
    public void actualBossDamageCapsOverkillAndDoesNotMixBosses() {
        BossDamage ledger = new BossDamage();
        UUID boss = UUID.randomUUID(),
                other = UUID.randomUUID(),
                a = UUID.randomUUID(),
                b = UUID.randomUUID();
        ledger.add(boss, a, 90, 100);
        ledger.add(boss, b, 999, 10);
        ledger.add(other, b, 1000, 1000);
        Map<UUID, Double> hits = ledger.take(boss);
        assertEquals(90, hits.get(a), 0);
        assertEquals(10, hits.get(b), 0);
        assertEquals(
                Collections.singletonList(a),
                BossDamage.recipients(hits, Arrays.asList(a, b), b, "TOP_DAMAGE", 1, 0));
        assertEquals(1000, ledger.take(other).get(b), 0);
        assertTrue(ledger.take(boss).isEmpty());
    }

    @Test
    public void recipientPoliciesHonorMembershipDamageThresholdAndActualKiller() {
        UUID a = new UUID(0, 1), b = new UUID(0, 2), outside = new UUID(0, 3);
        Map<UUID, Double> hits = new LinkedHashMap<>();
        hits.put(a, 90.0);
        hits.put(b, 10.0);
        hits.put(outside, 10000.0);
        List<UUID> members = Arrays.asList(a, b);
        assertEquals(
                Collections.singletonList(a),
                BossDamage.recipients(hits, members, b, "CONTRIBUTORS", 1, 20));
        assertEquals(
                Collections.singletonList(b),
                BossDamage.recipients(hits, members, b, "KILLER", 1, 0));
        assertTrue(BossDamage.recipients(hits, members, outside, "KILLER", 1, 0).isEmpty());
        assertEquals(2, BossDamage.recipients(hits, members, null, "PARTICIPANTS", 1, 0).size());
        assertEquals(2, BossDamage.recipients(hits, members, null, "TOP_DAMAGE", 2, 0).size());
    }

    @Test
    public void cancelledNonfiniteAndZeroDamageCannotRankAndCleanupIsPerEvent() {
        BossDamage ledger = new BossDamage();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), p = UUID.randomUUID();
        ledger.assign(a, "first");
        ledger.assign(b, "second");
        ledger.add(a, p, Double.NaN, 100);
        ledger.add(a, p, -1, 100);
        ledger.add(b, p, 20, 100);
        ledger.clearEvent("first");
        assertTrue(ledger.take(a).isEmpty());
        assertEquals(20, ledger.take(b).get(p), 0);
        assertTrue(
                BossDamage.recipients(
                                Collections.emptyMap(),
                                Collections.singleton(p),
                                null,
                                "TOP_DAMAGE",
                                1,
                                0)
                        .isEmpty());
    }

    @Test
    public void weightedRandomPoolHasPredictableBoundariesAndNoGuaranteedEntry() {
        assertEquals(-1, RandomEventPool.pick(Collections.emptyList(), 0.5));
        assertEquals(-1, RandomEventPool.pick(Arrays.asList(0, 0), 0.5));
        assertEquals(0, RandomEventPool.pick(Arrays.asList(1, 9), 0));
        assertEquals(0, RandomEventPool.pick(Arrays.asList(1, 9), 0.099));
        assertEquals(1, RandomEventPool.pick(Arrays.asList(1, 9), 0.1));
        assertEquals(1, RandomEventPool.pick(Arrays.asList(1, 9), 1));
    }
}
