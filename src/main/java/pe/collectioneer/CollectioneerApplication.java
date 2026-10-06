package pe.collectioneer;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class CollectioneerApplication {

    public static void main(String[] args) {
        SpringApplication.run(CollectioneerApplication.class, args);
    }
}
