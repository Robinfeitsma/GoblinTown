package dev.goblintown.gfx;

import dev.goblintown.sim.GameState;
import dev.goblintown.sim.Member;
import dev.goblintown.sim.People;
import dev.goblintown.sim.RunState;
import dev.goblintown.sim.SimEngine;
import dev.goblintown.sim.command.Command;
import dev.goblintown.sim.event.SimEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The minimal run panel of docs/26 (R key), derived from a sim snapshot
 * and the player's choices (depth, squad, fodder, retreat). Pure data: no
 * game rules here; the Launch button carries the sim's own refusal.
 *
 * @param running whether a run is out
 * @param picks   squad candidates (not the hero, not digging), id order
 * @param fodderMax goblins in the horde
 * @param launch  the Launch button
 * @param header  while running: depth, clock, zone, phase
 * @param units   while running: one line per unit (squad, then foes)
 * @param log     while running: the last log rows, newest last
 */
record RunPanelModel(boolean running, List<Pick> picks, long fodderMax, TownPanelModel.Action launch,
                     String header, List<String> units, List<String> log) {

    /** A squad candidate and whether the player picked it. */
    record Pick(String id, String text, boolean picked) {
    }

    static final int LOG_ROWS = 12;

    static RunPanelModel of(SimEngine engine, People people, int depth, Set<String> picked, int fodder,
                            int retreatHeroPercent) {
        GameState s = engine.snapshot();
        RunState run = s.run();
        if (run == null) {
            List<Pick> picks = new ArrayList<>();
            List<String> squad = new ArrayList<>();
            for (Member m : s.members()) {
                if (m.hero() || m.digging()) {
                    continue;
                }
                String cls = m.classId() == null ? "no class" : m.classId();
                picks.add(new Pick(m.id(), m.name() + " · " + cls + " · " + people.rank(m.rank()).name()
                        + (m.marks().isEmpty() ? "" : " · " + String.join(", ", m.marks())), picked.contains(m.id())));
                if (picked.contains(m.id())) {
                    squad.add(m.id());
                }
            }
            Command launch = new Command.LaunchRun(depth, squad, fodder, retreatHeroPercent, null);
            String refusal = engine.refusals().apply(launch);
            return new RunPanelModel(false, picks, s.horde().getOrDefault("goblin", 0L),
                    new TownPanelModel.Action("Launch depth " + depth, launch, refusal), null, List.of(), List.of());
        }
        String zone = run.zone() < 0 ? "on the way in"
                : "zone " + run.zone() + " (" + run.zones().get(run.zone()).type() + ", "
                + run.zones().get(run.zone()).light() + ", layer "
                + (run.zones().get(run.zone()).layer() + 1) + " of "
                + (run.zones().get(run.zones().size() - 1).layer() + 1) + ")";
        String header = "Depth " + run.depth() + " · " + TownPanelModel.duration(run.clock()) + " · " + zone
                + " · " + run.phase() + " · loot " + run.loot().values().stream().mapToLong(Long::longValue).sum();
        List<String> units = new ArrayList<>();
        int shaken = people.runs().nerve().shakenBelow;
        for (RunState.Unit u : run.squad()) {
            units.add(unitLine(u, shaken));
        }
        for (RunState.Unit u : run.foes()) {
            units.add("  vs " + unitLine(u, shaken));
        }
        List<String> log = new ArrayList<>();
        List<SimEvent> rows = run.log();
        for (int i = Math.max(0, rows.size() - LOG_ROWS); i < rows.size(); i++) {
            log.add(TownPanelModel.duration(rows.get(i).tick()) + "  " + ReturnReportText.rowText(rows.get(i)));
        }
        return new RunPanelModel(true, List.of(), 0, null, header, units, log);
    }

    private static String unitLine(RunState.Unit u, int shakenBelow) {
        String state = !u.alive() ? "fallen"
                : u.health() + "/" + u.maxHealth() + "  nerve " + u.nerve()
                + (u.fled() ? "  fled" : u.nerve() < shakenBelow ? "  shaken" : "")
                + (u.fear() > 0 ? "  afraid" : "");
        return u.name() + (u.kit() == null ? "" : " [" + u.kit() + "]")
                + (u.leader() == null ? "" : " [" + u.leader() + "]") + "  " + state;
    }
}
