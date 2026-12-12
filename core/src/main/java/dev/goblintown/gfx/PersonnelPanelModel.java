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
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * What the personnel panel shows (docs/21), derived from the engine and the
 * tables — no libGDX, so it is tested directly. Only the expanded member
 * gets its job buttons (each is a dry run, {@link SimEngine#refusals()}),
 * so a large roster stays cheap. No game number lives here.
 */
record PersonnelPanelModel(List<MemberRow> members, List<DeserterRow> deserters) {

    /** docs/21 §Rules: rank is the default; group = meal-line order. */
    enum Sort { RANK, NAME, JOB, LOYALTY, GROUP }

    enum Filter { ALL, IDLE, WARNINGS }

    /** One member. The detail lines and {@code jobs} are filled only for
     *  the expanded member (empty otherwise). */
    record MemberRow(String id, boolean hero, String summary, List<String> warnings, List<String> details,
                     List<TownPanelModel.Action> jobs) {
    }

    record DeserterRow(String id, String text) {
    }

    private static final long HOUR_TICKS = 3600L * Balance.TICKS_PER_SECOND;

    static PersonnelPanelModel of(SimEngine engine, Balance balance, Buildings table, People people,
                                  Sort sort, Filter filter, String expandedId) {
        GameState s = engine.snapshot();
        Map<String, Member> byId = new HashMap<>();
        for (Member m : s.members()) {
            byId.put(m.id(), m);
        }
        Map<String, Building> buildings = new HashMap<>();
        for (Building b : s.buildings()) {
            buildings.put(b.id(), b);
        }
        Map<String, Integer> followers = new HashMap<>();
        for (Member m : s.members()) {
            if (m.leaderId() != null) {
                followers.merge(m.leaderId(), 1, Integer::sum);
            }
        }
        List<String> line = engine.mealLineIds();

        List<Member> order = new ArrayList<>(s.members());
        Comparator<Member> heroFirst = Comparator.comparing(m -> !m.hero());
        Comparator<Member> by;
        switch (sort) {
            case NAME:
                by = Comparator.comparing(m -> m.name() == null ? "" : m.name());
                break;
            case JOB:
                by = Comparator.comparing(m -> job(m, buildings, table));
                break;
            case LOYALTY:
                by = Comparator.comparingLong(Member::alignment); // the wavering first
                break;
            case GROUP:
                by = Comparator.comparingInt(m -> line.indexOf(m.id()));
                break;
            default:
                by = Comparator.comparingInt(m -> -m.rank());
        }
        order.sort(heroFirst.thenComparing(by).thenComparing(Member::id));

        List<MemberRow> rows = new ArrayList<>();
        for (Member m : order) {
            List<String> warnings = warnings(engine, people, table, buildings, m);
            boolean idle = m.roleId() == null && m.siteId() == null;
            if ((filter == Filter.IDLE && !idle) || (filter == Filter.WARNINGS && warnings.isEmpty())) {
                continue;
            }
            String summary = (m.name() == null ? m.id() : m.name()) + " · " + m.species() + " · "
                    + rankName(people, m.rank()) + " · " + classes(m) + " · " + job(m, buildings, table)
                    + " · " + home(m, buildings, table) + " · loyalty " + m.alignmentUnits()
                    + " · morale " + engine.moraleOf(m.id());
            boolean open = m.id().equals(expandedId);
            rows.add(new MemberRow(m.id(), m.hero(), summary, warnings,
                    open ? details(engine, people, table, buildings, byId, followers, line, m) : List.of(),
                    open ? jobs(engine, balance, people, s, m) : List.of()));
        }

        List<DeserterRow> gone = new ArrayList<>();
        Map<String, Integer> deserterFollowers = new HashMap<>();
        for (Member d : s.deserters()) {
            if (d.leaderId() != null) {
                deserterFollowers.merge(d.leaderId(), 1, Integer::sum);
            }
        }
        for (Member d : s.deserters()) {
            int n = deserterFollowers.getOrDefault(d.id(), 0);
            gone.add(new DeserterRow(d.id(), (d.name() == null ? d.id() : d.name()) + " · "
                    + rankName(people, d.rank()) + " · loyalty " + d.alignmentUnits()
                    + (n == 0 ? "" : " · " + n + (n == 1 ? " follower" : " followers"))));
        }
        return new PersonnelPanelModel(rows, gone);
    }

    private static String rankName(People people, int rank) {
        return people.enabled() ? people.rank(rank).name() : "rank " + rank;
    }

    private static String classes(Member m) {
        if (m.classId() == null) {
            return "no class";
        }
        return TownPanelModel.name(m.classId())
                + (m.secondClassId() == null ? "" : " / " + TownPanelModel.name(m.secondClassId()));
    }

    private static String buildingName(String id, Map<String, Building> buildings, Buildings table) {
        Building b = buildings.get(id);
        return b == null ? id : TownPanelModel.name(b.type());
    }

    private static String job(Member m, Map<String, Building> buildings, Buildings table) {
        if (m.digging()) {
            return "digging a home";
        }
        if (m.siteId() != null) {
            return (Member.TASK_HELP.equals(m.siteTask()) ? "helping on " : "building ")
                    + buildingName(m.siteId(), buildings, table);
        }
        if (m.roleId() != null) {
            return TownPanelModel.name(m.roleId()) + (m.hunting() ? " (hunting)" : "");
        }
        return "idle";
    }

    private static String home(Member m, Map<String, Building> buildings, Buildings table) {
        return m.homeId() == null ? "homeless" : buildingName(m.homeId(), buildings, table);
    }

    private static Buildings.BuildingDef homeDef(Member m, Map<String, Building> buildings, Buildings table) {
        Building b = m.homeId() == null ? null : buildings.get(m.homeId());
        return b == null ? null : table.type(b.type());
    }

    /** docs/21 §Warnings, each from an existing rule. */
    private static List<String> warnings(SimEngine engine, People people, Buildings table,
                                         Map<String, Building> buildings, Member m) {
        List<String> w = new ArrayList<>();
        if (!people.enabled() || m.hero()) {
            return w;
        }
        Buildings.BuildingDef home = homeDef(m, buildings, table);
        if (m.homeId() == null && m.rank() > people.allegiance().homelessFreeUpToRank()) {
            w.add("homeless");
        } else if (home != null && !home.satisfies(m.rank())) {
            w.add("below rank");
        }
        if (engine.idleTooLong(m.id())) {
            w.add("idle");
        }
        if (people.saturation() != null && m.saturation() < Fixed.fromUnits(people.saturation().hungryBelow())) {
            w.add("hungry");
        }
        if (people.morale() != null && engine.moraleOf(m.id()) < people.morale().lowBelow()) {
            w.add("low morale");
        }
        if (m.alignmentUnits() < people.allegiance().desertBelow()) {
            w.add("wavering");
        }
        return w;
    }

    private static List<String> details(SimEngine engine, People people, Buildings table,
                                        Map<String, Building> buildings, Map<String, Member> byId,
                                        Map<String, Integer> followers, List<String> line, Member m) {
        List<String> d = new ArrayList<>();
        if (!people.enabled()) {
            return d;
        }
        // rank and renown
        if (m.rank() >= people.rankCap(m.hero())) {
            d.add("Rank " + rankName(people, m.rank()) + " — the highest it can reach");
        } else {
            long next = Fixed.fromUnits(people.rank(m.rank() + 1).renown());
            long gain = people.workRenownPerTickFixed();
            boolean working = m.roleId() != null || m.siteId() != null;
            d.add("Rank " + rankName(people, m.rank()) + " — renown " + Fixed.unitsFloor(m.renown()) + "/"
                    + people.rank(m.rank() + 1).renown() + " toward " + rankName(people, m.rank() + 1)
                    + (working && gain > 0 ? ", next in " + TownPanelModel.duration(
                    Fixed.ceilDiv(next - m.renown(), gain)) : ", gains no renown while idle"));
        }
        // loyalty
        if (m.hero()) {
            d.add("Loyalty fixed (the hero)");
        } else {
            SimEngine.DriftParts p = engine.driftPartsOf(m.id());
            d.add("Loyalty " + m.alignmentUnits() + ", " + perHour(p.total()) + "/h: leader "
                    + perHour(p.leader()) + ", idle " + perHour(p.idle()) + ", housing " + perHour(p.housing())
                    + ", fed " + perHour(p.fed()) + ", morale " + perHour(p.morale()));
        }
        // morale
        SimEngine.MoraleParts mp = engine.moralePartsOf(m.id());
        if (mp != null) {
            int lowBelow = people.morale().lowBelow();
            String band = mp.total() < lowBelow ? "low" : mp.total() >= people.morale().highFrom() ? "high" : "normal";
            d.add("Morale " + mp.total() + " (" + band + "): town " + signed(mp.town()) + ", food "
                    + signed(mp.food()) + ", home " + signed(mp.home()));
        }
        // saturation and the meal line
        if (people.saturation() != null) {
            boolean leads = m.hero() || followers.containsKey(m.id());
            Member leader = m.leaderId() == null ? null : byId.get(m.leaderId());
            d.add("Saturation " + Fixed.unitsFloor(m.saturation()) + "/100 — "
                    + (leads || leader == null ? "heads its own group" : "eats in the group of " + nameOf(leader))
                    + ", place " + (line.indexOf(m.id()) + 1) + " of " + line.size() + " when food is short");
        }
        // leader and followers
        int n = followers.getOrDefault(m.id(), 0);
        String follows = m.hero() ? "Leads the tribe"
                : m.leaderId() == null ? "Follows nobody"
                : "Follows " + (byId.get(m.leaderId()) == null ? m.leaderId()
                : byId.get(m.leaderId()).hero() ? "the hero (" + nameOf(byId.get(m.leaderId())) + ")"
                : nameOf(byId.get(m.leaderId())) + " (" + rankName(people, byId.get(m.leaderId()).rank()) + ")");
        d.add(follows + (n == 0 ? "" : " — " + n + (n == 1 ? " follower" : " followers")));
        // home
        Buildings.BuildingDef home = homeDef(m, buildings, table);
        if (home == null) {
            d.add("Homeless" + (m.digging() ? " — digging a burrow" : ""));
        } else {
            String suits = home.isHeroHome() || home.rankDemandUpTo() == null ? "suits every rank"
                    : "suits up to " + rankName(people, home.rankDemandUpTo());
            d.add("Home: " + TownPanelModel.name(home.id()) + " — " + suits);
        }
        return d;
    }

    /** One button per role, Hunt for gatherers, one per open site, Unassign,
     *  and Retrain once offered; each with the sim's refusal (dry run). */
    private static List<TownPanelModel.Action> jobs(SimEngine engine, Balance balance, People people,
                                                    GameState s, Member m) {
        Function<Command, String> check = engine.refusals();
        List<TownPanelModel.Action> jobs = new ArrayList<>();
        for (Balance.RoleDef role : balance.roles()) {
            Command c = new Command.AssignMember(m.id(), role.id());
            jobs.add(new TownPanelModel.Action(TownPanelModel.name(role.id()), c,
                    role.id().equals(m.roleId()) && m.siteId() == null ? "already a " + role.id() : check.apply(c)));
        }
        People.Hunting h = people.enabled() ? people.hunting() : null;
        if (h != null && h.role().equals(m.roleId())) {
            Command c = new Command.Hunt(m.id(), !m.hunting());
            jobs.add(new TownPanelModel.Action(m.hunting() ? "Stop hunting" : "Hunt", c, check.apply(c)));
        }
        for (Building b : s.buildings()) {
            if (b.underConstruction() && !b.id().equals(m.siteId())) {
                Command c = new Command.AssignMemberToSite(m.id(), b.id());
                jobs.add(new TownPanelModel.Action("Site: " + TownPanelModel.name(
                        b.upgradeTo() != null ? b.upgradeTo() : b.type()), c, check.apply(c)));
            }
        }
        Command off = new Command.UnassignMember(m.id());
        jobs.add(new TownPanelModel.Action("Unassign", off,
                m.roleId() == null && m.siteId() == null ? "already idle" : check.apply(off)));
        if (engine.canRetrain(m.id())) {
            Command c = new Command.Retrain(m.id());
            jobs.add(new TownPanelModel.Action("Retrain as " + TownPanelModel.name(h.retrainClass()), c,
                    check.apply(c)));
        }
        return jobs;
    }

    private static String nameOf(Member m) {
        return m.name() == null ? m.id() : m.name();
    }

    private static String signed(int n) {
        return n > 0 ? "+" + n : String.valueOf(n);
    }

    /** A per-tick Q32.32 rate as "+1.5" per hour (display only). */
    private static String perHour(long perTick) {
        double v = (double) perTick * HOUR_TICKS / 4294967296.0;
        return String.format(Locale.ROOT, "%+.1f", v);
    }
}
