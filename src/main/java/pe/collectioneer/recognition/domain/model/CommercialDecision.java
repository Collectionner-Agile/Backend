package pe.collectioneer.recognition.domain.model;

public record CommercialDecision(PurchaseStatus status, SuggestedAction action, String reasonCode) {
}
