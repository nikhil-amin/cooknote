package com.nikhilamin.cooknote.photo;

import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * New photo IDs: random version-4 UUIDs, a new one for every upload, so addresses cannot be guessed
 * and a replaced photo's address stops working (research R10). A bean so tests can replace it.
 */
@Configuration(proxyBeanMethods = false)
class PhotoIdConfig {

    @Bean
    Supplier<UUID> photoIdGenerator() {
        return UUID::randomUUID;
    }
}
