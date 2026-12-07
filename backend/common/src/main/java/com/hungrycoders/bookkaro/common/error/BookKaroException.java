package com.hungrycoders.bookkaro.common.error;

/**
 * Base class for every EXPECTED business error (seat taken, booking not found ...).
 *
 * <p>Services throw these; {@link GlobalExceptionHandler} turns them into a consistent JSON
 * response. Services never deal with HTTP status codes themselves, which keeps them reusable
 * from Kafka listeners, schedulers or the AI assistant.
 */
public class BookKaroException extends RuntimeException {

    private final ErrorCode code;

    public BookKaroException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public ErrorCode code() {
        return code;
    }

    // Small static factories read nicely at the call site: throw BookKaroException.notFound("Movie", id)
    public static BookKaroException notFound(String what, Object id) {
        return new BookKaroException(ErrorCode.NOT_FOUND, "%s %s not found".formatted(what, id));
    }

    public static BookKaroException conflict(String message) {
        return new BookKaroException(ErrorCode.CONFLICT, message);
    }

    public static BookKaroException badRequest(String message) {
        return new BookKaroException(ErrorCode.BAD_REQUEST, message);
    }

    public static BookKaroException forbidden(String message) {
        return new BookKaroException(ErrorCode.FORBIDDEN, message);
    }
}
