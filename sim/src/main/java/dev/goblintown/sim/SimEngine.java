package dev.goblintown.sim;

import dev.goblintown.sim.command.Command;
import dev.goblintown.sim.event.SimEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The tick-town engine (docs/03-idle-loop.md §Production model, docs/09
 * Buildings &amp; Construction): one command path in, deterministic ticks and a
 * closed-form offline catch-up out.
 *
 * <p>Contract (H1/H2, rules/02 §2–3):
 * <ul>
 *   <li>{@link #tick} advances {code n} ticks one at a time.</li>
 *   <li>{@link #catchUp} advances {code n} ticks in closed form — O(roles +
 *       events), never O(ticks) — and produces a state BYTE-IDENTICAL to
 *       sequential {@link #tick} (rules/03 category 2: exact tolerance).
 *       Valid while production and construction progress stay linear in
 *       ticks; capacity bonuses (docs/09 re-segment the closed form at
 *       completion boundaries, solved exactly (DR-0003).</li>
 *   <li>Same initial state + same ordered commands → same result, bit for
 *       bit (H1).</li>
 * </ul>
 *
 * <p>The engine owns its working state as plain data (rules/02 §1: no hidden
 * rules in the data classes); {@link #snapshot()} hands out immutable
 * {@link GameState} records — the only state shape that ever crosses a
 * boundary (M3: save, renderers, headless output).
 *
 * <p>Tick order inside one tick (binding for determinism): the tick counter
 * increments first; then roles run in {@link Balance#roles()} order — within
 * a role, XP accrues (level-ups fire) before production/clamping; LAST the
 * construction phase advances sites. A capacity bonus therefore applies
 * from the tick AFTER the one the building completed on — the same ordering
 * the catch-up segments implement. Builders produce nothing: builder time
 * is a labor mode of its own (docs/09 §Worker accounting).
 *
 * <p>Personnel (docs/16 step 1): the {@code members} list is the source of
 * who works where; the per-role and per-site COUNTS the tick and catch-up
 * paths run on are derived from it by {@link #recount()} after every change
 * (commands, completions). Counts are constant between those events, so the
 * closed form is untouched (H2).
 *
 * <p>Personnel step 2 (docs/16, docs/09): members join by free homes
 * (wanderers) and the hall (recruits); a homeless member digs its own home
 * before working again; Foragers make food. Arrivals are events at
 * computable ticks — catch-up segments end at the earliest completion OR
 * arrival, so the closed form stays exact. Tick phases: roles → renown →
 * construction → arrivals.
 *
 * <p>Ranks (docs/12, docs/16 step 3): each working member adds its own
 * rate, scaled by its rank through the role's production weight; every
 * member with any job earns renown and is promoted on the tick it crosses
 * the next threshold. Promotions are catch-up boundaries too.
 *
 * <p>Allegiance (docs/17 town rules): leaders are reassigned on every
 * recount; each member's loyalty drifts at a constant rate (leader pull,
 * idle loss) and members below the threshold roll hourly to desert, taking
 * their followers. Full tick order: roles → renown → allegiance drift →
 * promotions → desertion rolls → construction → arrivals.
 */
public final class SimEngine {

    /**
     * Arithmetic-safety guard, NOT a gameplay constant: Q32.32 (DR-0003)
     * represents at most ~2.15e9 whole units, so an unbounded linear XP
     * threshold curve would eventually overflow and wrap (freezing the sim
     * in an infinite level-up loop). MAX_LEVEL sits far beyond any meaningful
     * progression; XP still accrues past it, no more level-ups fire. If
     * balance ever wants real levels here, that is a data + DR change.
     */
    static final int MAX_LEVEL = 1_000_000;

    private final Balance balance;
    private final Buildings buildingsTable;
    private final People people;

    /**
     * The canonical event order of {@code tickOnce}: by tick; at equal ticks
     * it follows the phase order (roles before construction), roles by their
     * position in {@link Balance#roles()}, level-ups before production within
     * a role; building events tie-break by building id (= creation order:
     * ids carry a zero-padded serial). This must remain EXACTLY the order the
     * tickOnce phases emit, or catch-up timelines diverge from live play (H1).
     */
    private final Comparator<SimEvent> eventOrder;

    // Working state — plain data, mutated in place, never handed out except
    // as GameState snapshots.
    private long tick;
    private final Map<String, Long> stockpile;
    private final Map<String, Integer> assignments;
    private final Map<String, Long> roleXp;
    private final Map<String, Integer> roleLevel;
    private long rngState;
    private final List<SimEvent> events;
    private final List<Building> buildSites;
    private final Map<String, Integer> builders;
    private final Map<String, Integer> helpers;
    private long nextBuildingSerial;
    /** Every member in id order (docs/16) — the source of the three count
     *  maps above, which {@link #recount()} derives. */
    private final List<Member> members;
    private long nextMemberSerial;
    private Long recruitDueTick;
    /** docs/23: species of the pending hall recruit, null = goblin. */
    private String recruitSpecies;
    /** docs/24: species → tick its town-wide queue's next wanderer arrives. */
    private final Map<String, Long> wandererDue;
    /** docs/24: species → members that arrived at the cap (counts only). */
    private final Map<String, Long> horde;
    /** docs/24: material overflow at the cap, Q32.32 points. */
    private long hoard;
    /** docs/24: the birth interval fixed when the birth countdown started. */
    private Long birthWaitTicks;
    /** docs/25: boon id → level bought (tribe layer). */
    private final Map<String, Integer> boons;
    /** docs/25 B-1: members scattered by a migration, in scatter order. */
    private final List<Member> scattered;
    /** docs/26: the run out of town, or null; advanced only by
     *  {@link #advanceRun(long)} (live play), never by tick or catch-up. */
    private RunSim run;
    private final List<Member> deserters;
    /** docs/20 births: first tick of the current high-morale run, or null. */
    private Long highMoraleSince;
    /** Derived (docs/20): eating has started, and the food eaten per tick. */
    private boolean eatingActive;
    private long eatingPerTick;
    /** Members going without food this tick / segment (docs/20). */
    private final java.util.Set<String> unfed = new java.util.HashSet<>();
    /** Derived by {@link #recount()} (docs/09 §Maintenance): ids of the
     *  buildings maintained now, the buff in percent and the builder role's
     *  XP percent. Never stored: state stands alone. */
    private final java.util.Set<String> maintained = new java.util.HashSet<>();
    /** docs/23: maintained building → its buff in percent (the base buff
     *  scaled by its builder's species). */
    private final Map<String, Integer> maintainedBuff = new HashMap<>();
    /** docs/23: site → progress per tick, Q32.32 (builders and helpers
     *  scaled by their species' build bonus). Derived by recount. */
    private final Map<String, Long> siteRates = new HashMap<>();
    private int maintenancePercent;
    private int builderXpPercent = 100;
    /** Derived: role → resource → summed Q32.32 per-tick rate of the
     *  working members making it (rank-scaled, docs/12; a class may make
     *  another resource than its role, docs/14 Forager). */
    private final Map<String, Map<String, Long>> producers = new LinkedHashMap<>();
    private final Map<String, Integer> resourceIndex = new HashMap<>();

    /**
     * Effective caps cache (base caps + completed capacity bonuses), lazily
     * rebuilt after every completion. FIXED-point values: base caps are
     * fixed at load; bonuses convert once (DR-0003).
     */
    private Map<String, Long> capCache;

    /** Factory: fresh game from tables + seed (seed → rngState). */
    public static SimEngine newGame(Balance balance, Buildings buildings, long seed) {
        return new SimEngine(balance, buildings, GameState.initial(balance, seed));
    }

    /** Factory with the people tables (docs/16): the real game. */
    public static SimEngine newGame(Balance balance, Buildings buildings, People people, long seed) {
        return new SimEngine(balance, buildings, people, GameState.initial(balance, seed));
    }

    /** Convenience for role-only tables (synthetic tests): no buildings. */
    public SimEngine(Balance balance, GameState state) {
        this(balance, Buildings.none(), state);
    }

    /** Without people tables: no joining, no rolls (synthetic tests). */
    public SimEngine(Balance balance, Buildings buildings, GameState state) {
        this(balance, buildings, People.none(), state);
    }

    public SimEngine(Balance balance, Buildings buildings, People people, GameState state) {
        this.balance = balance;
        this.buildingsTable = buildings;
        this.people = people;
        for (int i = 0; i < balance.resources().size(); i++) {
            resourceIndex.put(balance.resources().get(i).id(), i);
        }
        // eventRoleIndex: role position for RoleLevelUp; resourceId →
        // producing role's position for StockpileFull (both = position in
        // the tickOnce role loop).
        List<Balance.RoleDef> defs = balance.roles();
        for (int i = 0; i < defs.size(); i++) {
            this.eventRoleIndex.put(defs.get(i).id(), i);
            if (defs.get(i).produces() != null) {
                this.eventRoleIndex.putIfAbsent(defs.get(i).produces(), i);
            }
        }
        if (people.enabled()) {
            // a class that makes another resource (Forager → food) reports
            // its StockpileFull in its role's slot of the role loop
            for (int i = 0; i < defs.size(); i++) {
                for (Balance.ResourceDef r : balance.resources()) {
                    for (People.ClassDef c : people.classesOf(defs.get(i).id(), Personnel.GOBLIN)) {
                        if (r.id().equals(c.produces())) {
                            this.eventRoleIndex.putIfAbsent(r.id(), i);
                        }
                    }
                }
            }
        }
        this.eventOrder = Comparator
                .comparingLong(SimEvent::tick)
                .thenComparingInt(this::sourceRank)
                .thenComparingInt(SimEngine::kindRank)
                .thenComparingLong(this::subOrder);
        this.tick = state.tick();
        this.stockpile = new LinkedHashMap<>(state.stockpile());
        this.assignments = new LinkedHashMap<>(state.assignments());
        this.roleXp = new LinkedHashMap<>(state.roleXp());
        this.roleLevel = new LinkedHashMap<>(state.roleLevel());
        this.rngState = state.rngState();
        this.events = new ArrayList<>(state.events());
        this.buildSites = new ArrayList<>(state.buildings());
        this.builders = new LinkedHashMap<>(state.builderAssignments());
        this.helpers = new LinkedHashMap<>(state.helperAssignments());
        // roles added to the table after a save was written start empty
        for (Balance.RoleDef role : balance.roles()) {
            this.assignments.putIfAbsent(role.id(), 0);
            this.roleXp.putIfAbsent(role.id(), 0L);
            this.roleLevel.putIfAbsent(role.id(), 1);
        }
        this.nextBuildingSerial = state.nextBuildingSerial();
        this.capCache = null;
        if (state.members() == null) {
            // pre-v6 save or hand-built state: counts become members
            // (docs/16 OQ-6), reproducing them exactly
            List<String> roleOrder = new ArrayList<>();
            for (Balance.RoleDef role : balance.roles()) {
                roleOrder.add(role.id());
            }
            Personnel.Roster roster = Personnel.materialize(
                    snapshotCounts(state), roleOrder, buildings.builderRole());
            this.members = new ArrayList<>(roster.members());
            this.nextMemberSerial = roster.nextMemberSerial();
        } else {
            this.members = new ArrayList<>(state.members());
            this.nextMemberSerial = state.nextMemberSerial();
        }
        this.recruitDueTick = state.recruitDueTick();
        this.recruitSpecies = state.recruitSpecies();
        this.wandererDue = new LinkedHashMap<>(state.wandererDue());
        this.horde = new LinkedHashMap<>(state.horde());
        this.hoard = state.hoard();
        this.birthWaitTicks = state.birthWaitTicks();
        this.boons = new LinkedHashMap<>(state.boons());
        this.scattered = new ArrayList<>(state.scattered());
        this.run = state.run() == null ? null : new RunSim(people.runs(), people, state.run());
        this.deserters = new ArrayList<>(state.deserters());
        this.highMoraleSince = state.highMoraleSince();
        if (people.enabled()) {
            // load normalization (idempotent): names/classes for members
            // without (docs/16 step-1 note 2), homeless settle, vacancies
            backfill();
            settleHomeless(tick);
            for (int i = 0; i < buildSites.size(); i++) {
                refreshVacancies(i, tick);
            }
            relocate(tick);
        }
        recount();
        if (people.enabled()) {
            if (highMoraleSince != null && birthWaitTicks == null) {
                birthWaitTicks = slowed(birthBaseTicks()); // pre-v11 save: the wait starts now
            }
            syncQueues(tick);
        }
    }

    /** The state with the engine's role-completed assignment map (roles
     *  added to the table after a save start at 0). */
    private GameState snapshotCounts(GameState state) {
        return new GameState(state.tick(), state.stockpile(), assignments, state.roleXp(),
                state.roleLevel(), state.rngState(), state.events(), state.buildings(),
                builders, helpers, state.nextBuildingSerial());
    }

    /**
     * A dry-run checker for the UI (docs/18 §Rules): returns, for a command,
     * the sim's refusal message, or null when the command would be
     * accepted now. Each check runs on a fresh copy of the current state
     * (events left out: no check reads them), so the live engine never
     * changes and the reasons are exactly the sim's own.
     */
    public java.util.function.Function<Command, String> refusals() {
        GameState probe = new GameState(tick, new LinkedHashMap<>(stockpile), new LinkedHashMap<>(assignments),
                new LinkedHashMap<>(roleXp), new LinkedHashMap<>(roleLevel), rngState, List.of(),
                new ArrayList<>(buildSites), new LinkedHashMap<>(builders), new LinkedHashMap<>(helpers),
                nextBuildingSerial, new ArrayList<>(members), nextMemberSerial, recruitDueTick,
                new ArrayList<>(deserters), highMoraleSince, recruitSpecies,
                new LinkedHashMap<>(wandererDue), new LinkedHashMap<>(horde), hoard, birthWaitTicks,
                new LinkedHashMap<>(boons), new ArrayList<>(scattered),
                run == null ? null : run.toState());
        return command -> {
            try {
                new SimEngine(balance, buildingsTable, people, probe).execute(command);
                return null;
            } catch (IllegalArgumentException e) {
                return e.getMessage();
            }
        };
    }

    /** Current production of a resource per tick, Q32.32: the sum of every
     *  working member's rate (rank and maintenance included). Derived. */
    public long productionPerTickFixed(String resourceId) {
        long total = 0;
        for (Map<String, Long> made : producers.values()) {
            total += made.getOrDefault(resourceId, 0L);
        }
        return total;
    }

    /** Current state as an immutable snapshot (saved, hashed, rendered). */
    public GameState snapshot() {
        return new GameState(tick, new LinkedHashMap<>(stockpile), new LinkedHashMap<>(assignments),
                new LinkedHashMap<>(roleXp), new LinkedHashMap<>(roleLevel), rngState,
                new ArrayList<>(events), new ArrayList<>(buildSites),
                new LinkedHashMap<>(builders), new LinkedHashMap<>(helpers), nextBuildingSerial,
                new ArrayList<>(members), nextMemberSerial, recruitDueTick, new ArrayList<>(deserters),
                highMoraleSince, recruitSpecies, new LinkedHashMap<>(wandererDue),
                new LinkedHashMap<>(horde), hoard, birthWaitTicks,
                new LinkedHashMap<>(boons), new ArrayList<>(scattered),
                run == null ? null : run.toState());
    }

    /** Applies a command at the current tick (command list drives H1).
     *  instanceof dispatch, not pattern switch: we compile to release 17
     *  (DR-0001), where switch patterns don't exist yet. */
    public void execute(Command command) {
        if (command instanceof Command.AssignWorkers assign) {
            assignWorkers(balance.role(assign.roleId()), assign.count());
        } else if (command instanceof Command.UnassignWorkers unassign) {
            unassignWorker(balance.role(unassign.roleId()), unassign.count());
        } else if (command instanceof Command.Build build) {
            build(build.buildingType());
        } else if (command instanceof Command.CancelSite cancel) {
            cancelSite(cancel.buildingId());
        } else if (command instanceof Command.AssignBuilders assignBuilders) {
            assignBuilders(assignBuilders.buildingId(), assignBuilders.count());
        } else if (command instanceof Command.UnassignBuilders unassignBuilders) {
            unassignBuilders(unassignBuilders.buildingId(), unassignBuilders.count());
        } else if (command instanceof Command.Upgrade upgrade) {
            upgrade(upgrade.buildingId());
        } else if (command instanceof Command.AssignHelpers assignHelpers) {
            assignHelpers(assignHelpers.buildingId(), assignHelpers.count());
        } else if (command instanceof Command.UnassignHelpers unassignHelpers) {
            unassignHelpers(unassignHelpers.buildingId(), unassignHelpers.count());
        } else if (command instanceof Command.AssignMember assignMember) {
            assignMember(assignMember.memberId(), balance.role(assignMember.roleId()));
        } else if (command instanceof Command.UnassignMember unassignMember) {
            unassignMember(unassignMember.memberId());
        } else if (command instanceof Command.ChooseHeroClasses choose) {
            chooseHeroClasses(choose.mainClassId(), choose.secondClassId());
        } else if (command instanceof Command.AssignMemberToSite toSite) {
            assignMemberToSite(toSite.memberId(), toSite.buildingId());
        } else if (command instanceof Command.Migrate) {
            migrate();
        } else if (command instanceof Command.LaunchRun launch) {
            launchRun(launch);
        } else if (command instanceof Command.BuyBoon buy) {
            buyBoon(buy.boonId());
        } else if (command instanceof Command.Recruit recruit) {
            recruit(recruit.species());
        } else if (command instanceof Command.Hunt hunt) {
            hunt(hunt.memberId(), hunt.on());
        } else if (command instanceof Command.Retrain retrain) {
            retrain(retrain.memberId());
        } else {
            throw new IllegalArgumentException("unknown command: " + command);
        }
        if (people.enabled()) {
            syncQueues(tick); // docs/24: a command may open or fill slots
        }
    }

    /** Current tick (the only time in sim; wall-clock never enters, H1). */
    public long tick() {
        return tick;
    }

    /**
     * The town tier: the highest {@code grantsTier} among COMPLETE buildings
     * (docs/09 §Town tiers — derived, never stored: state stands alone).
     */
    public int townTier() {
        int tier = 0;
        for (Building site : buildSites) {
            if (site.complete()) {
                tier = Math.max(tier, buildingsTable.type(site.type()).grantsTier());
            }
        }
        return tier;
    }

    /**
     * Effective storage cap of a resource (fixed-point, DR-0003): base cap
     * plus capacity bonuses of COMPLETE buildings (docs/09). Read-only view
     * for derived reports (docs/11 §Report model).
     */
    public long storageCapFixed(String resourceId) {
        return effectiveCap(resourceId);
    }

    /**
     * Assignment capacity of a role: the {@code slots} summed over all
     * COMPLETE buildings hosting it (docs/09: an assignment needs a
     * building to work at; slots between 0 and the role's capacity).
     */
    public int roleCapacity(String roleId) {
        // role-only tables (synthetic tests, pre-data builds) keep the
        // Phase-1 free-assignment semantics
        if (buildingsTable.isEmpty()) {
            return Integer.MAX_VALUE;
        }
        int slots = 0;
        for (Building site : buildSites) {
            if (site.complete()
                    && roleId.equals(buildingsTable.type(site.type()).hosts())) {
                slots += buildingsTable.type(site.type()).slotCount();
            }
        }
        return slots;
    }

    /** Total defence of complete buildings (docs/09 rev. 2: stored and
     *  shown; its effect lands with raids). Derived, never stored. */
    public int defence() {
        long percentPoints = 0; // floored once: small walls keep their buff
        for (Building site : buildSites) {
            if (site.complete()) {
                int buff = maintainedBuff.getOrDefault(site.id(), 0);
                percentPoints += (long) buildingsTable.type(site.type()).defenceValue() * (100 + buff);
            }
        }
        return (int) (percentPoints / 100) + hordeDefence();
    }

    /** docs/25 §3: +1 per {@code membersPerDefence} horde members, each
     *  weighted by species (default 1). */
    public int hordeDefence() {
        Balance.HordeDefence rule = balance.boons().hordeDefence();
        if (rule == null || horde.isEmpty()) {
            return 0;
        }
        long weighted = 0;
        for (Map.Entry<String, Long> e : horde.entrySet()) {
            weighted += e.getValue() * rule.speciesWeight().getOrDefault(e.getKey(), 1);
        }
        return (int) Math.min(Integer.MAX_VALUE, weighted / rule.membersPerDefence());
    }

    // ------------------------------------------------------------------
    // docs/25: boons bought with the hoard
    // ------------------------------------------------------------------

    /** Level bought of {@code boonId}. */
    public int boonLevel(String boonId) {
        return boons.getOrDefault(boonId, 0);
    }

    /** The current percent of the boon with {@code effect} (0 if none). */
    private int boonPercent(String effect) {
        Balance.BoonDef def = balance.boons().byEffect(effect);
        if (def == null) {
            return 0;
        }
        int percent = boonLevel(def.id()) * def.percentPerLevel();
        return def.maxPercent() == null ? percent : Math.min(percent, def.maxPercent());
    }

    /** Why the next level of {@code boonId} cannot be bought now, or null. */
    public String boonRefusal(String boonId) {
        Balance.BoonDef def = balance.boons().boon(boonId);
        int next = boonLevel(boonId) + 1;
        if (next > def.maxLevel()) {
            return def.id() + " is at its limit (docs/25)";
        }
        long cost = balance.boons().costPoints(next);
        if (cost < 0) {
            return def.id() + " level " + next + " is beyond any hoard (docs/25)";
        }
        if (Fixed.unitsFloor(hoard) < cost) {
            return "the hoard holds " + Fixed.unitsFloor(hoard) + " of " + cost + " points (docs/25)";
        }
        return null;
    }

    private void buyBoon(String boonId) {
        String refusal = boonRefusal(boonId);
        if (refusal != null) {
            throw new IllegalArgumentException(refusal);
        }
        int level = boonLevel(boonId) + 1;
        long cost = balance.boons().costPoints(level);
        hoard -= Fixed.fromUnits(cost);
        boons.put(boonId, level);
        events.add(new SimEvent.BoonBought(tick, boonId, level, cost));
        capCache = null; // storehouses
        recount();       // industry / masonry change rates
    }

    /** Housing capacity of complete buildings (docs/09 rev. 2; occupancy
     *  lands with personnel). Derived, never stored. */
    public int residents() {
        int total = 0;
        for (Building site : buildSites) {
            if (site.complete()) {
                total += buildingsTable.type(site.type()).residentCount();
            }
        }
        return total;
    }

    /** Advances exactly {@code n} ticks, one at a time. */
    public void tick(int n) {
        for (int i = 0; i < n; i++) {
            tickOnce();
        }
    }

    /**
     * Advances {@code n} ticks via closed-form math (H2: bounded time — an
     * 8h absence (~1.73M ticks at 60 Hz) must never be a per-tick loop).
     * Produces the same state as {@code tick(n)} would, bit for bit.
     */
    public void catchUp(int n) {
        if (n < 0) {
            throw new IllegalArgumentException("negative elapsed ticks");
        }
        if (n == 0) {
            return;
        }
        long startTick = tick;

        // Segments end at the earliest site completion or member arrival:
        // inside a segment every count is constant, so XP, production and
        // progress are linear and solved exactly (H2). XP accrues regardless
        // of caps (docs/08 OQ-2).
        long start = tick;
        long remaining = n;
        while (remaining > 0) {
            tick = start;
            refreshMaintenance();
            refreshBirthClock(start + 1);
            long boundary = Math.min(Math.min(earliestCompletionOffset(), earliestArrivalOffset()),
                    Math.min(Math.min(earliestPromotionOffset(), earliestAllegianceOffset(start)),
                            earliestBuffStepOffset())); // ≥ 1
            // docs/20: meals are decided before the food boundary is read
            decideMeals();
            boundary = Math.min(boundary, Math.min(Math.min(earliestFoodOffset(),
                    earliestSaturationOffset()), earliestBirthOffset(start)));
            long length = Math.min(remaining, boundary);
            for (Balance.RoleDef role : balance.roles()) {
                int workers = assignments.get(role.id());
                if (workers > 0) {
                    solveLevelUps(role, workers, start, (int) length);
                }
            }
            produceSegment(start, length);
            eatSegment(start, length);
            accrueRenown(length);
            accrueHunting(length);
            driftAlignment(start + 1, length);
            saturationStep(start + length, length);
            // construction phase for each of the `length` ticks (index loop:
            // entries are REPLACED in place here, never removed)
            for (int i = 0; i < buildSites.size(); i++) {
                Building site = buildSites.get(i);
                long rate = siteRate(site);
                if (!site.underConstruction() || rate <= 0) {
                    continue;
                }
                long cost = targetCost(site);
                long needed = Fixed.ceilDiv(cost - site.progress(), rate);
                long progressed = needed <= length ? cost : site.progress() + rate * length;
                buildSites.set(i, site.withProgress(progressed));
            }
            tick = start + length;
            promotions(start + length);
            desertionRolls(start + length);
            completeReachingSites(start + length);
            redrawMealLine(start + length);
            arrivals(start + length);
            start += length;
            remaining -= length;
        }
        // tickOnce emits events strictly chronologically (ties broken by
        // phase/role order — see eventOrder). The closed-form path solved
        // roles one at a time, so restore the tickOnce order here; must be
        // identical (H1).
        events.sort(eventOrder);
        tick = startTick + n;
    }

    // ------------------------------------------------------------------
    // tick-by-tick path
    // ------------------------------------------------------------------

    private void tickOnce() {
        tick++;
        int firstEvent = events.size();
        refreshMaintenance();
        refreshBirthClock(tick);
        for (Balance.RoleDef role : balance.roles()) {
            int workers = assignments.get(role.id());
            if (workers <= 0) {
                continue;
            }
            accrueXp(role, workers);
            for (Map.Entry<String, Long> made : producers.get(role.id()).entrySet()) {
                if (!eatenHere(made.getKey())) {
                    produce(made.getKey(), made.getValue());
                }
            }
        }
        eatTick();
        accrueRenown(1);
        accrueHunting(1);
        driftAlignment(tick, 1);
        saturationStep(tick, 1);
        promotions(tick);
        desertionRolls(tick);
        construct();
        redrawMealLine(tick);
        arrivals(tick);
        // the food phase runs after every role: put this tick's events in
        // the canonical order catch-up sorts to (H1)
        events.subList(firstEvent, events.size()).sort(eventOrder);
    }

    /** Food is produced together with eating (docs/20), not by the role
     *  loop, once eating has started. */
    private boolean eatenHere(String resourceId) {
        return eatingActive && resourceId.equals(foodId());
    }

    /** docs/08 rev. 2 (C3): a role with ≥ 1 worker gains xpPerSecond — the
     *  role level is its average goblin's level, independent of headcount. */
    private void accrueXp(Balance.RoleDef role, int workers) {
        long gain = xpGain(role, workers);
        if (gain == 0) {
            return;
        }
        long xp = roleXp.get(role.id()) + gain;
        roleXp.put(role.id(), xp);
        int level = roleLevel.get(role.id());
        int maxLevel = maxLevel(role);
        while (level < maxLevel && xp >= role.levelThresholdFixed(level)) {
            level++;
            events.add(new SimEvent.RoleLevelUp(tick, role.id(), level));
        }
        roleLevel.put(role.id(), level);
    }

    /** XP per tick of a role (docs/08 C3); the builder role's is scaled by
     *  its job: building or maintaining (× step) or idle (docs/09). */
    private long xpGain(Balance.RoleDef role, int workers) {
        if (workers <= 0) {
            return 0;
        }
        if (buildingsTable.maintenance() != null && role.id().equals(buildingsTable.builderRole())) {
            return role.xpPerTickFixed() * builderXpPercent / 100;
        }
        return role.xpPerTickFixed();
    }

    private void produce(String resourceId, long gainPerTick) {
        Balance.ResourceDef resource = balance.resource(resourceId);
        long cap = effectiveCap(resource.id());
        long amount = stockpile.get(resource.id());
        if (amount >= cap) {
            toHoard(resource.id(), gainPerTick);
            return;
        }
        long next = amount + gainPerTick;
        if (next >= cap) {
            events.add(new SimEvent.StockpileFull(tick, resource.id()));
            toHoard(resource.id(), next - cap);
            next = cap;
        }
        stockpile.put(resource.id(), next);
    }

    /**
     * The construction phase (docs/09): buildings in state order — sites
     * complete at the tick their progress first reaches progressCost; the
     * site's builders stand down (they produced nothing — separate pool),
     * slots/capacity apply from the next tick.
     */
    private void construct() {
        for (int i = 0; i < buildSites.size(); i++) {
            Building site = buildSites.get(i);
            long rate = siteRate(site);
            if (!site.underConstruction() || rate <= 0) {
                continue;
            }
            long cost = targetCost(site);
            long progressed = site.progress() + rate;
            if (progressed >= cost) {
                finish(i, site.withProgress(cost), tick);
            } else {
                buildSites.set(i, site.withProgress(progressed));
            }
        }
    }

    /** Progress per tick on a site: builders add one whole point each,
     *  helpers a fraction (docs/09 rev. 2); Q32.32. */
    private long siteRate(Building site) {
        Long rate = siteRates.get(site.id());
        if (rate != null) {
            return rate;
        }
        // states whose counts have no members behind them (never after
        // recount): the plain docs/09 rates
        long plain = 0;
        Integer b = builders.get(site.id());
        if (b != null && b > 0) {
            plain += b * Fixed.ONE;
        }
        Integer h = helpers.get(site.id());
        if (h != null && h > 0) {
            plain += h * buildingsTable.helperProgressPerTickFixed();
        }
        return plain;
    }

    /** docs/23: one member's progress per tick on a site — a builder's
     *  whole point or a helper's fraction, × (100 % + its species' build
     *  bonus), truncated once. Goblins: exactly the docs/09 rates. */
    private long memberBuildRate(Member m, boolean helps) {
        long base = helps ? buildingsTable.helperProgressPerTickFixed() : Fixed.ONE;
        int bonus = people.species(m.species()).buildPercent();
        int masonry = boonPercent(Balance.BoonDef.BUILDING); // docs/25
        if (masonry != 0) {
            return mulDiv(base, (100L + bonus) * (100 + masonry), 10_000);
        }
        return bonus == 0 ? base : base * (100 + bonus) / 100;
    }

    private long targetCost(Building site) {
        return buildingsTable.type(site.targetType()).progressCostFixed();
    }

    /** Completes a site or an upgrade at {@code atTick}: its builders and
     *  helpers stand down; slots/capacity of the new type apply from the
     *  next tick. */
    private void finish(int index, Building site, long atTick) {
        if (!site.complete()) {
            buildSites.set(index, site.completed());
            events.add(new SimEvent.BuildingFinished(atTick, site.id(), site.type()));
        } else {
            buildSites.set(index, site.upgraded());
            events.add(new SimEvent.BuildingUpgraded(atTick, site.id(), site.type(), site.upgradeTo()));
        }
        // diggers move into the home they dug and go back to their job
        // (docs/09 OQ-10); everyone else stands down
        for (int m = 0; m < members.size(); m++) {
            Member member = members.get(m);
            if (member.on(site.id(), Member.TASK_DIG)) {
                members.set(m, member.withHome(site.id()).withSite(null, null, atTick));
            }
        }
        leaveSite(site.id(), atTick);
        refreshVacancies(index, atTick);
        capCache = null; // capacity bonuses / slots may have changed
        if (people.enabled()) {
            settleHomeless(atTick); // docs/23: waiting orcs/trolls take new slots before wanderers
        }
        relocate(atTick); // docs/19: new or bigger homes draw movers
    }

    // ------------------------------------------------------------------
    // closed-form catch-up path (must mirror tickOnce exactly — rules/03
    // category 2 gates this with exact-equality tests)
    // ------------------------------------------------------------------

    /**
     * Closed-form level-boundary solver — the XP half of the old
     * {@code catchUpRole}. A boundary met with `consumed` ticks "elapsed"
     * fires at {@code startTick + consumed}, matching tickOnce's counter
     * (the tick increments before XP accrues).
     */
    private void solveLevelUps(Balance.RoleDef role, int workers, long startTick, int ticks) {
        long gainPerTick = xpGain(role, workers); // C3, mirrors accrueXp
        long xp = roleXp.get(role.id());
        int level = roleLevel.get(role.id());
        int maxLevel = maxLevel(role);
        if (gainPerTick > 0) {
            long consumed = 0;
            long remaining = ticks;
            long threshold = level < maxLevel ? role.levelThresholdFixed(level) : Long.MAX_VALUE;
            while (true) {
                if (level >= maxLevel || xp >= threshold) {
                    if (level >= maxLevel) {
                        // guard (Balance.RoleDef#maxLevel) — mirrors accrueXp;
                        // XP still accrues for the rest of the segment
                        xp += gainPerTick * remaining;
                        break;
                    }
                    level++;
                    roleLevel.put(role.id(), level);
                    events.add(new SimEvent.RoleLevelUp(startTick + consumed, role.id(), level));
                    threshold = level < maxLevel ? role.levelThresholdFixed(level) : Long.MAX_VALUE;
                    continue;
                }
                if (remaining == 0) {
                    break;
                }
                long needed = Fixed.ceilDiv(threshold - xp, gainPerTick);
                if (needed > remaining) {
                    xp += gainPerTick * remaining;
                    remaining = 0;
                } else {
                    xp += gainPerTick * needed;
                    consumed += needed;
                    remaining -= needed;
                }
            }
            roleXp.put(role.id(), xp);
        }
    }

    /**
     * Closed-form production of one segment with the caps AS OF the segment
     * start (no completion occurs inside a segment — boundaries end them).
     * A fill transition fires exactly where tickOnce's produce clamps: the
     * first tick with {@code amount + gain >= cap}.
     */
    private void produceSegment(long segmentStart, long length) {
        for (Balance.RoleDef role : balance.roles()) {
            for (Map.Entry<String, Long> made : producers.get(role.id()).entrySet()) {
                if (!eatenHere(made.getKey())) {
                    produceSegment(made.getKey(), made.getValue(), segmentStart, length);
                }
            }
        }
    }

    private void produceSegment(String resourceId, long gainPerTick, long segmentStart, long length) {
        Balance.ResourceDef resource = balance.resource(resourceId);
        long cap = effectiveCap(resource.id());
        long amount = stockpile.get(resource.id());
        if (amount >= cap && gainPerTick > 0) {
            toHoard(resource.id(), saturatingMul(gainPerTick, length));
        }
        if (amount < cap && gainPerTick > 0) {
            long fillOffset = Fixed.ceilDiv(cap - amount, gainPerTick);
            if (fillOffset <= length) {
                events.add(new SimEvent.StockpileFull(segmentStart + fillOffset, resource.id()));
                toHoard(resource.id(), saturatingMul(gainPerTick, length) - (cap - amount));
                stockpile.put(resource.id(), cap);
            } else {
                stockpile.put(resource.id(), amount + gainPerTick * length);
            }
        }
    }

    /** Ticks (≥ 1) from now until the next member arrival (a wanderer drawn
     *  by a free slot, or the pending hall recruit); MAX when none. */
    private long earliestArrivalOffset() {
        if (!people.enabled()) {
            return Long.MAX_VALUE;
        }
        long earliest = Long.MAX_VALUE;
        for (long due : wandererDue.values()) {
            earliest = Math.min(earliest, due - tick);
        }
        if (recruitDueTick != null) {
            earliest = Math.min(earliest, recruitDueTick - tick);
        }
        return earliest;
    }

    // ------------------------------------------------------------------
    // personnel: arrivals, rolls, homes (docs/16 step 2)
    // ------------------------------------------------------------------

    /**
     * The arrivals phase at {@code atTick}: every free slot whose wait is
     * over draws a wanderer (buildings in order, oldest slot first), then
     * the pending hall recruit arrives — homeless, so it moves into a free
     * slot or digs (docs/16 OQ-3).
     */
    private void arrivals(long atTick) {
        if (!people.enabled()) {
            return;
        }
        boolean changed = false;
        // docs/24: one wanderer per species queue, town-wide; at the member
        // cap it joins the horde instead
        for (String species : queueSpecies()) {
            Long due = wandererDue.get(species);
            if (due == null || due > atTick) {
                continue;
            }
            wandererDue.remove(species);
            if (atCap()) {
                toHorde(species, SimEvent.ROUTE_HOME, atTick);
                changed = true;
                continue;
            }
            int home = oldestFreeSlot(species);
            if (home < 0) {
                continue; // cannot happen: the queue runs only while a slot is free
            }
            Building b = buildSites.get(home);
            int back = firstScattered(species);
            Member m;
            if (back >= 0) {
                // docs/16 / docs/25 B-1: a scattered member returns before a new wanderer
                m = scattered.remove(back).withHome(b.id());
                insertById(m);
                events.add(joined(atTick, m, SimEvent.ROUTE_RETURN));
            } else {
                m = spawn(species, people.wandererAlignment(), atTick).withHome(b.id());
                members.add(m);
                events.add(joined(atTick, m, SimEvent.ROUTE_HOME));
            }
            buildSites.set(home, b.withVacancies(b.vacantSince().subList(1, b.vacantSince().size())));
            changed = true;
        }
        if (recruitDueTick != null && recruitDueTick <= atTick) {
            recruitDueTick = null;
            String species = recruitSpecies == null ? Personnel.GOBLIN : recruitSpecies;
            recruitSpecies = null;
            if (atCap()) {
                toHorde(species, SimEvent.ROUTE_HALL, atTick);
            } else {
                Member m = spawn(species, people.recruitAlignment(), atTick);
                members.add(m);
                events.add(joined(atTick, m, SimEvent.ROUTE_HALL));
                settleHomeless(atTick);
            }
            changed = true;
        }
        if (births(atTick)) {
            settleHomeless(atTick); // newborns arrive homeless (docs/20 §5)
            changed = true;
        }
        if (changed) {
            relocate(atTick);
            recount();
        }
        syncQueues(atTick);
    }

    // ------------------------------------------------------------------
    // docs/24: town-wide joining queue, member cap, horde and hoard
    // ------------------------------------------------------------------

    /** True when the town holds the member cap: arrivals go to the horde. */
    private boolean atCap() {
        return people.enabled() && townSize() >= people.memberCap();
    }

    /** Members of the town, those away on a run included (docs/26). */
    private int townSize() {
        return members.size() + (run == null ? 0 : run.away().size());
    }

    /** {@code base} ticks slowed by the town's size now (docs/24). */
    private long slowed(long base) {
        long wait = people.slowedBySize(base, townSize());
        int renown = atCap() ? 0 : boonPercent(Balance.BoonDef.JOINING); // docs/25: below the cap only
        return renown == 0 ? wait : Math.max(1, mulDiv(wait, 100 - renown, 100));
    }

    /** Species with a wanderer queue, table order (goblin first). */
    private List<String> queueSpecies() {
        List<String> ids = people.speciesIds();
        return ids.isEmpty() ? List.of(Personnel.GOBLIN) : ids;
    }

    /** Free slots in complete homes {@code species} may live in. */
    private int freeSlots(String species) {
        int n = 0;
        for (Building b : buildSites) {
            if (b.complete() && buildingsTable.type(b.type()).houses(species)) {
                n += b.vacantSince().size();
            }
        }
        return n;
    }

    /** Index of the home with the oldest free slot {@code species} may
     *  take (ties: building order), or −1. */
    private int oldestFreeSlot(String species) {
        int best = -1;
        long since = Long.MAX_VALUE;
        for (int i = 0; i < buildSites.size(); i++) {
            Building b = buildSites.get(i);
            if (b.complete() && !b.vacantSince().isEmpty() && buildingsTable.type(b.type()).houses(species)
                    && b.vacantSince().get(0) < since) {
                best = i;
                since = b.vacantSince().get(0);
            }
        }
        return best;
    }

    /** A species can still be drawn at the cap: goblins always, orcs and
     *  trolls while a complete home of theirs stands. */
    private boolean drawable(String species) {
        if (Personnel.GOBLIN.equals(species)) {
            return true;
        }
        for (Building b : buildSites) {
            if (b.complete() && species.equals(buildingsTable.type(b.type()).homeSpecies())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Starts or stops each species' countdown (docs/24): it runs while a
     * slot is free for that species (at the cap: while it can be drawn at
     * all). A new countdown's wait is fixed now, from the town's size now.
     */
    private void syncQueues(long atTick) {
        if (!people.enabled()) {
            return;
        }
        boolean cap = atCap();
        for (String species : queueSpecies()) {
            boolean active = cap ? drawable(species) : freeSlots(species) > 0;
            if (!active) {
                wandererDue.remove(species);
            } else if (!wandererDue.containsKey(species)) {
                wandererDue.put(species, atTick + slowed(people.wandererTicks(species)));
            }
        }
    }

    /** Index of the first scattered member of {@code species}, or −1. */
    private int firstScattered(String species) {
        for (int i = 0; i < scattered.size(); i++) {
            if (scattered.get(i).species().equals(species)) {
                return i;
            }
        }
        return -1;
    }

    /** Adds {@code m} keeping the roster in id order (docs/16). */
    private void insertById(Member m) {
        int at = 0;
        while (at < members.size() && members.get(at).id().compareTo(m.id()) < 0) {
            at++;
        }
        members.add(at, m);
    }

    // ------------------------------------------------------------------
    // docs/25 step B: the "stay" migration
    // ------------------------------------------------------------------

    /** Why the town cannot migrate now, or null. */
    public String migrationRefusal() {
        Integer minTier = balance.boons().migrationMinTier();
        if (!people.enabled() || minTier == null) {
            return "migration needs the people and boons tables (docs/25)";
        }
        if (townTier() < minTier) {
            return "migration needs town tier " + minTier + " (docs/25 B-3)";
        }
        if (run != null) {
            return "a run is out (docs/26)";
        }
        return null;
    }

    // ------------------------------------------------------------------
    // docs/26: runs
    // ------------------------------------------------------------------

    /** The run out of town, or null (a snapshot for the UI). */
    public RunState run() {
        return run == null ? null : run.toState();
    }

    private void launchRun(Command.LaunchRun c) {
        Runs runs = people.runs();
        if (!people.enabled() || !runs.enabled()) {
            throw new IllegalArgumentException("runs need the run tables (docs/26)");
        }
        if (run != null) {
            throw new IllegalArgumentException("a run is already out (docs/26)");
        }
        Runs.RunsRaw cfg = runs.settings();
        runs.depth(c.depth()); // refuses an unknown depth
        if (c.squad().isEmpty() || c.squad().size() > cfg.squadLimit) {
            throw new IllegalArgumentException("a run needs 1–" + cfg.squadLimit + " squad members (docs/26 §1)");
        }
        if (new java.util.HashSet<>(c.squad()).size() != c.squad().size()) {
            throw new IllegalArgumentException("a member can go only once");
        }
        long fodderAvailable = horde.getOrDefault(Personnel.GOBLIN, 0L);
        if (c.fodder() < 0 || c.fodder() > cfg.fodderLimit || c.fodder() > fodderAvailable) {
            throw new IllegalArgumentException("fodder: 0–" + Math.min(cfg.fodderLimit, fodderAvailable)
                    + " goblins from the horde (docs/25 §4)");
        }
        Member hero = null;
        for (Member m : members) {
            if (m.hero()) {
                hero = m;
            }
        }
        if (hero == null || hero.digging()) {
            throw new IllegalArgumentException("the hero is digging its home (docs/26)");
        }
        List<Member> going = new ArrayList<>();
        for (String id : c.squad()) {
            Member m = members.get(memberIndex(id));
            if (m.hero()) {
                throw new IllegalArgumentException("the hero always goes; pick squad members (docs/26 §1)");
            }
            if (m.digging()) {
                throw new IllegalArgumentException(m.name() + " is digging its home (docs/26 §1)");
            }
            going.add(m);
        }
        going.sort(Comparator.comparing(Member::id));
        int units = 1 + going.size() + c.fodder();
        long rations = Fixed.fromUnits((long) cfg.rationsPerUnit * units);
        if (stockpile.get(foodId()) < rations) {
            throw new IllegalArgumentException("rations: " + cfg.rationsPerUnit * units + " food needed (docs/26 §1)");
        }
        int retreatHero = c.retreatHeroPercent() == null ? cfg.retreatHeroPercent : c.retreatHeroPercent();
        int retreatSquad = c.retreatMinSquad() == null ? 0 : c.retreatMinSquad();
        if (retreatHero < 0 || retreatHero > 100 || retreatSquad < 0) {
            throw new IllegalArgumentException("retreat: hero 0–100 %, squad ≥ 0");
        }
        stockpile.put(foodId(), stockpile.get(foodId()) - rations);
        // units: hero, members (id order), fodder (docs/26 §4 act order)
        List<RunState.Unit> squad = new ArrayList<>();
        List<Member> away = new ArrayList<>();
        squad.add(memberUnit(hero, RunState.KIND_HERO));
        away.add(hero.idled(tick));
        for (Member m : going) {
            squad.add(memberUnit(m, RunState.KIND_MEMBER));
            away.add(m.idled(tick));
        }
        Runs.Stats goblin = people.species(Personnel.GOBLIN).combat();
        int fodderPercent = RunSim.combatPercent(people.rank(1).multiplier(), 100);
        for (int i = 1; i <= c.fodder(); i++) {
            squad.add(RunSim.unit(runs, "fodder-" + i, "fodder", Personnel.GOBLIN, RunState.KIND_FODDER, 1,
                    null, goblin, fodderPercent, 100, 0, 0, 0, cfg.nerve.startFodder, null, null));
        }
        if (c.fodder() > 0) {
            long left = fodderAvailable - c.fodder();
            if (left == 0) {
                horde.remove(Personnel.GOBLIN);
            } else {
                horde.put(Personnel.GOBLIN, left);
            }
        }
        // the hero and the squad leave the town
        java.util.Set<String> leaving = new java.util.HashSet<>();
        for (Member m : away) {
            leaving.add(m.id());
        }
        members.removeIf(m -> leaving.contains(m.id()));
        run = new RunSim(runs, people, RunSim.launch(runs, nextRandom(), c.depth(), squad, away,
                retreatHero, retreatSquad, tick));
        events.add(new SimEvent.RunLaunched(tick, c.depth(), going.size(), c.fodder()));
        recount();
    }

    /** A member's run unit (docs/26 §3): species base, combat rank percent
     *  (warrior classes 100 %, others the table's weight), marks, morale. */
    private RunState.Unit memberUnit(Member m, String kind) {
        Runs runs = people.runs();
        Runs.RunsRaw cfg = runs.settings();
        boolean warrior = m.classId() != null && cfg.warriorRole.equals(people.classDef(m.classId()).role());
        int pct = RunSim.combatPercent(people.rank(m.rank()).multiplier(),
                warrior ? 100 : cfg.nonWarriorWeightPercent);
        int morale = 100;
        int nerve = cfg.nerve.startNormal; // docs/27 §1: town morale sets the starting nerve
        if (moraleActive()) {
            int points = moraleOf(m, townMorale());
            if (points >= people.morale().highFrom()) {
                morale += cfg.moraleCombatPercent;
                nerve = cfg.nerve.startHigh;
            } else if (points < people.morale().lowBelow()) {
                morale -= cfg.moraleCombatPercent;
                nerve = cfg.nerve.startLow;
            }
        }
        int mh = 0;
        int mp = 0;
        int ma = 0;
        for (String id : m.marks()) {
            Runs.Mark mark = runs.mark(id);
            mh += mark.healthPercent();
            mp += mark.powerPercent();
            ma += mark.actPercent();
        }
        return RunSim.unit(runs, m.id(), m.name(), m.species(), kind, m.rank(), runs.kitOf(m.classId()),
                people.species(m.species()).combat(), pct, morale, mh, mp, Math.min(90, ma), nerve,
                runs.leaderOf(m.classId()), runs.moveOf(m.classId()));
    }

    /**
     * Advances the run by {@code ticks} of its own clock (docs/26 §8): live
     * play only — the game loop calls it beside {@link #tick(int)}; offline
     * catch-up never does, so runs pause offline (docs/03 Q4). When the run
     * ends its result applies at the current town tick.
     */
    public void advanceRun(long ticks) {
        for (long i = 0; i < ticks && run != null; i++) {
            run.step();
            if (run.outcome() != null) {
                finishRun();
            }
        }
    }

    /** Advances the run until it ends (skip to end). Bounded: every fight
     *  ends by its guard, every travel by its length. */
    public void finishRunNow() {
        while (run != null) {
            advanceRun(Balance.TICKS_PER_SECOND * 60L);
        }
    }

    private void finishRun() {
        RunSim done = run;
        String outcome = done.outcome();
        run = null;
        Runs.RunsRaw cfg = people.runs().settings();
        long base = RunSim.SUCCESS.equals(outcome) ? cfg.renown.success()
                : RunSim.PARTIAL.equals(outcome) ? cfg.renown.partial() : 0;
        Map<String, RunState.Unit> units = new HashMap<>();
        int fodderSent = 0;
        int fodderAlive = 0;
        for (RunState.Unit u : done.squad()) {
            units.put(u.id(), u);
            if (RunState.KIND_FODDER.equals(u.kind())) {
                fodderSent++;
                if (u.alive()) {
                    fodderAlive++;
                }
            }
        }
        int died = 0;
        for (Member m : done.away()) {
            RunState.Unit u = units.get(m.id());
            if (!m.hero() && (u == null || !u.alive())) {
                died++;
                events.add(new SimEvent.MemberDied(tick, m.id(), m.name(), "run"));
                continue;
            }
            // docs/27 §5: a unit that fled gets the partial renown, plus its kills
            long gain = (u != null && u.fled() ? Math.min(base, cfg.renown.partial()) : base)
                    + (u == null ? 0 : u.renown());
            insertById(gain == 0 ? m : m.withRenown(m.renown() + Fixed.fromUnits(gain)));
        }
        if (fodderAlive > 0) {
            horde.merge(Personnel.GOBLIN, (long) fodderAlive, Long::sum);
        }
        long delivered = 0;
        if (RunSim.SUCCESS.equals(outcome)) {
            for (Map.Entry<String, Long> e : done.loot().entrySet()) {
                if (!balance.hasResource(e.getKey()) || e.getValue() <= 0) {
                    continue;
                }
                long add = Fixed.fromUnits(e.getValue());
                long room = Math.max(0, effectiveCap(e.getKey()) - stockpile.get(e.getKey()));
                stockpile.put(e.getKey(), stockpile.get(e.getKey()) + Math.min(add, room));
                toHoard(e.getKey(), add - Math.min(add, room)); // docs/24: overflow at the cap
                delivered += e.getValue();
            }
        }
        events.add(new SimEvent.RunEnded(tick, outcome, delivered, died, fodderSent - fodderAlive));
        for (int i = 0; i < buildSites.size(); i++) {
            refreshVacancies(i, tick); // the homes of the fallen fall free
        }
        if (RunSim.WIPE.equals(outcome)) {
            refound(true); // docs/26 §7: the town falls
        } else {
            settleHomeless(tick);
            promotions(tick);
            relocate(tick);
        }
        recount();
        syncQueues(tick);
    }

    /** Members scattered by migrations, waiting to return (docs/25 B-1). */
    public List<Member> scattered() {
        return java.util.Collections.unmodifiableList(scattered);
    }

    private void migrate() {
        String refusal = migrationRefusal();
        if (refusal != null) {
            throw new IllegalArgumentException(refusal);
        }
        refound(false);
    }

    /**
     * Ends the town and founds the next one (docs/25 §5–§6): a migration
     * (B-1: nobody dies, everyone scatters) or, with {@code wipe}, the fall
     * of the town after a failed run (docs/26 §7: the docs/16 off-screen
     * death roll, half the hoard, a survival roll per horde member).
     */
    private void refound(boolean wipe) {
        Balance.Boons rules = balance.boons();
        // everyone but the hero scatters (keeps rank, class, renown, marks)
        // or, on a wipe, may be killed off screen; the hero loses job/home
        Member hero = null;
        int scatteredNow = 0;
        int killed = 0;
        List<SimEvent> deaths = new ArrayList<>();
        for (Member m : members) {
            Member free = m.idled(tick).withHome(null).withLeader(null).withSaturation(Member.FULL);
            if (m.hero()) {
                hero = free;
            } else if (wipe && roll(100) < rules.wipeDeathPercent()) {
                killed++;
                deaths.add(new SimEvent.MemberDied(tick, m.id(), m.name(), "wipe"));
            } else {
                scattered.add(free);
                scatteredNow++;
            }
        }
        if (wipe) {
            hoard = mulDiv(hoard, rules.wipeHoardPercent(), 100);
            for (String species : new ArrayList<>(horde.keySet())) {
                long survivors = 0;
                for (long i = 0; i < horde.get(species); i++) {
                    if (roll(100) < rules.wipeHordeSurvivalPercent()) {
                        survivors++;
                    }
                }
                if (survivors == 0) {
                    horde.remove(species);
                } else {
                    horde.put(species, survivors);
                }
            }
        }
        deserters.clear();
        members.clear();
        if (hero != null) {
            members.add(hero);
        }
        // B-2: the town layer resets as at a founding
        buildSites.clear();
        builders.clear();
        helpers.clear();
        capCache = null;
        for (Balance.ResourceDef r : balance.resources()) {
            stockpile.put(r.id(), Math.min(Fixed.fromUnits(balance.foundingSupply(r.id())), effectiveCap(r.id())));
        }
        for (Balance.RoleDef role : balance.roles()) {
            assignments.put(role.id(), 0);
            roleXp.put(role.id(), 0L);
            roleLevel.put(role.id(), 1);
        }
        recruitDueTick = null;
        recruitSpecies = null;
        wandererDue.clear();
        highMoraleSince = null;
        birthWaitTicks = null;
        // §6 supply cache: the hoard fills the stores in table order, up to the caps
        long cacheUnits = 0;
        for (Balance.ResourceDef r : balance.resources()) {
            long points = r.hoardPointsPerUnit();
            long room = effectiveCap(r.id()) - stockpile.get(r.id());
            if (points <= 0 || room <= 0) {
                continue;
            }
            long take = Math.min(room, hoard / points);
            take -= take % Fixed.ONE; // whole units
            stockpile.put(r.id(), stockpile.get(r.id()) + take);
            hoard -= take * points;
            cacheUnits += Fixed.unitsFloor(take);
        }
        // §6 vanguard: up to V horde members of a species that can live here now
        int vanguard = 0;
        List<Member> arrived = new ArrayList<>();
        for (String species : queueSpecies()) {
            long available = horde.getOrDefault(species, 0L);
            while (available > 0 && vanguard < balance.boons().vanguard() && drawable(species)) {
                Member m = spawn(species, people.wandererAlignment(), tick).withRank(1);
                arrived.add(m);
                members.add(m);
                available--;
                vanguard++;
            }
            if (available == 0) {
                horde.remove(species);
            } else {
                horde.put(species, available);
            }
        }
        events.addAll(deaths);
        events.add(wipe ? new SimEvent.TownWiped(tick, killed, scatteredNow, cacheUnits, vanguard)
                : new SimEvent.TownMigrated(tick, scatteredNow, cacheUnits, vanguard));
        for (Member m : arrived) {
            events.add(joined(tick, m, SimEvent.ROUTE_VANGUARD));
        }
        settleHomeless(tick); // the hero and the vanguard start digging
        recount();
    }

    private void toHorde(String species, String route, long atTick) {
        horde.merge(species, 1L, Long::sum);
        events.add(new SimEvent.HordeJoined(atTick, species, route));
    }

    /** Material overflow (docs/24): {@code overflow} Q32.32 units of a
     *  resource no store can hold go to the hoard while at the cap. */
    private void toHoard(String resourceId, long overflow) {
        if (overflow > 0 && atCap()) {
            long add;
            try {
                add = Math.multiplyExact(overflow, balance.resource(resourceId).hoardPointsPerUnit());
            } catch (ArithmeticException e) {
                add = Long.MAX_VALUE;
            }
            // docs/25: the hoard stops at the largest Q32.32 value
            hoard = add > Long.MAX_VALUE - hoard ? Long.MAX_VALUE : hoard + add;
        }
    }

    /** The hoard in Q32.32 points (docs/24). Derived view for the UI. */
    public long hoardFixed() {
        return hoard;
    }

    /** Horde counts per species (docs/24). */
    public Map<String, Long> horde() {
        return java.util.Collections.unmodifiableMap(horde);
    }

    /** The member cap (docs/24). */
    public int memberCap() {
        return people.memberCap();
    }

    /** Tick the next wanderer of {@code species} arrives, or null. */
    public Long wandererDue(String species) {
        return wandererDue.get(species);
    }

    /** The join event; goblins keep the pre-docs/23 shape (no species). */
    private static SimEvent.MemberJoined joined(long atTick, Member m, String route) {
        String species = Personnel.GOBLIN.equals(m.species()) ? null : m.species();
        return new SimEvent.MemberJoined(atTick, m.id(), m.name(), route, species);
    }

    /** A new member with seeded rolls (docs/16, docs/23): name, class (+
     *  rare second class), spawn rank, starting loyalty within the route's
     *  band. */
    private Member spawn(String species, List<Integer> alignmentBand, long atTick) {
        String name = rollName(species);
        String main = rollClass(species);
        String second = rollSecondClass(species, main);
        int rank = rollRank(species);
        int low = alignmentBand.get(0);
        int alignment = low + roll(alignmentBand.get(1) - low + 1);
        return new Member(Personnel.memberId(nextMemberSerial++), name, species, main, second, rank,
                0L, List.of(), null, null, null, null, Fixed.fromUnits(alignment), null, atTick, false);
    }

    /** Members without a name get one, non-heroes without a class get one
     *  (pre-step-2 members, docs/16 step-1 note 2). Id order. */
    private void backfill() {
        for (int i = 0; i < members.size(); i++) {
            Member m = members.get(i);
            if (m.name() == null) {
                m = m.withName(rollName(m.species()));
            }
            if (!m.hero() && m.classId() == null) {
                String main = rollClass(m.species());
                m = m.withClasses(main, rollSecondClass(m.species(), main));
            }
            members.set(i, m);
        }
    }

    /** SplitMix64 over {@code rngState} (H1: the only randomness). */
    private long nextRandom() {
        rngState += 0x9E3779B97F4A7C15L;
        long z = rngState;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /** Uniform-enough integer in [0, bound). */
    private int roll(int bound) {
        return (int) Long.remainderUnsigned(nextRandom(), bound);
    }

    private <K> K pickWeighted(Map<K, Integer> weights) {
        int total = 0;
        for (int w : weights.values()) {
            total += w;
        }
        int r = roll(total);
        for (Map.Entry<K, Integer> e : weights.entrySet()) {
            r -= e.getValue();
            if (r < 0) {
                return e.getKey();
            }
        }
        throw new IllegalStateException("weights exhausted");
    }

    private String rollName(String species) {
        List<String> names = people.names(species);
        return names.get(roll(names.size()));
    }

    /** docs/14 §Spawn roll: calling first, then a class of that role. */
    private String rollClass(String species) {
        String calling = pickWeighted(people.callings(species));
        Map<String, Integer> weights = new LinkedHashMap<>();
        for (People.ClassDef c : people.classesOf(calling, species)) {
            weights.put(c.id(), c.weight());
        }
        return pickWeighted(weights);
    }

    /** The rare spawn multiclass (docs/14 OQ-4): a different second class. */
    private String rollSecondClass(String species, String main) {
        if (roll(1000) >= people.multiclassPermille()) {
            return null;
        }
        for (int attempt = 0; attempt < 100; attempt++) {
            String second = rollClass(species);
            if (!second.equals(main)) {
                return second;
            }
        }
        return null;
    }

    private int rollRank(String species) {
        return pickWeighted(new java.util.TreeMap<>(people.rankOdds(species)));
    }

    /**
     * Every homeless member that is not digging settles, lowest id first
     * (docs/09 OQ-10, docs/16): the hero moves into its hall-ladder home or
     * digs the hero's burrow; anyone else takes the oldest free slot of a
     * common home, else digs a new burrow. Diggers keep their role but stop
     * working it until the home is done.
     */
    private void settleHomeless(long atTick) {
        for (int i = 0; i < members.size(); i++) {
            Member m = members.get(i);
            if (m.homeId() != null || m.digging()) {
                continue;
            }
            if (m.hero()) {
                settleHero(i, atTick);
                continue;
            }
            int home = freeHomeFor(m);
            if (home >= 0) {
                Building b = buildSites.get(home);
                members.set(i, m.withHome(b.id()));
                List<Long> vacant = b.vacantSince();
                buildSites.set(home, b.withVacancies(vacant.subList(Math.min(1, vacant.size()), vacant.size())));
            } else if (buildingsTable.has(people.homelessDigs())
                    && buildingsTable.type(people.homelessDigs()).houses(m.species())) {
                // docs/23: orcs and trolls cannot dig a goblin burrow; they
                // stay homeless until a slot in their species' home frees
                String site = addSite(people.homelessDigs());
                members.set(i, m.withSite(site, Member.TASK_DIG, atTick));
            }
        }
        recount();
    }

    private void settleHero(int index, long atTick) {
        Member hero = members.get(index);
        for (Building b : buildSites) {
            if (buildingsTable.type(b.type()).isHeroHome()) {
                members.set(index, b.complete()
                        ? hero.withHome(b.id())
                        : hero.withSite(b.id(), Member.TASK_DIG, atTick));
                return;
            }
        }
        Buildings.BuildingDef start = buildingsTable.heroHomeStart();
        if (start != null) {
            members.set(index, hero.withSite(addSite(start.id()), Member.TASK_DIG, atTick));
        }
    }

    /** Index of the first complete home {@code m} may live in with a free
     *  slot (docs/23: goblins in common homes, orcs and trolls in their
     *  species' homes), building order, or −1. */
    private int freeHomeFor(Member m) {
        for (int i = 0; i < buildSites.size(); i++) {
            Building b = buildSites.get(i);
            Buildings.BuildingDef def = buildingsTable.type(b.type());
            if (b.complete() && def.houses(m.species()) && def.residentCount() > slotsUsed(b.id(), def)) {
                return i;
            }
        }
        return -1;
    }

    /** Residents of {@code buildingId}. */
    private int slotsUsed(String buildingId, Buildings.BuildingDef def) {
        int n = 0;
        for (Member m : members) {
            if (buildingId.equals(m.homeId())) {
                n++;
            }
        }
        if (run != null) { // docs/26: homes of members on a run stay theirs
            for (Member m : run.away()) {
                if (buildingId.equals(m.homeId())) {
                    n++;
                }
            }
        }
        return n;
    }

    /** Keeps one vacancy per free slot of a complete common home: new free
     *  slots open at {@code atTick}, surplus entries drop newest first. */
    private void refreshVacancies(int index, long atTick) {
        Building b = buildSites.get(index);
        Buildings.BuildingDef def = buildingsTable.type(b.type());
        int free = b.complete() && def.isCommonHome()
                ? Math.max(0, def.residentCount() - slotsUsed(b.id(), def)) : 0;
        if (b.vacantSince().size() == free) {
            return;
        }
        List<Long> vacant = new ArrayList<>(b.vacantSince());
        while (vacant.size() < free) {
            vacant.add(atTick);
        }
        while (vacant.size() > free) {
            vacant.remove(vacant.size() - 1);
        }
        buildSites.set(index, b.withVacancies(vacant));
    }

    /** True when a member digs at full speed: it holds the builder role,
     *  or it is the hero with a builder class (docs/16 OQ-1). */
    private boolean fullSpeedBuilder(Member m) {
        String builderRole = buildingsTable.builderRole();
        if (builderRole == null) {
            return true;
        }
        if (builderRole.equals(m.roleId())) {
            return true;
        }
        return m.hero() && people.enabled()
                && (isClassOfRole(m.classId(), builderRole) || isClassOfRole(m.secondClassId(), builderRole));
    }

    private boolean isClassOfRole(String classId, String roleId) {
        return classId != null && people.hasClass(classId)
                && people.classDef(classId).role().equals(roleId);
    }

    /** The resource a working member makes: its main class's own resource
     *  when the class belongs to that role (Forager), else the role's. */
    private String producedBy(Member m) {
        if (isHunter(m)) {
            return people.hunting().resource(); // docs/20 §6
        }
        if (people.enabled() && m.classId() != null && people.hasClass(m.classId())) {
            People.ClassDef c = people.classDef(m.classId());
            if (c.produces() != null && c.role().equals(m.roleId())) {
                return c.produces();
            }
        }
        return balance.role(m.roleId()).produces();
    }

    /** A working member's per-tick output, Q32.32: the role's rate scaled
     *  by {@code 100 % + (multiplier(rank) − 100 %) × weight} (docs/12
     *  OQ-6), integer percent, truncated once. Grunt = the role's rate. */
    private long memberRate(Member m, int buffPercent) {
        Balance.RoleDef role = balance.role(m.roleId());
        int effective = 100;
        if (people.enabled() && role.rankWeightPercent() != 0) {
            int multiplier = people.rank(m.rank()).multiplier();
            effective = 100 + (multiplier - 100) * role.rankWeightPercent() / 100;
        }
        // one truncation for rank, housing and maintenance together
        // (DR-0003); housing 100 % reproduces the step-5 value exactly
        int hunt = isHunter(m) ? people.hunting().ratePercent() : 100; // docs/20 §6
        long percents = (long) effective * housingPercent(m) * hunt * (100 + buffPercent);
        int species = people.species(m.species()).workBonus(m.roleId()); // docs/23 §4
        int industry = boonPercent(Balance.BoonDef.PRODUCTION); // docs/25
        if (species == 0 && industry == 0) {
            return role.amountPerTickFixed() * percents / 100_000_000;
        }
        return mulDiv(role.amountPerTickFixed(), percents * (100 + species) * (100 + industry),
                1_000_000_000_000L);
    }

    /** {@code a × b} for non-negative values, stopping at Long.MAX_VALUE. */
    private static long saturatingMul(long a, long b) {
        try {
            return Math.multiplyExact(a, b);
        } catch (ArithmeticException e) {
            return Long.MAX_VALUE;
        }
    }

    /** {@code a × b / d}, truncated, without overflow (exact integers). */
    private static long mulDiv(long a, long b, long d) {
        return java.math.BigInteger.valueOf(a).multiply(java.math.BigInteger.valueOf(b))
                .divide(java.math.BigInteger.valueOf(d)).longValueExact();
    }

    // ------------------------------------------------------------------
    // housing effects (docs/19)
    // ------------------------------------------------------------------

    /** The definition of a member's home, or null when homeless. */
    private Buildings.BuildingDef homeDef(Member m) {
        if (m.homeId() == null) {
            return null;
        }
        for (Building b : buildSites) {
            if (b.id().equals(m.homeId())) {
                return buildingsTable.type(b.type());
            }
        }
        return null;
    }

    /** docs/19 §1: housed in a home that satisfies its rank (the hero's
     *  hall home always does; homeless is not at demand). */
    private boolean atDemand(Member m) {
        Buildings.BuildingDef home = homeDef(m);
        return home != null && home.satisfies(m.rank());
    }

    /** docs/19 §2: 100 % + the home's bonus at demand, 100 % +
     *  belowDemandPercent below it, 100 % when homeless (digging). */
    private int housingPercent(Member m) {
        if (!people.enabled()) {
            return 100;
        }
        Buildings.BuildingDef home = homeDef(m);
        if (home == null) {
            return 100;
        }
        return home.satisfies(m.rank()) ? 100 + home.outputBonus()
                : 100 + people.housing().belowDemandPercent();
    }

    /**
     * docs/19 §4: members below demand move into a free slot of a complete
     * common home that satisfies them — highest rank first, then id; the
     * lowest satisfying step (smallest rank limit), then the oldest free
     * slot, then building order. The old slot falls free at {@code atTick}.
     * Recounts when anyone moved.
     */
    private void relocate(long atTick) {
        if (!people.enabled()) {
            return;
        }
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < members.size(); i++) {
            Member m = members.get(i);
            if (!m.hero() && m.homeId() != null && !m.digging() && !atDemand(m)) {
                order.add(i);
            }
        }
        if (order.isEmpty()) {
            return;
        }
        order.sort(Comparator.<Integer>comparingInt(i -> -members.get(i).rank())
                .thenComparing(i -> members.get(i).id()));
        Map<String, Integer> occupied = new HashMap<>();
        for (Building b : buildSites) {
            Buildings.BuildingDef def = buildingsTable.type(b.type());
            if (def.isCommonHome()) {
                occupied.put(b.id(), slotsUsed(b.id(), def));
            }
        }
        boolean moved = false;
        for (int i : order) {
            Member m = members.get(i);
            int best = -1;
            int bestLimit = 0;
            long bestSince = 0;
            for (int j = 0; j < buildSites.size(); j++) {
                Building b = buildSites.get(j);
                Buildings.BuildingDef def = buildingsTable.type(b.type());
                if (!b.complete() || !def.houses(m.species()) || !def.satisfies(m.rank())
                        || def.residentCount() - occupied.getOrDefault(b.id(), 0) < 1) {
                    continue;
                }
                int limit = def.rankDemandUpTo() == null ? Integer.MAX_VALUE : def.rankDemandUpTo();
                long since = b.vacantSince().isEmpty() ? Long.MAX_VALUE : b.vacantSince().get(0);
                if (best < 0 || limit < bestLimit || (limit == bestLimit && since < bestSince)) {
                    best = j;
                    bestLimit = limit;
                    bestSince = since;
                }
            }
            if (best < 0) {
                continue;
            }
            Building target = buildSites.get(best);
            String oldHome = m.homeId();
            members.set(i, m.withHome(target.id()));
            occupied.merge(target.id(), 1, Integer::sum);
            occupied.merge(oldHome, -1, Integer::sum);
            List<Long> vacant = target.vacantSince();
            buildSites.set(best, target.withVacancies(vacant.subList(Math.min(1, vacant.size()), vacant.size())));
            refreshVacancies(indexOf(oldHome), atTick);
            moved = true;
        }
        if (moved) {
            settleHomeless(atTick); // docs/23: a slot left behind goes to a waiting orc/troll first
        }
    }

    // ------------------------------------------------------------------
    // maintenance (docs/09 §Maintenance)
    // ------------------------------------------------------------------

    /**
     * Recomputes upkeep from the members and buildings: builders holding
     * the role and on no site maintain complete buildings (not under
     * upgrade) one each, builders in id order, buildings in creation order.
     * Sets the buff, the builder XP percent, and returns the ids of workers
     * whose workplace is maintained (a role's workers fill its buildings'
     * slots in creation order, id order).
     */
    private Map<String, Integer> assignMaintenance() {
        maintained.clear();
        maintainedBuff.clear();
        capCache = null;
        Buildings.Maintenance rules = buildingsTable.maintenance();
        if (rules == null) {
            maintenancePercent = 0;
            builderXpPercent = 100;
            return Map.of();
        }
        String builderRole = buildingsTable.builderRole();
        maintenancePercent = rules.buffPercent(roleLevel.getOrDefault(builderRole, 1));
        int bestXp = 0;
        List<Member> free = new ArrayList<>();
        for (Member m : members) {
            if (builderRole.equals(m.roleId())) {
                if (m.siteId() == null) {
                    free.add(m);
                } else if (Member.TASK_BUILD.equals(m.siteTask()) || m.digging()) {
                    Building site = findSiteOrNull(m.siteId());
                    if (site != null) {
                        bestXp = Math.max(bestXp,
                                rules.stepXpPercent(buildingsTable.type(site.targetType()).stepNumber()));
                    }
                }
            }
        }
        int next = 0; // free builders in id order take buildings in creation order
        for (Building b : buildSites) {
            if (next == free.size()) {
                break;
            }
            if (!b.underConstruction()) {
                maintained.add(b.id());
                int species = people.species(free.get(next).species()).maintenancePercent(); // docs/23
                int masonry = boonPercent(Balance.BoonDef.BUILDING); // docs/25
                maintainedBuff.put(b.id(), masonry == 0 ? maintenancePercent * (100 + species) / 100
                        : maintenancePercent * (100 + species) * (100 + masonry) / 10_000);
                bestXp = Math.max(bestXp, rules.stepXpPercent(buildingsTable.type(b.type()).stepNumber()));
                next++;
            }
        }
        boolean anyBuilder = false;
        for (Member m : members) {
            anyBuilder |= builderRole.equals(m.roleId());
        }
        builderXpPercent = bestXp > 0 ? bestXp : anyBuilder ? rules.idleXpPercent() : 0;
        Map<String, Integer> boosted = new HashMap<>(); // worker → its workplace's buff
        Map<String, Integer> filled = new HashMap<>();
        for (Member m : members) {
            if (!m.working() || !balance.hasRole(m.roleId())) {
                continue;
            }
            for (Building b : buildSites) {
                Buildings.BuildingDef def = buildingsTable.type(b.type());
                if (!b.complete() || !m.roleId().equals(def.hosts())) {
                    continue;
                }
                int used = filled.getOrDefault(b.id(), 0);
                if (used < def.slotCount()) {
                    filled.put(b.id(), used + 1);
                    if (maintained.contains(b.id())) {
                        boosted.put(m.id(), maintainedBuff.get(b.id()));
                    }
                    break;
                }
            }
        }
        return boosted;
    }

    private Building findSiteOrNull(String id) {
        for (Building b : buildSites) {
            if (b.id().equals(id)) {
                return b;
            }
        }
        return null;
    }

    /** Builder level-ups that raise the buff change rates from the next
     *  tick: a recount at the tick's start picks them up. */
    private void refreshMaintenance() {
        Buildings.Maintenance rules = buildingsTable.maintenance();
        if (rules != null && !maintained.isEmpty()
                && rules.buffPercent(roleLevel.getOrDefault(buildingsTable.builderRole(), 1))
                != maintenancePercent) {
            recount();
        }
    }

    /** Ticks (≥ 1) until the builder role reaches the next level that
     *  raises the buff, while something is maintained; MAX otherwise. */
    private long earliestBuffStepOffset() {
        Buildings.Maintenance rules = buildingsTable.maintenance();
        if (rules == null || maintained.isEmpty()) {
            return Long.MAX_VALUE;
        }
        Balance.RoleDef role = balance.role(buildingsTable.builderRole());
        long gain = xpGain(role, assignments.get(role.id()));
        int level = roleLevel.get(role.id());
        if (gain <= 0 || rules.buffPercent(level) >= rules.capPercent()) {
            return Long.MAX_VALUE;
        }
        int next = level + (rules.levelsPerStep() - (level - 1) % rules.levelsPerStep());
        if (next > maxLevel(role)) {
            return Long.MAX_VALUE;
        }
        long xp = roleXp.get(role.id());
        return Math.max(1, Fixed.ceilDiv(role.levelThresholdFixed(next - 1) - xp, gain));
    }

    /** True when a building's buff has no clear effect: the hall ladder and
     *  buildings that host no role, store, defend or house (docs/09). */
    private boolean isMoraleBuilding(Buildings.BuildingDef def) {
        return def.isHeroHome() || (def.hosts() == null && def.capacityBonus().isEmpty()
                && def.defenceValue() == 0 && def.residentCount() == 0);
    }

    /** The town part of every member's morale (docs/20 §3): points per
     *  maintained building without a clear effect (docs/09), plus the
     *  bonus when at least half of the complete buildings are maintained. */
    public int townMorale() {
        int points = maintenanceMorale();
        People.Morale rules = people.enabled() ? people.morale() : null;
        if (rules != null) {
            int complete = 0;
            for (Building b : buildSites) {
                if (b.complete()) {
                    complete++;
                }
            }
            if (complete > 0 && maintained.size() * 2 >= complete) {
                points += rules.halfMaintained();
            }
        }
        return points;
    }

    /** Morale shown for the town: the members' average (docs/20, floored);
     *  the town part alone without a morale table. */
    public int morale() {
        if (!moraleActive() || members.isEmpty()) {
            return townMorale();
        }
        long sum = 0;
        int town = townMorale();
        for (Member m : members) {
            sum += moraleOf(m, town);
        }
        return (int) Math.floorDiv(sum, members.size());
    }

    /** A member's morale now (docs/20 §3), or 0 for an unknown id. */
    public int moraleOf(String memberId) {
        Member m = memberById(memberId);
        return m == null ? 0 : moraleActive() ? moraleOf(m, townMorale()) : townMorale();
    }

    /** Members below the hungry line now (docs/20). */
    public int hungryCount() {
        int n = 0;
        for (Member m : members) {
            if (hungry(m)) {
                n++;
            }
        }
        return n;
    }

    /** Food eaten per tick now, Q32.32 (0 before the chief's burrow). */
    public long eatingPerTickFixed() {
        return eatingActive ? eatingPerTick : 0;
    }

    /** True once the member has hunted long enough to retrain (docs/20 §6). */
    public boolean canRetrain(String memberId) {
        Member m = memberById(memberId);
        People.Hunting h = people.enabled() ? people.hunting() : null;
        return m != null && h != null && !h.retrainClass().equals(m.classId())
                && m.huntedTicks() >= h.retrainAfterSeconds() * Balance.TICKS_PER_SECOND;
    }

    /** docs/09 morale points: per maintained building without a clear
     *  effect (part of {@link #townMorale()}). */
    public int maintenanceMorale() {
        Buildings.Maintenance rules = buildingsTable.maintenance();
        if (rules == null) {
            return 0;
        }
        int n = 0;
        for (Building b : buildSites) {
            if (maintained.contains(b.id()) && isMoraleBuilding(buildingsTable.type(b.type()))) {
                n++;
            }
        }
        return n * rules.moralePerBuilding();
    }

    /** Buildings maintained now, in creation order (derived). */
    public List<String> maintainedBuildings() {
        List<String> ids = new ArrayList<>();
        for (Building b : buildSites) {
            if (maintained.contains(b.id())) {
                ids.add(b.id());
            }
        }
        return ids;
    }

    /** The maintenance buff in percent at the builder role's level now. */
    public int maintenancePercent() {
        return maintenancePercent;
    }

    /** True while a member earns renown: any job (docs/16 step 3) — a role,
     *  building, helping or digging. */
    private static boolean hasJob(Member m) {
        return m.roleId() != null || m.siteId() != null;
    }

    /** Adds {@code ticks} of the work trickle to every member with a job. */
    private void accrueRenown(long ticks) {
        if (!people.enabled()) {
            return;
        }
        long gain = people.workRenownPerTickFixed() * ticks;
        if (gain == 0) {
            return;
        }
        for (int i = 0; i < members.size(); i++) {
            Member m = members.get(i);
            if (hasJob(m)) {
                members.set(i, m.withRenown(m.renown() + gain));
            }
        }
    }

    /** A mark from the pool that {@code m} does not hold yet, or null
     *  (no pool, or every mark held; docs/12). */
    private String drawMark(Member m) {
        List<String> open = new ArrayList<>();
        for (Runs.Mark mark : people.runs().marks()) {
            if (!m.marks().contains(mark.id())) {
                open.add(mark.id());
            }
        }
        return open.isEmpty() ? null : open.get(roll(open.size()));
    }

    private boolean promotable(Member m) {
        return m.rank() < people.rankCap(m.hero())
                && m.renown() >= Fixed.fromUnits(people.rank(m.rank() + 1).renown());
    }

    /** Promotes every member whose renown reached its next rank (id order,
     *  one rung per pass until none is left); output changes from the next
     *  tick. */
    private void promotions(long atTick) {
        if (!people.enabled()) {
            return;
        }
        boolean changed = false;
        for (int i = 0; i < members.size(); i++) {
            Member m = members.get(i);
            while (promotable(m)) {
                m = m.withRank(m.rank() + 1);
                String mark = drawMark(m); // docs/26 §6, docs/12: one mark per promotion
                if (mark != null) {
                    List<String> marks = new ArrayList<>(m.marks());
                    marks.add(mark);
                    m = m.withMarks(marks);
                }
                members.set(i, m);
                events.add(new SimEvent.CharacterPromoted(atTick, m.id(), m.name(), m.rank(),
                        people.rank(m.rank()).name(), mark));
                changed = true;
            }
        }
        if (changed) {
            relocate(atTick); // docs/19: a promotion may outgrow the home
            recount();
        }
    }

    /** Ticks (≥ 1) until the next promotion by the work trickle; MAX when
     *  none can happen. */
    private long earliestPromotionOffset() {
        if (!people.enabled()) {
            return Long.MAX_VALUE;
        }
        long gain = people.workRenownPerTickFixed();
        if (gain <= 0) {
            return Long.MAX_VALUE;
        }
        long earliest = Long.MAX_VALUE;
        for (Member m : members) {
            if (!hasJob(m) || m.rank() >= people.rankCap(m.hero())) {
                continue;
            }
            long needed = Fixed.fromUnits(people.rank(m.rank() + 1).renown()) - m.renown();
            earliest = Math.min(earliest, Math.max(1, Fixed.ceilDiv(needed, gain)));
        }
        return earliest;
    }

    // ------------------------------------------------------------------
    // morale and food upkeep (docs/20)
    // ------------------------------------------------------------------

    private boolean moraleActive() {
        return people.enabled() && people.morale() != null;
    }

    /** True when the member is below the hungry line (docs/20 §2). */
    private boolean hungry(Member m) {
        return moraleActive()
                && m.saturation() < Fixed.fromUnits(people.saturation().hungryBelow());
    }

    /** docs/20 §3: the town part plus the member's own part. */
    private int moraleOf(Member m, int town) {
        People.Morale rules = people.morale();
        int points = town + (hungry(m) ? rules.hungry() : rules.fed());
        Buildings.BuildingDef home = homeDef(m);
        if (home == null) {
            if (m.rank() > people.allegiance().homelessFreeUpToRank()) {
                points += rules.homeless();
            }
        } else if (!home.satisfies(m.rank())) {
            points += rules.belowDemand();
        }
        return points;
    }

    /** Eating starts once a hall-ladder step of at least the table's step
     *  is complete (docs/20 OQ-1: the chief's burrow). */
    private boolean computeEatingActive() {
        People.Upkeep upkeep = people.enabled() ? people.upkeep() : null;
        Buildings.BuildingDef start = buildingsTable.heroHomeStart();
        if (upkeep == null || start == null) {
            return false;
        }
        for (Building b : buildSites) {
            Buildings.BuildingDef def = buildingsTable.type(b.type());
            if (b.complete() && def.ladderId().equals(start.ladderId())
                    && def.stepNumber() >= upkeep.startsWithHallStep()) {
                return true;
            }
        }
        return false;
    }

    private String foodId() {
        return people.upkeep().resource();
    }

    /** Food made per tick by every role, Q32.32 (derived). */
    private long foodProduction() {
        return productionPerTickFixed(foodId());
    }

    /**
     * The meal line (docs/20 §1, user 2026-12-12): leader groups by their
     * leader's rank (highest first, then id); in a group the leader, then
     * its followers hungriest first (saturation when the line was last
     * drawn, then id). Members outside any group come last, by id.
     */
    private List<Member> mealLine() {
        java.util.Set<String> leaders = new java.util.HashSet<>();
        for (Member m : members) {
            if (m.hero()) {
                leaders.add(m.id());
            }
            if (m.leaderId() != null) {
                leaders.add(m.leaderId());
            }
        }
        List<Member> heads = new ArrayList<>();
        for (Member m : members) {
            if (leaders.contains(m.id())) {
                heads.add(m);
            }
        }
        heads.sort(Comparator.<Member>comparingInt(m -> -m.rank()).thenComparing(Member::id));
        List<Member> line = new ArrayList<>();
        java.util.Set<String> placed = new java.util.HashSet<>();
        for (Member head : heads) {
            line.add(head);
            placed.add(head.id());
            List<Member> followers = new ArrayList<>();
            for (Member m : members) {
                if (head.id().equals(m.leaderId()) && !leaders.contains(m.id())) {
                    followers.add(m);
                }
            }
            followers.sort(Comparator.comparingLong(Member::lineSaturation).thenComparing(Member::id));
            for (Member f : followers) {
                line.add(f);
                placed.add(f.id());
            }
        }
        for (Member m : members) {
            if (!placed.contains(m.id())) {
                line.add(m);
            }
        }
        return line;
    }

    /**
     * Decides who eats this tick (or this segment) from the stock at its
     * start: everyone while stock + production covers eating; else the
     * town is short — the stock goes to 0, production is eaten down the
     * meal line until the next meal does not fit, and the rest is unfed.
     * Returns the net food per tick while everyone eats, or null when short.
     */
    private Long decideMeals() {
        unfed.clear();
        if (!eatingActive) {
            return null;
        }
        long net = foodProduction() - eatingPerTick;
        long stock = stockpile.get(foodId());
        if (stock + net >= 0) {
            return net;
        }
        long left = foodProduction();
        boolean full = true;
        for (Member m : mealLine()) {
            long meal = people.eatPerTickFixed(m.species());
            if (full && meal <= left) {
                left -= meal;
            } else {
                full = false;
                unfed.add(m.id());
            }
        }
        return null;
    }

    /** One tick of eating: production and meals net out in one step, so
     *  the stock only fills (StockpileFull) when production exceeds eating. */
    private void eatTick() {
        if (!eatingActive) {
            return;
        }
        Long net = decideMeals();
        if (net == null) {
            stockpile.put(foodId(), 0L);
        } else if (net > 0) {
            produce(foodId(), net);
        } else {
            stockpile.put(foodId(), stockpile.get(foodId()) + net);
        }
    }

    /** {@code length} ticks of eating (catch-up); the segment never crosses
     *  the tick the stock runs out ({@link #earliestFoodOffset()}). */
    private void eatSegment(long segmentStart, long length) {
        if (!eatingActive) {
            return;
        }
        Long net = decideMeals();
        if (net == null) {
            stockpile.put(foodId(), 0L);
        } else if (net > 0) {
            produceSegment(foodId(), net, segmentStart, length);
        } else {
            stockpile.put(foodId(), stockpile.get(foodId()) + net * length);
        }
    }

    /** Ticks (≥ 1) everyone still eats before the stock runs short; MAX
     *  when it never does or is short already. */
    private long earliestFoodOffset() {
        if (!eatingActive) {
            return Long.MAX_VALUE;
        }
        long net = foodProduction() - eatingPerTick;
        long stock = stockpile.get(foodId());
        if (net >= 0 || stock + net < 0) {
            return Long.MAX_VALUE;
        }
        return Math.max(1, stock / -net);
    }

    private long saturationRise() {
        return Fixed.fromUnits(people.saturation().risePerHour()) / HOUR_TICKS;
    }

    private long saturationFall() {
        return Fixed.fromUnits(people.saturation().fallPerHour()) / HOUR_TICKS;
    }

    /** {@code ticks} ticks of saturation ending at {@code atTick}: the fed
     *  fill up, the unfed empty, clamped to 0…100; members crossing the
     *  hungry line downwards are reported together. */
    private void saturationStep(long atTick, long ticks) {
        if (!moraleActive()) {
            return;
        }
        long line = Fixed.fromUnits(people.saturation().hungryBelow());
        int newlyHungry = 0;
        for (int i = 0; i < members.size(); i++) {
            Member m = members.get(i);
            long next = unfed.contains(m.id())
                    ? Math.max(0, m.saturation() - saturationFall() * ticks)
                    : Math.min(Member.FULL, m.saturation() + saturationRise() * ticks);
            if (next != m.saturation()) {
                if (m.saturation() >= line && next < line) {
                    newlyHungry++;
                }
                members.set(i, m.withSaturation(next));
            }
        }
        if (newlyHungry > 0) {
            events.add(new SimEvent.MembersHungry(atTick, newlyHungry));
        }
    }

    /** Ticks (≥ 1) until a member crosses the hungry line (either way). */
    private long earliestSaturationOffset() {
        if (!moraleActive()) {
            return Long.MAX_VALUE;
        }
        long line = Fixed.fromUnits(people.saturation().hungryBelow());
        long rise = saturationRise();
        long fall = saturationFall();
        long earliest = Long.MAX_VALUE;
        for (Member m : members) {
            if (unfed.contains(m.id())) {
                if (m.saturation() >= line && fall > 0) {
                    earliest = Math.min(earliest, (m.saturation() - line) / fall + 1);
                }
            } else if (m.saturation() < line && rise > 0) {
                earliest = Math.min(earliest, Fixed.ceilDiv(line - m.saturation(), rise));
            }
        }
        return Math.max(1, earliest);
    }

    /** On every full hour the meal line is drawn again from the members'
     *  saturation (docs/20: hungriest first). */
    private void redrawMealLine(long atTick) {
        if (!moraleActive() || Math.floorMod(atTick, HOUR_TICKS) != 0) {
            return;
        }
        for (int i = 0; i < members.size(); i++) {
            members.set(i, members.get(i).withLineDrawn());
        }
    }

    /** Start of a tick: the birth clock runs while the town average is in
     *  the high band and nobody is hungry (docs/20 §5). */
    private void refreshBirthClock(long atTick) {
        if (!moraleActive()) {
            return;
        }
        boolean high = !members.isEmpty() && hungryCount() == 0
                && morale() >= people.morale().highFrom();
        if (!high) {
            highMoraleSince = null;
            birthWaitTicks = null;
        } else if (highMoraleSince == null) {
            highMoraleSince = atTick;
            birthWaitTicks = slowed(birthBaseTicks()); // docs/24: fixed now
        }
    }

    private long birthTicks() {
        return birthWaitTicks != null ? birthWaitTicks : slowed(birthBaseTicks());
    }

    private long birthBaseTicks() {
        return people.morale().birthEverySeconds() * Balance.TICKS_PER_SECOND;
    }

    /** Ticks (≥ 1) from {@code start} to the next birth; MAX when none. */
    private long earliestBirthOffset(long start) {
        if (!moraleActive() || highMoraleSince == null) {
            return Long.MAX_VALUE;
        }
        return Math.max(1, highMoraleSince + birthTicks() - 1 - start);
    }

    /** A full birth interval of high morale ends at {@code atTick}: a
     *  goblin Wretch is born, homeless, and the clock starts again. */
    private boolean births(long atTick) {
        if (!moraleActive() || highMoraleSince == null || atTick < highMoraleSince + birthTicks() - 1) {
            return false;
        }
        People.Morale rules = people.morale();
        String species = Personnel.GOBLIN;
        if (atCap()) {
            toHorde(species, SimEvent.ROUTE_BIRTH, atTick); // docs/24
            highMoraleSince = atTick + 1;
            birthWaitTicks = slowed(birthBaseTicks());
            return true;
        }
        String name = rollName(species);
        String main = rollClass(species);
        String second = rollSecondClass(species, main);
        int low = rules.birthLoyalty().get(0);
        int alignment = low + roll(rules.birthLoyalty().get(1) - low + 1);
        Member born = new Member(Personnel.memberId(nextMemberSerial++), name, species, main, second,
                rules.birthRank(), 0L, List.of(), null, null, null, null, Fixed.fromUnits(alignment), null,
                atTick, false);
        members.add(born);
        events.add(new SimEvent.MemberBorn(atTick, born.id(), born.name()));
        highMoraleSince = atTick + 1;
        birthWaitTicks = slowed(birthBaseTicks()); // docs/24: the next countdown, fixed now
        return true;
    }

    /** Hunting time accrues while a hunter works its role (docs/20 §6). */
    private void accrueHunting(long ticks) {
        People.Hunting h = people.enabled() ? people.hunting() : null;
        if (h == null) {
            return;
        }
        for (int i = 0; i < members.size(); i++) {
            Member m = members.get(i);
            if (isHunter(m)) {
                members.set(i, m.withHuntedTicks(m.huntedTicks() + ticks));
            }
        }
    }

    /** A working member of the hunting role with hunting switched on. */
    private boolean isHunter(Member m) {
        People.Hunting h = people.enabled() ? people.hunting() : null;
        return h != null && m.hunting() && m.working() && h.role().equals(m.roleId());
    }

    private void hunt(String memberId, boolean on) {
        People.Hunting h = people.enabled() ? people.hunting() : null;
        if (h == null) {
            throw new IllegalArgumentException("hunting is not available");
        }
        int i = memberIndex(memberId);
        Member m = members.get(i);
        if (on) {
            if (!h.role().equals(m.roleId())) {
                throw new IllegalArgumentException(nameOf(m) + " is no " + h.role());
            }
            if (h.retrainClass().equals(m.classId())) {
                throw new IllegalArgumentException(nameOf(m) + " already gathers " + h.resource());
            }
            if (m.hunting()) {
                throw new IllegalArgumentException(nameOf(m) + " is already hunting");
            }
        } else if (!m.hunting()) {
            throw new IllegalArgumentException(nameOf(m) + " is not hunting");
        }
        members.set(i, m.withHunting(on));
        recount();
    }

    private void retrain(String memberId) {
        People.Hunting h = people.enabled() ? people.hunting() : null;
        if (h == null) {
            throw new IllegalArgumentException("retraining is not available");
        }
        Member m = members.get(memberIndex(memberId));
        if (!canRetrain(memberId)) {
            throw new IllegalArgumentException(nameOf(m) + " has not hunted long enough");
        }
        String second = h.retrainClass().equals(m.secondClassId()) ? null : m.secondClassId();
        members.set(memberIndex(memberId), m.withClasses(h.retrainClass(), second).withHunting(false));
        recount();
    }

    private static String nameOf(Member m) {
        return m.name() != null ? m.name() : m.id();
    }

    // ------------------------------------------------------------------
    // allegiance (docs/17 town rules)
    // ------------------------------------------------------------------

    private static final long HOUR_TICKS = 3600L * Balance.TICKS_PER_SECOND;

    /**
     * docs/17 OQ-2: Veteran+ members lead (rank − 6) × 3 followers. Members
     * are placed highest rank first (then id), each under the highest-ranked
     * leader of its own species that outranks it and has room (then id),
     * else under the hero.
     */
    private void assignLeaders() {
        if (!people.enabled()) {
            return;
        }
        String heroId = null;
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < members.size(); i++) {
            if (members.get(i).hero()) {
                heroId = members.get(i).id();
            } else {
                order.add(i);
            }
        }
        order.sort(Comparator.<Integer>comparingInt(i -> -members.get(i).rank())
                .thenComparing(i -> members.get(i).id()));
        Map<String, Integer> room = new HashMap<>();
        for (int i : order) {
            Member m = members.get(i);
            if (m.rank() >= 7) {
                room.put(m.id(), (m.rank() - 6) * 3);
            }
        }
        for (int i : order) {
            Member m = members.get(i);
            String leader = heroId;
            for (int j : order) {
                Member l = members.get(j);
                Integer left = room.get(l.id());
                if (left != null && left > 0 && l.rank() > m.rank() && l.species().equals(m.species())) {
                    leader = l.id();
                    room.put(l.id(), left - 1);
                    break;
                }
            }
            if (!java.util.Objects.equals(leader, m.leaderId())) {
                members.set(i, m.withLeader(leader));
            }
        }
    }

    private Member memberById(String id) {
        if (id == null) {
            return null;
        }
        for (Member m : members) {
            if (m.id().equals(id)) {
                return m;
            }
        }
        return null;
    }

    /**
     * A member's loyalty drift per tick at absolute tick {@code atTick}
     * (Q32.32): the leader's pull (pullPerHour × leader multiplier ÷ 100,
     * × kin for the same species; one truncation) minus the idle loss once
     * the member has been idle longer than the grace. The hero is fixed.
     */
    private long driftRate(Member m, Map<String, Member> byId, long atTick) {
        return driftParts(m, byId, atTick).total();
    }

    /** A member's loyalty drift per tick split by cause (docs/21 shows the
     *  parts; docs/17, docs/19, docs/20 define them), Q32.32 per tick. */
    public record DriftParts(long leader, long idle, long housing, long fed, long morale) {
        public long total() {
            return leader + idle + housing + fed + morale;
        }
    }

    private DriftParts driftParts(Member m, Map<String, Member> byId, long atTick) {
        if (m.hero()) {
            return new DriftParts(0, 0, 0, 0, 0);
        }
        People.Allegiance a = people.allegiance();
        long leaderPart = 0;
        long idlePart = 0;
        long housingPart = 0;
        long fedPart = 0;
        long moralePart = 0;
        Member leader = m.leaderId() == null ? null : byId.get(m.leaderId());
        if (leader != null) {
            long kin = leader.species().equals(m.species()) ? a.kinPercent() : 100;
            leaderPart = Fixed.fromUnits(a.pullPerHour()) * people.rank(leader.rank()).multiplier() * kin
                    / (100L * 100L * HOUR_TICKS);
        }
        if (!hasJob(m) && atTick > m.jobSinceTick() + a.idleGraceSeconds() * Balance.TICKS_PER_SECOND) {
            idlePart = -(Fixed.fromUnits(a.idleLossPerHour()) / HOUR_TICKS);
        }
        // docs/19 §3: homeless (above the free rank) or housed below demand
        Buildings.BuildingDef home = homeDef(m);
        if (home == null) {
            if (m.rank() > a.homelessFreeUpToRank()) {
                housingPart = -(Fixed.fromUnits(a.homelessLossPerHour()) / HOUR_TICKS);
            }
        } else if (!home.satisfies(m.rank())) {
            housingPart = -(Fixed.fromUnits(a.belowDemandLossPerHour()) / HOUR_TICKS);
        }
        if (moraleActive()) {
            // docs/19 §3 / docs/20 §4: not hungry and housed at demand rises;
            // low morale falls
            if (!hungry(m) && home != null && home.satisfies(m.rank())) {
                fedPart = Fixed.fromUnits(a.wellHousedGainPerHourPercent()) / (100L * HOUR_TICKS);
            }
            if (moraleOf(m, townMorale()) < people.morale().lowBelow()) {
                moralePart = -(Fixed.fromUnits(people.morale().lowLossPerHourPercent()) / (100L * HOUR_TICKS));
            }
        }
        return new DriftParts(leaderPart, idlePart, housingPart, fedPart, moralePart);
    }

    /** The member's drift parts now (per tick, Q32.32), or null for an
     *  unknown id or without allegiance rules (docs/21). */
    public DriftParts driftPartsOf(String memberId) {
        Member m = memberById(memberId);
        if (m == null || !people.enabled()) {
            return null;
        }
        return driftParts(m, membersById(), tick + 1);
    }

    /** A member's morale split into the town part, food and home (docs/20
     *  §3, shown by docs/21); null for an unknown id or without morale. */
    public record MoraleParts(int town, int food, int home) {
        public int total() {
            return town + food + home;
        }
    }

    public MoraleParts moralePartsOf(String memberId) {
        Member m = memberById(memberId);
        if (m == null || !moraleActive()) {
            return null;
        }
        People.Morale rules = people.morale();
        int town = townMorale();
        int food = hungry(m) ? rules.hungry() : rules.fed();
        int home = moraleOf(m, town) - town - food;
        return new MoraleParts(town, food, home);
    }

    /** Member ids in meal-line order (docs/20 §1; shown by docs/21). */
    public List<String> mealLineIds() {
        List<String> ids = new ArrayList<>();
        for (Member m : mealLine()) {
            ids.add(m.id());
        }
        return ids;
    }

    /** True when an idle member has passed the idle grace (docs/17 rule 3). */
    public boolean idleTooLong(String memberId) {
        Member m = memberById(memberId);
        return m != null && people.enabled() && !m.hero() && !hasJob(m)
                && tick + 1 > m.jobSinceTick() + people.allegiance().idleGraceSeconds() * Balance.TICKS_PER_SECOND;
    }

    private Map<String, Member> membersById() {
        Map<String, Member> byId = new HashMap<>();
        for (Member m : members) {
            byId.put(m.id(), m);
        }
        return byId;
    }

    /** {@code ticks} ticks of drift whose first tick is {@code firstTick};
     *  clamped to −100…+100 (a clamp is a catch-up boundary). */
    private void driftAlignment(long firstTick, long ticks) {
        if (!people.enabled()) {
            return;
        }
        Map<String, Member> byId = membersById();
        long top = Fixed.fromUnits(100);
        for (int i = 0; i < members.size(); i++) {
            Member m = members.get(i);
            long rate = driftRate(m, byId, firstTick);
            if (rate == 0) {
                continue;
            }
            long next = Math.max(-top, Math.min(top, m.alignment() + rate * ticks));
            if (next != m.alignment()) {
                members.set(i, m.withAlignment(next));
            }
        }
    }

    /** Ticks (≥ 1) from {@code start} to the next allegiance boundary: the
     *  next full hour (desertion rolls), an idle grace running out, a
     *  loyalty reaching ±100. */
    private long earliestAllegianceOffset(long start) {
        if (!people.enabled()) {
            return Long.MAX_VALUE;
        }
        long roll = people.allegiance().rollEverySeconds() * Balance.TICKS_PER_SECOND;
        long earliest = roll - Math.floorMod(start, roll);
        long grace = people.allegiance().idleGraceSeconds() * Balance.TICKS_PER_SECOND;
        long top = Fixed.fromUnits(100);
        Map<String, Member> byId = membersById();
        for (Member m : members) {
            if (m.hero()) {
                continue;
            }
            if (!hasJob(m) && m.jobSinceTick() + grace > start) {
                earliest = Math.min(earliest, m.jobSinceTick() + grace - start);
            }
            long rate = driftRate(m, byId, start + 1);
            if (rate > 0 && m.alignment() < top) {
                earliest = Math.min(earliest, Fixed.ceilDiv(top - m.alignment(), rate));
            } else if (rate < 0 && m.alignment() > -top) {
                earliest = Math.min(earliest, Fixed.ceilDiv(m.alignment() + top, -rate));
            }
        }
        return Math.max(1, earliest);
    }

    /**
     * On every full hour, each member below the threshold rolls (docs/17,
     * user-approved): chance = points below × percent per point. A hit
     * deserts it with all its followers (transitively); their jobs and
     * homes free up. Id order; the hero never rolls.
     */
    private void desertionRolls(long atTick) {
        if (!people.enabled()) {
            return;
        }
        People.Allegiance a = people.allegiance();
        if (Math.floorMod(atTick, a.rollEverySeconds() * Balance.TICKS_PER_SECOND) != 0) {
            return;
        }
        List<String> rolling = new ArrayList<>();
        for (Member m : members) {
            if (!m.hero() && m.alignmentUnits() < a.desertBelow()) {
                rolling.add(m.id());
            }
        }
        boolean changed = false;
        for (String id : rolling) {
            Member m = memberById(id);
            if (m == null) {
                continue; // already left with its leader
            }
            int chance = (a.desertBelow() - m.alignmentUnits()) * a.desertChancePerPointPercent();
            if (roll(100) < Math.min(100, chance)) {
                desert(m, atTick);
                changed = true;
            }
        }
        if (changed) {
            recount();
        }
    }

    private void desert(Member deserter, long atTick) {
        java.util.Set<String> group = new java.util.HashSet<>();
        group.add(deserter.id());
        boolean grew = true;
        while (grew) {
            grew = false;
            for (Member m : members) {
                if (!group.contains(m.id()) && m.leaderId() != null && group.contains(m.leaderId())) {
                    group.add(m.id());
                    grew = true;
                }
            }
        }
        // deserters keep rank, class, renown, alignment and leader links
        // (docs/17: they can be won back); job and home are cleared
        java.util.Set<String> freedHomes = new java.util.HashSet<>();
        List<Member> leaving = new ArrayList<>();
        for (int i = 0; i < members.size(); i++) {
            Member m = members.get(i);
            if (group.contains(m.id())) {
                if (m.homeId() != null) {
                    freedHomes.add(m.homeId());
                }
                leaving.add(m.idled(atTick).withHome(null));
            }
        }
        members.removeIf(m -> group.contains(m.id()));
        deserters.addAll(leaving); // id order within the group
        for (int i = 0; i < buildSites.size(); i++) {
            if (freedHomes.contains(buildSites.get(i).id())) {
                refreshVacancies(i, atTick);
            }
        }
        if (people.enabled()) {
            settleHomeless(atTick); // docs/23: waiting orcs/trolls take freed slots
        }
        events.add(new SimEvent.MemberDeserted(atTick, deserter.id(), deserter.name(), group.size() - 1));
        relocate(atTick); // docs/19: freed slots draw movers
    }

    /** Creates a fresh step-1 site of {@code type} (no checks, no cost: the
     *  free homes the engine digs on its own). */
    private String addSite(String type) {
        String id = type + "-" + String.format("%06d", nextBuildingSerial);
        nextBuildingSerial++;
        buildSites.add(new Building(id, type, false, 0));
        return id;
    }

    /** Ticks (≥ 1) until the FIRST site with builders completes; never
     *  called with none pending at a positive remaining count. */
    private long earliestCompletionOffset() {
        long earliest = Long.MAX_VALUE;
        for (Building site : buildSites) {
            long rate = siteRate(site);
            if (!site.underConstruction() || rate <= 0) {
                continue;
            }
            earliest = Math.min(earliest, Fixed.ceilDiv(targetCost(site) - site.progress(), rate));
        }
        return earliest;
    }

    /** Completes (and emits for) every site whose progress reached its cost
     *  during the tick batch ending at absolute tick {@code atTick} — list
     *  order = creation order = building-id order (H1-safe tie-break). */
    private void completeReachingSites(long atTick) {
        for (int i = 0; i < buildSites.size(); i++) {
            Building site = buildSites.get(i);
            if (!site.underConstruction() || siteRate(site) <= 0) {
                continue;
            }
            if (site.progress() >= targetCost(site)) {
                finish(i, site, atTick);
            }
        }
    }

    // ------------------------------------------------------------------
    // commands (validation lives here, at the state boundary — rules/02)
    // ------------------------------------------------------------------

    private void assignWorkers(Balance.RoleDef role, int count) {
        int capacity = roleCapacity(role.id());
        int current = assignments.get(role.id());
        if (current + count > capacity) {
            throw new IllegalArgumentException("role " + role.id()
                    + ": assignment " + (current + count) + " exceeds capacity "
                    + capacity + " (a worker needs a completed building, docs/09)");
        }
        for (int index : takeIdle(count, role.id())) {
            members.set(index, members.get(index).withRole(role.id(), tick));
        }
        recount();
    }

    /**
     * Unassigns up to {@code count} holders of {@code role} (clamped). Who
     * leaves: highest id first; for the builder role, builders not on a site
     * first, then those on the newest site first (docs/09: builders leaving
     * the role leave their sites, newest site first).
     */
    private void unassignWorker(Balance.RoleDef role, int count) {
        int left = count;
        String builderRole = buildingsTable.builderRole();
        if (role.id().equals(builderRole)) {
            left = idleHighestFirst(left, m -> role.id().equals(m.roleId()) && m.siteId() == null);
            for (int s = buildSites.size() - 1; s >= 0 && left > 0; s--) {
                String siteId = buildSites.get(s).id();
                left = idleHighestFirst(left, m -> role.id().equals(m.roleId()) && siteId.equals(m.siteId())
                        && !m.digging());
            }
        } else {
            left = idleHighestFirst(left, m -> role.id().equals(m.roleId()) && !m.digging());
        }
        // diggers holding the role lose it last and keep digging
        idleHighestFirst(left, m -> role.id().equals(m.roleId()));
        recount();
    }

    /** Idles up to {@code count} members matching {@code which}, highest id
     *  first; returns how many are still to go. */
    private int idleHighestFirst(int count, java.util.function.Predicate<Member> which) {
        int left = count;
        for (int i = members.size() - 1; i >= 0 && left > 0; i--) {
            Member m = members.get(i);
            if (which.test(m)) {
                members.set(i, m.digging() ? m.withRole(null, tick) : m.idled(tick));
                left--;
            }
        }
        return left;
    }

    /**
     * Indices of {@code count} idle non-hero members, lowest id first
     * (docs/16 §Assignment: deterministic); too few is an error. Without
     * people tables (synthetic tests) stand-in goblins are drawn instead
     * (Personnel). The hero is only ever assigned by name.
     */
    private List<Integer> takeIdle(int count) {
        return takeIdle(count, null);
    }

    /** As {@link #takeIdle(int)}, skipping members whose species cannot
     *  work {@code roleId} (docs/13 OQ-3; null = any). */
    private List<Integer> takeIdle(int count, String roleId) {
        List<Integer> picked = new ArrayList<>();
        for (int i = 0; i < members.size() && picked.size() < count; i++) {
            Member m = members.get(i);
            if (m.idle() && !m.hero() && (roleId == null || canWork(m, roleId))) {
                picked.add(i);
            }
        }
        if (picked.size() < count && people.enabled()) {
            throw new IllegalArgumentException("only " + picked.size() + " idle members"
                    + (roleId == null ? "" : " who can work as " + roleId) + " (docs/16)");
        }
        while (picked.size() < count) {
            // without people tables (synthetic tests) nobody can join: the
            // unbounded stand-in pool of docs/16 step 1 stays
            members.add(Personnel.standIn(nextMemberSerial++, tick));
            picked.add(members.size() - 1);
        }
        return picked;
    }

    /** Everyone on {@code buildingId} stands down (completion, cancel). */
    private void leaveSite(String buildingId, long atTick) {
        for (int i = 0; i < members.size(); i++) {
            if (buildingId.equals(members.get(i).siteId())) {
                members.set(i, members.get(i).withSite(null, null, atTick));
            }
        }
        recount();
    }

    /** Rebuilds the derived counts from the members (docs/16): role holders
     *  per role (every role present), builders and helpers per site in
     *  building order (sites without any absent). */
    private void recount() {
        assignLeaders();
        eatingActive = computeEatingActive();
        eatingPerTick = 0;
        if (eatingActive) {
            for (Member m : members) {
                eatingPerTick += people.eatPerTickFixed(m.species());
            }
        }
        assignments.clear();
        for (Balance.RoleDef role : balance.roles()) {
            assignments.put(role.id(), 0);
        }
        producers.clear();
        for (Balance.RoleDef role : balance.roles()) {
            producers.put(role.id(), new java.util.TreeMap<String, Long>(
                    Comparator.comparingInt(r -> resourceIndex.getOrDefault(r, Integer.MAX_VALUE))));
        }
        Map<String, Integer> boosted = assignMaintenance();
        Map<String, Integer> onSiteBuild = new HashMap<>();
        Map<String, Integer> onSiteHelp = new HashMap<>();
        Map<String, Long> rates = new HashMap<>();
        for (Member m : members) {
            if (m.working()) {
                assignments.merge(m.roleId(), 1, Integer::sum);
                String made = balance.hasRole(m.roleId()) ? producedBy(m) : null;
                if (made != null) {
                    int buff = boosted.getOrDefault(m.id(), 0);
                    producers.get(m.roleId()).merge(made, memberRate(m, buff), Long::sum);
                }
            }
            if (m.siteId() != null) {
                boolean helps = Member.TASK_HELP.equals(m.siteTask())
                        || (m.digging() && !fullSpeedBuilder(m));
                (helps ? onSiteHelp : onSiteBuild).merge(m.siteId(), 1, Integer::sum);
                rates.merge(m.siteId(), memberBuildRate(m, helps), Long::sum);
            }
        }
        builders.clear();
        helpers.clear();
        siteRates.clear();
        for (Building site : buildSites) {
            Long rate = rates.get(site.id());
            if (rate != null) {
                siteRates.put(site.id(), rate);
            }
        }
        for (Building site : buildSites) {
            Integer b = onSiteBuild.get(site.id());
            if (b != null) {
                builders.put(site.id(), b);
            }
            Integer h = onSiteHelp.get(site.id());
            if (h != null) {
                helpers.put(site.id(), h);
            }
        }
    }

    private int memberIndex(String memberId) {
        for (int i = 0; i < members.size(); i++) {
            if (members.get(i).id().equals(memberId)) {
                return i;
            }
        }
        if (run != null) {
            for (Member m : run.away()) {
                if (m.id().equals(memberId)) {
                    throw new IllegalArgumentException(m.name() + " is away on a run (docs/26)");
                }
            }
        }
        throw new IllegalArgumentException("no such member: " + memberId);
    }

    /** Puts one named member on {@code role} (docs/16 §Assignment); it
     *  leaves its previous role and site. The hero may be assigned too. */
    private void assignMember(String memberId, Balance.RoleDef role) {
        int index = memberIndex(memberId);
        Member m = members.get(index);
        requireNotDigging(m);
        if (!canWork(m, role.id())) {
            throw new IllegalArgumentException(m.species() + "s cannot work as " + role.id() + " (docs/13)");
        }
        if (role.id().equals(m.roleId()) && m.siteId() == null) {
            return;
        }
        int current = assignments.get(role.id()) - (role.id().equals(m.roleId()) ? 1 : 0);
        int capacity = roleCapacity(role.id());
        if (current + 1 > capacity) {
            throw new IllegalArgumentException("role " + role.id()
                    + ": assignment " + (current + 1) + " exceeds capacity "
                    + capacity + " (a worker needs a completed building, docs/09)");
        }
        members.set(index, m.idled(tick).withRole(role.id(), tick));
        recount();
    }

    /** Takes one named member off its role and site: idle. */
    private void unassignMember(String memberId) {
        int index = memberIndex(memberId);
        requireNotDigging(members.get(index));
        members.set(index, members.get(index).idled(tick));
        recount();
    }

    /** docs/13 OQ-3: the member's species can work {@code roleId}. */
    private boolean canWork(Member m, String roleId) {
        return people.species(m.species()).canWork(roleId);
    }

    private static void requireNotDigging(Member m) {
        if (m.digging()) {
            throw new IllegalArgumentException(m.id() + " is digging its home first (docs/09 OQ-10)");
        }
    }

    /** docs/14 OQ-5: once, two different classes open to the hero's species. */
    private void chooseHeroClasses(String mainClassId, String secondClassId) {
        if (!people.enabled()) {
            throw new IllegalArgumentException("no class table loaded");
        }
        int index = -1;
        for (int i = 0; i < members.size(); i++) {
            if (members.get(i).hero()) {
                index = i;
            }
        }
        if (index < 0) {
            throw new IllegalArgumentException("no hero");
        }
        Member hero = members.get(index);
        if (hero.classId() != null) {
            throw new IllegalArgumentException("the hero's classes are already chosen: " + hero.classId()
                    + (hero.secondClassId() == null ? "" : ", " + hero.secondClassId()));
        }
        if (mainClassId.equals(secondClassId)) {
            throw new IllegalArgumentException("main and second class must differ");
        }
        for (String id : List.of(mainClassId, secondClassId)) {
            if (!people.hasClass(id) || !people.classDef(id).openTo(hero.species())) {
                throw new IllegalArgumentException("not a class open to " + hero.species() + ": " + id);
            }
        }
        members.set(index, hero.withClasses(mainClassId, secondClassId));
        recount(); // a builder class changes the hero's digging speed
    }

    /** Puts a named member on a site (docs/16): builder-like members build
     *  any site and keep their role; others help on basic sites and leave
     *  their role. */
    private void assignMemberToSite(String memberId, String buildingId) {
        int index = memberIndex(memberId);
        Member m = members.get(index);
        requireNotDigging(m);
        Building site = findSite(buildingId);
        if (!site.underConstruction()) {
            throw new IllegalArgumentException("cannot work on a completed building: " + buildingId);
        }
        String builderRole = buildingsTable.builderRole();
        boolean builds = builderRole == null || builderRole.equals(m.roleId())
                || (m.hero() && fullSpeedBuilder(m));
        if (builds) {
            Member placed = builderRole != null && builderRole.equals(m.roleId()) ? m : m.idled(tick);
            members.set(index, placed.withSite(buildingId, Member.TASK_BUILD, tick));
        } else {
            if (!buildingsTable.type(site.targetType()).isBasic()) {
                throw new IllegalArgumentException(site.targetType()
                        + " is not basic: only builders can build it (docs/09 rev. 2)");
            }
            members.set(index, m.idled(tick).withSite(buildingId, Member.TASK_HELP, tick));
        }
        recount();
    }

    /** docs/16 OQ-2: the hall recruits one member at a time for its cost;
     *  orcs and trolls cost ×3 / ×8 and need a complete home of their own
     *  (docs/23). {@code species} null = goblin. */
    private void recruit(String species) {
        String kind = species == null ? Personnel.GOBLIN : species;
        if (!people.enabled()) {
            throw new IllegalArgumentException("no personnel table loaded");
        }
        boolean hall = false;
        for (Building b : buildSites) {
            hall |= b.complete() && buildingsTable.type(b.type()).canRecruit();
        }
        if (!hall) {
            throw new IllegalArgumentException("recruiting needs a complete goblin hall (docs/16)");
        }
        if (recruitDueTick != null) {
            throw new IllegalArgumentException("a recruit is already on the way (arrives at tick "
                    + recruitDueTick + ")");
        }
        if (!Personnel.GOBLIN.equals(kind)) {
            if (!people.speciesIds().contains(kind)) {
                throw new IllegalArgumentException("cannot recruit " + kind);
            }
            boolean home = false;
            for (Building b : buildSites) {
                home |= b.complete() && kind.equals(buildingsTable.type(b.type()).homeSpecies());
            }
            if (!home) {
                throw new IllegalArgumentException("recruiting " + kind + "s needs a complete " + kind
                        + " home (docs/23)");
            }
        }
        pay(people.recruitCost(kind), "recruit");
        recruitDueTick = tick + slowed(people.recruitTicks(kind)); // docs/24
        recruitSpecies = Personnel.GOBLIN.equals(kind) ? null : kind;
    }

    private void build(String buildingType) {
        Buildings.BuildingDef def = buildingsTable.type(buildingType);
        if (def.stepNumber() != 1) {
            throw new IllegalArgumentException("building " + def.id() + " is step "
                    + def.stepNumber() + " of ladder " + def.ladderId()
                    + ": upgrade a lower step instead (docs/09 rev. 2)");
        }
        String locked = lockReason(def);
        if (locked != null) {
            throw new IllegalArgumentException("building type not buildable yet (" + locked + "): "
                    + def.id());
        }
        if (def.isUnique()) {
            for (Building b : buildSites) {
                if (buildingsTable.type(b.type()).ladderId().equals(def.ladderId())) {
                    throw new IllegalArgumentException("building " + def.id()
                            + " is unique: the town already has " + b.id() + " (docs/09)");
                }
            }
        }
        pay(def);
        addSite(buildingType);
    }

    /** Validates affordability, then deducts the full cost (docs/09: no
     *  partial payment). */
    private void pay(Buildings.BuildingDef def) {
        pay(def.cost(), "building " + def.id());
    }

    private void pay(List<Buildings.CostEntry> cost, String what) {
        for (Buildings.CostEntry entry : cost) {
            long needed = Fixed.fromUnits(entry.amount());
            if (stockpile.get(entry.resource()) < needed) {
                throw new IllegalArgumentException(what
                        + ": needs " + entry.amount() + " " + entry.resource()
                        + ", stockpile holds "
                        + Fixed.unitsFloor(stockpile.get(entry.resource())));
            }
        }
        for (Buildings.CostEntry entry : cost) {
            stockpile.put(entry.resource(),
                    stockpile.get(entry.resource()) - Fixed.fromUnits(entry.amount()));
        }
    }

    private void upgrade(String buildingId) {
        int index = indexOf(buildingId);
        Building site = buildSites.get(index);
        if (!site.complete()) {
            throw new IllegalArgumentException("cannot upgrade a site still under construction: "
                    + buildingId);
        }
        if (site.upgradeTo() != null) {
            throw new IllegalArgumentException("already upgrading to " + site.upgradeTo()
                    + ": " + buildingId);
        }
        Buildings.BuildingDef next = buildingsTable.nextStepOf(site.type());
        if (next == null) {
            throw new IllegalArgumentException(site.type() + " is the top of its ladder: "
                    + buildingId);
        }
        String locked = lockReason(next);
        if (locked != null) {
            throw new IllegalArgumentException("upgrade target not unlocked yet (" + locked + "): "
                    + next.id());
        }
        pay(next);
        buildSites.set(index, site.upgrading(next.id()));
    }

    /**
     * docs/22 gating: null when {@code def} may be built or upgraded to now,
     * else the first thing missing — the town tier, then each required
     * building (a completed building of that type or a higher step of its
     * ladder; a type listed twice needs two).
     */
    private String lockReason(Buildings.BuildingDef def) {
        if (townTier() < def.minTier()) {
            return "needs town tier " + def.minTier();
        }
        Map<String, Integer> needed = new LinkedHashMap<>();
        for (String required : def.requires()) {
            needed.merge(required, 1, Integer::sum);
        }
        for (Map.Entry<String, Integer> need : needed.entrySet()) {
            Buildings.BuildingDef want = buildingsTable.type(need.getKey());
            int have = 0;
            for (Building b : buildSites) {
                Buildings.BuildingDef d = buildingsTable.type(b.type());
                if (b.complete() && d.ladderId().equals(want.ladderId()) && d.stepNumber() >= want.stepNumber()) {
                    have++;
                }
            }
            if (have < need.getValue()) {
                return need.getValue() == 1 ? "needs a completed " + want.id()
                        : "needs " + need.getValue() + " completed " + want.id();
            }
        }
        if (!def.isStartUnlocked() && def.requires().isEmpty()) {
            return "locked";
        }
        return null;
    }
    private void cancelSite(String buildingId) {
        int index = indexOf(buildingId);
        Building site = buildSites.get(index);
        if (!site.underConstruction()) {
            throw new IllegalArgumentException(
                    "cannot cancel a completed building: " + buildingId);
        }
        for (Member m : members) {
            if (m.on(buildingId, Member.TASK_DIG)) {
                throw new IllegalArgumentException(m.id() + " is digging its home there: "
                        + buildingId + " (docs/09 OQ-10)");
            }
        }
        // Full refund (docs/09 OQ-2); may push stock above cap — production
        // still clamps at the cap, nothing clamps here
        for (Buildings.CostEntry entry : buildingsTable.type(site.targetType()).cost()) {
            stockpile.merge(entry.resource(), Fixed.fromUnits(entry.amount()), Long::sum);
        }
        if (site.complete()) {
            // upgrade cancelled: the building stays at its current step
            buildSites.set(index, site.withoutUpgrade(
                    buildingsTable.type(site.type()).progressCostFixed()));
        } else {
            buildSites.remove(index);
        }
        leaveSite(buildingId, tick);
        events.add(new SimEvent.SiteCancelled(tick, buildingId));
    }

    private void assignBuilders(String buildingId, int count) {
        Building site = findSite(buildingId);
        if (!site.underConstruction()) {
            throw new IllegalArgumentException(
                    "cannot assign builders to a completed building: " + buildingId);
        }
        String builderRole = buildingsTable.builderRole();
        List<Integer> picked = new ArrayList<>();
        if (builderRole != null) {
            for (int i = 0; i < members.size(); i++) {
                Member m = members.get(i);
                if (builderRole.equals(m.roleId()) && m.siteId() == null) {
                    picked.add(i);
                }
            }
            if (count > picked.size()) {
                throw new IllegalArgumentException("only " + picked.size() + " idle " + builderRole
                        + "s (assign the " + builderRole + " role first, docs/09 rev. 2)");
            }
            picked = picked.subList(0, count);
        } else {
            picked = takeIdle(count); // role-less tables: any idle member builds
        }
        for (int index : picked) {
            members.set(index, members.get(index).withSite(buildingId, Member.TASK_BUILD, tick));
        }
        recount();
    }

    private void unassignBuilders(String buildingId, int count) {
        findSite(buildingId);
        offSite(buildingId, Member.TASK_BUILD, count);
    }

    private void assignHelpers(String buildingId, int count) {
        Building site = findSite(buildingId);
        if (!site.underConstruction()) {
            throw new IllegalArgumentException(
                    "cannot assign helpers to a completed building: " + buildingId);
        }
        if (!buildingsTable.type(site.targetType()).isBasic()) {
            throw new IllegalArgumentException(site.targetType()
                    + " is not basic: only builders can build it (docs/09 rev. 2)");
        }
        for (int index : takeIdle(count)) {
            members.set(index, members.get(index).withSite(buildingId, Member.TASK_HELP, tick));
        }
        recount();
    }

    private void unassignHelpers(String buildingId, int count) {
        findSite(buildingId);
        offSite(buildingId, Member.TASK_HELP, count);
    }

    /** Pulls up to {@code count} members with {@code task} off a site,
     *  highest id first (clamped); they keep their role. */
    private void offSite(String buildingId, String task, int count) {
        int left = count;
        for (int i = members.size() - 1; i >= 0 && left > 0; i--) {
            if (members.get(i).on(buildingId, task)) {
                members.set(i, members.get(i).withSite(null, null, tick));
                left--;
            }
        }
        recount();
    }

    private int indexOf(String buildingId) {
        for (int i = 0; i < buildSites.size(); i++) {
            if (buildSites.get(i).id().equals(buildingId)) {
                return i;
            }
        }
        throw new IllegalArgumentException("no such building: " + buildingId);
    }

    private Building findSite(String buildingId) {
        for (Building site : buildSites) {
            if (site.id().equals(buildingId)) {
                return site;
            }
        }
        throw new IllegalArgumentException("no such building site: " + buildingId);
    }

    // ------------------------------------------------------------------

    /** Per-role level guard, computed once per engine (docs/08 rev. 2, C4). */
    private int maxLevel(Balance.RoleDef role) {
        return maxLevels.computeIfAbsent(role.id(), id -> role.maxLevel());
    }

    private final Map<String, Integer> maxLevels = new HashMap<>();

    /** Base cap + completed capacity bonuses (fixed-point), cached. */
    private long effectiveCap(String resourceId) {
        if (capCache == null) {
            Map<String, Long> caps = new LinkedHashMap<>();
            for (Balance.ResourceDef def : balance.resources()) {
                caps.put(def.id(), def.capFixed());
            }
            for (Building site : buildSites) {
                if (site.complete()) {
                    Buildings.BuildingDef type = buildingsTable.type(site.type());
                    int buff = maintainedBuff.getOrDefault(site.id(), 0);
                    for (Map.Entry<String, Long> bonus : type.capacityBonus().entrySet()) {
                        caps.merge(bonus.getKey(),
                                type.capacityBonusFixed(bonus.getKey()) * (100 + buff) / 100, Long::sum);
                    }
                }
            }
            int storehouses = boonPercent(Balance.BoonDef.STORAGE); // docs/25
            if (storehouses != 0) {
                caps.replaceAll((id, cap) -> mulDiv(cap, 100 + storehouses, 100));
            }
            capCache = caps;
        }
        Long cap = capCache.get(resourceId);
        if (cap == null) {
            throw new IllegalArgumentException("unknown resource: " + resourceId);
        }
        return cap;
    }

    private int sourceRank(SimEvent event) {
        if (event instanceof SimEvent.RoleLevelUp levelUp) {
            return roleSourceRank(levelUp.roleId());
        }
        if (event instanceof SimEvent.StockpileFull stockpileFull) {
            return roleSourceRank(stockpileFull.resourceId()); // producing role
        }
        if (event instanceof SimEvent.BuildingFinished || event instanceof SimEvent.BuildingUpgraded) {
            return Integer.MAX_VALUE / 2; // construction phase runs AFTER roles
        }
        if (event instanceof SimEvent.MemberJoined) {
            return Integer.MAX_VALUE / 2 + 1; // arrivals phase runs after construction
        }
        if (event instanceof SimEvent.CharacterPromoted) {
            return Integer.MAX_VALUE / 4; // renown phase: after roles, before construction
        }
        if (event instanceof SimEvent.MemberDeserted) {
            return Integer.MAX_VALUE / 4 + 1; // desertion rolls: after promotions
        }
        if (event instanceof SimEvent.MembersHungry) {
            return Integer.MAX_VALUE / 4 - 1; // saturation: after roles, before promotions
        }
        if (event instanceof SimEvent.MemberBorn) {
            return Integer.MAX_VALUE / 2 + 2; // births: after the other arrivals
        }
        if (event instanceof SimEvent.HordeJoined horde) {
            // wanderers and recruits join the horde in the arrivals pass,
            // births after them (docs/24)
            return SimEvent.ROUTE_BIRTH.equals(horde.route()) ? Integer.MAX_VALUE / 2 + 3
                    : Integer.MAX_VALUE / 2 + 1;
        }
        return Integer.MAX_VALUE; // SiteCancelled (command-time, last resort)
    }

    private int roleSourceRank(String roleOrResourceId) {
        // delegate to Balance's table order via eventOrder's construction-time
        // map — thread the map through a field for a plain int return
        Integer index = eventRoleIndex.get(roleOrResourceId);
        return index == null ? Integer.MAX_VALUE : index;
    }

    private final Map<String, Integer> eventRoleIndex = new HashMap<>();

    private static int kindRank(SimEvent event) {
        if (event instanceof SimEvent.RoleLevelUp) {
            return 0;
        }
        if (event instanceof SimEvent.StockpileFull) {
            return 1;
        }
        if (event instanceof SimEvent.BuildingFinished || event instanceof SimEvent.BuildingUpgraded) {
            return 2; // one construction pass: list (= serial) order, below
        }
        if (event instanceof SimEvent.MemberJoined) {
            return 3; // arrivals: member serial order, below
        }
        if (event instanceof SimEvent.CharacterPromoted) {
            return 5; // renown phase: member serial order, below
        }
        if (event instanceof SimEvent.MemberDeserted) {
            return 6; // desertion rolls: member serial order, below
        }
        if (event instanceof SimEvent.MembersHungry) {
            return 7;
        }
        if (event instanceof SimEvent.MemberBorn) {
            return 8;
        }
        if (event instanceof SimEvent.HordeJoined) {
            return 9;
        }
        return 4; // SiteCancelled
    }

    /** Same-tick order inside one phase. Construction: creation serial of the
     *  building (ids end in a
     *  zero-padded serial): the construction pass runs in list = creation
     *  order, so same-tick construction events tie-break by serial — never
     *  by the id string, whose type prefix would reorder them (H1). */
    private long subOrder(SimEvent event) {
        String id;
        if (event instanceof SimEvent.BuildingFinished finished) {
            id = finished.buildingId();
        } else if (event instanceof SimEvent.BuildingUpgraded upgraded) {
            id = upgraded.buildingId();
        } else if (event instanceof SimEvent.MemberJoined joined) {
            id = joined.memberId(); // arrivals run in serial order
        } else if (event instanceof SimEvent.CharacterPromoted promoted) {
            id = promoted.memberId(); // promotions run in serial order
        } else if (event instanceof SimEvent.MemberDeserted deserted) {
            id = deserted.memberId(); // rolls run in serial order
        } else if (event instanceof SimEvent.MemberBorn born) {
            id = born.memberId();
        } else if (event instanceof SimEvent.HordeJoined horde) {
            // arrivals pass: species queues in table order, then the recruit
            int species = queueSpecies().indexOf(horde.species());
            return SimEvent.ROUTE_HALL.equals(horde.route()) ? 1000 + species : species;
        } else if (event instanceof SimEvent.StockpileFull full) {
            // one role may fill two resources in a tick (Forager): the role
            // loop produces them in resource-table order
            return resourceIndex.getOrDefault(full.resourceId(), Integer.MAX_VALUE);
        } else {
            return 0;
        }
        return Long.parseLong(id.substring(id.lastIndexOf('-') + 1));
    }
}
