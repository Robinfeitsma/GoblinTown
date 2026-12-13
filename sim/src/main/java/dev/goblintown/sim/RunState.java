package dev.goblintown.sim;

import dev.goblintown.sim.event.SimEvent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A run in progress (docs/26), as saved: the generated dungeon, every unit
 * with its health, the carried loot, the run's own clock and its log.
 * Plain data; {@link RunSim} applies the rules. Part of GameState (H4).
 *
 * @param rng                the run's own SplitMix64 state (seeded at launch)
 * @param depth              dungeon depth 1–5
 * @param clock              run ticks elapsed since launch (live play only,
 *                           docs/03 Q4)
 * @param zones              the dungeon, layer by layer (index = zone id)
 * @param zone               the current zone id, −1 before the first
 * @param phase              {@link #PHASE_TRAVEL} or {@link #PHASE_FIGHT}
 * @param phaseEnds          clock tick the current travel ends
 * @param fightStart         clock tick the current fight began
 * @param squad              hero, members (id order) and fodder, in act order
 * @param foes               enemies of the current fight
 * @param loot               resource → whole units carried (real only on success)
 * @param away               the member records of the hero and the squad,
 *                           out of the town while the run lasts
 * @param retreatHeroPercent retreat when the hero's health falls below this
 *                           percent of its maximum (0 = off)
 * @param retreatMinSquad    retreat when fewer squad members stand (0 = off)
 * @param log                run log rows (tick = run clock)
 * @param launchTick         town tick of the launch
 */
public record RunState(
        long rng,
        int depth,
        long clock,
        List<Zone> zones,
        int zone,
        String phase,
        long phaseEnds,
        long fightStart,
        List<Unit> squad,
        List<Unit> foes,
        Map<String, Long> loot,
        List<Member> away,
        int retreatHeroPercent,
        int retreatMinSquad,
        List<SimEvent> log,
        long launchTick) {

    public static final String PHASE_TRAVEL = "travel";
    public static final String PHASE_FIGHT = "fight";

    public static final String ZONE_ENCOUNTER = "encounter";
    public static final String ZONE_ROOM = "room";
    public static final String ZONE_BEACON = "beacon";
    public static final String ZONE_BOSS = "boss";

    public static final String KIND_HERO = "hero";
    public static final String KIND_MEMBER = "member";
    public static final String KIND_FODDER = "fodder";
    public static final String KIND_ENEMY = "enemy";

    public RunState {
        zones = zones == null ? List.of() : List.copyOf(zones);
        squad = squad == null ? List.of() : List.copyOf(squad);
        foes = foes == null ? List.of() : List.copyOf(foes);
        loot = loot == null ? Map.of() : java.util.Collections.unmodifiableMap(new LinkedHashMap<>(loot));
        away = away == null ? List.of() : List.copyOf(away);
        log = log == null ? List.of() : List.copyOf(new ArrayList<>(log));
    }

    /** One zone of the dungeon (docs/26 §2). */
    public record Zone(int layer, String type, List<Integer> links, List<Foe> foes) {
        public Zone {
            links = links == null ? List.of() : List.copyOf(links);
            foes = foes == null ? List.of() : List.copyOf(foes);
        }
    }

    /** An enemy waiting in a zone: species (enemies.json) and rank. */
    public record Foe(String enemyId, int rank) {
    }

    /**
     * A fighting unit (docs/26 §3–§4). Stats are fixed when it is made;
     * {@code health} changes.
     *
     * @param id      member id, {@code fodder-n} or {@code foe-n}
     * @param kind    hero / member / fodder / enemy
     * @param kit     docs/26 §4 kit, or null (baseline)
     * @param back    stands in the back row
     * @param nextAct clock tick of its next action
     * @param renown  kill renown earned this run (docs/12)
     */
    public record Unit(String id, String name, String species, String kind, int rank, String kit,
                       boolean back, long health, long maxHealth, long power, int actTicks, long nextAct,
                       long renown) {

        public boolean alive() {
            return health > 0;
        }

        public Unit withHealth(long h) {
            return new Unit(id, name, species, kind, rank, kit, back, h, maxHealth, power, actTicks, nextAct, renown);
        }

        public Unit withNextAct(long t) {
            return new Unit(id, name, species, kind, rank, kit, back, health, maxHealth, power, actTicks, t, renown);
        }

        public Unit withRenown(long r) {
            return new Unit(id, name, species, kind, rank, kit, back, health, maxHealth, power, actTicks, nextAct, r);
        }
    }
}
