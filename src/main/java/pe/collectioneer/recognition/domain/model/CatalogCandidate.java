package pe.collectioneer.recognition.domain.model;

/** Catalogue record reduced to the fields that matching and commercial rules need. */
public record CatalogCandidate(
        Long collectibleId,
        String name,
        String description,
        String category,
        String imageUrl,
        Long openAuctionId,
        boolean auctionOpen,
        String categorySlug
) {
    public CatalogCandidate(Long collectibleId, String name, String description, String category, String imageUrl,
                            Long openAuctionId, boolean auctionOpen) {
        this(collectibleId, name, description, category, imageUrl, openAuctionId, auctionOpen, null);
    }

    public CatalogCandidate withAuction(Long auctionId, boolean open) {
        return new CatalogCandidate(collectibleId, name, description, category, imageUrl, auctionId, open, categorySlug);
    }
}
