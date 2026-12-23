package io.github.floatingpointmc.sanctionmanager.core.storage.sql;

import io.github.floatingpointmc.sanctionmanager.api.credential.Credential;
import io.github.floatingpointmc.sanctionmanager.api.model.Entry;
import io.github.floatingpointmc.sanctionmanager.api.model.EntryType;
import io.github.floatingpointmc.sanctionmanager.api.model.EntryWrapper;
import io.github.floatingpointmc.sanctionmanager.api.model.QueryOptions;
import io.github.floatingpointmc.sanctionmanager.core.SanctionManagerCore;
import io.github.floatingpointmc.sanctionmanager.core.SanctionManagerFactory;
import io.github.floatingpointmc.sanctionmanager.core.config.CoreConfig;
import io.github.floatingpointmc.sanctionmanager.core.config.cache.CacheConfig;
import io.github.floatingpointmc.sanctionmanager.core.config.cache.MemoryCacheConfig;
import io.github.floatingpointmc.sanctionmanager.core.config.storage.DatabaseConfig;
import io.github.floatingpointmc.sanctionmanager.core.config.storage.StorageConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SQLiteWithdrawalMetadataTest {
    private static final String BAN = "irc_ban";

    private SanctionManagerCore open(String url) {
        StorageConfig storage = StorageConfig.database(DatabaseConfig.of(url, 1, consumer -> {
            try (Credential credential = new Credential("", new char[0])) {
                consumer.accept(credential);
            }
        }));
        CacheConfig cache = CacheConfig.memory(MemoryCacheConfig.of(64, 64));
        return SanctionManagerFactory.create(CoreConfig.of(storage, cache))
                .types(EntryType.of(BAN))
                .initialize();
    }

    @Test
    void persistsWithdrawalMetadataAndAtomicReplaceAndWithdrawAll(@TempDir Path dir) throws IOException {
        String url = "jdbc:sqlite:" + dir.resolve("meta.db").toAbsolutePath();
        UUID target = UUID.randomUUID();
        UUID issuer = UUID.randomUUID();
        UUID withdrawer = UUID.randomUUID();

        long firstId;
        long secondId;
        SanctionManagerCore core = open(url);
        try {
            EntryWrapper first = core.getEntryFactory().create(BAN, target, issuer, "first ban", null);
            core.getEntryService().execute(first);
            firstId = first.unwrap().getId();

            EntryWrapper second = core.getEntryFactory().create(BAN, target, issuer, "second ban", Duration.ofMinutes(5));
            core.getEntryService().replaceActive(second, withdrawer, "Replaced by second");
            secondId = second.unwrap().getId();

            Optional<Entry> reloadedFirst = core.getEntryService().queryById(firstId);
            assertTrue(reloadedFirst.isPresent());
            assertTrue(reloadedFirst.get().isWithdrawn());
            assertEquals(withdrawer, reloadedFirst.get().getWithdrawnBy());
            assertEquals("Replaced by second", reloadedFirst.get().getWithdrawalReason());

            // Also insert an extra active entry to simulate historical duplicate active rows
            EntryWrapper dup = core.getEntryFactory().create(BAN, target, issuer, "duplicate ban", null);
            core.getEntryService().execute(dup);
        } finally {
            core.shutdown();
        }

        // Reopen fresh instance against the same SQLite database
        core = open(url);
        try {
            Entry first = core.getEntryService().queryById(firstId).orElseThrow(AssertionError::new);
            assertTrue(first.isWithdrawn());
            assertEquals(issuer, first.getExecutor());
            assertEquals(withdrawer, first.getWithdrawnBy());
            assertEquals("Replaced by second", first.getWithdrawalReason());

            int withdrawnCount = core.getEntryService().withdrawAllActive(target, BAN, withdrawer, "Manual unban");
            assertEquals(2, withdrawnCount);
            assertFalse(core.getEntryService().queryLatestActive(target, BAN).isPresent());

            Entry second = core.getEntryService().queryById(secondId).orElseThrow(AssertionError::new);
            assertTrue(second.isWithdrawn());
            assertEquals(issuer, second.getExecutor());
            assertEquals(withdrawer, second.getWithdrawnBy());
            assertEquals("Manual unban", second.getWithdrawalReason());
        } finally {
            core.shutdown();
        }
    }

    @Test
    void migratesLegacySqliteTableAndPreservesUnknownWithdrawer(@TempDir Path dir) throws Exception {
        String url = "jdbc:sqlite:" + dir.resolve("legacy.db").toAbsolutePath();
        UUID target = UUID.randomUUID();
        UUID issuer = UUID.randomUUID();
        byte[] targetBytes = io.github.floatingpointmc.sanctionmanager.core.util.UUIDUtil.uuidToBytes(target);
        byte[] issuerBytes = io.github.floatingpointmc.sanctionmanager.core.util.UUIDUtil.uuidToBytes(issuer);
        try (Connection c = DriverManager.getConnection(url); Statement st = c.createStatement()) {
            st.execute("CREATE TABLE sm_parent (id INTEGER PRIMARY KEY AUTOINCREMENT, target BLOB NOT NULL, type TEXT NOT NULL)");
            st.execute("CREATE TABLE sm_data_irc_ban (rel_id INTEGER PRIMARY KEY AUTOINCREMENT, parent_id INTEGER NOT NULL UNIQUE, executor BLOB NOT NULL, expiry_time INTEGER, execution_time INTEGER NOT NULL, status INTEGER NOT NULL, reason TEXT)");
            try (java.sql.PreparedStatement ps = c.prepareStatement("INSERT INTO sm_parent (target, type) VALUES (?, 'irc_ban')")) {
                ps.setBytes(1, targetBytes);
                ps.executeUpdate();
            }
            try (java.sql.PreparedStatement ps = c.prepareStatement("INSERT INTO sm_data_irc_ban (parent_id, executor, expiry_time, execution_time, status, reason) VALUES (1, ?, NULL, ?, 1, 'old')")) {
                ps.setBytes(1, issuerBytes);
                ps.setLong(2, System.currentTimeMillis() - 10_000L);
                ps.executeUpdate();
            }
        }
        SanctionManagerCore core = open(url);
        try {
            Entry legacy = core.getEntryService().queryById(1).orElseThrow(AssertionError::new);
            assertTrue(legacy.isWithdrawn());
            assertEquals(issuer, legacy.getExecutor());
            assertNull(legacy.getWithdrawnBy());
            assertNull(legacy.getWithdrawalReason());
            assertFalse(core.getEntryService().queryLatestActive(target, BAN).isPresent());
            List<Entry> all = core.getEntryService().query(target, QueryOptions.create().includeWithdrawn(true));
            assertEquals(1, all.size());
            assertTrue(all.get(0).isWithdrawn());
        } finally {
            core.shutdown();
        }
    }
}
