package vt.voyager.place_service;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class PlaceServiceApplication {

  public static void main(String[] args) {
    SpringApplication.run(PlaceServiceApplication.class, args);
  }
}
