package pe.collectioneer.reputation.domain.model;

import pe.collectioneer.shared.domain.BusinessRuleValidationException;
import pe.collectioneer.shared.domain.UnauthorizedOperationException;

import java.time.Duration;
import java.time.Instant;

/** What one participant of a finished operation says about the other (HU09). */
public class Rating {

    /** The author may correct the rating during this time. */
    public static final Duration EDIT_WINDOW = Duration.ofDays(7);
    public static final int MAX_COMMENT_LENGTH = 500;

    private Long id;
    private final RatedOperationType operationType;
    private final Long operationId;
    private final Long raterId;
    private final Long ratedId;
    private int score;
    private String comment;
    private final Instant createdAt;
    private Instant updatedAt;
    private final Long version;

    /** Rebuilds a stored rating. */
    public Rating(Long id, RatedOperationType operationType, Long operationId, Long raterId, Long ratedId, int score,
                  String comment, Instant createdAt, Instant updatedAt, Long version) {
        this.id = id;
        this.operationType = operationType;
        this.operationId = operationId;
        this.raterId = raterId;
        this.ratedId = ratedId;
        this.score = score;
        this.comment = comment;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.version = version;
    }

    /** The caller has already checked that the operation is finished and who took part in it. */
    public static Rating create(RatedOperationType operationType, Long operationId, Long raterId, Long ratedId,
                                int score, String comment, Instant now) {
        return new Rating(null, operationType, operationId, raterId, ratedId, validScore(score), validComment(comment),
                now, now, null);
    }

    /** Replaces score and comment; only the author, and only within {@link #EDIT_WINDOW}. */
    public void edit(Long userId, int score, String comment, Instant now) {
        if (!raterId.equals(userId)) {
            throw new UnauthorizedOperationException("Solo quien escribió la calificación puede cambiarla.");
        }
        if (now.isAfter(editableUntil())) {
            throw new BusinessRuleValidationException(
                    "Una calificación solo se puede cambiar durante los 7 días siguientes a publicarla.",
                    "RATING_EDIT_WINDOW_CLOSED");
        }
        this.score = validScore(score);
        this.comment = validComment(comment);
        this.updatedAt = now;
    }

    public Instant editableUntil() {
        return createdAt.plus(EDIT_WINDOW);
    }

    private static int validScore(int score) {
        if (score < 1 || score > 5) {
            throw new BusinessRuleValidationException("La calificación va de 1 a 5.", "INVALID_RATING_SCORE");
        }
        return score;
    }

    private static String validComment(String comment) {
        String text = comment == null || comment.isBlank() ? null : comment.trim();
        if (text != null && text.length() > MAX_COMMENT_LENGTH) {
            throw new BusinessRuleValidationException(
                    "El comentario admite hasta " + MAX_COMMENT_LENGTH + " caracteres.", "INVALID_RATING_COMMENT");
        }
        return text;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public RatedOperationType getOperationType() { return operationType; }
    public Long getOperationId() { return operationId; }
    public Long getRaterId() { return raterId; }
    public Long getRatedId() { return ratedId; }
    public int getScore() { return score; }
    public String getComment() { return comment; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Long getVersion() { return version; }
}
