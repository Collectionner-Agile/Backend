package pe.collectioneer.notification.domain.model;

import java.util.Objects;

/** A plain-text e-mail to one recipient. {@link #toString()} omits the body (it may hold codes). */
public record EmailMessage(String to, String subject, String body) {

    public EmailMessage {
        Objects.requireNonNull(to, "to");
        Objects.requireNonNull(subject, "subject");
        Objects.requireNonNull(body, "body");
    }

    @Override
    public String toString() {
        return "EmailMessage[subject=" + subject + "]";
    }
}
