package com.nikhilamin.cooknote;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class CookNoteApplication {

    public static void main(String[] args) {
        SpringApplication.run(CookNoteApplication.class, args);
    }
}
