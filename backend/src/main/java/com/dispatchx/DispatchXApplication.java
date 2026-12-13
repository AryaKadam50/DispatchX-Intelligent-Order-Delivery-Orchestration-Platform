package com.dispatchx;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

@SpringBootApplication
@EnableJpaAuditing
public class DispatchXApplication {

    public static void main(String[] args) {
        SpringApplication.run(DispatchXApplication.class, args);
    }
}
