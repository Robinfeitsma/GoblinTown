package dev.goblintown.sim;

import dev.goblintown.sim.event.SimEvent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The rules of a run in progress (docs/26 run system v1): dungeon
 * generation, the automatic route, deterministic combat, contingencies and
 * loot, and combat nerve (docs/27). Works on a mutable copy of a {@link RunState}; integers only, its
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
    private final Runs.Nerve nv;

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
        this.nv = cfg.nerve;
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
                zones.add(new RunState.Zone(layer, type, links, foes, zoneLight(runs, type, foes)));
            }
            first = nextFirst;
        }
        long travel = Math.max(1, (long) runs.settings().travelSeconds * Balance.TICKS_PER_SECOND);
        return new RunState(r[0], depth, 0, zones, -1, RunState.PHASE_TRAVEL, travel, 0, squad, List.of(),
                Map.of(), away, retreatHeroPercent, retreatMinSquad, List.of(), launchTick);
    }

    /** docs/27 §3a v1: dim where Highfolk hold the zone or at a beacon,
     *  else dark. */
    static String zoneLight(Runs runs, String type, List<RunState.Foe> foes) {
        if (RunState.ZONE_BEACON.equals(type)) {
            return Runs.LIGHT_DIM;
        }
        for (RunState.Foe f : foes) {
            if (Runs.SIDE_HIGHFOLK.equals(runs.speciesNerve(runs.enemy(f.enemyId()).species()).side())) {
                return Runs.LIGHT_DIM;
            }
        }
        return Runs.LIGHT_DARK;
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
        return unit(runs, id, name, species, kind, rank, kit, base, combatPercent, moralePercent, markHealth,
                markPower, markAct, 100, null, null);
    }

    /** As above, with the starting nerve, leader kit and move of docs/27. */
    static RunState.Unit unit(Runs runs, String id, String name, String species, String kind, int rank,
                              String kit, Runs.Stats base, int combatPercent, int moralePercent,
                              int markHealth, int markPower, int markAct, int nerve, String leader, String move) {
        Runs.RunsRaw c = runs.settings();
        long health = Math.max(1, (long) base.health() * combatPercent * (100 + markHealth) * moralePercent
                / 1_000_000L);
        long frenzy = Runs.KIT_FRENZY.equals(kit) ? c.frenzyPowerPercent : 0;
        long power = (long) base.power() * combatPercent * (100 + markPower) * moralePercent * (100 + frenzy)
                / 100_000_000L;
        int act = (int) Math.max(1, (long) base.actTicks() * (100 - markAct) / 100);
        boolean back = Runs.KIT_RANGED.equals(kit) || Runs.KIT_HEAL.equals(kit);
        return new RunState.Unit(id, name, species, kind, rank, kit, back, health, health, power, act, 0, 0, nerve,
                false, 0, 0, leader, move);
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
                    if (u.fighting()) {
                        long h = Math.min(u.maxHealth(), u.health() + u.maxHealth() * cfg.beaconHealPercent / 100);
                        healed += h - u.health();
                        squad.set(i, u.withHealth(h));
                    }
                }
                log.add(new SimEvent.RunBeaconRest(clock, zone, healed));
                for (int i = 0; i < squad.size(); i++) {
                    gain(squad, i, nv.beaconGain); // docs/27 §1
                }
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
            foes.add(unit(runs, "foe-" + (k + 1), e.name(), e.species(), RunState.KIND_ENEMY, f.rank(), null,
                    e.stats(), pct, 100, 0, 0, 0, nv.startEnemy, null, e.move()));
        }
        for (int i = 0; i < squad.size(); i++) {
            squad.set(i, squad.get(i).withNextAct(clock + squad.get(i).actTicks()));
        }
        for (int i = 0; i < foes.size(); i++) {
            foes.set(i, foes.get(i).withNextAct(clock + foes.get(i).actTicks()));
        }
        phase = RunState.PHASE_FIGHT;
        fightStart = clock;
        if (RunState.ZONE_BOSS.equals(z.type()) && nv.dread > 0) { // docs/27 §3: Dread
            log.add(new SimEvent.RunNerveMove(clock, foes.isEmpty() ? "boss" : foes.get(0).id(),
                    foes.isEmpty() ? "the boss" : foes.get(0).name(), Runs.MOVE_DREAD, nv.dread));
            for (int i = 0; i < squad.size(); i++) {
                lose(squad, i, nv.dread);
            }
            checkBreaks(squad, foes);
        }
    }

    private void fightTick() {
        for (int i = 0; i < squad.size(); i++) {
            act(squad, i, foes);
            checkBreaks(squad, foes);
            checkBreaks(foes, squad);
        }
        for (int i = 0; i < foes.size(); i++) {
            act(foes, i, squad);
            checkBreaks(squad, foes);
            checkBreaks(foes, squad);
        }
        // end checks: the squad gone, won, retreat contingencies, the guard
        boolean anyFights = false;
        boolean anyFled = false;
        int membersStanding = 0;
        RunState.Unit hero = null;
        for (RunState.Unit u : squad) {
            if (RunState.KIND_HERO.equals(u.kind())) {
                hero = u;
                continue;
            }
            anyFled |= u.fled();
            if (u.fighting()) {
                anyFights = true;
                if (RunState.KIND_MEMBER.equals(u.kind())) {
                    membersStanding++;
                }
            }
        }
        if (!anyFights) {
            // docs/27 §6: a broken squad retreats; a wipe only when all fell
            outcome = anyFled ? PARTIAL : WIPE;
            return;
        }
        int fighting = 0;
        int fled = 0;
        for (RunState.Unit f : foes) {
            if (f.fighting()) {
                fighting++;
            } else if (f.fled()) {
                fled++;
            }
        }
        if (fighting == 0) { // docs/27 §6: won when no enemy still fights
            log.add(new SimEvent.RunFightWon(clock, zone, fled));
            RunState.Zone z = zones.get(zone);
            boolean boss = RunState.ZONE_BOSS.equals(z.type());
            findLoot(cfg.loot.getOrDefault(boss ? RunState.ZONE_BOSS : RunState.ZONE_ENCOUNTER, 0));
            foes.clear();
            for (int i = 0; i < squad.size(); i++) {
                gain(squad, i, nv.victoryGain); // docs/27 §1
            }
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

    /** One unit's action if it is due now (docs/26 §4, docs/27). */
    private void act(List<RunState.Unit> side, int index, List<RunState.Unit> other) {
        RunState.Unit u = side.get(index);
        if (!u.fighting() || u.nextAct() != clock) {
            return;
        }
        side.set(index, u.withNextAct(clock + u.actTicks()).withActions(u.actions() + 1));
        // docs/27: the fear debuff and the zone's light act first; a unit
        // they break flees on this action instead of acting
        u = side.get(index);
        if (u.fear() > 0) {
            side.set(index, u.withFear(u.fear() - 1));
            lose(side, index, nv.fearPerAction);
        }
        int light = runs.speciesNerve(u.species()).light(zones.get(zone).light());
        if (light > 0) {
            gain(side, index, light);
        } else {
            lose(side, index, -light);
        }
        checkBreaks(side, other);
        u = side.get(index);
        if (!u.fighting()) {
            return;
        }
        if (Runs.LEADER_BANNER.equals(u.leader())) { // docs/27 §4
            for (int i = 0; i < side.size(); i++) {
                if (i != index) {
                    gain(side, i, nv.bannerGain);
                }
            }
        }
        if (Runs.MOVE_WAR_HORN.equals(u.move()) && u.actions() % nv.warHornEvery == 0) {
            log.add(new SimEvent.RunNerveMove(clock, u.id(), u.name(), Runs.MOVE_WAR_HORN, nv.warHorn));
            for (int i = 0; i < other.size(); i++) {
                lose(other, i, nv.warHorn);
            }
            return; // instead of an attack
        }
        boolean front = !u.back() || !anyFront(side);
        if (Runs.KIT_HEAL.equals(u.kit())) {
            int patient = -1;
            for (int i = 0; i < side.size(); i++) {
                RunState.Unit a = side.get(i);
                if (a.fighting() && a.health() * 2 < a.maxHealth()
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
            if (Runs.LEADER_RALLY.equals(u.leader())) { // docs/27 §4: rally instead
                int low = -1;
                for (int i = 0; i < side.size(); i++) {
                    RunState.Unit a = side.get(i);
                    if (i != index && a.fighting() && a.nerve() < 100
                            && (low < 0 || a.nerve() < side.get(low).nerve())) {
                        low = i;
                    }
                }
                if (low >= 0) {
                    gain(side, low, nv.rallyGain);
                    return;
                }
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
            if (!t.fighting() || (t.back() && !otherFrontEmpty)) {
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
        if (u.nerve() < nv.shakenBelow && damage > 0) { // docs/27 §5: shaken
            damage = Math.max(1, damage * (100 - nv.shakenPowerPercent) / 100);
        }
        if (Runs.KIT_GUARD.equals(t.kit()) && damage > 0) {
            damage = Math.max(1, damage * cfg.guardDamagePercent / 100);
        }
        long left = Math.max(0, t.health() - damage);
        other.set(target, t.withHealth(left));
        // docs/27 §3: the hit costs nerve by the share of health lost
        lose(other, target, (int) ((t.health() - left) * nv.hitScale / t.maxHealth()));
        if (Runs.MOVE_SMASH.equals(u.move())) {
            lose(other, target, nv.smash);
        }
        if (Runs.MOVE_WEB_OF_FEAR.equals(u.move()) && left > 0) {
            other.set(target, other.get(target).withFear(nv.fearActions));
        }
        if (RunState.KIND_HERO.equals(t.kind()) && t.health() * 2 >= t.maxHealth() && left * 2 < t.maxHealth()) {
            for (int i = 0; i < other.size(); i++) { // the hero falls below half
                if (i != target) {
                    lose(other, i, nv.heroHalf);
                }
            }
        }
        if (left == 0) {
            log.add(new SimEvent.RunUnitFell(clock, t.id(), t.name(), t.kind()));
            for (int i = 0; i < other.size(); i++) { // an ally falls
                if (i != target) {
                    lose(other, i, t.rank() > other.get(i).rank() ? nv.allyFallsOutranked : nv.allyFalls);
                }
            }
            gain(side, index, nv.killGain);
            for (int i = 0; i < side.size(); i++) {
                if (i != index) {
                    gain(side, i, nv.allyKillGain);
                }
            }
            if (Runs.MOVE_TERRIFYING_BLOW.equals(u.move())) {
                log.add(new SimEvent.RunNerveMove(clock, u.id(), u.name(), Runs.MOVE_TERRIFYING_BLOW,
                        nv.terrifyingBlow));
                for (int i = 0; i < other.size(); i++) {
                    lose(other, i, nv.terrifyingBlow);
                }
            }
            if ((RunState.KIND_MEMBER.equals(u.kind()) || RunState.KIND_HERO.equals(u.kind()))
                    && t.rank() >= u.rank()) {
                long gain = Math.min(cfg.renown.killCap(), (long) cfg.renown.killBase() << Math.min(30, t.rank() - u.rank()));
                side.set(index, side.get(index).withRenown(side.get(index).renown() + gain));
            }
        }
    }

    // ------------------------------------------------------------------
    // nerve (docs/27)
    // ------------------------------------------------------------------

    /** Nerve lost by a fighting unit; a standing Steady leader on its side
     *  takes a share off (two leaders don't stack). */
    private void lose(List<RunState.Unit> side, int i, int amount) {
        RunState.Unit u = side.get(i);
        if (amount <= 0 || !u.fighting()) {
            return;
        }
        if (hasLeader(side, Runs.LEADER_STEADY)) {
            amount = amount * (100 - nv.steadyPercent) / 100;
        }
        side.set(i, u.withNerve(Math.max(0, u.nerve() - amount)));
    }

    private void gain(List<RunState.Unit> side, int i, int amount) {
        RunState.Unit u = side.get(i);
        if (amount <= 0 || !u.fighting()) {
            return;
        }
        side.set(i, u.withNerve(Math.min(100, u.nerve() + amount)));
    }

    private static boolean hasLeader(List<RunState.Unit> side, String leader) {
        for (RunState.Unit u : side) {
            if (u.fighting() && leader.equals(u.leader())) {
                return true;
            }
        }
        return false;
    }

    /** The unit's breaking point (docs/27 §2, §3a), or −1 when it never
     *  breaks: the hero, and the top behaviour tier. */
    private int breakingPoint(RunState.Unit u) {
        return breakingPoint(runs, people, u);
    }

    static int breakingPoint(Runs runs, People people, RunState.Unit u) {
        if (RunState.KIND_HERO.equals(u.kind())) {
            return -1;
        }
        int base;
        if (RunState.KIND_FODDER.equals(u.kind())) {
            base = runs.nerve().fodderBreak;
        } else {
            String tier = people.rank(u.rank()).behaviour(); // "B1".."B7"
            base = runs.nerve().breakByTier.get(Integer.parseInt(tier.substring(1)) - 1);
        }
        if (base < 0) {
            return -1;
        }
        return Math.max(0, base + runs.speciesNerve(u.species()).steadiness());
    }

    /** Units of {@code side} below their breaking point flee, in act order
     *  (no cascade: breaking costs allies nothing); the other side takes
     *  heart. A standing Banner holds them. */
    private void checkBreaks(List<RunState.Unit> side, List<RunState.Unit> other) {
        if (hasLeader(side, Runs.LEADER_BANNER)) {
            return;
        }
        for (int i = 0; i < side.size(); i++) {
            RunState.Unit u = side.get(i);
            int point = breakingPoint(u);
            if (u.fighting() && point >= 0 && u.nerve() < point) {
                side.set(i, u.asFled());
                log.add(new SimEvent.RunUnitBroke(clock, u.id(), u.name(), u.kind()));
                for (int j = 0; j < other.size(); j++) {
                    gain(other, j, nv.foeBreaksGain);
                }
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
            if (u.fighting() && !u.back()) {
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
