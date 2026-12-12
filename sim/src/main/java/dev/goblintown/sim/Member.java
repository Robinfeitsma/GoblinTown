package dev.goblintown.sim;

import java.util.List;

/**
 * One individual of the tribe (docs/16 Personnel §The member record). Plain
 * data (rules/02 §1); the engine applies all logic. Part of GameState →
 * saved, hashed, restored (H4). Members serialize in id order.
 *
 * <p>Step 1 of docs/16 (OQ-9) stores the record with no behaviour change:
 * production still runs on per-role counts derived from the members, every
 * member is a Grunt, and fields whose systems come later (name, class,
 * renown, marks, alignment drift, leaders) are stored but not used yet.
 *
 * @param id            stable serial id, {@code m-000001}
 * @param name          display name (docs/16 OQ-8), {@code null} until names
 *                      land (step 2)
 * @param species       goblin / orc / troll (docs/13)
 * @param classId       class (docs/14), {@code null} until classes land
 * @param secondClassId rare multiclass (docs/14), or {@code null}
 * @param rank          1–15 (docs/12)
 * @param renown        Q32.32 renown toward the next rank (docs/12; accrues
 *                      in step 3)
 * @param marks         drawn marks, one per promotion (docs/12)
 * @param roleId        the role it holds (docs/08), or {@code null}
 * @param siteId        the building it builds or helps on, or {@code null}
 * @param siteTask      {@link #TASK_BUILD} or {@link #TASK_HELP} while on a
 *                      site, else {@code null}
 * @param homeId        building id of its home, or {@code null} (housing
 *                      occupancy lands with step 2)
 * @param alignment     loyalty toward the faction, −100…+100 (docs/17), in
 *                      Q32.32 so drift accumulates exactly (DR-0003); the
 *                      counter shown and compared is {@link #alignmentUnits()}
 * @param leaderId      the higher-ranked character it follows (docs/17), or
 *                      {@code null}
 * @param jobSinceTick  tick its current job began (renown accrual, step 3)
 * @param hero          true for the player's hero (docs/16: a member that
 *                      works and builds like any other)
 */
public record Member(
        String id,
        String name,
        String species,
        String classId,
        String secondClassId,
        int rank,
        long renown,
        List<String> marks,
        String roleId,
        String siteId,
        String siteTask,
        String homeId,
        long alignment,
        String leaderId,
        long jobSinceTick,
        boolean hero) {

    /** Site task of a builder (full speed, docs/09 rev. 2). */
    public static final String TASK_BUILD = "build";
    /** Site task of a helper (basic buildings only, reduced speed). */
    public static final String TASK_HELP = "help";
    /** Site task of a homeless member digging its own home (docs/09
     *  OQ-10); its role's work pauses meanwhile. */
    public static final String TASK_DIG = "dig";

    public Member {
        marks = marks == null ? List.of() : List.copyOf(marks);
    }

    /** True when it holds no role and is on no site. */
    public boolean idle() {
        return roleId == null && siteId == null;
    }

    /** True while it digs its own home. */
    public boolean digging() {
        return TASK_DIG.equals(siteTask);
    }

    /** True when it holds a role and is not digging: it works the role. */
    public boolean working() {
        return roleId != null && !digging();
    }

    public Member withHome(String newHomeId) {
        return new Member(id, name, species, classId, secondClassId, rank, renown, marks,
                roleId, siteId, siteTask, newHomeId, alignment, leaderId, jobSinceTick, hero);
    }

    public Member withClasses(String main, String second) {
        return new Member(id, name, species, main, second, rank, renown, marks,
                roleId, siteId, siteTask, homeId, alignment, leaderId, jobSinceTick, hero);
    }

    public Member withRenown(long newRenown) {
        return new Member(id, name, species, classId, secondClassId, rank, newRenown, marks,
                roleId, siteId, siteTask, homeId, alignment, leaderId, jobSinceTick, hero);
    }

    public Member withRank(int newRank) {
        return new Member(id, name, species, classId, secondClassId, newRank, renown, marks,
                roleId, siteId, siteTask, homeId, alignment, leaderId, jobSinceTick, hero);
    }

    public Member withName(String newName) {
        return new Member(id, newName, species, classId, secondClassId, rank, renown, marks,
                roleId, siteId, siteTask, homeId, alignment, leaderId, jobSinceTick, hero);
    }

    /** The integer counter (docs/17 OQ-3 scale): the floor of the drift. */
    public int alignmentUnits() {
        return (int) Fixed.unitsFloor(alignment);
    }

    public Member withAlignment(long newAlignment) {
        return new Member(id, name, species, classId, secondClassId, rank, renown, marks,
                roleId, siteId, siteTask, homeId, newAlignment, leaderId, jobSinceTick, hero);
    }

    public Member withLeader(String newLeaderId) {
        return new Member(id, name, species, classId, secondClassId, rank, renown, marks,
                roleId, siteId, siteTask, homeId, alignment, newLeaderId, jobSinceTick, hero);
    }

    /** True when it is on {@code buildingId} with {@code task}. */
    public boolean on(String buildingId, String task) {
        return buildingId.equals(siteId) && task.equals(siteTask);
    }

    public Member withRole(String newRoleId, long atTick) {
        return new Member(id, name, species, classId, secondClassId, rank, renown, marks,
                newRoleId, siteId, siteTask, homeId, alignment, leaderId, atTick, hero);
    }

    public Member withSite(String newSiteId, String newTask, long atTick) {
        return new Member(id, name, species, classId, secondClassId, rank, renown, marks,
                roleId, newSiteId, newTask, homeId, alignment, leaderId, atTick, hero);
    }

    /** Leaves role and site: idle from {@code atTick}. */
    public Member idled(long atTick) {
        return new Member(id, name, species, classId, secondClassId, rank, renown, marks,
                null, null, null, homeId, alignment, leaderId, atTick, hero);
    }
}
