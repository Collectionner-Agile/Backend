package pe.collectioneer.recognition.domain.model;

/** A ranked catalogue record. {@code signals} is null for matches built outside the matcher. */
public record CatalogMatch(CatalogCandidate candidate, double score, MatchSignals signals) {

    public CatalogMatch(CatalogCandidate candidate, double score) {
        this(candidate, score, null);
    }

    public CatalogMatch withCandidate(CatalogCandidate value) {
        return new CatalogMatch(value, score, signals);
    }
}
