package com.nikhilamin.cooknote.shared.throttle;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The counted events behind the sign-in and admin-retry limits, in table {@code throttle_event}
 * (migration V15). Every copy of the app shares them, so a limit holds however many copies run.
 *
 * <p>Keys are hashed before they are stored. Writes run in their own transaction, so a refusal or a
 * rollback that follows cannot undo a counted event, and they take a transaction-level advisory lock
 * per key, so two copies counting at the same moment can't both slip under a limit.
 */
@Component
public class ThrottleEvents {

    /** What an event counts. */
    public enum Kind {
        LOGIN_FAILURE,
        LOGIN_BLOCK,
        ADMIN_RETRY
    }

    private final JdbcClient jdbc;
    private final TransactionTemplate ownTransaction;

    ThrottleEvents(JdbcClient jdbc, PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.ownTransaction = new TransactionTemplate(transactionManager);
        this.ownTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** SHA-256 of the given text: what is stored instead of a username, address or ID. */
    public static byte[] key(String text) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is always available", ex);
        }
    }

    /** The database stores microseconds, so times are compared at that precision. */
    public static Instant truncate(Instant time) {
        return time.truncatedTo(ChronoUnit.MICROS);
    }

    /**
     * Runs {@code work} in a new transaction that holds the advisory lock of every key, taken in a
     * fixed order so two callers never wait on each other.
     */
    public <T> T locked(Collection<byte[]> keys, Supplier<T> work) {
        return ownTransaction.execute(status -> {
            keys.stream()
                    .map(ThrottleEvents::lockId)
                    .sorted()
                    .forEach(id -> jdbc.sql("SELECT pg_advisory_xact_lock(?)")
                            .param(id)
                            .query()
                            .listOfRows());
            return work.get();
        });
    }

    public void record(Kind kind, byte[] key, Instant at) {
        jdbc.sql("INSERT INTO throttle_event (kind, key_hash, occurred_at) VALUES (?, ?, ?)")
                .params(kind.name(), key, Timestamp.from(truncate(at)))
                .update();
    }

    /** Events of this kind and key that happened after {@code after}. */
    public int countAfter(Kind kind, byte[] key, Instant after) {
        return jdbc.sql("SELECT count(*) FROM throttle_event WHERE kind = ? AND key_hash = ? AND occurred_at > ?")
                .params(kind.name(), key, Timestamp.from(truncate(after)))
                .query(Integer.class)
                .single();
    }

    public Optional<Instant> latest(Kind kind, byte[] key) {
        return time("max", kind, key, Instant.EPOCH);
    }

    /** The oldest event of this kind and key after {@code after}. */
    public Optional<Instant> oldestAfter(Kind kind, byte[] key, Instant after) {
        return time("min", kind, key, after);
    }

    /** Removes every event of these kinds for this key. */
    public void delete(byte[] key, List<Kind> kinds) {
        jdbc.sql("DELETE FROM throttle_event WHERE key_hash = ? AND kind IN (:kinds)".replace(":kinds", marks(kinds)))
                .params(params(key, kinds))
                .update();
    }

    /** Removes events of these kinds at or before {@code cutoff}. */
    public void deleteUpTo(List<Kind> kinds, Instant cutoff) {
        jdbc.sql("DELETE FROM throttle_event WHERE occurred_at <= ? AND kind IN (:kinds)"
                        .replace(":kinds", marks(kinds)))
                .params(params(Timestamp.from(truncate(cutoff)), kinds))
                .update();
    }

    /** Rows for this key, for tests of the clean-up. */
    public int count(byte[] key) {
        return jdbc.sql("SELECT count(*) FROM throttle_event WHERE key_hash = ?")
                .param(key)
                .query(Integer.class)
                .single();
    }

    private Optional<Instant> time(String function, Kind kind, byte[] key, Instant after) {
        Timestamp found = jdbc.sql("SELECT " + function
                        + "(occurred_at) FROM throttle_event WHERE kind = ? AND key_hash = ? AND occurred_at > ?")
                .params(kind.name(), key, Timestamp.from(truncate(after)))
                .query(Timestamp.class)
                .optional()
                .orElse(null);
        return Optional.ofNullable(found).map(Timestamp::toInstant);
    }

    private static long lockId(byte[] key) {
        return ByteBuffer.wrap(key, 0, Long.BYTES).getLong();
    }

    private static String marks(List<Kind> kinds) {
        return String.join(", ", kinds.stream().map(k -> "?").toList());
    }

    private static Object[] params(Object first, List<Kind> kinds) {
        Object[] all = new Object[kinds.size() + 1];
        all[0] = first;
        for (int i = 0; i < kinds.size(); i++) {
            all[i + 1] = kinds.get(i).name();
        }
        return all;
    }
}
