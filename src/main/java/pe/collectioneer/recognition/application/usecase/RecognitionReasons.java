package pe.collectioneer.recognition.application.usecase;

import java.util.Locale;
import java.util.Map;

final class RecognitionReasons {

    private static final Map<String, String[]> REASONS = Map.of(
            "IMAGE_NOT_USABLE", new String[]{
                    "La fotografía no permite identificar el objeto. Toma otra con buena luz y enfoque.",
                    "The photo does not allow the object to be identified. Take another with good light and focus."},
            "NO_PRODUCT_DETECTED", new String[]{
                    "No se detectó un producto en la imagen.",
                    "No product was detected in the image."},
            "NOT_A_COLLECTIBLE", new String[]{
                    "El objeto no corresponde a una pieza de colección que el catálogo gestione.",
                    "The object is not a collectible the catalogue handles."},
            "LOW_CONFIDENCE", new String[]{
                    "La identificación es poco fiable. Prueba otra foto o un ángulo con texto visible.",
                    "The identification is unreliable. Try another photo or an angle with visible text."},
            "NO_CATALOG_MATCH", new String[]{
                    "No hay piezas similares registradas en el catálogo.",
                    "No similar objects are registered in the catalogue."},
            "AMBIGUOUS_MATCH", new String[]{
                    "Varias piezas del catálogo se parecen. Elige la correcta antes de continuar.",
                    "Several catalogue objects look similar. Choose the right one before continuing."},
            "WEAK_MATCH", new String[]{
                    "La coincidencia con el catálogo es débil. Confirma la pieza antes de continuar.",
                    "The catalogue match is weak. Confirm the object before continuing."},
            "OPEN_AUCTION", new String[]{
                    "La pieza coincidente está en una subasta abierta. El precio final se define por pujas.",
                    "The matching object is in an open auction. The final price is set by bidding."},
            "NOT_OFFERED", new String[]{
                    "La pieza está registrada, pero no se ofrece actualmente.",
                    "The object is registered but is not currently offered."});

    private RecognitionReasons() {
    }

    static String describe(String code, Locale locale) {
        String[] texts = REASONS.get(code);
        if (texts == null) return code;
        return locale != null && "en".equals(locale.getLanguage()) ? texts[1] : texts[0];
    }
}
