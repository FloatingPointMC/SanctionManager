package io.github.floatingpointmc.sanctionmanager.core.storage.sql;

import io.github.floatingpointmc.sanctionmanager.api.credential.Credential;
import io.github.floatingpointmc.sanctionmanager.api.model.Entry;
import io.github.floatingpointmc.sanctionmanager.api.model.EntryType;
import io.github.floatingpointmc.sanctionmanager.api.model.EntryWrapper;
import io.github.floatingpointmc.sanctionmanager.core.SanctionManagerCore;
import io.github.floatingpointmc.sanctionmanager.core.SanctionManagerFactory;
import io.github.floatingpointmc.sanctionmanager.core.config.CoreConfig;
import io.github.floatingpointmc.sanctionmanager.core.config.cache.CacheConfig;
import io.github.floatingpointmc.sanctionmanager.core.config.cache.MemoryCacheConfig;
import io.github.floatingpointmc.sanctionmanager.core.config.storage.DatabaseConfig;
import io.github.floatingpointmc.sanctionmanager.core.config.storage.StorageConfig;
import io.github.floatingpointmc.sanctionmanager.core.util.UUIDUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "SM_TEST_DBURL", matches = "jdbc:mariadb://.+")
class MariaDBSanctionRegressionTest {
    private static final String BAN = "irc_ban";
    private static final String MUTE = "irc_mute";

    private SanctionManagerCore open(String url) {
        String user = System.getenv("SM_TEST_DBUSER");
        String pass = System.getenv("SM_TEST_DBPASS");
        StorageConfig storage = StorageConfig.database(DatabaseConfig.of(url, 4, consumer -> {
            char[] chars = pass.toCharArray();
            try (Credential credential = new Credential(user, chars)) {
                consumer.accept(credential);
            } finally {
                java.util.Arrays.fill(chars, '\0');
            }
        }));
        CacheConfig cache = CacheConfig.memory(MemoryCacheConfig.of(256, 256));
        return SanctionManagerFactory.create(CoreConfig.of(storage, cache))
                .types(EntryType.of(BAN), EntryType.of(MUTE))
                .initialize();
    }

    private Connection rawConnection(String url) throws Exception {
        return DriverManager.getConnection(url, System.getenv("SM_TEST_DBUSER"), System.getenv("SM_TEST_DBPASS"));
    }

    @Test
    void atomicReplaceRollsBackWhenOldRowUpdateFails() throws Exception {
        String url = System.getenv("SM_TEST_DBURL");
        UUID target = UUID.randomUUID();
        UUID issuer = UUID.randomUUID();
        UUID replacer = UUID.randomUUID();
        String triggerName = "trg_sm_block_" + Math.abs(target.hashCode());
        long originalId;

        SanctionManagerCore core = open(url);
        try {
            EntryWrapper original = core.getEntryFactory().create(BAN, target, issuer, "perm-original", null);
            core.getEntryService().execute(original);
            originalId = original.unwrap().getId();

            try (Connection c = rawConnection(url); Statement st = c.createStatement()) {
                st.execute("CREATE TRIGGER " + triggerName + " BEFORE UPDATE ON sm_data_irc_ban " +
                        "FOR EACH ROW BEGIN IF NEW.parent_id = " + originalId +
                        " THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'blocked'; END IF; END");
            }
            try {
                final SanctionManagerCore activeCore = core;
                EntryWrapper replacement = activeCore.getEntryFactory().create(BAN, target, replacer, "temp-replace", Duration.ofSeconds(60));
                assertThrows(RuntimeException.class, () ->
                        activeCore.getEntryService().replaceActive(replacement, replacer, "Replaced"));

                try (Connection c = rawConnection(url);
                     PreparedStatement ps = c.prepareStatement(
                             "SELECT COUNT(*) FROM sm_parent sp INNER JOIN sm_data_irc_ban sd ON sp.id = sd.parent_id " +
                                     "WHERE sp.target = ? AND sd.status = 0")) {
                    ps.setBytes(1, UUIDUtil.uuidToBytes(target));
                    try (ResultSet rs = ps.executeQuery()) {
                        assertTrue(rs.next());
                        assertEquals(1, rs.getInt(1), "Rollback must leave only the original active ban");
                    }
                }
            } finally {
                try (Connection c = rawConnection(url); Statement st = c.createStatement()) {
                    st.execute("DROP TRIGGER IF EXISTS " + triggerName);
                }
            }
        } finally {
            core.shutdown();
        }

        // After reopening and removing the trigger, revoking clears the single active ban completely.
        core = open(url);
        try {
            assertEquals(1, core.getEntryService().withdrawAllActive(target, BAN, replacer, "Revoked"));
            assertFalse(core.getEntryService().queryLatestActive(target, BAN).isPresent());
        } finally {
            core.shutdown();
        }
    }

