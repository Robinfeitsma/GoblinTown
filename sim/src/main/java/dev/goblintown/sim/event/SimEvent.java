package dev.goblintown.sim.event;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/**
 * Simulation output events (M3 boundary): compact, sequential records that
 * assemble the full ordered timeline of a return report (docs/03-idle-loop.md
 * §Return report, H2). Events are part of game state — saved, restored, and
 * byte-identical whether produced by live play or offline catch-up (H1,
 * rules/03: asserted structurally, never stringly).
 *
 * <p>Per-tick production intentionally emits NO events (timeline flood);
 * production shows up in stockpile deltas. Events mark *transitions*.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(SimEvent.BuildingFinished.class),
        @JsonSubTypes.Type(SimEvent.RoleLevelUp.class),
        @JsonSubTypes.Type(SimEvent.StockpileFull.class),
        @JsonSubTypes.Type(SimEvent.SiteCancelled.class),
        @JsonSubTypes.Type(SimEvent.BuildingUpgraded.class),
        @JsonSubTypes.Type(SimEvent.MemberJoined.class),
        @JsonSubTypes.Type(SimEvent.CharacterPromoted.class),
        @JsonSubTypes.Type(SimEvent.MemberDeserted.class),
        @JsonSubTypes.Type(SimEvent.MemberBorn.class),
        @JsonSubTypes.Type(SimEvent.HordeJoined.class),
        @JsonSubTypes.Type(SimEvent.BoonBought.class),
        @JsonSubTypes.Type(SimEvent.TownMigrated.class),
        @JsonSubTypes.Type(SimEvent.RunLaunched.class),
        @JsonSubTypes.Type(SimEvent.RunEnded.class),
        @JsonSubTypes.Type(SimEvent.MemberDied.class),
        @JsonSubTypes.Type(SimEvent.TownWiped.class),
        @JsonSubTypes.Type(SimEvent.RunZoneEntered.class),
        @JsonSubTypes.Type(SimEvent.RunFightWon.class),
        @JsonSubTypes.Type(SimEvent.RunUnitFell.class),
        @JsonSubTypes.Type(SimEvent.RunLootFound.class),
        @JsonSubTypes.Type(SimEvent.RunBeaconRest.class),
        @JsonSubTypes.Type(SimEvent.RunUnitBroke.class),
        @JsonSubTypes.Type(SimEvent.RunNerveMove.class),
        @JsonSubTypes.Type(SimEvent.MembersHungry.class)
})
public sealed interface SimEvent {

    /** Ticks executed by the engine up to (and including) this event. */
    long tick();

    /** A construction site reached its progressCost at {@code tick} and is
     *  now complete — slots/capacity bonuses apply from the NEXT production
     *  step in the same tick (construction runs before roles, docs/09). */
    record BuildingFinished(long tick, String buildingId, String buildingType) implements SimEvent {
    }

    /** A role's worker pool completed level {@code newLevel - 1} and is now
     *  at {@code newLevel}. Emitted once per completed level. */
    record RoleLevelUp(long tick, String roleId, int newLevel) implements SimEvent {
    }

    /** A resource first reached (or overflowed into) its storage cap at
     *  {@code tick}. Emitted once per fill transition; the report shows
     *  "storage full since" (docs/03 edge cases). */
    record StockpileFull(long tick, String resourceId) implements SimEvent {
    }

    /** An in-progress site was cancelled by command at {@code tick}; its
     *  full deducted cost was refunded (docs/09 OQ-2). Command-time event —
     *  not emitted by tickOnce. */
    record SiteCancelled(long tick, String buildingId) implements SimEvent {
    }

    /** A complete building finished an in-place upgrade from {@code fromType}
     *  to the next ladder step {@code toType} at {@code tick} (docs/09 rev.
     *  2); same id, new type's slots/capacity from the next tick. */
    record BuildingUpgraded(long tick, String buildingId, String fromType, String toType)
            implements SimEvent {
    }

    /** A new member joined the tribe at {@code tick} (docs/16): drawn by a
     *  free home ({@link #ROUTE_HOME}) or recruited at the hall
     *  ({@link #ROUTE_HALL}). */
    record MemberJoined(long tick, String memberId, String name, String route, String species)
            implements SimEvent {
        /** A goblin joined ({@code species} null = goblin, docs/23). */
        public MemberJoined(long tick, String memberId, String name, String route) {
            this(tick, memberId, name, route, null);
        }
    }

    /** A member's renown reached the next rank's threshold at {@code tick}
     *  (docs/12: the town-work trickle promotes at the crossing tick, also
     *  offline). Marks arrive with the run system. */
    record CharacterPromoted(long tick, String memberId, String name, int rank, String rankName,
                             String mark) implements SimEvent {
        /** Without a mark (no mark pool, docs/12 before docs/26). */
        public CharacterPromoted(long tick, String memberId, String name, int rank, String rankName) {
            this(tick, memberId, name, rank, rankName, null);
        }
    }

    /** A member's hourly desertion roll hit at {@code tick} (docs/17): it
     *  left the town with {@code followers} followers. */
    record MemberDeserted(long tick, String memberId, String name, int followers) implements SimEvent {
    }

    /** At the member cap (docs/24) an arrival joined the horde instead of
     *  the town: {@code route} is {@link #ROUTE_HOME} (a wanderer),
     *  {@link #ROUTE_HALL} (a recruit) or {@link #ROUTE_BIRTH}. */
    record HordeJoined(long tick, String species, String route) implements SimEvent {
    }

    // ---------------------------------------------------------------
    // docs/26 runs. Town-timeline events (command-time, live play only):
    // ---------------------------------------------------------------

    /** A run left the town: hero, {@code squad} members, {@code fodder}. */
    record RunLaunched(long tick, int depth, int squad, int fodder) implements SimEvent {
    }

    /** A run came to its end: {@code outcome} success / partial / wipe;
     *  {@code lootUnits} delivered (0 unless success), {@code died}
     *  members lost, {@code fodderLost} horde members lost. */
    record RunEnded(long tick, String outcome, long lootUnits, int died, int fodderLost) implements SimEvent {
    }

    /** A member died (docs/16): {@code cause} run (fell in a run) or wipe
     *  (killed off screen when the town fell). */
    record MemberDied(long tick, String memberId, String name, String cause) implements SimEvent {
    }

    /** A failed run destroyed the town (docs/02 L4, docs/26 §7). */
    record TownWiped(long tick, int killed, int scattered, long cacheUnits, int vanguard) implements SimEvent {
    }

    // Run-log events (tick = the run's own clock; kept in the run state):

    /** The run entered zone {@code zone} of type {@code type}. */
    record RunZoneEntered(long tick, int zone, String zoneType, int foes) implements SimEvent {
    }

    /** The squad won the fight in {@code zone}; {@code fled} enemies ran. */
    record RunFightWon(long tick, int zone, int fled) implements SimEvent {
    }

    /** A unit fell: {@code kind} hero / member / fodder / enemy. */
    record RunUnitFell(long tick, String unitId, String name, String kind) implements SimEvent {
    }

    /** Loot was found: {@code units} whole units, carried until success. */
    record RunLootFound(long tick, int zone, long units) implements SimEvent {
    }

    /** The squad rested at a beacon (docs/04): {@code healed} health points. */
    record RunBeaconRest(long tick, int zone, long healed) implements SimEvent {
    }

    /** Run log: a unit's nerve fell below its breaking point; it fled
     *  (docs/27 §5). */
    record RunUnitBroke(long tick, String unitId, String name, String kind) implements SimEvent {
    }

    /** Run log: a frightening move struck a whole side (docs/27 §3:
     *  dread, war-horn, terrifying blow); {@code nerve} lost by each. */
    record RunNerveMove(long tick, String unitId, String name, String move, int nerve) implements SimEvent {
    }

    /** The tribe gave up its town and re-founded in the same stratum
     *  (docs/25 step B): {@code scattered} members left, {@code cacheUnits}
     *  whole units of the supply cache filled the stores, {@code vanguard}
     *  horde members came along (their MemberJoined events follow).
     *  Command-time event. */
    record TownMigrated(long tick, int scattered, long cacheUnits, int vanguard) implements SimEvent {
    }

    /** A boon reached {@code level}, bought with {@code costPoints} hoard
     *  points (docs/25). Command-time event — not emitted by tickOnce. */
    record BoonBought(long tick, String boonId, int level, long costPoints) implements SimEvent {
    }

    /** A goblin was born at {@code tick} (docs/20: high town morale and
     *  nobody hungry for a full birth interval). */
    record MemberBorn(long tick, String memberId, String name) implements SimEvent {
    }

    /** {@code count} members fell below the hungry line at {@code tick}
     *  (docs/20). */
    record MembersHungry(long tick, int count) implements SimEvent {
    }

    /** Joining route: a free home slot drew a wanderer (docs/16 OQ-2). */
    String ROUTE_HOME = "home";
    /** Joining route: recruited at the hall for food (docs/16 OQ-2). */
    String ROUTE_HALL = "hall";
    /** Join route: a horde member that came along at a migration (docs/25 §6). */
    String ROUTE_VANGUARD = "vanguard";
    /** Join route: a scattered member returned to a free home (docs/16, docs/25 B-1). */
    String ROUTE_RETURN = "return";
    /** Horde route: a birth at the member cap (docs/24). */
    String ROUTE_BIRTH = "birth";
}
