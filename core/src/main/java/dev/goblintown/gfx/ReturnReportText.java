package dev.goblintown.gfx;

import dev.goblintown.sim.Balance;
import dev.goblintown.sim.ReturnReport;
import dev.goblintown.sim.event.SimEvent;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Desktop text of a {@link ReturnReport} (docs/11 §Headline, §Timeline).
 * Times are local wall-clock {@code HH:MM}: the save timestamp plus the
 * event's tick offset from the start of the span. Pure (no GL) so the
 * texts are testable without a window.
 *
 * <p>Same row texts and "away" rule as the headless form (approved
 * 2026-12-12); headless prints relative times instead and cannot share this
 * class (it does not depend on {@code :core}).
 */
final class ReturnReportText {

    static final String EMPTY_TIMELINE = "Nothing happened while you were away.";

    private final ReturnReport report;
    private final long savedAtEpochMillis;
    private final long startTick;
    private final boolean capped;
    private final DateTimeFormatter clock;

    /**
     * @param savedAtEpochMillis the save's timestamp (start of the absence)
     * @param startTick          tick of the loaded state ({@code before.tick})
     * @param capped             the absence exceeded the cap (docs/11 §Edge cases)
     * @param zone               local time zone for {@code HH:MM}
     */
    ReturnReportText(ReturnReport report, long savedAtEpochMillis, long startTick,
                     boolean capped, ZoneId zone) {
        this.report = report;
        this.savedAtEpochMillis = savedAtEpochMillis;
        this.startTick = startTick;
        this.capped = capped;
        this.clock = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT).withZone(zone);
    }

    /** docs/11 §Headline: parts joined with " · ", empty parts omitted. */
    String headline() {
        List<String> parts = new ArrayList<>();
        // capped: the span IS the cap, so its length comes from the data table
        parts.add("Away " + (capped
                ? report.elapsedTicks() / (Balance.TICKS_PER_SECOND * 86_400L) + "d+ (capped)"
                : away(report.elapsedTicks())));

        List<String> deltas = new ArrayList<>();
        for (Map.Entry<String, Long> delta : report.stockpileDelta().entrySet()) {
            if (delta.getValue() != 0) {
                deltas.add(String.format(Locale.ROOT, "%+,d %s", delta.getValue(), delta.getKey()));
            }
        }
        if (!deltas.isEmpty()) {
            parts.add(String.join(", ", deltas));
        }
        if (report.buildingsFinished() > 0) {
            parts.add(count(report.buildingsFinished(), "building finished", "buildings finished"));
        }
        if (report.buildingsUpgraded() > 0) {
            parts.add(count(report.buildingsUpgraded(), "upgrade", "upgrades"));
        }
        if (report.membersJoined() > 0) {
            parts.add(count(report.membersJoined(), "goblin joined", "goblins joined"));
        }
        if (report.promotions() > 0) {
            parts.add(count(report.promotions(), "promotion", "promotions"));
        }
        if (report.desertions() > 0) {
            parts.add(report.desertions() + " deserted");
        }
        if (report.births() > 0) {
            parts.add(report.births() + " born");
        }
        if (report.hordeJoined() > 0) {
            parts.add(report.hordeJoined() + " joined the horde"); // docs/24
        }
        if (report.hoardGained() > 0) {
            parts.add("hoard +" + report.hoardGained());
        }
        if (report.wentHungry() > 0) {
            parts.add(report.wentHungry() + " went hungry");
        }
        if (report.levelUps() > 0) {
            parts.add(count(report.levelUps(), "level-up", "level-ups"));
        }
        if (report.tierReached()) {
            parts.add("Town tier " + report.tierAfter() + " reached");
        }
        for (Map.Entry<String, ReturnReport.FullSince> full : report.storageFull().entrySet()) {
            if (full.getValue() instanceof ReturnReport.FullSince.AtTick at) {
                parts.add(full.getKey() + " full since " + time(at.tick()));
            } else {
                parts.add(full.getKey() + " full all along");
            }
        }
        return String.join(" · ", parts);
    }

    /** One timeline row: time column + event text. */
    String row(SimEvent event) {
        return time(event.tick()) + "  " + rowText(event);
    }

    /** Local {@code HH:MM} of a tick in the span (docs/11 §Headline). */
    String time(long tick) {
        long millis = savedAtEpochMillis
                + Math.multiplyExact(tick - startTick, 1000L) / Balance.TICKS_PER_SECOND;
        return clock.format(Instant.ofEpochMilli(millis));
    }

    /** docs/11 §Timeline row texts; an unknown event type fails loudly. */
    static String rowText(SimEvent event) {
        if (event instanceof SimEvent.BuildingFinished finished) {
            return finished.buildingType() + " finished (" + finished.buildingId() + ")";
        }
        if (event instanceof SimEvent.RoleLevelUp levelUp) {
            return levelUp.roleId() + " reached level " + levelUp.newLevel();
        }
        if (event instanceof SimEvent.StockpileFull full) {
            return full.resourceId() + " storage full";
        }
        if (event instanceof SimEvent.RunLaunched launched) { // docs/26
            return "a run left for a depth-" + launched.depth() + " dungeon: the hero, " + launched.squad()
                    + " in the squad" + (launched.fodder() > 0 ? ", " + launched.fodder() + " fodder" : "");
        }
        if (event instanceof SimEvent.RunEnded ended) {
            String how = "success".equals(ended.outcome()) ? "the run succeeded: " + ended.lootUnits() + " units of loot"
                    : "partial".equals(ended.outcome()) ? "the run retreated: the loot is lost"
                    : "the run was wiped out";
            return how + (ended.died() > 0 ? ", " + ended.died() + " fell" : "")
                    + (ended.fodderLost() > 0 ? ", " + ended.fodderLost() + " fodder lost" : "");
        }
        if (event instanceof SimEvent.MemberDied died) {
            return died.name() + ("wipe".equals(died.cause()) ? " was killed when the town fell" : " fell in the run");
        }
        if (event instanceof SimEvent.TownWiped wiped) {
            return "the town fell: " + wiped.killed() + " killed, " + wiped.scattered() + " scattered, "
                    + wiped.cacheUnits() + " units from the hoard, " + wiped.vanguard() + " in the vanguard";
        }
        if (event instanceof SimEvent.RunZoneEntered z) {
            return "entered zone " + z.zone() + " (" + z.zoneType() + (z.foes() > 0 ? ", " + z.foes() + " foes" : "") + ")";
        }
        if (event instanceof SimEvent.RunFightWon won) {
            return "won the fight in zone " + won.zone() + (won.fled() > 0 ? " (" + won.fled() + " fled)" : "");
        }
        if (event instanceof SimEvent.RunUnitFell fell) {
            return fell.name() + " fell";
        }
        if (event instanceof SimEvent.RunLootFound found) {
            return "found " + found.units() + " units of loot";
        }
        if (event instanceof SimEvent.RunUnitBroke broke) { // docs/27
            return broke.name() + " breaks and flees";
        }
        if (event instanceof SimEvent.RunNerveMove fear) {
            return fear.name() + ": " + fear.move().replace('-', ' ') + " (−" + fear.nerve() + " nerve)";
        }
        if (event instanceof SimEvent.RunBeaconRest rest) {
            return "rested at a beacon (+" + rest.healed() + " health)";
        }
        if (event instanceof SimEvent.TownMigrated moved) { // docs/25 step B
            return "the tribe gave up its town and re-founded: " + moved.scattered() + " scattered, "
                    + moved.cacheUnits() + " units from the hoard, " + moved.vanguard() + " in the vanguard";
        }
        if (event instanceof SimEvent.BoonBought boon) { // docs/25
            return "the " + boon.boonId() + " boon reached level " + boon.level()
                    + " (" + String.format("%,d", boon.costPoints()) + " hoard)";
        }
        if (event instanceof SimEvent.HordeJoined horde) { // docs/24
            String who = SimEvent.ROUTE_BIRTH.equals(horde.route()) ? "a newborn " + horde.species()
                    : SimEvent.ROUTE_HALL.equals(horde.route()) ? "a recruited " + horde.species()
                    : "a wandering " + horde.species();
            return who + " joined the horde (the town is full)";
        }
        if (event instanceof SimEvent.MemberBorn born) {
            return born.name() + " was born"; // docs/20
        }
        if (event instanceof SimEvent.MembersHungry hungry) {
            return hungry.count() == 1 ? "a goblin went hungry"
                    : hungry.count() + " goblins went hungry"; // docs/20
        }
        if (event instanceof SimEvent.MemberDeserted deserted) {
            return deserted.name() + " deserted" + (deserted.followers() == 0 ? ""
                    : " with " + deserted.followers() + " of its warband"); // docs/23 §5
        }
        if (event instanceof SimEvent.CharacterPromoted promoted) {
            return promoted.name() + " rose to " + promoted.rankName()
                    + (promoted.mark() == null ? "" : " (mark: " + promoted.mark() + ")"); // docs/12, docs/26 §6
        }
        if (event instanceof SimEvent.MemberJoined joined) {
            return joined.name() + (joined.species() == null ? "" : " the " + joined.species()) // docs/23
                    + " joined ("
                    + (SimEvent.ROUTE_HALL.equals(joined.route()) ? "recruited at the hall"
                    : SimEvent.ROUTE_VANGUARD.equals(joined.route()) ? "came along from the horde"
                    : SimEvent.ROUTE_RETURN.equals(joined.route()) ? "returned from the scattered"
                    : "drawn by a free home")
                    + ")";
        }
        if (event instanceof SimEvent.BuildingUpgraded upgraded) {
            return upgraded.fromType() + " upgraded to " + upgraded.toType()
                    + " (" + upgraded.buildingId() + ")";
        }
        if (event instanceof SimEvent.SiteCancelled cancelled) {
            return "construction cancelled (" + cancelled.buildingId() + ")";
        }
        throw new IllegalStateException("no row text for event type "
                + event.getClass().getSimpleName() + " (docs/11 §Timeline)");
    }

    /** "8h 12m" / "5m" — minutes floor. */
    static String away(long ticks) {
        long minutes = ticks / Balance.TICKS_PER_SECOND / 60;
        long hours = minutes / 60;
        return hours > 0
                ? String.format(Locale.ROOT, "%dh %02dm", hours, minutes % 60)
                : minutes + "m";
    }

    private static String count(int n, String one, String many) {
        return n + " " + (n == 1 ? one : many);
    }
}
