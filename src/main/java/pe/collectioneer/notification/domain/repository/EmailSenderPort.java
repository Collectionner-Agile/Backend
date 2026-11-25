package pe.collectioneer.notification.domain.repository;

import pe.collectioneer.notification.domain.model.EmailMessage;

/** Outgoing e-mail (mail.provider: none, log or smtp). */
public interface EmailSenderPort {

    /** False with provider "none": messages are dropped. */
    boolean enabled();

    /** Sends now; throws on delivery failure so callers can log it. */
    void send(EmailMessage message);
}
