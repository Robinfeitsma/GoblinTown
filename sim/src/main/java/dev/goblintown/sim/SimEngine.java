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

    /** Convenience for role-only tables (synthetic tests): no buildings. */
    public SimEngine(Balance balance, GameState state) {
        this(balance, Buildings.none(), state);
    }

    public SimEngine(Balance balance, Buildings buildings, GameState state) {
        this.balance = balance;
        this.buildingsTable = buildings;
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
        this.eventOrder = Comparator
                .comparingLong(SimEvent::tick)
                .thenComparingInt(this::sourceRank)
                .thenComparingInt(SimEngine::kindRank)
                .thenComparingLong(SimEngine::buildingSerial);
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
        recount();
    }

    /** The state with the engine's role-completed assignment map (roles
     *  added to the table after a save start at 0). */
    private GameState snapshotCounts(GameState state) {
        return new GameState(state.tick(), state.stockpile(), assignments, state.roleXp(),
                state.roleLevel(), state.rngState(), state.events(), state.buildings(),
                builders, helpers, state.nextBuildingSerial());
    }

    /** Current state as an immutable snapshot (saved, hashed, rendered). */
    public GameState snapshot() {
        return new GameState(tick, new LinkedHashMap<>(stockpile), new LinkedHashMap<>(assignments),
                new LinkedHashMap<>(roleXp), new LinkedHashMap<>(roleLevel), rngState,
                new ArrayList<>(events), new ArrayList<>(buildSites),
                new LinkedHashMap<>(builders), new LinkedHashMap<>(helpers), nextBuildingSerial,
                new ArrayList<>(members), nextMemberSerial);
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
        } else {
            throw new IllegalArgumentException("unknown command: " + command);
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
        int total = 0;
        for (Building site : buildSites) {
            if (site.complete()) {
                total += buildingsTable.type(site.type()).defenceValue();
            }
        }
        return total;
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

        // XP: linear growth → solve level boundaries exactly, once for the
        // whole window — XP accrues regardless of caps or site state (docs/08
        // OQ-2: XP continues while stockpiles are full; docs/09: builders
        // accrue no XP, and builders were not producing anyway).
        for (Balance.RoleDef role : balance.roles()) {
            int workers = assignments.get(role.id());
            if (workers > 0) {
                solveLevelUps(role, workers, startTick, n);
            }
        }

        // Production + construction: production runs at the caps of its
        // segment; capacity bonuses only apply from the tick AFTER the
        // completion (tick order roles → construction), so the closed form
        // re-segments at the earliest completion offset and is exact.
        long start = tick;
        long remaining = n;
        while (remaining > 0) {
            long completionOffset = earliestCompletionOffset(); // ≥ 1
            long length = Math.min(remaining, completionOffset);
            produceSegment(start, length);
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
            completeReachingSites(start + length);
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
        for (Balance.RoleDef role : balance.roles()) {
            int workers = assignments.get(role.id());
            if (workers <= 0) {
                continue;
            }
            accrueXp(role, workers);
            if (role.produces() != null) {
                produce(role, workers);
            }
        }
        construct();
    }

    /** docs/08 rev. 2 (C3): a role with ≥ 1 worker gains xpPerSecond — the
     *  role level is its average goblin's level, independent of headcount. */
    private void accrueXp(Balance.RoleDef role, int workers) {
        long gain = workers > 0 ? role.xpPerTickFixed() : 0;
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

    private void produce(Balance.RoleDef role, int workers) {
        Balance.ResourceDef resource = balance.resource(role.produces());
        long cap = effectiveCap(resource.id());
        long amount = stockpile.get(resource.id());
        if (amount >= cap) {
            return;
        }
        long next = amount + (long) workers * role.amountPerTickFixed();
        if (next >= cap) {
            events.add(new SimEvent.StockpileFull(tick, resource.id()));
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
        long rate = 0;
        Integer b = builders.get(site.id());
        if (b != null && b > 0) {
            rate += b * Fixed.ONE;
        }
        Integer h = helpers.get(site.id());
        if (h != null && h > 0) {
            rate += h * buildingsTable.helperProgressPerTickFixed();
        }
        return rate;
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
        leaveSite(site.id(), atTick);
        capCache = null; // capacity bonuses / slots may have changed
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
        long gainPerTick = workers > 0 ? role.xpPerTickFixed() : 0; // C3, mirrors accrueXp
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
            if (role.produces() == null) {
                continue;
            }
            int workers = assignments.get(role.id());
            if (workers <= 0) {
                continue;
            }
            Balance.ResourceDef resource = balance.resource(role.produces());
            long cap = effectiveCap(resource.id());
            long amount = stockpile.get(resource.id());
            long gainPerTick = (long) workers * role.amountPerTickFixed();
            if (amount < cap && gainPerTick > 0) {
                long fillOffset = Fixed.ceilDiv(cap - amount, gainPerTick);
                if (fillOffset <= length) {
                    events.add(new SimEvent.StockpileFull(segmentStart + fillOffset, resource.id()));
                    stockpile.put(resource.id(), cap);
                } else {
                    stockpile.put(resource.id(), amount + gainPerTick * length);
                }
            }
        }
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
        for (int index : takeIdle(count)) {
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
                left = idleHighestFirst(left, m -> role.id().equals(m.roleId()) && siteId.equals(m.siteId()));
            }
        } else {
            idleHighestFirst(left, m -> role.id().equals(m.roleId()));
        }
        recount();
    }

    /** Idles up to {@code count} members matching {@code which}, highest id
     *  first; returns how many are still to go. */
    private int idleHighestFirst(int count, java.util.function.Predicate<Member> which) {
        int left = count;
        for (int i = members.size() - 1; i >= 0 && left > 0; i--) {
            if (which.test(members.get(i))) {
                members.set(i, members.get(i).idled(tick));
                left--;
            }
        }
        return left;
    }

    /**
     * Indices of {@code count} idle non-hero members, lowest id first
     * (docs/16 §Assignment: deterministic). Step 1 has no joining yet: when
     * too few are idle, stand-in goblins are drawn (Personnel) — today's
     * unbounded pool, now as records. The hero is only ever assigned by
     * name.
     */
    private List<Integer> takeIdle(int count) {
        List<Integer> picked = new ArrayList<>();
        for (int i = 0; i < members.size() && picked.size() < count; i++) {
            Member m = members.get(i);
            if (m.idle() && !m.hero()) {
                picked.add(i);
            }
        }
        while (picked.size() < count) {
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
        assignments.clear();
        for (Balance.RoleDef role : balance.roles()) {
            assignments.put(role.id(), 0);
        }
        Map<String, Integer> onSiteBuild = new HashMap<>();
        Map<String, Integer> onSiteHelp = new HashMap<>();
        for (Member m : members) {
            if (m.roleId() != null) {
                assignments.merge(m.roleId(), 1, Integer::sum);
            }
            if (m.siteId() != null) {
                (Member.TASK_HELP.equals(m.siteTask()) ? onSiteHelp : onSiteBuild)
                        .merge(m.siteId(), 1, Integer::sum);
            }
        }
        builders.clear();
        helpers.clear();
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
        throw new IllegalArgumentException("no such member: " + memberId);
    }

    /** Puts one named member on {@code role} (docs/16 §Assignment); it
     *  leaves its previous role and site. The hero may be assigned too. */
    private void assignMember(String memberId, Balance.RoleDef role) {
        int index = memberIndex(memberId);
        Member m = members.get(index);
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
        members.set(index, members.get(index).idled(tick));
        recount();
    }

    private void build(String buildingType) {
        Buildings.BuildingDef def = buildingsTable.type(buildingType);
        if (def.stepNumber() != 1) {
            throw new IllegalArgumentException("building " + def.id() + " is step "
                    + def.stepNumber() + " of ladder " + def.ladderId()
                    + ": upgrade a lower step instead (docs/09 rev. 2)");
        }
        if (!isUnlockable(def)) {
            throw new IllegalArgumentException("building type not buildable yet"
                    + (def.requires() == null ? ": " + def.id()
                       : " (needs a completed " + def.requires() + "): " + def.id()));
        }
        pay(def);
        String id = buildingType + "-" + String.format("%06d", nextBuildingSerial);
        nextBuildingSerial++;
        buildSites.add(new Building(id, buildingType, false, 0));
    }

    /** Validates affordability, then deducts the full cost (docs/09: no
     *  partial payment). */
    private void pay(Buildings.BuildingDef def) {
        for (Buildings.CostEntry entry : def.cost()) {
            long needed = Fixed.fromUnits(entry.amount());
            if (stockpile.get(entry.resource()) < needed) {
                throw new IllegalArgumentException("building " + def.id()
                        + ": needs " + entry.amount() + " " + entry.resource()
                        + ", stockpile holds "
                        + Fixed.unitsFloor(stockpile.get(entry.resource())));
            }
        }
        for (Buildings.CostEntry entry : def.cost()) {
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
        if (!isUnlockable(next)) {
            throw new IllegalArgumentException("upgrade target not unlocked yet"
                    + (next.requires() == null ? "" : " (needs a completed " + next.requires() + ")")
                    + ": " + next.id());
        }
        pay(next);
        buildSites.set(index, site.upgrading(next.id()));
    }

    private boolean isUnlockable(Buildings.BuildingDef def) {
        if (def.isStartUnlocked()) {
            return true;
        }
        return def.requires() != null && hasCompletedInstance(def.requires());
    }

    private boolean hasCompletedInstance(String buildingType) {
        for (Building site : buildSites) {
            if (site.complete() && site.type().equals(buildingType)) {
                return true;
            }
        }
        return false;
    }

    private void cancelSite(String buildingId) {
        int index = indexOf(buildingId);
        Building site = buildSites.get(index);
        if (!site.underConstruction()) {
            throw new IllegalArgumentException(
                    "cannot cancel a completed building: " + buildingId);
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
                    for (Map.Entry<String, Long> bonus : type.capacityBonus().entrySet()) {
                        caps.merge(bonus.getKey(),
                                type.capacityBonusFixed(bonus.getKey()), Long::sum);
                    }
                }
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
        return 3; // SiteCancelled
    }

    /** Creation serial of the building an event refers to (ids end in a
     *  zero-padded serial): the construction pass runs in list = creation
     *  order, so same-tick construction events tie-break by serial — never
     *  by the id string, whose type prefix would reorder them (H1). */
    private static long buildingSerial(SimEvent event) {
        String id;
        if (event instanceof SimEvent.BuildingFinished finished) {
            id = finished.buildingId();
        } else if (event instanceof SimEvent.BuildingUpgraded upgraded) {
            id = upgraded.buildingId();
        } else {
            return 0;
        }
        return Long.parseLong(id.substring(id.lastIndexOf('-') + 1));
    }
}
