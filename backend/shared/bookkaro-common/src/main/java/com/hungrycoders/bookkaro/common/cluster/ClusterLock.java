package com.hungrycoders.bookkaro.common.cluster;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;

/**
 * "Only ONE app instance runs this job right now" - a cluster-wide lock using a Postgres
 * <b>advisory lock</b>.
 *
 * <p>Problem: run 3 replicas of the app and every {@code @Scheduled} job runs 3 times in parallel.
 * Fix: each instance tries {@code pg_try_advisory_xact_lock(key)}; only one gets it, the others skip.
 * The lock is released automatically when the transaction ends (even if the instance crashes),
 * so it can never get stuck.
 *
 * <p>Library alternative used in many companies: ShedLock ({@code @SchedulerLock}). Same idea.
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

    /** Runs {@code task} inside a transaction if this instance wins the lock. @return true if it ran. */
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
