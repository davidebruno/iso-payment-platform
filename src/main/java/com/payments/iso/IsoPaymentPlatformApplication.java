package com.payments.iso;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.kafka.annotation.EnableKafka;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * ISO Payment Platform - Main Application Entry Point
 *
 * <p>Implements ISO 20022 (pacs.008, pacs.002, camt.053) and ISO 8583 message
 * processing within a high-throughput, event-driven Spring Boot microservice.
 *
 * <p>Architecture highlights:
 * <ul>
 *   <li>Oracle 23ai  — transactional payment records (JPA/Hibernate)
 *   <li>MongoDB       — immutable audit trail & ISO message archive
 *   <li>Redis         — idempotency keys, rate-limiting, hot-path cache
 *   <li>Kafka         — event streaming between bounded contexts
 *   <li>Resilience4j  — circuit-breaker / retry on downstream calls
 * </ul>
 */
@SpringBootApplication
@EnableJpaAuditing
@EnableCaching
@EnableKafka
@EnableAsync
@EnableScheduling
public class IsoPaymentPlatformApplication {

    public static void main(String[] args) {
        SpringApplication.run(IsoPaymentPlatformApplication.class, args);
    }
}
