package pe.collectioneer.recognition.domain.model;

/** Catalogue record reduced to the fields that matching and commercial rules need. */
public record CatalogCandidate(
        Long collectibleId,
        String name,
        String description,
        String category,
        String imageUrl,
        Long openAuctionId,
        boolean auctionOpen
) {
}
