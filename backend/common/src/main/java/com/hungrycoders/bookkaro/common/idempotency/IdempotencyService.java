package com.hungrycoders.bookkaro.common.idempotency;

import com.hungrycoders.bookkaro.common.error.BookKaroException;
import com.hungrycoders.bookkaro.common.error.ErrorCode;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.function.Supplier;

/**
 * <b>Idempotency Key</b> pattern (what Stripe, Razorpay and every payment API use).
 *
 * <p>Mobile networks drop responses. The app retries "Book 2 seats" and... books 4 seats?
 * The client sends a unique {@code Idempotency-Key} header per user action. We remember the
 * first result for that key and return the SAME result for every retry.
 *
 * <ol>
 *   <li>INSERT (user, key, request-hash, IN_PROGRESS) - the unique constraint is the lock</li>
 *   <li>run the action</li>
 *   <li>store the JSON response -> COMPLETED (or delete the row on failure so the user can retry)</li>
 * </ol>
 */
@Service
public class IdempotencyService {

    private final JdbcClient db;
    private final ObjectMapper json;
    private final TransactionTemplate newTx;

    IdempotencyService(JdbcClient db, ObjectMapper json, PlatformTransactionManager txManager) {
        this.db = db;
        this.json = json;
        this.newTx = new TransactionTemplate(txManager);
        this.newTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public <T> T execute(long userId, String key, Object request, Class<T> responseType, Supplier<T> action) {
        if (key == null || key.isBlank()) {
            return action.get(); // header is optional: without it there is simply no protection
        }
        if (key.length() > 100) throw BookKaroException.badRequest("Idempotency-Key is too long");
        String hash = fingerprint(request);

        boolean claimed = Boolean.TRUE.equals(newTx.execute(status -> tryClaim(userId, key, hash)));
        if (!claimed) {
            return replay(userId, key, hash, responseType);
        }
        try {
            T result = action.get();
            String body = json.writeValueAsString(result);
            newTx.executeWithoutResult(status -> db.sql("""
                            update platform.idempotency_record set status = 'COMPLETED', response = :body
                            where user_id = :user and idem_key = :key""")
                    .param("body", body).param("user", userId).param("key", key).update());
            return result;
        } catch (RuntimeException failure) {
            newTx.executeWithoutResult(status -> db.sql(
                            "delete from platform.idempotency_record where user_id = :user and idem_key = :key")
                    .param("user", userId).param("key", key).update());
            throw failure;
        }
    }

    private boolean tryClaim(long userId, String key, String hash) {
        try {
            db.sql("""
                            insert into platform.idempotency_record (user_id, idem_key, request_hash, status, created_at)
                            values (:user, :key, :hash, 'IN_PROGRESS', current_timestamp)""")
                    .param("user", userId).param("key", key).param("hash", hash).update();
            return true;
        } catch (DuplicateKeyException alreadyThere) {
            return false;
        }
    }

    private <T> T replay(long userId, String key, String hash, Class<T> responseType) {
        var row = db.sql("""
                        select request_hash, status, response from platform.idempotency_record
                        where user_id = :user and idem_key = :key""")
                .param("user", userId).param("key", key)
                .query((rs, n) -> new Stored(rs.getString(1), rs.getString(2), rs.getString(3)))
                .optional()
                .orElseThrow(() -> new BookKaroException(ErrorCode.REQUEST_IN_PROGRESS, "Please retry"));
        if (!row.hash().equals(hash)) {
            throw new BookKaroException(ErrorCode.IDEMPOTENCY_KEY_REUSED,
                    "This Idempotency-Key was already used for a different request");
        }
        if (!"COMPLETED".equals(row.status())) {
            throw new BookKaroException(ErrorCode.REQUEST_IN_PROGRESS, "The same request is still being processed");
        }
        return json.readValue(row.response(), responseType);
    }

    private String fingerprint(Object request) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(json.writeValueAsString(request).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private record Stored(String hash, String status, String response) {
    }
}
