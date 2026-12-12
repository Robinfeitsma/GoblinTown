package dev.goblintown.sim;

/**
 * One building instance in game state (docs/09): an abstract slot — no map
 * position yet. Plain data (rules/02 §1); the engine applies all logic. Part
 * of GameState → saved, hashed, restored (H4).
 *
 * @param id        stable instance id ({@code type-serial} of the type it was
 *                  first built as; kept through upgrades)
 * @param type      current building type id from data/buildings.json
 * @param complete  false while the first construction is under way
 * @param progress  Q32.32 progress points (DR-0003; a builder adds one whole
 *                  point per tick, a helper a fraction): toward {@code type}'s
 *                  progressCost while a site, toward {@code upgradeTo}'s while
 *                  upgrading; equals the type's cost when idle and complete
 * @param upgradeTo the ladder step this complete building is being upgraded
 *                  to (docs/09 rev. 2), or {@code null}; the building keeps
 *                  working as {@code type} until the upgrade completes
 * @param vacantSince one entry per FREE home slot of a common home: the tick
 *                  the slot fell free, oldest first (docs/16: a free slot
 *                  draws a wanderer a fixed time later). Empty otherwise.
 */
public record Building(String id, String type, boolean complete, long progress, String upgradeTo,
                       java.util.List<Long> vacantSince) {

    public Building {
        vacantSince = vacantSince == null ? java.util.List.of() : java.util.List.copyOf(vacantSince);
    }

    public Building(String id, String type, boolean complete, long progress, String upgradeTo) {
        this(id, type, complete, progress, upgradeTo, null);
    }

    public Building(String id, String type, boolean complete, long progress) {
        this(id, type, complete, progress, null, null);
    }

    public Building withVacancies(java.util.List<Long> newVacantSince) {
        return new Building(id, type, complete, progress, upgradeTo, newVacantSince);
    }

    /** True while builders/helpers can work on it: a site or an upgrade. */
    public boolean underConstruction() {
        return !complete || upgradeTo != null;
    }

    /** The type whose progressCost the current construction aims at. */
    public String targetType() {
        return complete ? upgradeTo : type;
    }

    public Building withProgress(long newProgress) {
        return new Building(id, type, complete, newProgress, upgradeTo, vacantSince);
    }

    public Building completed() {
        return new Building(id, type, true, progress, upgradeTo, vacantSince);
    }

    /** Starts an upgrade to {@code target} with fresh progress. */
    public Building upgrading(String target) {
        return new Building(id, type, complete, 0L, target, vacantSince);
    }

    /** Finishes the upgrade: becomes the target type. */
    public Building upgraded() {
        return new Building(id, upgradeTo, true, progress, null, vacantSince);
    }

    /** Drops a pending upgrade (cancel). */
    public Building withoutUpgrade(long restoredProgress) {
        return new Building(id, type, complete, restoredProgress, null, vacantSince);
    }
}
