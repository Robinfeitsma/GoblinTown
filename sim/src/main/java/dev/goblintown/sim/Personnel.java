package dev.goblintown.sim;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Member factories and the count → member materialization (docs/16
 * Personnel, step 1). Stateless; no game rules beyond what docs/16, docs/12
 * and docs/17 fix:
 * <ul>
 *   <li>the hero is the first member ({@code m-000001}), a goblin Grunt
 *       (docs/12: the hero starts at Grunt) with alignment +100 (docs/17
 *       OQ-1: fixed, never deserts);</li>
 *   <li>step 1 has no joining yet (step 2): a count command that finds too
 *       few idle members draws a STAND-IN goblin Grunt — the unbounded
 *       worker pool of today, now as records. Its alignment is the middle of
 *       docs/17's home-drawn band (+40…+60); rolls arrive with step 2.</li>
 * </ul>
 */
public final class Personnel {

    /** docs/13: the tribe's own species. */
    public static final String GOBLIN = "goblin";
    /** docs/12: rank 3 = Grunt, the docs/08 baseline (100 %). */
    public static final int GRUNT = 3;
    /** docs/17 OQ-1: the hero is fixed at +100. */
    public static final int HERO_ALIGNMENT = 100;
    /** Step-1 stand-in: middle of docs/17's home-drawn band; replaced by
     *  the per-route roll in step 2. */
    public static final int STAND_IN_ALIGNMENT = 50;

    private Personnel() {
    }

    public static String memberId(long serial) {
        return "m-" + String.format("%06d", serial);
    }

    /** The hero: always serial 1. */
    public static Member hero(long atTick) {
        return new Member(memberId(1), null, GOBLIN, null, null, GRUNT, 0L, List.of(),
                null, null, null, null, Fixed.fromUnits(HERO_ALIGNMENT), null, atTick, true);
    }

    /** A step-1 stand-in goblin (see class doc). */
    public static Member standIn(long serial, long atTick) {
        return new Member(memberId(serial), null, GOBLIN, null, null, GRUNT, 0L, List.of(),
                null, null, null, null, Fixed.fromUnits(STAND_IN_ALIGNMENT), null, atTick, false);
    }

    /** Result of {@link #materialize}. */
    public record Roster(List<Member> members, long nextMemberSerial) {
    }

    /**
     * Turns a pre-personnel state's counts into members (docs/16 OQ-6:
     * counts become members, the hero is added), reproducing the counts
     * EXACTLY so production and construction stay unchanged:
     * <ol>
     *   <li>the hero (idle);</li>
     *   <li>per role in table order, its count of role holders;</li>
     *   <li>per site in building order, its builders — idle builder-role
     *       holders first (lowest id), then extra members WITHOUT a role
     *       (pre-v5 saves had builders outside any role; giving them the
     *       role would start builder XP);</li>
     *   <li>per site, its helpers (no role).</li>
     * </ol>
     */
    public static Roster materialize(GameState state, List<String> roleOrder, String builderRole) {
        List<Member> members = new ArrayList<>();
        long serial = 1;
        members.add(hero(state.tick()));
        serial++;
        for (String role : roleOrder) {
            int count = state.assignments().getOrDefault(role, 0);
            for (int i = 0; i < count; i++) {
                members.add(standIn(serial++, state.tick()).withRole(role, state.tick()));
            }
        }
        for (Building site : state.buildings()) {
            int builders = positive(state.builderAssignments(), site.id());
            for (int i = 0; i < members.size() && builders > 0; i++) {
                Member m = members.get(i);
                if (builderRole != null && builderRole.equals(m.roleId()) && m.siteId() == null) {
                    members.set(i, m.withSite(site.id(), Member.TASK_BUILD, state.tick()));
                    builders--;
                }
            }
            for (; builders > 0; builders--) {
                members.add(standIn(serial++, state.tick())
                        .withSite(site.id(), Member.TASK_BUILD, state.tick()));
            }
        }
        for (Building site : state.buildings()) {
            int helpers = positive(state.helperAssignments(), site.id());
            for (; helpers > 0; helpers--) {
                members.add(standIn(serial++, state.tick())
                        .withSite(site.id(), Member.TASK_HELP, state.tick()));
            }
        }
        return new Roster(members, serial);
    }

    private static int positive(Map<String, Integer> counts, String key) {
        Integer n = counts.get(key);
        return n == null ? 0 : Math.max(0, n);
    }
}
