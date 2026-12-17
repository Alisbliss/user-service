package com.innowise.userservice;

import com.innowise.userservice.dto.UserCreateRequest;
import com.innowise.userservice.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SuppressWarnings("resource")
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
public class UserFlowIntegrationTest {
    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("userdb")
            .withUsername("test")
            .withPassword("test");
    @Container
    static GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379);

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
    @MockitoSpyBean
    private UserRepository userRepository;
    @Autowired
    private CacheManager cacheManager;
    private Cache usersCache;

    private String userToken;
    private String adminToken;
    private Long userId;

    @BeforeEach
    void clean() throws Exception {
        userRepository.deleteAll();
        Cache cache = Objects.requireNonNull(cacheManager.getCache("users"));
        cache.clear();
        this.usersCache = cache;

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

        this.adminToken = generateToken(1L, "ADMIN");
        UserCreateRequest request = createRequest();
        request.setEmail("setup-user@example.com");
        this.userId = createUser(request);
        this.userToken = generateToken(this.userId, "USER");
    }

    private String generateToken(Long userId, String role) {
        return "token-" + userId + "-" + role;
    }

    private UserCreateRequest createRequest() {
        UserCreateRequest request = new UserCreateRequest();
        request.setName("Alex");
        request.setSurname("Aleksandrov");
        request.setBirthDate(LocalDate.of(1989, 4, 8));
        request.setEmail("alex.aleksandrov@example.com");
        request.setActive(true);
        return request;
    }

    private Long createUser(UserCreateRequest request) throws Exception {
        String json = mockMvc.perform(post("/api/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json).get("id").asLong();
    }

    //full flow
    @Test
    void fullUserFlow_shouldCreateGetUpdateDelete() throws Exception {
        UserCreateRequest request = createRequest();
        //CREATE-201
        String json = mockMvc.perform(post("/api/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.email").value("alex.aleksandrov@example.com"))
                .andReturn().getResponse().getContentAsString();
        Long id = objectMapper.readTree(json).get("id").asLong();

        //GET-200
        mockMvc.perform(get("/api/users/{id}", id)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Alex"))
                .andExpect(jsonPath("$.surname").value("Aleksandrov"));

        assertThat(usersCache.get(id)).isNotNull();

        //UPDATE-200
        mockMvc.perform(put("/api/users/{id}", id)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Kostya\",\"surname\":\"Kostya\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Kostya"));

        //assert: DB updated
        assertThat(userRepository.findById(id)).isPresent();
        assertThat(userRepository.findById(id).orElseThrow().getName()).isEqualTo("Kostya");

        //DELETE-204
        mockMvc.perform(delete("/api/users/{id}", id)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());

        //assert: removed from DB and cache
        assertThat(userRepository.findById(id)).isEmpty();
        assertThat(usersCache.get(id)).isNull();
    }

    //CREATE-201 with active
    @Test
    void createUser_withoutActiveShouldDefaultToTrue() throws Exception {
        UserCreateRequest request = createRequest();
        request.setActive(null);

        mockMvc.perform(post("/api/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.active").value(true));
    }

    //error cases
    //POST-409
    @Test
    void createUser_shouldReturn409WhenEmailDuplicate() throws Exception {
        //CREATE-201
        createUser(createRequest());

        //POST duplicate-409
        mockMvc.perform(post("/api/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createRequest())))
                .andExpect(status().isConflict());
    }

    //GET-404
    @Test
    void getUser_shouldReturn404WhenNotFound() throws Exception {
        mockMvc.perform(get("/api/users/{id}", 2)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNotFound());
    }

    //POST-400
    @Test
    void createUser_shouldReturn400WhenValidationFails() throws Exception {
        mockMvc.perform(post("/api/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\",\"surname\":\"\",\"email\":\"bad\"}"))
                .andExpect(status().isBadRequest());
    }

    //GET all-200
    @Test
    void getAll_shouldReturnPagedUsers() throws Exception {
        UserCreateRequest second = createRequest();
        second.setEmail("second@example.com");
        createUser(second);

        //GET all-200
        mockMvc.perform(get("/api/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("page", "0")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    //GET filter by name-200
    @Test
    void getAll_shouldFilterByName() throws Exception {
        UserCreateRequest second = createRequest();
        second.setName("Ivan");
        second.setEmail("ivan@example.com");
        createUser(second);

        //GET filter-200
        mockMvc.perform(get("/api/users").param("name", "Ivan")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].name").value("Ivan"));
    }

    //GET filter by surname-200
    @Test
    void getAll_shouldFilterBySurname() throws Exception {
        UserCreateRequest second = createRequest();
        second.setSurname("Petrov");
        second.setEmail("petrov@example.com");
        createUser(second);

        //GET filter-200
        mockMvc.perform(get("/api/users").param("surname", "Petrov")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].surname").value("Petrov"));
    }

    //UPDATE-200
    @Test
    void updateUser_shouldReturn200() throws Exception {
        //UPDATE-200
        mockMvc.perform(put("/api/users/{id}", this.userId)
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Updated\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Updated"));
    }

    //UPDATE-404
    @Test
    void updateUser_shouldReturn404WhenNotFound() throws Exception {
        mockMvc.perform(put("/api/users/{id}", 2)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"New\"}"))
                .andExpect(status().isNotFound());
    }

    //UPDATE email conflict-409
    @Test
    void updateUser_shouldReturn409WhenEmailTaken() throws Exception {
        //CREATE user2-201
        UserCreateRequest second = createRequest();
        second.setEmail("second@example.com");
        createUser(second);

        //UPDATE user1 with user2 email-409
        mockMvc.perform(put("/api/users/{id}", this.userId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"second@example.com\"}"))
                .andExpect(status().isConflict());
    }

    //ACTIVATE-204
    @Test
    void activateUser_shouldReturn204() throws Exception {
        //DEACTIVATE-204
        mockMvc.perform(patch("/api/users/{id}/deactivate", this.userId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());

        //ACTIVATE-204
        mockMvc.perform(patch("/api/users/{id}/activate", this.userId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());

        //GET after activate-200
        mockMvc.perform(get("/api/users/{id}", this.userId)
                .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));
    }

    //DEACTIVATE-204
    @Test
    void deactivateUser_shouldReturn204() throws Exception {
        //DEACTIVATE-204
        mockMvc.perform(patch("/api/users/{id}/deactivate", this.userId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());

        //GET after deactivate-200
        mockMvc.perform(get("/api/users/{id}", this.userId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
    }

    //ACTIVATE-404
    @Test
    void activateUser_shouldReturn404WhenNotFound() throws Exception {
        mockMvc.perform(patch("/api/users/{id}/activate", 9)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNotFound());
    }

    //DEACTIVATE-404
    @Test
    void deactivateUser_shouldReturn404WhenNotFound() throws Exception {
        mockMvc.perform(patch("/api/users/{id}/deactivate", 9)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNotFound());
    }

    //PATCH status-deactivate
    @Test
    void updateUserStatus_shouldDeactivate() throws Exception {
        mockMvc.perform(patch("/api/users/{id}/status", this.userId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/users/{id}", this.userId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
    }

    //PATCH status to activate
    @Test
    void updateUserStatus_shouldActivate() throws Exception {
        //first activate
        mockMvc.perform(patch("/api/users/{id}/status", this.userId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isNoContent());

        //than activate
        mockMvc.perform(patch("/api/users/{id}/status", this.userId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":true}"))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/users/{id}", this.userId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));
    }

    //PATCH status-404
    @Test
    void updateUserStatus_shouldReturn404WhenNotFound() throws Exception {
        mockMvc.perform(patch("/api/users/{id}/status", 9999)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":true}"))
                .andExpect(status().isNotFound());
    }

    //PATCH status-400(active-null)
    @Test
    void updateUserStatus_shouldReturn400WhenActiveIsNull() throws Exception {
        mockMvc.perform(patch("/api/users/{id}/status", this.userId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    //negative security
    @Test
    void getUser_withoutTokenReturns401() throws Exception {
        mockMvc.perform(get("/api/users/{id}", 1))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void getUser_withUserTokenOnAnotherIdReturns403() throws Exception {
        //id=999 is not user's
        mockMvc.perform(get("/api/users/{id}", 999)
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void getAllUsers_withUserTokenReturns403() throws Exception {
        mockMvc.perform(get("/api/users")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void createUser_withUserTokenReturns403() throws Exception {
        mockMvc.perform(post("/api/users")
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createRequest())))
                .andExpect(status().isForbidden());
    }
}
