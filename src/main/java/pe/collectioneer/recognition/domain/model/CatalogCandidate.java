package pe.collectioneer.recognition.domain.model;

import java.math.BigDecimal;

/** Catalogue record reduced to the fields that matching and commercial rules need. */
public record CatalogCandidate(
        Long collectibleId,
        String name,
        String description,
        String category,
        String imageUrl,
        Long openAuctionId,
        boolean auctionOpen,
        String categorySlug,
        SaleOffer sale,
        boolean ownedByViewer
) {
    /** An open fixed-price sale of the piece: still to be bought, or reserved for its buyer. */
    public record SaleOffer(Long saleId, boolean reserved, BigDecimal price) {
    }

    public CatalogCandidate(Long collectibleId, String name, String description, String category, String imageUrl,
                            Long openAuctionId, boolean auctionOpen) {
        this(collectibleId, name, description, category, imageUrl, openAuctionId, auctionOpen, null);
    }

    public CatalogCandidate(Long collectibleId, String name, String description, String category, String imageUrl,
                            Long openAuctionId, boolean auctionOpen, String categorySlug) {
        this(collectibleId, name, description, category, imageUrl, openAuctionId, auctionOpen, categorySlug, null, false);
    }

    public CatalogCandidate withAuction(Long auctionId, boolean open) {
        return new CatalogCandidate(collectibleId, name, description, category, imageUrl, auctionId, open, categorySlug,
                sale, ownedByViewer);
    }

    public CatalogCandidate withSale(SaleOffer value) {
        return new CatalogCandidate(collectibleId, name, description, category, imageUrl, openAuctionId, auctionOpen,
                categorySlug, value, ownedByViewer);
    }

    public CatalogCandidate ownedByViewer(boolean owned) {
        return new CatalogCandidate(collectibleId, name, description, category, imageUrl, openAuctionId, auctionOpen,
                categorySlug, sale, owned);
    }
}
