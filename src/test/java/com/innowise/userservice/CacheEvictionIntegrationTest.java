package com.innowise.userservice;

import com.innowise.userservice.dto.PaymentCardCreateRequest;
import com.innowise.userservice.dto.UserCreateRequest;
import com.innowise.userservice.repository.PaymentCardRepository;
import com.innowise.userservice.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.cache.CacheManager;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class CacheEvictionIntegrationTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("userdb")
            .withUsername("test")
            .withPassword("test");

    @Container
    static GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379)
            .waitingFor(Wait.forListeningPort());

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
        registry.add("spring.cache.type", () -> "redis");
    }

    @MockitoBean
    private JwtDecoder jwtDecoder;
    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PaymentCardRepository cardRepository;
    @Autowired
    private CacheManager cacheManager;

    private Long userId;

    @BeforeEach
    void setUp() throws Exception {
        cardRepository.deleteAll();
        userRepository.deleteAll();

        Objects.requireNonNull(cacheManager.getCache("users")).clear();

        UserCreateRequest request = new UserCreateRequest();
        request.setName("Cache");
        request.setSurname("Test");
        request.setBirthDate(LocalDate.of(1990, 1, 1));
        request.setEmail("cache@example.com");
        request.setActive(true);

        when(jwtDecoder.decode(anyString())).thenAnswer(invocation -> {
            String token = invocation.getArgument(0);
            String[] parts = token.split("-");
            return Jwt.withTokenValue(token)
                    .header("alg", "RS256")
                    .claim("userId", Long.parseLong(parts[1]))
                    .claim("role", parts[2])
                    .claim("type", "access")
                    .build();
        });

        //create user
        String json = mockMvc.perform(post("/api/users")
                        .header("Authorization", "Bearer " + generateToken(1L, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        userId = objectMapper.readTree(json).get("id").asLong();
    }

    private String generateToken(Long userId, String role) {
        return "token-" + userId + "-" + role;
    }

    //GET user-cache entry created
    @Test
    void getById_shouldCacheUser() throws Exception {
        mockMvc.perform(get("/api/users/{id}", userId)
                .header("Authorization", "Bearer " + generateToken(userId, "USER")))
                .andExpect(status().isOk());

        var cache = Objects.requireNonNull(cacheManager.getCache("users"));
        assertThat(cache.get(userId)).isNotNull();
    }

    //POST card-evicts user cache
    @Test
    void createCard_shouldEvictUserCache() throws Exception {
        //GET-cache
        mockMvc.perform(get("/api/users/{id}", userId)
                        .header("Authorization", "Bearer " + generateToken(userId, "USER")))
                .andExpect(status().isOk());

        var cache = Objects.requireNonNull(cacheManager.getCache("users"));
        assertThat(cache.get(userId)).isNotNull();

        //POST card-evict
        PaymentCardCreateRequest card = new PaymentCardCreateRequest();
        card.setNumber("4276123456785555");
        card.setHolder("CACHE TEST");
        card.setExpirationDate(LocalDate.of(2030, 12, 31));
        card.setActive(true);

        mockMvc.perform(post("/api/users/{userId}/cards", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(card))
                        .header("Authorization", "Bearer " + generateToken(userId, "USER")))
                .andExpect(status().isCreated());

        //cache evicted
        assertThat(cache.get(userId)).isNull();
    }

    //after eviction, GET restores cache
    @Test
    void getById_shouldReturnCachedAfterEviction() throws Exception {
        //GET-cache
        mockMvc.perform(get("/api/users/{id}", userId)
                        .header("Authorization", "Bearer " + generateToken(userId, "USER")))
                .andExpect(status().isOk());

        //POST card-evict
        PaymentCardCreateRequest card = new PaymentCardCreateRequest();
        card.setNumber("4276123456786666");
        card.setHolder("CACHE TEST 2");
        card.setExpirationDate(LocalDate.of(2030, 12, 31));
        card.setActive(true);

        mockMvc.perform(post("/api/users/{userId}/cards", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(card))
                        .header("Authorization", "Bearer " + generateToken(userId, "USER")))
                .andExpect(status().isCreated());

        //GET again-cache restored
        mockMvc.perform(get("/api/users/{id}", userId)
                        .header("Authorization", "Bearer " + generateToken(userId, "USER")))
                .andExpect(status().isOk());

        var cache = Objects.requireNonNull(cacheManager.getCache("users"));
        assertThat(cache.get(userId)).isNotNull();
    }
}