    @Test
    void millisecondPrecisionAndCacheExpiryWorkCorrectly() throws Exception {
        String url = System.getenv("SM_TEST_DBURL");
        UUID target = UUID.randomUUID();
        UUID issuer = UUID.randomUUID();

        // Wait until the latter half of a second (e.g. >= 700ms) to expose truncation bugs.
        long now;
        do {
            now = System.currentTimeMillis();
        } while (now % 1000L < 700L);

        long start = System.currentTimeMillis();
        long entryId;
        SanctionManagerCore core = open(url);
        try {
            EntryWrapper mute = core.getEntryFactory().create(MUTE, target, issuer, "1s mute", Duration.ofSeconds(1));
            core.getEntryService().execute(mute);
            entryId = mute.unwrap().getId();
        } finally {
            core.shutdown();
        }

        core = open(url);
        try {
            Optional<Entry> active = core.getEntryService().queryLatestActive(target, MUTE);
            long elapsed = System.currentTimeMillis() - start;
            if (elapsed < 900L) {
                assertTrue(active.isPresent(), "1s mute must still be active at " + elapsed + "ms");
            }
            Entry byId = core.getEntryService().queryById(entryId).orElseThrow(AssertionError::new);
            long durationMs = byId.getExpiryTime().getTime() - byId.getExecutingTime().getTime();
            assertEquals(1000L, durationMs, "DATETIME(3) must preserve exact millisecond duration");

            // Wait until expiry and verify NEW-002 warm cache does not return expired entry.
            long remaining = byId.getExpiryTime().getTime() - System.currentTimeMillis();
            if (remaining > 0) {
                Thread.sleep(remaining + 60L);
            }
            assertFalse(core.getEntryService().queryLatestActive(target, MUTE).isPresent(),
                    "Expired entry must not be returned from warm queryLatestActive cache");
        } finally {
            core.shutdown();
        }
    }

    @Test
    void persistsDistinctWithdrawerAndReasonAndHandlesLegacyRow() throws Exception {
        String url = System.getenv("SM_TEST_DBURL");
        UUID target = UUID.randomUUID();
        UUID issuer = UUID.randomUUID();
        UUID withdrawer = UUID.randomUUID();
        long entryId;
        long legacyId;

        SanctionManagerCore core = open(url);
        try {
            EntryWrapper ban = core.getEntryFactory().create(BAN, target, issuer, "issued by A", null);
            core.getEntryService().execute(ban);
            entryId = ban.unwrap().getId();
            core.getEntryService().withdraw(ban, withdrawer, "lifted by B");

            // Simulate a historical row withdrawn before metadata columns existed (status=1, withdrawn_by=NULL).
            try (Connection c = rawConnection(url)) {
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO sm_parent (target, type) VALUES (?, 'irc_ban')", Statement.RETURN_GENERATED_KEYS)) {
                    ps.setBytes(1, UUIDUtil.uuidToBytes(target));
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        assertTrue(keys.next());
                        legacyId = keys.getLong(1);
                    }
                }
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO sm_data_irc_ban (parent_id, executor, expiry_time, execution_time, status, reason) " +
                                "VALUES (?, ?, NULL, ?, 1, 'legacy withdrawn')")) {
                    ps.setLong(1, legacyId);
                    ps.setBytes(2, UUIDUtil.uuidToBytes(issuer));
                    ps.setTimestamp(3, new Timestamp(System.currentTimeMillis() - 5000L));
                    ps.executeUpdate();
                }
            }
        } finally {
            core.shutdown();
        }

        core = open(url);
        try {
            Entry reloaded = core.getEntryService().queryById(entryId).orElseThrow(AssertionError::new);
            assertTrue(reloaded.isWithdrawn());
            assertEquals(issuer, reloaded.getExecutor());
            assertEquals(withdrawer, reloaded.getWithdrawnBy());
            assertEquals("lifted by B", reloaded.getWithdrawalReason());

            Entry legacy = core.getEntryService().queryById(legacyId).orElseThrow(AssertionError::new);
            assertTrue(legacy.isWithdrawn());
            assertEquals(issuer, legacy.getExecutor());
            assertNull(legacy.getWithdrawnBy());
            assertNull(legacy.getWithdrawalReason());
            assertFalse(core.getEntryService().queryLatestActive(target, BAN).isPresent());
        } finally {
            core.shutdown();
        }
    }
}
