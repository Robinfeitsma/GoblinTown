package dev.goblintown.sim;

import dev.goblintown.sim.command.Command;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Pacing probe (docs/22 OQ-4, balance pass): a greedy, deterministic player
 * bot that climbs the hall ladder through the command boundary only, and
 * prints when each town tier is reached. A measuring tool, not a gate:
 * runs only with {@code GT_PACING=1}
 * ({@code GT_PACING=1 ./gradlew :sim:test --tests 'dev.goblintown.sim.PacingProbe'}).
 * {@code GT_PACING_HOURS} caps the run (default 96 h); {@code GT_PACING_ON}
 * keeps running after tier 5; {@code GT_PACING_SEED} picks the seed.
 *
 * <p>Strategy, decided once per game minute: keep the hall upgrading,
 * build what the next hall step requires, add storage when the next price
 * does not fit, keep free home slots open, add or upgrade workplaces when
 * members are idle, keep food production above eating (hunting, hall
 * recruits when food is plentiful), and staff everything.
 */
@EnabledIfEnvironmentVariable(named = "GT_PACING", matches = ".+")
class PacingProbe {

    private static final int STEP = 60 * Balance.TICKS_PER_SECOND;

    private final Buildings table = TestSupport.buildings();
    private SimEngine e;

    @Test
    void climbTheHallLadder() {
        long hours = Long.parseLong(System.getenv().getOrDefault("GT_PACING_HOURS", "96"));
        long seed = Long.parseLong(System.getenv().getOrDefault("GT_PACING_SEED", "20260211"));
        e = TestSupport.foundedTown(seed);
        e.execute(new Command.ChooseHeroClasses("mason", "woodcutter"));
        int tier = 0;
        long end = hours * 3600 * Balance.TICKS_PER_SECOND;
        StringBuilder out = new StringBuilder("pacing seed " + seed + "\n");
        long nextHourly = 3600L * Balance.TICKS_PER_SECOND;
        while (e.tick() < end && (tier < 5 || System.getenv().containsKey("GT_PACING_ON"))) {
            decide();
            e.catchUp(STEP);
            if (e.townTier() > tier) {
                tier = e.townTier();
                out.append(String.format("tier %d at %s — %s%n", tier, clock(e.tick()), census()));
            }
            if (e.tick() >= nextHourly) {
                out.append(String.format("  %s %s%n", clock(e.tick()), census()));
                nextHourly += 3600L * Balance.TICKS_PER_SECOND;
            }
        }
        System.out.print(out);
    }

    private String census() {
        GameState s = e.snapshot();
        long homes = 0;
        for (Building b : s.buildings()) {
            if (b.complete() && table.type(b.type()).isCommonHome()) {
                homes++;
            }
        }
        return String.format("members %d, homes %d, buildings %d, gatherer %d/%d miner %d/%d builder %d/%d, "
                        + "wood %d stone %d food %d, horde %s hoard %d",
                s.members().size(), homes, s.buildings().size(),
                s.assignments().get("gatherer"), e.roleCapacity("gatherer"),
                s.assignments().get("miner"), e.roleCapacity("miner"),
                s.assignments().get("builder"), e.roleCapacity("builder"),
                units(s, "wood"), units(s, "stone"), units(s, "food"), s.horde(), Fixed.unitsFloor(s.hoard()));
    }

    private static long units(GameState s, String r) {
        return Fixed.unitsFloor(s.stockpile().get(r));
    }

    private static String clock(long tick) {
        long min = tick / (60L * Balance.TICKS_PER_SECOND);
        return String.format("%dh%02d", min / 60, min % 60);
    }

    // ---------------------------------------------------------------- decide

