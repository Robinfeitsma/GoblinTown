package dev.goblintown.sim;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Save path for the sim state (H4): versioned, human-readable JSON, canonical
 * serialization — stable field order, map entries sorted by key.
 *
 * <p>Canonical form double-serves as the determinism hash input (rules/03:
 * "hash = canonical serialization of full sim state"), so the determinism
 * tests and the save round-trip test exercise the same bytes (categories 1+3
 * intersect by design).
 *
 * <p>Rules/03 determinism-hash recipe: SHA-256 over the canonical JSON
 * (UTF-8, no whitespace) of the {@link SaveEnvelope} — version included, so
 * a save-version bump changes hashes and forces conscious migration work.
 */
public final class SaveCodec {

    /**
     * Bump on any state-shape change; migrations live in sim (rules/02:
     * the data model owns its save version). v1: Phase-1 tick economy.
     * v2 (2026-11-22): adds the town layer — {@code buildings},
     * {@code builderAssignments}, {@code nextBuildingSerial} (docs/09);
     * v1 states migrate by adding an empty town (there were none).
     * v3 (2026-12-12): envelope gains the optional platform field
     * {@code savedAtEpochMillis} (docs/11 OQ-2); the state shape is unchanged,
     * so v2 states load as-is with the timestamp absent.
     * v4 (2026-12-12): docs/08 rev. 2 changes what an XP pool means for
     * levels (cumulative curve, per-role gain); the shape is unchanged, but
     * role levels of pre-v4 saves are recomputed from their pools by
     * {@link #load(byte[], Balance)} — that step needs the balance table,
     * so it cannot live in the pure JSON migration.
     * v5 (2026-12-12): docs/09 rev. 2 — a building's {@code progress} becomes
     * Q32.32 (helpers add fractions), buildings gain an optional
     * {@code upgradeTo}, the state gains {@code helperAssignments}; pre-v5
     * progress is scaled to fixed-point and helpers start empty. Builders
     * already on pre-v5 sites keep building (the builder-role pool is only
     * checked when builders are assigned).
     * v6 (2026-12-12): docs/16 personnel — the state gains {@code members}
     * (every individual, the source of who works where) and
     * {@code nextMemberSerial}. Pre-v6 states load with {@code members}
     * absent; the engine materializes them from the counts (docs/16 OQ-6:
     * counts become members, the hero is added) — that step needs the role
     * table and the builder role, so it cannot live in the pure JSON
     * migration.
     * v7 (2026-12-12): docs/16 step 2 — buildings gain {@code vacantSince}
     * (free home slots), the state gains {@code recruitDueTick}. Both are
     * optional: pre-v7 states load with no vacancies and no pending recruit;
     * the engine settles homeless members and opens vacancies at load.
     * v8 (2026-12-12): docs/17 allegiance — a member's {@code alignment}
     * becomes Q32.32 (drift accumulates exactly, DR-0003; pre-v8 whole
     * counters are scaled), the state gains {@code deserters}.
     * v9 (2026-12-12): docs/20 — members gain saturation and hunting.
     * v10 (2026-12-13): docs/23 — the state gains the optional
     * {@code recruitSpecies} (pending hall recruit; absent = goblin) and
     * {@code MemberJoined} events an optional {@code species}. Both absent
     * in older saves, which load unchanged.
     * v11 (2026-12-13): docs/24 — the state gains the optional
     * {@code wandererDue}, {@code horde}, {@code hoard} and
     * {@code birthWaitTicks}; older saves load with none (queues and the
     * birth wait start at load, horde and hoard empty).
     * v12 (2026-12-13): docs/25 — the optional {@code boons} (boon id →
     * level); older saves load with none.
     * v13 (2026-12-13): docs/25 step B — the optional {@code scattered}
     * member list; older saves load with nobody scattered.
     * v14 (2026-12-13): docs/26 — the optional {@code run} (a run out of
     * town, with its own clock); older saves load with none.
     * v15 (2026-12-13): docs/27 — run units gain nerve, fled, fear,
     * actions, leader and move; zones gain their light. A v14 run loads
     * with full nerve, dark zones and dim beacons.
     */
    public static final int SAVE_VERSION = 15;

