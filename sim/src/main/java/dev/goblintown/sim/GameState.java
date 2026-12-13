package dev.goblintown.sim;

import dev.goblintown.sim.event.SimEvent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The entire game state of the town layer (rules/02 §1: plain data, no
 * behavior that could hide rules; the engine applies all logic).
 *
 * <p>Serialization notes (H4):
 * <ul>
 *   <li>All resource amounts / XP pools are Q32.32 raw {@code long}s
 *       (DR-0003): divide by 4294967296 to read whole units.</li>
 *   <li>Maps are {@link LinkedHashMap}s built in table order; the canonical
 *       save serializes entries sorted by key, so field/entry order is
 *       stable in either case (determinism hashing).</li>
 *   <li>Instances are immutable snapshots produced by
 *       {@link SimEngine#snapshot()} — the only state shape that crosses a
 *       boundary (M3). The engine keeps its own working copies.</li>
 * </ul>
 *
 * @param tick               number of ticks executed so far (the only time in sim)
 * @param stockpile          resourceId → fixed amount
 * @param assignments        roleId → worker count
 * @param roleXp             roleId → fixed XP pool of that role's workers
 * @param roleLevel          roleId → current level (starts at 1)
 * @param rngState           seeded RNG state (SplitMix64); unused by the
 *                           Phase-1/2a economy but part of the state/hash
 *                           from day one so the determinism contract covers
 *                           it (H1)
 * @param events             ordered timeline events (docs/03 §Return report)
 * @param buildings          building instances in build order (docs/09);
 *                           victims of CancelSite are REMOVED — the list is
 *                           the live town, not a log
 * @param builderAssignments buildingId → builder-role characters building it
 * @param helperAssignments  buildingId → other characters helping on a basic
 *                           building (docs/09 rev. 2, reduced speed)
 * @param nextBuildingSerial monotonically increasing serial for instance ids
 * @param members            every individual of the tribe in id order
 *                           (docs/16). The SOURCE of who works where: the
 *                           three count maps above are derived from it by
 *                           the engine (kept in the save for readability).
 *                           {@code null} in pre-v6 saves and hand-built
 *                           states: the engine then materializes members
 *                           from the counts (docs/16 OQ-6)
 * @param nextMemberSerial   monotonically increasing serial for member ids
 * @param recruitDueTick     tick the pending hall recruit arrives
 *                           (docs/16), or {@code null} when none is pending
 * @param deserters          members who deserted (docs/17), in desertion
 *                           order (a group in id order); kept
 *                           so diplomacy can win them back later
 * @param highMoraleSince    first tick of the current run of high town
 *                           morale with nobody hungry (docs/20 births), or
 *                           {@code null}
 * @param recruitSpecies     species of the pending hall recruit (docs/23),
 *                           {@code null} = goblin
 * @param wandererDue        species → tick the town-wide queue's next
 *                           wanderer arrives (docs/24); absent = no
 *                           countdown
 * @param horde              species → members that arrived at the member
 *                           cap (docs/24 personnel overflow), counts only
 * @param hoard              material overflow at the cap, Q32.32 points
 *                           (docs/24)
 * @param birthWaitTicks     the birth interval fixed when the current birth
 *                           countdown started (docs/24), or {@code null}
 * @param boons              boon id → level bought (docs/25); tribe layer,
 *                           kept by a future wipe or migration
 * @param scattered          members scattered by a migration (docs/16 wipe
 *                           rules, docs/25 B-1), in scatter order; they
 *                           return first into free home slots
 * @param run                the run out of town (docs/26), or {@code null}
 */
public record GameState(
        long tick,
        Map<String, Long> stockpile,
        Map<String, Integer> assignments,
        Map<String, Long> roleXp,
        Map<String, Integer> roleLevel,
        long rngState,
        List<SimEvent> events,
        List<Building> buildings,
        Map<String, Integer> builderAssignments,
        Map<String, Integer> helperAssignments,
        long nextBuildingSerial,
        List<Member> members,
        long nextMemberSerial,
        Long recruitDueTick,
        List<Member> deserters,
        Long highMoraleSince,
        String recruitSpecies,
        Map<String, Long> wandererDue,
        Map<String, Long> horde,
        long hoard,
        Long birthWaitTicks,
        Map<String, Integer> boons,
        List<Member> scattered,
        RunState run) {

    public GameState {
        boons = boons == null ? new LinkedHashMap<>() : boons;
        scattered = scattered == null ? new ArrayList<>() : scattered;
        wandererDue = wandererDue == null ? new LinkedHashMap<>() : wandererDue;
        horde = horde == null ? new LinkedHashMap<>() : horde;
        // pre-v5 shapes and hand-built test states may omit helpers
        helperAssignments = helperAssignments == null ? new LinkedHashMap<>() : helperAssignments;
        deserters = deserters == null ? List.of() : List.copyOf(deserters);
    }

    /** Pre-docs/26 shape: no run out. */
    public GameState(long tick, Map<String, Long> stockpile, Map<String, Integer> assignments,
                     Map<String, Long> roleXp, Map<String, Integer> roleLevel, long rngState,
                     List<SimEvent> events, List<Building> buildings,
                     Map<String, Integer> builderAssignments,
                     Map<String, Integer> helperAssignments, long nextBuildingSerial,
                     List<Member> members, long nextMemberSerial, Long recruitDueTick,
                     List<Member> deserters, Long highMoraleSince, String recruitSpecies,
                     Map<String, Long> wandererDue, Map<String, Long> horde, long hoard,
                     Long birthWaitTicks, Map<String, Integer> boons, List<Member> scattered) {
        this(tick, stockpile, assignments, roleXp, roleLevel, rngState, events, buildings,
                builderAssignments, helperAssignments, nextBuildingSerial, members, nextMemberSerial,
                recruitDueTick, deserters, highMoraleSince, recruitSpecies, wandererDue, horde, hoard,
                birthWaitTicks, boons, scattered, null);
    }

    /** Pre-docs/25-step-B shape: nobody scattered. */
    public GameState(long tick, Map<String, Long> stockpile, Map<String, Integer> assignments,
                     Map<String, Long> roleXp, Map<String, Integer> roleLevel, long rngState,
                     List<SimEvent> events, List<Building> buildings,
                     Map<String, Integer> builderAssignments,
                     Map<String, Integer> helperAssignments, long nextBuildingSerial,
                     List<Member> members, long nextMemberSerial, Long recruitDueTick,
                     List<Member> deserters, Long highMoraleSince, String recruitSpecies,
                     Map<String, Long> wandererDue, Map<String, Long> horde, long hoard,
                     Long birthWaitTicks, Map<String, Integer> boons) {
        this(tick, stockpile, assignments, roleXp, roleLevel, rngState, events, buildings,
                builderAssignments, helperAssignments, nextBuildingSerial, members, nextMemberSerial,
                recruitDueTick, deserters, highMoraleSince, recruitSpecies, wandererDue, horde, hoard,
                birthWaitTicks, boons, null);
    }

    /** Pre-docs/25 shape: no boons. */
    public GameState(long tick, Map<String, Long> stockpile, Map<String, Integer> assignments,
                     Map<String, Long> roleXp, Map<String, Integer> roleLevel, long rngState,
                     List<SimEvent> events, List<Building> buildings,
                     Map<String, Integer> builderAssignments,
                     Map<String, Integer> helperAssignments, long nextBuildingSerial,
                     List<Member> members, long nextMemberSerial, Long recruitDueTick,
                     List<Member> deserters, Long highMoraleSince, String recruitSpecies,
                     Map<String, Long> wandererDue, Map<String, Long> horde, long hoard,
                     Long birthWaitTicks) {
        this(tick, stockpile, assignments, roleXp, roleLevel, rngState, events, buildings,
                builderAssignments, helperAssignments, nextBuildingSerial, members, nextMemberSerial,
                recruitDueTick, deserters, highMoraleSince, recruitSpecies, wandererDue, horde, hoard,
                birthWaitTicks, null);
    }

    /** Pre-docs/24 shape: no queue, horde, hoard or birth wait. */
    public GameState(long tick, Map<String, Long> stockpile, Map<String, Integer> assignments,
                     Map<String, Long> roleXp, Map<String, Integer> roleLevel, long rngState,
                     List<SimEvent> events, List<Building> buildings,
                     Map<String, Integer> builderAssignments,
                     Map<String, Integer> helperAssignments, long nextBuildingSerial,
                     List<Member> members, long nextMemberSerial, Long recruitDueTick,
                     List<Member> deserters, Long highMoraleSince, String recruitSpecies) {
        this(tick, stockpile, assignments, roleXp, roleLevel, rngState, events, buildings,
                builderAssignments, helperAssignments, nextBuildingSerial, members, nextMemberSerial,
                recruitDueTick, deserters, highMoraleSince, recruitSpecies, null, null, 0L, null);
    }

    /** Pre-docs/23 shape: the pending hall recruit (if any) is a goblin. */
    public GameState(long tick, Map<String, Long> stockpile, Map<String, Integer> assignments,
                     Map<String, Long> roleXp, Map<String, Integer> roleLevel, long rngState,
                     List<SimEvent> events, List<Building> buildings,
                     Map<String, Integer> builderAssignments,
                     Map<String, Integer> helperAssignments, long nextBuildingSerial,
                     List<Member> members, long nextMemberSerial, Long recruitDueTick,
                     List<Member> deserters, Long highMoraleSince) {
        this(tick, stockpile, assignments, roleXp, roleLevel, rngState, events, buildings,
                builderAssignments, helperAssignments, nextBuildingSerial, members, nextMemberSerial,
                recruitDueTick, deserters, highMoraleSince, null, null, null, 0L, null);
    }

    /** Pre-morale shape (hand-built test states): no birth clock. */
    public GameState(long tick, Map<String, Long> stockpile, Map<String, Integer> assignments,
                     Map<String, Long> roleXp, Map<String, Integer> roleLevel, long rngState,
                     List<SimEvent> events, List<Building> buildings,
                     Map<String, Integer> builderAssignments,
                     Map<String, Integer> helperAssignments, long nextBuildingSerial,
                     List<Member> members, long nextMemberSerial, Long recruitDueTick,
                     List<Member> deserters) {
        this(tick, stockpile, assignments, roleXp, roleLevel, rngState, events, buildings,
                builderAssignments, helperAssignments, nextBuildingSerial, members, nextMemberSerial,
                recruitDueTick, deserters, null, null, null, null, 0L, null);
    }

    /** Pre-personnel shape (hand-built test states): members are
     *  materialized from the counts when an engine loads it. */
    public GameState(long tick, Map<String, Long> stockpile, Map<String, Integer> assignments,
                     Map<String, Long> roleXp, Map<String, Integer> roleLevel, long rngState,
                     List<SimEvent> events, List<Building> buildings,
                     Map<String, Integer> builderAssignments,
                     Map<String, Integer> helperAssignments, long nextBuildingSerial) {
        this(tick, stockpile, assignments, roleXp, roleLevel, rngState, events, buildings,
                builderAssignments, helperAssignments, nextBuildingSerial, null, 0L, null, null, null, null, null, null, 0L, null);
    }

    public static GameState initial(Balance balance, long seed) {
        LinkedHashMap<String, Long> stock = new LinkedHashMap<>();
        for (Balance.ResourceDef r : balance.resources()) {
            long supply = balance.foundingSupply(r.id());
            // a founding supply above capacity would create an instant
            // StockpileFull transition at tick 1 — clamp (validated at load too)
            stock.put(r.id(), Math.min(Fixed.fromUnits(supply), r.capFixed()));
        }
        LinkedHashMap<String, Integer> assigned = new LinkedHashMap<>();
        LinkedHashMap<String, Long> xp = new LinkedHashMap<>();
        LinkedHashMap<String, Integer> level = new LinkedHashMap<>();
        for (Balance.RoleDef role : balance.roles()) {
            assigned.put(role.id(), 0);
            xp.put(role.id(), 0L);
            level.put(role.id(), 1);
        }
        // docs/16 OQ-1: a founding starts with the hero alone
        List<Member> members = new ArrayList<>();
        members.add(Personnel.hero(0L));
        return new GameState(0L, stock, assigned, xp, level, seed, new ArrayList<>(),
                new ArrayList<>(), new LinkedHashMap<>(), new LinkedHashMap<>(), 1L,
                members, 2L, null, null, null, null, null, null, 0L, null);
    }

    /** Deep copy — used by tests and by the save/restore path. */
    public GameState deepCopy() {
        return new GameState(tick, new LinkedHashMap<>(stockpile), new LinkedHashMap<>(assignments),
                new LinkedHashMap<>(roleXp), new LinkedHashMap<>(roleLevel), rngState,
                new ArrayList<>(events), new ArrayList<>(buildings),
                new LinkedHashMap<>(builderAssignments), new LinkedHashMap<>(helperAssignments),
                nextBuildingSerial, members == null ? null : new ArrayList<>(members),
                nextMemberSerial, recruitDueTick, deserters, highMoraleSince, recruitSpecies,
                new LinkedHashMap<>(wandererDue), new LinkedHashMap<>(horde), hoard, birthWaitTicks,
                new LinkedHashMap<>(boons), new ArrayList<>(scattered), run);
    }
}
