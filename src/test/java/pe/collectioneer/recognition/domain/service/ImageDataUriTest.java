package pe.collectioneer.recognition.domain.service;

import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

class ImageDataUriTest {

    @Test
    void decodesUploadedImages() {
        byte[] bytes = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1, 2};
        var image = ImageDataUri.decode("data:image/jpeg;base64," + Base64.getEncoder().encodeToString(bytes)).orElseThrow();
        assertThat(image.mimeType()).isEqualTo("image/jpeg");
        assertThat(image.bytes()).containsExactly(bytes);
    }

    @Test
    void neverFetchesOrGuesses() {
        assertThat(ImageDataUri.decode("https://cdn.example.com/photo.jpg")).isEmpty();
        assertThat(ImageDataUri.decode("data:image/png,raw-not-base64")).isEmpty();
        assertThat(ImageDataUri.decode("data:text/html;base64,PGgxPg==")).isEmpty();
        assertThat(ImageDataUri.decode("data:image/png;base64,%%%")).isEmpty();
        assertThat(ImageDataUri.decode("data:image/png;base64,")).isEmpty();
        assertThat(ImageDataUri.decode(null)).isEmpty();
    }
}