    private boolean tryRun(Command c) {
        try {
            e.execute(c);
            return true;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private void decide() {
        GameState s = e.snapshot();
        Buildings.BuildingDef next = nextHallStep(s);
        // 1. the hall
        Building hall = ladder(s, "hall").stream().findFirst().orElse(null);
        if (hall != null && hall.complete() && hall.upgradeTo() == null && next != null) {
            tryRun(new Command.Upgrade(hall.id()));
        }
        // 2. what the next hall step needs
        if (next != null) {
            for (String req : next.requires()) {
                obtain(req, needed(next, req));
            }
            // 3. storage that fits the price
            for (Buildings.CostEntry c : next.cost()) {
                if (Fixed.fromUnits(c.amount()) > e.storageCapFixed(c.resource())) {
                    growStorage(c.resource());
                }
            }
        }
        s = e.snapshot();
        // 4. homes: keep free slots open (free burrows), upgrade when rich
        int free = 0;
        int homeSites = 0;
        for (Building b : s.buildings()) {
            Buildings.BuildingDef d = table.type(b.type());
            if (d.isCommonHome() && d.homeSpecies() == null) {
                free += b.vacantSince().size();
                homeSites += b.underConstruction() ? 1 : 0;
            }
        }
        if (free < 2 && homeSites < 2) {
            tryRun(new Command.Build("burrow"));
        }
        if (fill(s, "wood") > 60 && fill(s, "stone") > 40) {
            upgradeLowest(s, "housing");
        }
        // 5. workplaces when members wait for work
        long idle = s.members().stream().filter(m -> m.idle() && !m.hero()).count();
        if (idle > 0) {
            String role = fill(s, "wood") <= fill(s, "stone") ? "gatherer" : "miner";
            if (!upgradeLowest(s, role)) {
                tryRun(new Command.Build(role.equals("gatherer") ? "gathering-spot" : "digging-spot"));
            }
        }
        if (e.roleCapacity("builder") < 2 + sitesNeedingBuilders(s) && !upgradeLowest(s, "builder")) {
            if (ladder(s, "builder").isEmpty()) {
                tryRun(new Command.Build("builders-lean-to"));
            }
        }
        if (units(s, "food") >= 0 && e.storageCapFixed("food") < Fixed.fromUnits(600)) {
            growStorage("food");
        }
        staff();
        food();
    }

    private int needed(Buildings.BuildingDef next, String req) {
        int n = 0;
        for (String r : next.requires()) {
            n += r.equals(req) ? 1 : 0;
        }
        return n;
    }

    private Buildings.BuildingDef nextHallStep(GameState s) {
        for (Building b : s.buildings()) {
            if (table.type(b.type()).ladderId().equals("hall")) {
                return b.complete() ? table.nextStepOf(b.type()) : null;
            }
        }
        return null;
    }

    private List<Building> ladder(GameState s, String ladder) {
        List<Building> out = new ArrayList<>();
        for (Building b : s.buildings()) {
            if (table.type(b.type()).ladderId().equals(ladder)) {
                out.add(b);
            }
        }
        return out;
    }

    /** Gets {@code count} buildings of {@code type} (or higher on its
     *  ladder): upgrade the highest lower step, else build step 1. */
    private void obtain(String type, int count) {
        Buildings.BuildingDef want = table.type(type);
        GameState s = e.snapshot();
        int have = 0;
        Building best = null;
        for (Building b : ladder(s, want.ladderId())) {
            Buildings.BuildingDef d = table.type(b.type());
            if (b.complete() && d.stepNumber() >= want.stepNumber()) {
                have++;
            } else if (b.upgradeTo() != null || !b.complete()) {
                return; // on its way
            } else if (best == null || d.stepNumber() > table.type(best.type()).stepNumber()) {
                best = b;
            }
        }
        if (have >= count) {
            return;
        }
        if (best != null) {
            tryRun(new Command.Upgrade(best.id()));
        } else {
            for (Buildings.BuildingDef d : table.defs()) {
                if (d.ladderId().equals(want.ladderId()) && d.stepNumber() == 1) {
                    tryRun(new Command.Build(d.id()));
                }
            }
        }
    }

    private void growStorage(String resource) {
        String ladder = resource + "-storage";
        GameState s = e.snapshot();
        for (Building b : ladder(s, ladder)) {
            if (b.underConstruction()) {
                return;
            }
        }
        if (!upgradeLowest(s, ladder)) {
            for (Buildings.BuildingDef d : table.defs()) {
                if (d.ladderId().equals(ladder) && d.stepNumber() == 1) {
                    tryRun(new Command.Build(d.id()));
                }
            }
        }
    }

    /** Upgrades the lowest complete, idle building of a ladder; true when
     *  an upgrade started (or one is already under way). */
    private boolean upgradeLowest(GameState s, String ladder) {
        Building lowest = null;
        for (Building b : ladder(s, ladder)) {
            if (b.underConstruction()) {
                if (b.complete()) {
                    return true;
                }
                continue;
            }
            if (table.nextStepOf(b.type()) != null && (lowest == null
                    || table.type(b.type()).stepNumber() < table.type(lowest.type()).stepNumber())) {
                lowest = b;
            }
        }
        return lowest != null && tryRun(new Command.Upgrade(lowest.id()));
    }

    private static int fill(GameState s, String r) {
        return (int) (units(s, r) * 100 / Math.max(1, capUnits(s, r)));
    }

    private static long capUnits(GameState s, String r) {
        return CAPS.getOrDefault(r, 1L);
    }

    private static final Map<String, Long> CAPS = new java.util.HashMap<>();

    private int sitesNeedingBuilders(GameState s) {
        int n = 0;
        for (Building b : s.buildings()) {
            if (b.underConstruction()) {
                n++;
            }
        }
        return n;
    }

    /** Idle members get work: builders first while sites wait, then the
     *  scarcer resource's role; builders and helpers go to sites. */
    private void staff() {
        for (String r : List.of("wood", "stone", "food")) {
            CAPS.put(r, Fixed.unitsFloor(e.storageCapFixed(r)));
        }
        GameState s = e.snapshot();
        int sites = sitesNeedingBuilders(s);
        for (Member m : s.members()) {
            if (!m.idle() || m.hero()) {
                continue;
            }
            GameState now = e.snapshot();
            int builders = now.assignments().get("builder");
            List<String> order = builders < 2 * sites ? List.of("builder", "gatherer", "miner")
                    : fill(now, "wood") <= fill(now, "stone") ? List.of("gatherer", "miner", "builder")
                    : List.of("miner", "gatherer", "builder");
            boolean placed = false;
            for (String role : order) {
                if (tryRun(new Command.AssignMember(m.id(), role))) {
                    placed = true;
                    break;
                }
            }
            if (!placed) {
                for (Building b : now.buildings()) {
                    if (b.underConstruction() && table.type(b.targetType()).isBasic()
                            && tryRun(new Command.AssignMemberToSite(m.id(), b.id()))) {
                        break;
                    }
                }
            }
        }
        // free builders onto sites, non-basic first, two per site
        s = e.snapshot();
        for (boolean basic : new boolean[] {false, true}) {
            for (Building b : s.buildings()) {
                if (b.underConstruction() && table.type(b.targetType()).isBasic() == basic) {
                    long on = e.snapshot().members().stream().filter(m -> b.id().equals(m.siteId())).count();
                    for (long k = on; k < 3; k++) {
                        if (!tryRun(new Command.AssignBuilders(b.id(), 1))) {
                            break;
                        }
                    }
                }
            }
        }
        // the hero builds too
        s = e.snapshot();
        Member hero = s.members().get(0);
        if (hero.siteId() == null) {
            for (Building b : s.buildings()) {
                if (b.underConstruction() && tryRun(new Command.AssignMemberToSite(hero.id(), b.id()))) {
                    break;
                }
            }
        }
    }

    /** Food above eating: hunters on, hall recruits when food is rich. */
    private void food() {
        GameState s = e.snapshot();
        long net = e.productionPerTickFixed("food") - e.eatingPerTickFixed();
        if (net <= 0 || units(s, "food") < 100) {
            for (Member m : s.members()) {
                if ("gatherer".equals(m.roleId()) && !m.hunting() && !"forager".equals(m.classId())
                        && tryRun(new Command.Hunt(m.id(), true))) {
                    return;
                }
            }
        } else if (units(s, "food") > 300) {
            tryRun(new Command.Recruit());
        }
    }
}
