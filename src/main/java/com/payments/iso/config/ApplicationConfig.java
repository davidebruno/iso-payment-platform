package com.payments.iso.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.Components;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.AuditorAware;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

import java.time.Duration;
import java.util.Optional;

/**
 * Central Spring configuration for Security, Redis, Kafka topics, Jackson, and OpenAPI.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@EnableCaching
@EnableJpaAuditing(auditorAwareRef = "auditorProvider")
public class ApplicationConfig {

    @Value("${payment.kafka.topics.payment-initiated}")  private String topicInitiated;
    @Value("${payment.kafka.topics.payment-processed}")  private String topicProcessed;
    @Value("${payment.kafka.topics.payment-failed}")     private String topicFailed;
    @Value("${payment.kafka.topics.payment-settled}")    private String topicSettled;
    @Value("${payment.cache.payment-ttl-seconds:300}")   private long paymentCacheTtl;

    // ── Security ──────────────────────────────────────────────────────────────

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                            "/v3/api-docs/**",
                            "/swagger-ui/**",
                            "/swagger-ui.html",
                            "/actuator/health",
                            "/actuator/prometheus"
                        ).permitAll()
                        .anyRequest().authenticated()
                )
                // In production: add JwtAuthenticationFilter before UsernamePasswordAuthenticationFilter
                .build();
    }

    // ── JPA Auditing ──────────────────────────────────────────────────────────

    @Bean
    public AuditorAware<String> auditorProvider() {
        // In production: extract principal from SecurityContextHolder
        return () -> Optional.of("SYSTEM");
    }

    // ── Jackson ───────────────────────────────────────────────────────────────

    @Bean
    public ObjectMapper objectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        return mapper;
    }

    // ── Redis Cache Manager ───────────────────────────────────────────────────

    @Bean
    public CacheManager cacheManager(RedisConnectionFactory connectionFactory,
                                     ObjectMapper objectMapper) {
        GenericJackson2JsonRedisSerializer serializer =
                new GenericJackson2JsonRedisSerializer(objectMapper);

        RedisCacheConfiguration defaultConfig = RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(Duration.ofSeconds(paymentCacheTtl))
                .serializeKeysWith(
                    RedisSerializationContext.SerializationPair.fromSerializer(new StringRedisSerializer()))
                .serializeValuesWith(
                    RedisSerializationContext.SerializationPair.fromSerializer(serializer))
                .disableCachingNullValues();

        return RedisCacheManager.builder(connectionFactory)
                .cacheDefaults(defaultConfig)
                .withCacheConfiguration("payments",
                        defaultConfig.entryTtl(Duration.ofSeconds(paymentCacheTtl)))
                .withCacheConfiguration("rates",
                        defaultConfig.entryTtl(Duration.ofSeconds(60)))
                .build();
    }

    // ── Kafka Topics ──────────────────────────────────────────────────────────

    @Bean
    public NewTopic paymentInitiatedTopic() {
        return TopicBuilder.name(topicInitiated).partitions(6).replicas(3)
                .config("retention.ms", "604800000")     // 7 days
                .config("compression.type", "snappy")
                .build();
    }

    @Bean
    public NewTopic paymentProcessedTopic() {
        return TopicBuilder.name(topicProcessed).partitions(6).replicas(3).build();
    }

    @Bean
    public NewTopic paymentFailedTopic() {
        return TopicBuilder.name(topicFailed).partitions(3).replicas(3).build();
    }

    @Bean
    public NewTopic paymentSettledTopic() {
        return TopicBuilder.name(topicSettled).partitions(6).replicas(3).build();
    }

    @Bean
    public NewTopic paymentSettledDltTopic() {
        return TopicBuilder.name(topicSettled + ".DLT").partitions(1).replicas(3).build();
    }

    // ── OpenAPI / Swagger ─────────────────────────────────────────────────────

    @Bean
    public OpenAPI openAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("ISO Payment Platform API")
                        .version("1.0.0")
                        .description("ISO 20022 (pacs.008 / pacs.002 / camt.053) and ISO 8583 Payment Processing")
                        .contact(new Contact()
                                .name("Payments Engineering")
                                .email("payments-eng@company.com"))
                        .license(new License().name("Proprietary")))
                .components(new Components()
                        .addSecuritySchemes("bearerAuth",
                                new SecurityScheme()
                                        .type(SecurityScheme.Type.HTTP)
                                        .scheme("bearer")
                                        .bearerFormat("JWT")));
    }
}
