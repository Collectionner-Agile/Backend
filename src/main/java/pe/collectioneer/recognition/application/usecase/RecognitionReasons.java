package pe.collectioneer.recognition.application.usecase;

import java.util.Locale;
import java.util.Map;

final class RecognitionReasons {

    private static final Map<String, String[]> REASONS = Map.ofEntries(
            Map.entry("IMAGE_NOT_USABLE", new String[]{
                    "La fotografía no permite identificar el objeto. Toma otra con buena luz y enfoque.",
                    "The photo does not allow the object to be identified. Take another with good light and focus."}),
            Map.entry("NO_PRODUCT_DETECTED", new String[]{
                    "No se detectó un producto en la imagen.",
                    "No product was detected in the image."}),
            Map.entry("NOT_A_COLLECTIBLE", new String[]{
                    "El objeto no corresponde a una pieza de colección que el catálogo gestione.",
                    "The object is not a collectible the catalogue handles."}),
            Map.entry("LOW_CONFIDENCE", new String[]{
                    "La identificación es poco fiable. Prueba otra foto o un ángulo con texto visible.",
                    "The identification is unreliable. Try another photo or an angle with visible text."}),
            Map.entry("NO_CATALOG_MATCH", new String[]{
                    "No hay piezas similares registradas en el catálogo.",
                    "No similar objects are registered in the catalogue."}),
            Map.entry("AMBIGUOUS_MATCH", new String[]{
                    "Varias piezas del catálogo se parecen. Elige la correcta antes de continuar.",
                    "Several catalogue objects look similar. Choose the right one before continuing."}),
            Map.entry("WEAK_MATCH", new String[]{
                    "La coincidencia con el catálogo es débil. Confirma la pieza antes de continuar.",
                    "The catalogue match is weak. Confirm the object before continuing."}),
            Map.entry("OPEN_AUCTION", new String[]{
                    "La pieza coincidente está en una subasta abierta. El precio final se define por pujas.",
                    "The matching object is in an open auction. The final price is set by bidding."}),
            Map.entry("NOT_OFFERED", new String[]{
                    "La pieza está registrada, pero no se ofrece actualmente.",
                    "The object is registered but is not currently offered."}),
            Map.entry("ON_SALE", new String[]{
                    "La pieza coincidente está en venta a precio fijo. Revísala y cómprala desde su ficha.",
                    "The matching object is for sale at a fixed price. Check it and buy it from its page."}),
            Map.entry("SALE_RESERVED", new String[]{
                    "La pieza está reservada: hay una compra en curso. Si no se concreta, puede volver a ofrecerse.",
                    "The object is reserved: a purchase is in progress. If it falls through, it can be offered again."}),
            Map.entry("OWN_OPEN_AUCTION", new String[]{
                    "Es tu pieza y está en subasta. Sigue las pujas desde la subasta.",
                    "This is your object and it is in an auction. Follow the bids from the auction."}),
            Map.entry("OWN_ON_SALE", new String[]{
                    "Es tu pieza y está en venta. Administra la venta desde su ficha.",
                    "This is your object and it is for sale. Manage the sale from its page."}),
            Map.entry("OWN_NOT_OFFERED", new String[]{
                    "Es tu pieza y no la estás ofreciendo. Desde su ficha puedes venderla o subastarla.",
                    "This is your object and you are not offering it. From its page you can sell it or auction it."}));

    private RecognitionReasons() {
    }

    static String describe(String code, Locale locale) {
        String[] texts = REASONS.get(code);
        if (texts == null) return code;
        return locale != null && "en".equals(locale.getLanguage()) ? texts[1] : texts[0];
    }
}
