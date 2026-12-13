package dev.goblintown.sim;

import dev.goblintown.sim.event.SimEvent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The rules of a run in progress (docs/26 run system v1): dungeon
 * generation, the automatic route, deterministic combat, contingencies and
 * loot. Works on a mutable copy of a {@link RunState}; integers only, its
 * own seeded RNG (H1). Advancing n ticks equals advancing 1 tick n times by
 * construction: {@link #step()} is the only way time moves.
 *
 * <p>Not responsible for the town side (who leaves, rations, rewards,
 * deaths, the wipe): {@link SimEngine} does that at launch and at the end.
 */
final class RunSim {

    static final String SUCCESS = "success";
    static final String PARTIAL = "partial";
    static final String WIPE = "wipe";

    private final Runs runs;
    private final People people;
    private final Runs.RunsRaw cfg;

    private long rng;
    private final int depth;
    private long clock;
    private final List<RunState.Zone> zones;
    private int zone;
    private String phase;
    private long phaseEnds;
    private long fightStart;
    private final List<RunState.Unit> squad;
    private final List<RunState.Unit> foes;
    private final Map<String, Long> loot;
    private final List<Member> away;
    private final int retreatHeroPercent;
    private final int retreatMinSquad;
    private final List<SimEvent> log;
    private final long launchTick;
    private String outcome;

    RunSim(Runs runs, People people, RunState s) {
        this.runs = runs;
        this.people = people;
        this.cfg = runs.settings();
        this.rng = s.rng();
        this.depth = s.depth();
        this.clock = s.clock();
        this.zones = new ArrayList<>(s.zones());
        this.zone = s.zone();
        this.phase = s.phase();
        this.phaseEnds = s.phaseEnds();
        this.fightStart = s.fightStart();
        this.squad = new ArrayList<>(s.squad());
        this.foes = new ArrayList<>(s.foes());
        this.loot = new LinkedHashMap<>(s.loot());
        this.away = new ArrayList<>(s.away());
        this.retreatHeroPercent = s.retreatHeroPercent();
        this.retreatMinSquad = s.retreatMinSquad();
        this.log = new ArrayList<>(s.log());
        this.launchTick = s.launchTick();
    }

    RunState toState() {
        return new RunState(rng, depth, clock, zones, zone, phase, phaseEnds, fightStart, squad, foes, loot,
                away, retreatHeroPercent, retreatMinSquad, log, launchTick);
    }

    /** null while the run goes on, else success / partial / wipe. */
    String outcome() {
        return outcome;
    }

    List<RunState.Unit> squad() {
        return squad;
    }

    List<Member> away() {
        return away;
    }

    Map<String, Long> loot() {
        return loot;
    }

    // ------------------------------------------------------------------
    // launch: the dungeon (docs/26 §2)
    // ------------------------------------------------------------------

    /** A new run: generates the dungeon from {@code seed} and starts the
     *  travel to the first zone. */
    static RunState launch(Runs runs, long seed, int depth, List<RunState.Unit> squad, List<Member> away,
                           int retreatHeroPercent, int retreatMinSquad, long launchTick) {
        long[] r = {seed};
        Runs.Depth d = runs.depth(depth);
        List<Integer> widths = new ArrayList<>();
        for (int layer = 0; layer < d.layers() - 1; layer++) {
            widths.add(d.widthMin() + roll(r, d.widthMax() - d.widthMin() + 1));
        }
        widths.add(1); // the boss layer: one zone, the exit
        List<RunState.Zone> zones = new ArrayList<>();
        int first = 0;
        for (int layer = 0; layer < widths.size(); layer++) {
            int width = widths.get(layer);
            int nextFirst = first + width;
            boolean boss = layer == widths.size() - 1;
            for (int j = 0; j < width; j++) {
                List<Integer> links = new ArrayList<>();
                if (!boss) {
                    int nextWidth = widths.get(layer + 1);
                    int base = j * nextWidth / width;
                    links.add(nextFirst + base);
                    if (base + 1 < nextWidth && roll(r, 2) == 0) {
                        links.add(nextFirst + base + 1);
                    }
                }
                String type = boss ? RunState.ZONE_BOSS : zoneType(runs, r);
                List<RunState.Foe> foes = new ArrayList<>();
                if (RunState.ZONE_ENCOUNTER.equals(type)) {
                    int n = d.foesMin() + roll(r, d.foesMax() - d.foesMin() + 1);
                    for (int k = 0; k < n; k++) {
                        foes.add(new RunState.Foe(enemyId(runs, r), d.rankMin() + roll(r, d.rankMax() - d.rankMin() + 1)));
                    }
                } else if (boss) {
                    for (int k = 0; k < d.foesMax(); k++) {
                        foes.add(new RunState.Foe(enemyId(runs, r), d.rankMax() + 1));
                    }
                }
                zones.add(new RunState.Zone(layer, type, links, foes));
            }
            first = nextFirst;
        }
        long travel = Math.max(1, (long) runs.settings().travelSeconds * Balance.TICKS_PER_SECOND);
        return new RunState(r[0], depth, 0, zones, -1, RunState.PHASE_TRAVEL, travel, 0, squad, List.of(),
                Map.of(), away, retreatHeroPercent, retreatMinSquad, List.of(), launchTick);
    }

    private static String zoneType(Runs runs, long[] r) {
        Map<String, Integer> w = runs.settings().zoneWeights;
        int total = 0;
        for (int v : w.values()) {
            total += v;
        }
        int pick = roll(r, total);
        for (Map.Entry<String, Integer> e : w.entrySet()) {
            pick -= e.getValue();
            if (pick < 0) {
                return e.getKey();
            }
        }
        throw new IllegalStateException("unreachable");
    }

    private static String enemyId(Runs runs, long[] r) {
        int total = 0;
        for (Runs.Enemy e : runs.enemies()) {
            total += e.weight();
        }
        int pick = roll(r, Math.max(1, total));
        for (Runs.Enemy e : runs.enemies()) {
            pick -= e.weight();
            if (pick < 0) {
                return e.id();
            }
        }
        return runs.enemies().get(0).id();
    }

    /**
     * A unit's stats (docs/26 §3): base × combat rank percent × (100 % +
     * mark) × morale percent, truncated once; frenzy adds its power percent.
     */
    static RunState.Unit unit(Runs runs, String id, String name, String species, String kind, int rank,
                              String kit, Runs.Stats base, int combatPercent, int moralePercent,
                              int markHealth, int markPower, int markAct) {
        Runs.RunsRaw c = runs.settings();
        long health = Math.max(1, (long) base.health() * combatPercent * (100 + markHealth) * moralePercent
                / 1_000_000L);
        long frenzy = Runs.KIT_FRENZY.equals(kit) ? c.frenzyPowerPercent : 0;
        long power = (long) base.power() * combatPercent * (100 + markPower) * moralePercent * (100 + frenzy)
                / 100_000_000L;
        int act = (int) Math.max(1, (long) base.actTicks() * (100 - markAct) / 100);
        boolean back = Runs.KIT_RANGED.equals(kit) || Runs.KIT_HEAL.equals(kit);
        return new RunState.Unit(id, name, species, kind, rank, kit, back, health, health, power, act, 0, 0);
    }

    /** Combat rank percent: 100 % + (multiplier − 100 %) × weight (docs/12 OQ-6). */
    static int combatPercent(int multiplier, int weightPercent) {
        return Math.max(1, 100 + (multiplier - 100) * weightPercent / 100);
    }

    // ------------------------------------------------------------------
    // one run tick
    // ------------------------------------------------------------------

    /** Advances the run clock by one tick. No-op once the run has ended. */
    void step() {
        if (outcome != null) {
            return;
        }
        clock++;
        if (RunState.PHASE_TRAVEL.equals(phase)) {
            if (clock >= phaseEnds) {
                enterNextZone();
            }
            return;
        }
        fightTick();
    }

    private void startTravel() {
        phase = RunState.PHASE_TRAVEL;
        phaseEnds = clock + Math.max(1, (long) cfg.travelSeconds * Balance.TICKS_PER_SECOND);
    }

    /** Auto-route (docs/26 OQ-4): the link with the fewest enemies, ties
     *  to the lower zone id. */
    private void enterNextZone() {
        List<Integer> options = new ArrayList<>();
        if (zone < 0) {
            for (int i = 0; i < zones.size(); i++) {
                if (zones.get(i).layer() == 0) {
                    options.add(i);
                }
            }
        } else {
            options.addAll(zones.get(zone).links());
        }
        int best = options.get(0);
        for (int z : options) {
            if (zones.get(z).foes().size() < zones.get(best).foes().size()
                    || (zones.get(z).foes().size() == zones.get(best).foes().size() && z < best)) {
                best = z;
            }
        }
        zone = best;
        RunState.Zone z = zones.get(zone);
        log.add(new SimEvent.RunZoneEntered(clock, zone, z.type(), z.foes().size()));
        switch (z.type()) {
            case RunState.ZONE_ROOM:
                findLoot(cfg.loot.getOrDefault(RunState.ZONE_ROOM, 0));
                startTravel();
                break;
            case RunState.ZONE_BEACON:
                long healed = 0;
                for (int i = 0; i < squad.size(); i++) {
                    RunState.Unit u = squad.get(i);
                    if (u.alive()) {
                        long h = Math.min(u.maxHealth(), u.health() + u.maxHealth() * cfg.beaconHealPercent / 100);
                        healed += h - u.health();
                        squad.set(i, u.withHealth(h));
                    }
                }
                log.add(new SimEvent.RunBeaconRest(clock, zone, healed));
                startTravel();
                break;
            default:
                startFight(z);
        }
    }

    private void startFight(RunState.Zone z) {
        foes.clear();
        for (int k = 0; k < z.foes().size(); k++) {
            RunState.Foe f = z.foes().get(k);
            Runs.Enemy e = runs.enemy(f.enemyId());
            int pct = combatPercent(people.rank(f.rank()).multiplier(), 100);
            foes.add(unit(runs, "foe-" + (k + 1), e.name(), e.id(), RunState.KIND_ENEMY, f.rank(), null,
                    e.stats(), pct, 100, 0, 0, 0));
        }
        for (int i = 0; i < squad.size(); i++) {
            squad.set(i, squad.get(i).withNextAct(clock + squad.get(i).actTicks()));
        }
        for (int i = 0; i < foes.size(); i++) {
            foes.set(i, foes.get(i).withNextAct(clock + foes.get(i).actTicks()));
        }
        phase = RunState.PHASE_FIGHT;
        fightStart = clock;
    }

    private void fightTick() {
        for (int i = 0; i < squad.size(); i++) {
            act(squad, i, foes);
        }
        for (int i = 0; i < foes.size(); i++) {
            act(foes, i, squad);
        }
        // end checks: wipe, won, retreat contingencies, the fight guard
        boolean anyStands = false;
        int membersStanding = 0;
        RunState.Unit hero = null;
        for (RunState.Unit u : squad) {
            if (RunState.KIND_HERO.equals(u.kind())) {
                hero = u;
            } else if (u.alive()) {
                anyStands = true;
                if (RunState.KIND_MEMBER.equals(u.kind())) {
                    membersStanding++;
                }
            }
        }
        if (!anyStands) {
            outcome = WIPE; // the hero auto-retreats (docs/04)
            return;
        }
        int dead = 0;
        for (RunState.Unit f : foes) {
            if (!f.alive()) {
                dead++;
            }
        }
        if (dead * 2 >= foes.size()) { // B1: a pack that lost half flees (docs/12)
            log.add(new SimEvent.RunFightWon(clock, zone, foes.size() - dead));
            RunState.Zone z = zones.get(zone);
            boolean boss = RunState.ZONE_BOSS.equals(z.type());
            findLoot(cfg.loot.getOrDefault(boss ? RunState.ZONE_BOSS : RunState.ZONE_ENCOUNTER, 0));
            foes.clear();
            if (boss) {
                outcome = SUCCESS;
            } else {
                startTravel();
            }
            return;
        }
        if (hero != null && (hero.health() <= 0
                || hero.health() * 100 < hero.maxHealth() * retreatHeroPercent)) {
            outcome = PARTIAL;
            return;
        }
        if (retreatMinSquad > 0 && membersStanding < retreatMinSquad) {
            outcome = PARTIAL;
            return;
        }
        if (clock - fightStart >= cfg.fightGuardTicks) {
            outcome = PARTIAL;
        }
    }

    /** One unit's action if it is due now (docs/26 §4). */
    private void act(List<RunState.Unit> side, int index, List<RunState.Unit> other) {
        RunState.Unit u = side.get(index);
        if (!u.alive() || u.nextAct() != clock) {
            return;
        }
        side.set(index, u.withNextAct(clock + u.actTicks()));
        u = side.get(index);
        boolean front = !u.back() || !anyFront(side);
        if (Runs.KIT_HEAL.equals(u.kit())) {
            int patient = -1;
            for (int i = 0; i < side.size(); i++) {
                RunState.Unit a = side.get(i);
                if (a.alive() && a.health() * 2 < a.maxHealth()
                        && (patient < 0 || a.health() * side.get(patient).maxHealth()
                        < side.get(patient).health() * a.maxHealth())) {
                    patient = i;
                }
            }
            if (patient >= 0) {
                RunState.Unit a = side.get(patient);
                side.set(patient, a.withHealth(Math.min(a.maxHealth(), a.health() + u.power() * cfg.healPowerTimes)));
                return;
            }
        }
        if (!front && !Runs.KIT_RANGED.equals(u.kit())) {
            return; // the back row waits for the front to fall
        }
        boolean otherFrontEmpty = !anyFront(other);
        int target = -1;
        int guard = -1;
        for (int i : targetOrder(other)) {
            RunState.Unit t = other.get(i);
            if (!t.alive() || (t.back() && !otherFrontEmpty)) {
                continue; // only the front row can be hit (or the back, once the front fell)
            }
            if (guard < 0 && Runs.KIT_GUARD.equals(t.kit())) {
                guard = i;
            }
            if (target < 0 || (Runs.KIT_WEAKEST.equals(u.kit()) && t.health() < other.get(target).health())) {
                target = i;
            }
        }
        if (guard >= 0) {
            target = guard; // guards are hit first
        }
        if (target < 0) {
            return;
        }
        RunState.Unit t = other.get(target);
        long damage = u.power();
        if (Runs.KIT_GUARD.equals(t.kit()) && damage > 0) {
            damage = Math.max(1, damage * cfg.guardDamagePercent / 100);
        }
        long left = Math.max(0, t.health() - damage);
        other.set(target, t.withHealth(left));
        if (left == 0) {
            log.add(new SimEvent.RunUnitFell(clock, t.id(), t.name(), t.kind()));
            if ((RunState.KIND_MEMBER.equals(u.kind()) || RunState.KIND_HERO.equals(u.kind()))
                    && t.rank() >= u.rank()) {
                long gain = Math.min(cfg.renown.killCap(), (long) cfg.renown.killBase() << Math.min(30, t.rank() - u.rank()));
                side.set(index, side.get(index).withRenown(side.get(index).renown() + gain));
            }
        }
    }

    /** Slot order for being hit: fodder first, then members, the hero
     *  last (it leads, the others shield it); enemies in their own order. */
    private static List<Integer> targetOrder(List<RunState.Unit> side) {
        List<Integer> order = new ArrayList<>();
        for (String kind : List.of(RunState.KIND_FODDER, RunState.KIND_MEMBER, RunState.KIND_ENEMY,
                RunState.KIND_HERO)) {
            for (int i = 0; i < side.size(); i++) {
                if (kind.equals(side.get(i).kind())) {
                    order.add(i);
                }
            }
        }
        return order;
    }

    /** True while a front-row unit of {@code side} stands. */
    private static boolean anyFront(List<RunState.Unit> side) {
        for (RunState.Unit u : side) {
            if (u.alive() && !u.back()) {
                return true;
            }
        }
        return false;
    }

    /** Adds {@code perDepth × depth} units split over the resources by
     *  three seeded weights (docs/26 §6). */
    private void findLoot(int perDepth) {
        long units = (long) perDepth * depth;
        if (units <= 0) {
            return;
        }
        List<String> ids = List.of("food", "wood", "stone");
        long[] r = {rng};
        long[] weights = new long[ids.size()];
        long total = 0;
        for (int i = 0; i < ids.size(); i++) {
            weights[i] = 1 + roll(r, 100);
            total += weights[i];
        }
        rng = r[0];
        long given = 0;
        for (int i = ids.size() - 1; i >= 0; i--) {
            long share = i == 0 ? units - given : units * weights[i] / total;
            loot.merge(ids.get(i), share, Long::sum);
            given += share;
        }
        log.add(new SimEvent.RunLootFound(clock, zone, units));
    }

    // ------------------------------------------------------------------
    // the run's own RNG (SplitMix64, as SimEngine)
    // ------------------------------------------------------------------

    static long next(long[] state) {
        state[0] += 0x9E3779B97F4A7C15L;
        long z = state[0];
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /** Uniform in [0, bound) (bound ≥ 1). */
    static int roll(long[] state, int bound) {
        return (int) Math.floorMod(next(state), (long) bound);
    }
}
