package dev.goblintown.sim.command;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/**
 * Player/intent input to the simulation (M3 boundary: everything crossing
 * into the sim is a serializable record command). There is no other way to
 * mutate game state (rules/02 §1: presentation never mutates state directly).
 *
 * <p>Determinism contract (H1): the simulation result is a pure function of
 * the initial state and the ordered command list. Same commands, same order,
 * same state → same world, byte for byte.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(Command.AssignWorkers.class),
        @JsonSubTypes.Type(Command.BuyBoon.class),
        @JsonSubTypes.Type(Command.Migrate.class),
        @JsonSubTypes.Type(Command.LaunchRun.class),
        @JsonSubTypes.Type(Command.UnassignWorkers.class),
        @JsonSubTypes.Type(Command.Build.class),
        @JsonSubTypes.Type(Command.CancelSite.class),
        @JsonSubTypes.Type(Command.AssignBuilders.class),
        @JsonSubTypes.Type(Command.UnassignBuilders.class),
        @JsonSubTypes.Type(Command.Upgrade.class),
        @JsonSubTypes.Type(Command.AssignHelpers.class),
        @JsonSubTypes.Type(Command.UnassignHelpers.class),
        @JsonSubTypes.Type(Command.AssignMember.class),
        @JsonSubTypes.Type(Command.UnassignMember.class),
        @JsonSubTypes.Type(Command.ChooseHeroClasses.class),
        @JsonSubTypes.Type(Command.AssignMemberToSite.class),
        @JsonSubTypes.Type(Command.Recruit.class),
        @JsonSubTypes.Type(Command.Hunt.class),
        @JsonSubTypes.Type(Command.Retrain.class)
})
public sealed interface Command {

    /** Assign {@code count} additional idle workers to {@code roleId}. */
    record AssignWorkers(String roleId, int count) implements Command {
        public AssignWorkers {
            if (roleId == null || roleId.isBlank()) {
                throw new IllegalArgumentException("roleId required");
            }
            if (count <= 0) {
                throw new IllegalArgumentException("count must be positive: " + count);
            }
        }
    }

    /** Unassign {@code count} workers from {@code roleId} (clamped at 0 —
     *  over-assignment is a caller bug, not a sim error). */
    record UnassignWorkers(String roleId, int count) implements Command {
        public UnassignWorkers {
            if (roleId == null || roleId.isBlank()) {
                throw new IllegalArgumentException("roleId required");
            }
            if (count <= 0) {
                throw new IllegalArgumentException("count must be positive: " + count);
            }
        }
    }

    /** Starts a construction site of {@code buildingType} — validates
     *  buildability and affordability, deducts the full cost upfront
     *  (docs/09: sites never starve, offline math stays closed-form). */
    record Build(String buildingType) implements Command {
        public Build {
            if (buildingType == null || buildingType.isBlank()) {
                throw new IllegalArgumentException("buildingType required");
            }
        }
    }

    /** Cancels an in-progress site; the deducted cost is refunded in full
     *  (docs/09 OQ-2). Completing this site is an error. */
    record CancelSite(String buildingId) implements Command {
        public CancelSite {
            if (buildingId == null || buildingId.isBlank()) {
                throw new IllegalArgumentException("buildingId required");
            }
        }
    }

    /** Allocates {@code count} idle builder-role characters to site or
     *  upgrade {@code buildingId} (docs/09 rev. 2: full speed, any building). */
    record AssignBuilders(String buildingId, int count) implements Command {
        public AssignBuilders {
            if (buildingId == null || buildingId.isBlank()) {
                throw new IllegalArgumentException("buildingId required");
            }
            if (count <= 0) {
                throw new IllegalArgumentException("count must be positive: " + count);
            }
        }
    }

    /** Pulls {@code count} goblins off site {@code buildingId} (clamped at
     *  0 — over-allocation is a caller bug, not a sim error). */
    record UnassignBuilders(String buildingId, int count) implements Command {
        public UnassignBuilders {
            if (buildingId == null || buildingId.isBlank()) {
                throw new IllegalArgumentException("buildingId required");
            }
            if (count <= 0) {
                throw new IllegalArgumentException("count must be positive: " + count);
            }
        }
    }

    /** Starts upgrading complete building {@code buildingId} to the next
     *  step of its ladder: validates and deducts that step's cost upfront;
     *  the building keeps working at its current step meanwhile (docs/09
     *  rev. 2). Cancel with {@link CancelSite} (full refund). */
    record Upgrade(String buildingId) implements Command {
        public Upgrade {
            if (buildingId == null || buildingId.isBlank()) {
                throw new IllegalArgumentException("buildingId required");
            }
        }
    }

    /** Allocates {@code count} non-builder characters to help on a BASIC
     *  site (docs/09 rev. 2: reduced speed, no XP). */
    record AssignHelpers(String buildingId, int count) implements Command {
        public AssignHelpers {
            if (buildingId == null || buildingId.isBlank()) {
                throw new IllegalArgumentException("buildingId required");
            }
            if (count <= 0) {
                throw new IllegalArgumentException("count must be positive: " + count);
            }
        }
    }

    /** Pulls {@code count} helpers off {@code buildingId} (clamped at 0). */
    record UnassignHelpers(String buildingId, int count) implements Command {
        public UnassignHelpers {
            if (buildingId == null || buildingId.isBlank()) {
                throw new IllegalArgumentException("buildingId required");
            }
            if (count <= 0) {
                throw new IllegalArgumentException("count must be positive: " + count);
            }
        }
    }

    /** Puts one named member on {@code roleId} (docs/16 §Assignment); it
     *  leaves its previous role and site. Capacity rules as for counts. */
    record AssignMember(String memberId, String roleId) implements Command {
        public AssignMember {
            if (memberId == null || memberId.isBlank()) {
                throw new IllegalArgumentException("memberId required");
            }
            if (roleId == null || roleId.isBlank()) {
                throw new IllegalArgumentException("roleId required");
            }
        }
    }

    /** Takes one named member off its role and site (docs/16): idle. */
    record UnassignMember(String memberId) implements Command {
        public UnassignMember {
            if (memberId == null || memberId.isBlank()) {
                throw new IllegalArgumentException("memberId required");
            }
        }
    }

    /** The player picks the hero's main and second class, once, at the
     *  founding (docs/14 OQ-5): any two different classes open to goblins. */
    record ChooseHeroClasses(String mainClassId, String secondClassId) implements Command {
        public ChooseHeroClasses {
            if (mainClassId == null || mainClassId.isBlank()
                    || secondClassId == null || secondClassId.isBlank()) {
                throw new IllegalArgumentException("main and second class required");
            }
        }
    }

    /** Puts one named member on a site (docs/16): as a builder if it holds
     *  the builder role or is a hero with a builder class, otherwise as a
     *  helper (basic buildings only; it leaves its role). */
    record AssignMemberToSite(String memberId, String buildingId) implements Command {
        public AssignMemberToSite {
            if (memberId == null || memberId.isBlank() || buildingId == null || buildingId.isBlank()) {
                throw new IllegalArgumentException("memberId and buildingId required");
            }
        }
    }

    /** Recruits one member at the hall (docs/16 OQ-2): cost paid now, the
     *  recruit arrives after the recruit time; one at a time. {@code species}
     *  null = goblin; orcs and trolls need a home of their own (docs/23). */
    record Recruit(String species) implements Command {
        /** A goblin recruit. */
        public Recruit() {
            this(null);
        }
    }

    /** Launches a run (docs/26): the hero, the {@code squad} members (ids),
     *  {@code fodder} goblins from the horde, a dungeon of {@code depth};
     *  retreat when the hero's health falls below {@code retreatHeroPercent}
     *  (null = the table's default, 0 = off) or fewer than
     *  {@code retreatMinSquad} squad members stand (null or 0 = off). */
    record LaunchRun(int depth, java.util.List<String> squad, int fodder, Integer retreatHeroPercent,
                     Integer retreatMinSquad) implements Command {
        public LaunchRun {
            squad = squad == null ? java.util.List.of() : java.util.List.copyOf(squad);
        }
    }

    /** Gives up the town and re-founds in the same stratum (docs/25 step B,
     *  the "stay" migration): needs the town tier in economy.json. */
    record Migrate() implements Command {
    }

    /** Buys the next level of a boon with hoard points (docs/25 §2). */
    record BuyBoon(String boonId) implements Command {
    }

    /** Switches a gatherer to hunting food at a reduced rate, or back
     *  (docs/20 §6). */
    record Hunt(String memberId, boolean on) implements Command {
        public Hunt {
            if (memberId == null || memberId.isBlank()) {
                throw new IllegalArgumentException("memberId required");
            }
        }
    }

    /** Retrains a member who has hunted long enough as a Forager (docs/20
     *  §6). */
    record Retrain(String memberId) implements Command {
        public Retrain {
            if (memberId == null || memberId.isBlank()) {
                throw new IllegalArgumentException("memberId required");
            }
        }
    }
}