    private static final ObjectMapper MAPPER = JsonMapper.builder()
            // canonical output: sorted map entries, stable record field order,
            // no nulls — byte-stable input for the determinism hash
            .enable(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .serializationInclusion(JsonInclude.Include.NON_NULL)
            .build();

    /**
     * Versioned save envelope: the on-disk / on-the-wire save shape.
     *
     * @param savedAtEpochMillis wall-clock save time written by the HOST
     *        (docs/11 §Save timestamp), or {@code null} when unknown (v1/v2
     *        saves, headless saves). The sim never reads it — the no-clock
     *        rule (rules/02 §10) holds: it is opaque data carried beside
     *        {@code state}, and it never enters {@link #stateHash}.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SaveEnvelope(
            @JsonProperty("version") int version,
            @JsonProperty("state") GameState state,
            @JsonProperty("savedAtEpochMillis") Long savedAtEpochMillis) {

        public SaveEnvelope(int version, GameState state) {
            this(version, state, null);
        }
    }

    private SaveCodec() {
    }

    /** Canonical JSON of a versioned envelope without a timestamp (no
     *  whitespace, sorted keys) — also the {@link #stateHash} input. */
    public static String toCanonicalJson(GameState state) {
        return write(new SaveEnvelope(SAVE_VERSION, state));
    }

    /** Canonical JSON of a versioned envelope carrying the host's save time
     *  (docs/11 §Save timestamp). */
    public static String toCanonicalJson(GameState state, long savedAtEpochMillis) {
        return write(new SaveEnvelope(SAVE_VERSION, state, savedAtEpochMillis));
    }

    private static String write(SaveEnvelope envelope) {
        try {
            return MAPPER.writeValueAsString(envelope);
        } catch (Exception e) {
            throw new IllegalStateException("save serialization failed", e);
        }
    }

    /** Parses a save produced by {@link #toCanonicalJson} (or any writer of
     *  the same schema); rejects unknown fields so corrupted saves fail loudly
     *  at load, not silently deep in gameplay. Rejects saves NEWER than this
     *  build's SAVE_VERSION; older versions get migrated (see
     *  {@code migration}), never silently accepted. The returned envelope
     *  keeps its ON-DISK version; re-saving migrates it. */
    public static SaveEnvelope fromCanonicalJson(String json) {
        try {
            com.fasterxml.jackson.databind.JsonNode root = MAPPER.readTree(json);
            int version = root.path("version").asInt(-1);
            if (version < 0) {
                throw new IllegalArgumentException("save has no usable version");
            }
            if (version > SAVE_VERSION) {
                throw new IllegalArgumentException("save version " + version
                        + " is newer than this build supports (" + SAVE_VERSION + ")");
            }
            com.fasterxml.jackson.databind.JsonNode stateNode = root.get("state");
            if (stateNode == null) {
                throw new IllegalArgumentException("save has no state");
            }
            GameState state = migrate(stateNode, version);
            // the timestamp exists from v3 on; anything older has none
            com.fasterxml.jackson.databind.JsonNode savedAt = root.get("savedAtEpochMillis");
            Long savedAtEpochMillis = null;
            if (version >= 3 && savedAt != null && !savedAt.isNull()) {
                if (!savedAt.isIntegralNumber() || !savedAt.canConvertToLong()) {
                    throw new IllegalArgumentException("savedAtEpochMillis is not an int64");
                }
                savedAtEpochMillis = savedAt.asLong();
            }
            return new SaveEnvelope(version, state, savedAtEpochMillis);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("save parse failed", e);
        }
    }

    /**
     * The one place save migrations live (rules/02); steps chain v1 → v2 →
     * current. v1 → v2: the town layer fields didn't exist yet; a v1 state IS
     * a state with no buildings (docs/09), so it gains an empty town and
     * serial 1. v2 → v3: the state shape is unchanged (v3 only adds the
     * envelope timestamp), so the state passes through as-is.
     */
    private static GameState migrate(com.fasterxml.jackson.databind.JsonNode stateNode,
                                     int version) {
        if (version < 1) {
            throw new IllegalArgumentException("no migration for save version " + version);
        }
        com.fasterxml.jackson.databind.node.ObjectNode upgraded =
                stateNode.deepCopy();
        if (version == 1) {
            upgraded.set("buildings", MAPPER.createArrayNode());
            upgraded.set("builderAssignments", MAPPER.createObjectNode());
            upgraded.put("nextBuildingSerial", 1L);
        }
        if (version < 5) {
            // whole progress points → Q32.32 (DR-0003); no helpers existed
            for (com.fasterxml.jackson.databind.JsonNode b : upgraded.withArray("buildings")) {
                com.fasterxml.jackson.databind.node.ObjectNode building =
                        (com.fasterxml.jackson.databind.node.ObjectNode) b;
                building.put("progress", Fixed.fromUnits(building.path("progress").asLong()));
            }
            upgraded.set("helperAssignments", MAPPER.createObjectNode());
        }
        if (version >= 6 && version < 8 && upgraded.has("members")) { // members exist from v6
            // whole alignment counters → Q32.32 (DR-0003)
            for (com.fasterxml.jackson.databind.JsonNode m : upgraded.withArray("members")) {
                com.fasterxml.jackson.databind.node.ObjectNode member =
                        (com.fasterxml.jackson.databind.node.ObjectNode) m;
                member.put("alignment", Fixed.fromUnits(member.path("alignment").asLong()));
            }
        }
        if (version >= 6 && version < 9 && upgraded.has("members")) {
            // docs/20: everyone starts full; nobody hunts yet
            for (com.fasterxml.jackson.databind.JsonNode m : upgraded.withArray("members")) {
                com.fasterxml.jackson.databind.node.ObjectNode member =
                        (com.fasterxml.jackson.databind.node.ObjectNode) m;
                member.put("saturation", Member.FULL);
                member.put("lineSaturation", Member.FULL);
            }
            for (com.fasterxml.jackson.databind.JsonNode m : upgraded.withArray("deserters")) {
                com.fasterxml.jackson.databind.node.ObjectNode member =
                        (com.fasterxml.jackson.databind.node.ObjectNode) m;
                member.put("saturation", Member.FULL);
                member.put("lineSaturation", Member.FULL);
            }
        }
        if (version < 15 && upgraded.hasNonNull("run")) { // docs/27: full nerve, light by zone type
            com.fasterxml.jackson.databind.node.ObjectNode run =
                    (com.fasterxml.jackson.databind.node.ObjectNode) upgraded.get("run");
            for (String side : java.util.List.of("squad", "foes")) {
                for (com.fasterxml.jackson.databind.JsonNode u : run.withArray(side)) {
                    ((com.fasterxml.jackson.databind.node.ObjectNode) u).put("nerve", 100);
                }
            }
            for (com.fasterxml.jackson.databind.JsonNode z : run.withArray("zones")) {
                ((com.fasterxml.jackson.databind.node.ObjectNode) z).put("light",
                        RunState.ZONE_BEACON.equals(z.path("type").asText()) ? Runs.LIGHT_DIM : Runs.LIGHT_DARK);
            }
        }
        try {
            return MAPPER.treeToValue(upgraded, GameState.class);
        } catch (Exception e) {
            throw new IllegalArgumentException("save v" + version + " state load failed", e);
        }
    }

    /** SHA-256 (hex, lowercase) of the canonical save JSON — the sim-state
     *  hash used by every determinism test (rules/03 §Determinism test
     *  conventions). */
    public static String stateHash(GameState state) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(
                    toCanonicalJson(state).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(bytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("JVM without SHA-256", e);
        }
    }

    // ------------------------------------------------------------------
    // gzip layer (H4: saves are written gzipped). Pure byte transforms —
    // actual file I/O belongs to the launcher (headless/desktop), never
    // here within the sim's deterministic core (rules/02 §Java).
    // ------------------------------------------------------------------

    /** Canonical JSON → gzip bytes (the exact on-disk save format), no
     *  timestamp (headless/tool saves: "no absence known", docs/11). */
    public static byte[] toGzipBytes(GameState state) {
        return gzip(toCanonicalJson(state));
    }

    /** As {@link #toGzipBytes(GameState)}, carrying the host's save time —
     *  the desktop save path (docs/11 §Save timestamp). */
    public static byte[] toGzipBytes(GameState state, long savedAtEpochMillis) {
        return gzip(toCanonicalJson(state, savedAtEpochMillis));
    }

    private static byte[] gzip(String json) {
        try {
            var bytes = json.getBytes(StandardCharsets.UTF_8);
            var out = new java.io.ByteArrayOutputStream();
            try (var gzip = new java.util.zip.GZIPOutputStream(out)) {
                gzip.write(bytes);
            }
            return out.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("save gzip failed", e);
        }
    }

    /**
     * The game's load path: gzip bytes → envelope whose state is valid for
     * {@code balance}. Applies the balance-dependent migration on top of
     * {@link #fromGzipBytes}: saves older than v4 get every role's level
     * recomputed from its XP pool under the docs/08 rev. 2 curve (pools are
     * kept, the timeline history is kept). The envelope keeps its on-disk
     * version; re-saving writes the current one.
     */
    public static SaveEnvelope load(byte[] gzipped, Balance balance) {
        SaveEnvelope envelope = fromGzipBytes(gzipped);
        if (envelope.version() >= 4) {
            return envelope;
        }
        GameState s = envelope.state();
        java.util.LinkedHashMap<String, Integer> levels = new java.util.LinkedHashMap<>(s.roleLevel());
        for (Balance.RoleDef role : balance.roles()) {
            Long pool = s.roleXp().get(role.id());
            if (pool == null) {
                continue;
            }
            int level = 1;
            int max = role.maxLevel();
            while (level < max && pool >= role.levelThresholdFixed(level)) {
                level++;
            }
            levels.put(role.id(), level);
        }
        GameState migrated = new GameState(s.tick(), s.stockpile(), s.assignments(), s.roleXp(),
                levels, s.rngState(), s.events(), s.buildings(), s.builderAssignments(),
                s.helperAssignments(), s.nextBuildingSerial(), s.members(), s.nextMemberSerial(),
                s.recruitDueTick(), s.deserters(), s.highMoraleSince(), s.recruitSpecies(),
                s.wandererDue(), s.horde(), s.hoard(), s.birthWaitTicks(), s.boons(),
                s.scattered(), s.run());
        return new SaveEnvelope(envelope.version(), migrated, envelope.savedAtEpochMillis());
    }

    /** gzip bytes → parsed, version-checked envelope (inverse of
     *  {@link #toGzipBytes}). */
    public static SaveEnvelope fromGzipBytes(byte[] gzipped) {
        try (var gzIn = new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(gzipped))) {
            String json = new String(gzIn.readAllBytes(), StandardCharsets.UTF_8);
            return fromCanonicalJson(json);
        } catch (IllegalArgumentException | IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("save gunzip failed", e);
        }
    }
}
