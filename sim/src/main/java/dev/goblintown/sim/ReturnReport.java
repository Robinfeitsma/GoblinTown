package dev.goblintown.sim;

import dev.goblintown.sim.event.SimEvent;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The return report's data model (docs/11-return-report.md §Report model):
 * what happened between two states of the same game — typically the state
 * loaded from a save ({@code before}) and that state after offline catch-up
 * ({@code after}).
 *
 * <p>Pure derivation: no strings, no wall-clock values (text and clock times
 * are presentation — {@code :core}, {@code :headless}). Because both inputs
 * are byte-identical between live play and catch-up (H1/H2), so is the
 * report.
 *
 * @param elapsedTicks      {@code after.tick − before.tick}
 * @param stockpileDelta    resourceId → whole-unit change (floor of each
 *                          side), every resource in balance-table order
 * @param events            events appended after {@code before}, in stored
 *                          (canonical, chronological) order
 * @param buildingsFinished count of {@link SimEvent.BuildingFinished} in {@code events}
 * @param buildingsUpgraded count of {@link SimEvent.BuildingUpgraded} in {@code events}
 * @param levelUps          count of {@link SimEvent.RoleLevelUp} in {@code events}
 * @param membersJoined     count of {@link SimEvent.MemberJoined} in {@code events}
 * @param promotions        count of {@link SimEvent.CharacterPromoted} in {@code events}
 * @param desertions        count of {@link SimEvent.MemberDeserted} in {@code events}
 * @param births            count of {@link SimEvent.MemberBorn} in {@code events}
 * @param wentHungry        members that fell below the hungry line (sum of
 *                          {@link SimEvent.MembersHungry} counts)
 * @param storageFull       resourceId → since when it has been full, for every
 *                          resource at its effective cap in {@code after}
 *                          (balance-table order)
 * @param tierBefore        town tier of {@code before} (derived, docs/09)
 * @param tierAfter         town tier of {@code after}
 * @param hordeJoined       count of {@link SimEvent.HordeJoined} in {@code events} (docs/24)
 * @param hoardGained       whole hoard points gained (floor of each side, docs/24)
 */
public record ReturnReport(
        long elapsedTicks,
        Map<String, Long> stockpileDelta,
        List<SimEvent> events,
        int buildingsFinished,
        int buildingsUpgraded,
        int levelUps,
        int membersJoined,
        int promotions,
        int desertions,
        int births,
        int wentHungry,
        Map<String, FullSince> storageFull,
        int tierBefore,
        int tierAfter,
        int hordeJoined,
        long hoardGained) {

    /** Pre-docs/24 shape: no horde, no hoard. */
    public ReturnReport(long elapsedTicks, Map<String, Long> stockpileDelta, List<SimEvent> events,
                        int buildingsFinished, int buildingsUpgraded, int levelUps, int membersJoined,
                        int promotions, int desertions, int births, int wentHungry,
                        Map<String, FullSince> storageFull, int tierBefore, int tierAfter) {
        this(elapsedTicks, stockpileDelta, events, buildingsFinished, buildingsUpgraded, levelUps,
                membersJoined, promotions, desertions, births, wentHungry, storageFull, tierBefore, tierAfter,
                0, 0L);
    }

    public ReturnReport {
        stockpileDelta = Collections.unmodifiableMap(new LinkedHashMap<>(stockpileDelta));
        events = List.copyOf(events);
        storageFull = Collections.unmodifiableMap(new LinkedHashMap<>(storageFull));
    }

    /** When a full resource became full (docs/11 §Report model). */
    public sealed interface FullSince {

        /** Filled during the reported span, last fill transition at {@code tick}. */
        record AtTick(long tick) implements FullSince {
        }

        /** Already full when the span began and never left the cap. */
        record WholeAbsence() implements FullSince {
        }
    }

    /** True iff the town tier rose during the span (headline "tier reached"). */
    public boolean tierReached() {
        return tierAfter > tierBefore;
    }

    /**
     * Derives the report.
     *
     * @throws IllegalArgumentException if {@code after} is not a later state of
     *         the same timeline as {@code before} (earlier tick, or
     *         {@code before}'s events are not a prefix of {@code after}'s)
     */
    public static ReturnReport between(GameState before, GameState after,
                                       Balance balance, Buildings buildings) {
        if (after.tick() < before.tick()) {
            throw new IllegalArgumentException("after (tick " + after.tick()
                    + ") precedes before (tick " + before.tick() + ")");
        }
        List<SimEvent> past = before.events();
        List<SimEvent> all = after.events();
        // the span's events are the ones appended after `before`; slicing by
        // index (not by tick) keeps command-time events issued at before.tick
        if (all.size() < past.size() || !all.subList(0, past.size()).equals(past)) {
            throw new IllegalArgumentException("after is not a continuation of before "
                    + "(event history diverges)");
        }
        List<SimEvent> span = all.subList(past.size(), all.size());

        Map<String, Long> delta = new LinkedHashMap<>();
        for (Balance.ResourceDef r : balance.resources()) {
            long from = Fixed.unitsFloor(before.stockpile().getOrDefault(r.id(), 0L));
            long to = Fixed.unitsFloor(after.stockpile().getOrDefault(r.id(), 0L));
            delta.put(r.id(), to - from);
        }

        int finished = 0;
        int upgraded = 0;
        int levelUps = 0;
        int joined = 0;
        int promotions = 0;
        int desertions = 0;
        int births = 0;
        int wentHungry = 0;
        int horde = 0;
        Map<String, Long> lastFill = new LinkedHashMap<>();
        for (SimEvent event : span) {
            if (event instanceof SimEvent.BuildingFinished) {
                finished++;
            } else if (event instanceof SimEvent.BuildingUpgraded) {
                upgraded++;
            } else if (event instanceof SimEvent.RoleLevelUp) {
                levelUps++;
            } else if (event instanceof SimEvent.MemberJoined) {
                joined++;
            } else if (event instanceof SimEvent.CharacterPromoted) {
                promotions++;
            } else if (event instanceof SimEvent.MemberDeserted) {
                desertions++;
            } else if (event instanceof SimEvent.MemberBorn) {
                births++;
            } else if (event instanceof SimEvent.HordeJoined) {
                horde++;
            } else if (event instanceof SimEvent.MembersHungry hungry) {
                wentHungry += hungry.count();
            } else if (event instanceof SimEvent.StockpileFull full) {
                lastFill.put(full.resourceId(), full.tick());
            }
        }

        SimEngine beforeView = new SimEngine(balance, buildings, before);
        SimEngine afterView = new SimEngine(balance, buildings, after);
        Map<String, FullSince> storageFull = new LinkedHashMap<>();
        for (Balance.ResourceDef r : balance.resources()) {
            long amount = after.stockpile().getOrDefault(r.id(), 0L);
            if (amount >= afterView.storageCapFixed(r.id())) {
                Long fillTick = lastFill.get(r.id());
                storageFull.put(r.id(), fillTick != null
                        ? new FullSince.AtTick(fillTick)
                        : new FullSince.WholeAbsence());
            }
        }

        return new ReturnReport(after.tick() - before.tick(), delta, span, finished, upgraded, levelUps,
                joined, promotions, desertions, births, wentHungry, storageFull, beforeView.townTier(),
                afterView.townTier(), horde, Fixed.unitsFloor(after.hoard()) - Fixed.unitsFloor(before.hoard()));
    }
}
