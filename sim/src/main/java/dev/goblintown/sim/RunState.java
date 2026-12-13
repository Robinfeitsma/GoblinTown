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

    /** One zone of the dungeon (docs/26 §2); {@code light} is a docs/15
     *  light level (docs/27 §3a: dark, or dim where Highfolk hold it or at a
     *  beacon). */
    public record Zone(int layer, String type, List<Integer> links, List<Foe> foes, String light) {
        public Zone {
            links = links == null ? List.of() : List.copyOf(links);
            foes = foes == null ? List.of() : List.copyOf(foes);
        }
    }

    /** An enemy waiting in a zone: species (enemies.json) and rank. */
    public record Foe(String enemyId, int rank) {
    }

    /**
     * A fighting unit (docs/26 §3–§4, docs/27). Stats are fixed when it is
     * made; {@code health}, {@code nerve} and the flags change.
     *
     * @param id      member id, {@code fodder-n} or {@code foe-n}
     * @param species a species id with a nerve row (docs/27 §3a)
     * @param kind    hero / member / fodder / enemy
     * @param kit     docs/26 §4 kit, or null (baseline)
     * @param back    stands in the back row
     * @param nextAct clock tick of its next action
     * @param renown  kill renown earned this run (docs/12)
     * @param nerve   combat morale 0–100 (docs/27)
     * @param fled    broke and fled: out of the run, alive
     * @param fear    actions left of the fear debuff
     * @param actions actions taken this run (war-horn rhythm)
     * @param leader  docs/27 §4 leader kit, or null
     * @param move    docs/27 §3 frightening move, or null
     */
    public record Unit(String id, String name, String species, String kind, int rank, String kit,
                       boolean back, long health, long maxHealth, long power, int actTicks, long nextAct,
                       long renown, int nerve, boolean fled, int fear, int actions, String leader, String move) {

        public boolean alive() {
            return health > 0;
        }

        /** Alive and still in the fight (not fled). */
        public boolean fighting() {
            return health > 0 && !fled;
        }

        public Unit withHealth(long h) {
            return new Unit(id, name, species, kind, rank, kit, back, h, maxHealth, power, actTicks, nextAct, renown,
                    nerve, fled, fear, actions, leader, move);
        }

        public Unit withNextAct(long t) {
            return new Unit(id, name, species, kind, rank, kit, back, health, maxHealth, power, actTicks, t, renown,
                    nerve, fled, fear, actions, leader, move);
        }

        public Unit withRenown(long r) {
            return new Unit(id, name, species, kind, rank, kit, back, health, maxHealth, power, actTicks, nextAct, r,
                    nerve, fled, fear, actions, leader, move);
        }

        public Unit withNerve(int n) {
            return new Unit(id, name, species, kind, rank, kit, back, health, maxHealth, power, actTicks, nextAct,
                    renown, n, fled, fear, actions, leader, move);
        }

        public Unit asFled() {
            return new Unit(id, name, species, kind, rank, kit, back, health, maxHealth, power, actTicks, nextAct,
                    renown, nerve, true, fear, actions, leader, move);
        }

        public Unit withFear(int f) {
            return new Unit(id, name, species, kind, rank, kit, back, health, maxHealth, power, actTicks, nextAct,
                    renown, nerve, fled, f, actions, leader, move);
        }

        public Unit withActions(int a) {
            return new Unit(id, name, species, kind, rank, kit, back, health, maxHealth, power, actTicks, nextAct,
                    renown, nerve, fled, fear, a, leader, move);
        }
    }
}
