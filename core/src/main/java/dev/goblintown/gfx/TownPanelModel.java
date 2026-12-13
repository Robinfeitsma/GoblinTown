package dev.goblintown.gfx;

import dev.goblintown.sim.Balance;
import dev.goblintown.sim.Building;
import dev.goblintown.sim.Buildings;
import dev.goblintown.sim.Fixed;
import dev.goblintown.sim.GameState;
import dev.goblintown.sim.Member;
import dev.goblintown.sim.People;
import dev.goblintown.sim.SimEngine;
import dev.goblintown.sim.command.Command;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * What the construction panel shows (docs/18), derived from the engine and
 * the tables — no libGDX, so it is tested directly. Every button is an
 * {@link Action}: one sim command plus the sim's own refusal for it right
 * now (a dry run, {@link SimEngine#refusals()}), or a reason the screen
 * knows without asking (nothing to remove). No game number lives here.
 */
record TownPanelModel(
        List<BuildRow> build,
        List<SiteRow> sites,
        List<TownRow> town,
        List<RoleRow> roles,
        String production,
        int idle,
        int morale,
        int hungry,
        int defence,
        int maintained,
        boolean heroNeedsClasses,
        List<People.ClassDef> heroClasses,
        String population,
        List<BoonRow> boons,
        Action migrate) {

    /** A button: its label, the command it sends, and why it is disabled
     *  (null when enabled). */
    record Action(String label, Command command, String refusal) {
        boolean enabled() {
            return refusal == null;
        }
    }

    record BuildRow(String type, String name, String cost, String time, String effect, Action build) {
    }

    record SiteRow(String id, String name, int percent, String doneIn, int builders, int helpers,
                   boolean basic, Action addBuilder, Action removeBuilder, Action addHelper,
                   Action removeHelper, Action hero, Action cancel) {
    }

    record TownRow(String id, String name, int step, boolean maintained, String effect, Action upgrade,
                   List<Action> recruits, String note) {
    }

    /** docs/25: one boon ladder — "Industry 2 · +10 % output" and its
     *  Buy button. */
    record BoonRow(String id, String text, Action buy) {
    }

    record RoleRow(String role, int workers, int capacity, Action add, Action remove) {
    }

    static TownPanelModel of(SimEngine engine, Balance balance, Buildings table, People people) {
        GameState s = engine.snapshot();
        Function<Command, String> check = engine.refusals();
        Member hero = null;
        int idle = 0;
        for (Member m : s.members()) {
            if (m.hero()) {
                hero = m;
            }
            if (m.idle()) {
                idle++;
            }
        }

        List<BuildRow> build = new ArrayList<>();
        for (Buildings.BuildingDef def : table.defs()) {
            if (def.stepNumber() != 1) {
                continue;
            }
            Command c = new Command.Build(def.id());
            build.add(new BuildRow(def.id(), name(def.id()), cost(def), duration(def.progressCostFixed()
                    / Fixed.ONE), effect(def), new Action("Build", c, check.apply(c))));
        }

        List<SiteRow> sites = new ArrayList<>();
        List<TownRow> town = new ArrayList<>();
        for (Building b : s.buildings()) {
            if (b.underConstruction()) {
                sites.add(siteRow(b, s, table, hero, check));
            } else {
                town.add(townRow(b, s, engine, table, people, check));
            }
        }

        List<RoleRow> roles = new ArrayList<>();
        for (Balance.RoleDef role : balance.roles()) {
            int n = s.assignments().getOrDefault(role.id(), 0);
            Command add = new Command.AssignWorkers(role.id(), 1);
            Command remove = new Command.UnassignWorkers(role.id(), 1);
            roles.add(new RoleRow(role.id(), n, engine.roleCapacity(role.id()),
                    new Action("+", add, check.apply(add)),
                    new Action("-", remove, n == 0 ? "nobody on " + role.id() : null)));
        }

        // food is shown net of eating (docs/20)
        String eaten = people.enabled() && people.upkeep() != null ? people.upkeep().resource() : null;
        StringBuilder production = new StringBuilder();
        for (Balance.ResourceDef r : balance.resources()) {
            long perTick = engine.productionPerTickFixed(r.id())
                    - (r.id().equals(eaten) ? engine.eatingPerTickFixed() : 0);
            long perMinute = Fixed.unitsFloor(perTick * 60 * Balance.TICKS_PER_SECOND);
            if (perMinute != 0) {
                production.append(production.length() == 0 ? "" : "  ")
                        .append(r.id()).append(perMinute > 0 ? " +" : " ").append(perMinute).append("/min");
            }
        }

        boolean needsClasses = people.enabled() && hero != null && hero.classId() == null;
        return new TownPanelModel(build, sites, town, roles, production.toString(), idle, engine.morale(),
                engine.hungryCount(),
                engine.defence(), engine.maintainedBuildings().size(), needsClasses,
                needsClasses ? people.classesOpenTo(hero.species()) : List.of(),
                population(engine, people), boons(engine, balance),
                balance.boons().migrationMinTier() == null ? null
                        : new Action("Migrate (stay in this stratum)…", new Command.Migrate(),
                        engine.migrationRefusal()));
    }

    /** docs/25: a row per boon; Buy is disabled with the reason. */
    static List<BoonRow> boons(SimEngine engine, Balance balance) {
        List<BoonRow> rows = new ArrayList<>();
        for (Balance.BoonDef def : balance.boons().list()) {
            int level = engine.boonLevel(def.id());
            int percent = level * def.percentPerLevel();
            if (def.maxPercent() != null) {
                percent = Math.min(percent, def.maxPercent());
            }
            String name = Character.toUpperCase(def.id().charAt(0)) + def.id().substring(1);
            String text = name + " " + level + " · " + boonEffect(def.effect(), percent);
            long cost = balance.boons().costPoints(level + 1);
            String label = level + 1 > def.maxLevel() ? "At its limit"
                    : "Buy level " + (level + 1) + " (" + (cost < 0 ? "—" : String.format("%,d", cost)) + " hoard)";
            rows.add(new BoonRow(def.id(), text,
                    new Action(label, new Command.BuyBoon(def.id()), engine.boonRefusal(def.id()))));
        }
        return rows;
    }

    private static String boonEffect(String effect, int percent) {
        if (Balance.BoonDef.PRODUCTION.equals(effect)) {
            return "+" + percent + " % output";
        }
        if (Balance.BoonDef.STORAGE.equals(effect)) {
            return "+" + percent + " % storage";
        }
        if (Balance.BoonDef.BUILDING.equals(effect)) {
            return "+" + percent + " % building and maintenance";
        }
        return "−" + percent + " % joining waits";
    }

    /** docs/24: "members 42/60", plus horde and hoard once there are any,
     *  and the next wanderer's countdown. */
    static String population(SimEngine engine, People people) {
        if (!people.enabled()) {
            return "";
        }
        GameState s = engine.snapshot();
        StringBuilder sb = new StringBuilder("members " + s.members().size());
        if (engine.memberCap() != Integer.MAX_VALUE) {
            sb.append('/').append(engine.memberCap());
        }
        long horde = 0;
        for (long n : engine.horde().values()) {
            horde += n;
        }
        if (horde > 0) {
            sb.append("   horde ").append(horde);
        }
        long hoard = Fixed.unitsFloor(engine.hoardFixed());
        if (hoard > 0) {
            sb.append("   hoard ").append(hoard);
        }
        Long due = engine.wandererDue("goblin");
        if (due != null) {
            sb.append("   next wanderer in ").append(duration(due - s.tick()));
        }
        return sb.toString();
    }

    private static SiteRow siteRow(Building b, GameState s, Buildings table, Member hero,
                                   Function<Command, String> check) {
        Buildings.BuildingDef target = table.type(b.targetType());
        int builders = s.builderAssignments().getOrDefault(b.id(), 0);
        int helpers = s.helperAssignments().getOrDefault(b.id(), 0);
        long cost = target.progressCostFixed();
        int percent = (int) (b.progress() * 100 / Math.max(1, cost));
        long rate = builders * Fixed.ONE + helpers * table.helperProgressPerTickFixed();
        String doneIn = rate <= 0 ? "nobody working"
                : "done in " + duration(Fixed.ceilDiv(cost - b.progress(), rate));
        String label = b.complete() ? name(b.type()) + " -> " + name(b.upgradeTo()) : name(b.type());
        Command addB = new Command.AssignBuilders(b.id(), 1);
        Command addH = new Command.AssignHelpers(b.id(), 1);
        Command cancel = new Command.CancelSite(b.id());
        Action heroAction = null;
        if (hero != null && !b.id().equals(hero.siteId())) {
            Command h = new Command.AssignMemberToSite(hero.id(), b.id());
            heroAction = new Action("Hero", h, check.apply(h));
        }
        return new SiteRow(b.id(), label, percent, doneIn, builders, helpers, target.isBasic(),
                new Action("+", addB, check.apply(addB)),
                new Action("-", new Command.UnassignBuilders(b.id(), 1), builders == 0 ? "no builders" : null),
                new Action("+", addH, check.apply(addH)),
                new Action("-", new Command.UnassignHelpers(b.id(), 1), helpers == 0 ? "no helpers" : null),
                heroAction, new Action("Cancel", cancel, check.apply(cancel)));
    }

    private static TownRow townRow(Building b, GameState s, SimEngine engine, Buildings table, People people,
                                   Function<Command, String> check) {
        Buildings.BuildingDef def = table.type(b.type());
        Buildings.BuildingDef next = table.nextStepOf(b.type());
        Action upgrade = null;
        if (next != null) {
            Command c = new Command.Upgrade(b.id());
            upgrade = new Action("Upgrade to " + name(next.id()) + " (" + cost(next) + ")", c, check.apply(c));
        }
        List<Action> recruits = new ArrayList<>();
        String note = null;
        if (people.enabled() && def.canRecruit()) {
            if (s.recruitDueTick() != null) {
                String species = s.recruitSpecies() == null ? "goblin" : s.recruitSpecies();
                note = species + " recruit arrives in " + duration(s.recruitDueTick() - s.tick());
            } else {
                // docs/23: one button per species; orcs and trolls need a home of their own
                List<String> species = new ArrayList<>(people.speciesIds());
                if (species.isEmpty()) {
                    species.add("goblin");
                }
                for (String kind : species) {
                    Command c = new Command.Recruit("goblin".equals(kind) ? null : kind);
                    recruits.add(new Action("Recruit " + kind + " (" + costOf(people.recruitCost(kind)) + ")",
                            c, check.apply(c)));
                }
            }
        }
        return new TownRow(b.id(), name(b.type()), def.stepNumber(),
                engine.maintainedBuildings().contains(b.id()), effect(def), upgrade, recruits, note);
    }

    /** "gathering-spot" → "Gathering spot" (no display names in the
     *  tables yet). */
    static String name(String id) {
        String spaced = id.replace('-', ' ');
        return spaced.isEmpty() ? spaced : Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1);
    }

    static String cost(Buildings.BuildingDef def) {
        return costOf(def.cost());
    }

    private static String costOf(List<Buildings.CostEntry> cost) {
        if (cost.isEmpty()) {
            return "free";
        }
        StringBuilder sb = new StringBuilder();
        for (Buildings.CostEntry e : cost) {
            sb.append(sb.length() == 0 ? "" : ", ").append(e.amount()).append(' ').append(e.resource());
        }
        return sb.toString();
    }

    /** What a building does, from its table fields (docs/09 kinds). */
    static String effect(Buildings.BuildingDef def) {
        List<String> parts = new ArrayList<>();
        if (def.hosts() != null) {
            parts.add(def.slotCount() + " " + def.hosts() + " slots");
        }
        for (Map.Entry<String, Long> bonus : def.capacityBonus().entrySet()) {
            parts.add("+" + bonus.getValue() + " " + bonus.getKey() + " storage");
        }
        if (def.defenceValue() > 0) {
            parts.add("defence " + def.defenceValue());
        }
        if (def.isHeroHome()) {
            parts.add("the hero's home");
        } else if (def.residentCount() > 0) {
            parts.add("houses " + def.residentCount() + (def.homeSpecies() == null ? "" : " " + def.homeSpecies() + "s"));
        }
        if (def.canRecruit()) {
            parts.add("recruits");
        }
        if (def.grantsTier() > 0) {
            parts.add("tier " + def.grantsTier());
        }
        return String.join(", ", parts);
    }

    /** Ticks → "m:ss" or "h:mm:ss" (60 ticks per second). */
    static String duration(long ticks) {
        long seconds = Math.max(0, ticks) / Balance.TICKS_PER_SECOND;
        long h = seconds / 3600;
        long m = seconds / 60 % 60;
        long sec = seconds % 60;
        return h > 0 ? String.format("%d:%02d:%02d", h, m, sec) : String.format("%d:%02d", m, sec);
    }
}
