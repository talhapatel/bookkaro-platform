package com.hungrycoders.bookkaro.common.cluster;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;

/**
 * Cluster-wide lock for scheduled jobs, based on Postgres transaction-level advisory locks
 * ({@code pg_try_advisory_xact_lock}). With several replicas only one runs the job; the others skip it.
 * The lock is released when the transaction ends, including when the instance dies. Similar to ShedLock.
 */
@Component
public class ClusterLock {

    private final JdbcClient db;
    private final TransactionTemplate newTx;

    ClusterLock(JdbcClient db, PlatformTransactionManager txManager) {
        this.db = db;
        this.newTx = new TransactionTemplate(txManager);
        this.newTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Runs {@code task} in a transaction if this instance gets the lock. @return true if it ran. */
    public boolean runExclusively(String lockName, Runnable task) {
        return Boolean.TRUE.equals(newTx.execute(status -> {
            Boolean acquired = db.sql("select pg_try_advisory_xact_lock(:key)")
                    .param("key", keyOf(lockName))
                    .query(Boolean.class)
                    .single();
            if (Boolean.TRUE.equals(acquired)) {
                task.run();
                return true;
            }
            return false;
        }));
    }

    static long keyOf(String lockName) {
        CRC32 crc = new CRC32();
        crc.update(lockName.getBytes(StandardCharsets.UTF_8));
        return crc.getValue();
    }
}
