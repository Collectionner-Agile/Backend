package pe.collectioneer.shared.domain;

/**
 * Published inside the account-deletion transaction, before the user row goes. Listeners clean up
 * what the database cascade cannot reach (files in object storage); if one throws, the account is
 * not deleted and the user can retry.
 */
public record UserAccountDeletionRequested(Long userId) {
}
