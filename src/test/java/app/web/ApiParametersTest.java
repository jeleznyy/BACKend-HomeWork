package app.web;

import app.model.AccountRole;
import app.repository.InMemoryRentalRepository;
import app.security.AccountPrincipal;
import app.service.RentalService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ApiParametersTest {
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        var service = new RentalService(new InMemoryRentalRepository());
        var admin = new AccountPrincipal(1, "admin", "", AccountRole.ADMIN);
        service.createBike(admin.access(), "City, blue");
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(admin, null, admin.getAuthorities()));
        mvc = MockMvcBuilders.standaloneSetup(new BikeController(service), new CustomerController(service))
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .setControllerAdvice(new ApiErrors())
                .addInterceptors(new WebConfig.QueryParameters())
                .build();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void knownFiltersAreBoundWithoutChangingTheText() throws Exception {
        mvc.perform(get("/bikes").param("model", "City, blue").param("available", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].model").value("City, blue"));
    }

    @Test
    void bothBikeListsUseTheSameStrictAvailabilityFilter() throws Exception {
        for (String path : new String[]{"/bikes", "/bikes/with-customers"}) {
            mvc.perform(get(path).param("available", "true").param("model", "City, blue"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].model").value("City, blue"));
            mvc.perform(get(path).param("available", "false"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$").isEmpty());
            mvc.perform(get(path).param("available", "TRUE")).andExpect(status().isBadRequest());
            mvc.perform(get(path).param("available", "1")).andExpect(status().isBadRequest());
            mvc.perform(get(path).param("available", "true", "false")).andExpect(status().isBadRequest());
        }
    }

    @Test
    void invalidIdsAndAvailabilityAreBadRequests() throws Exception {
        mvc.perform(get("/bikes/0")).andExpect(status().isBadRequest());
        mvc.perform(get("/customers/abc")).andExpect(status().isBadRequest());
        mvc.perform(get("/bikes").param("available", "yes")).andExpect(status().isBadRequest());
    }

    @Test
    void rejectsUnknownRepeatedAndBlankParameters() throws Exception {
        mvc.perform(get("/bikes").param("color", "red")).andExpect(status().isBadRequest());
        mvc.perform(get("/customers").param("name", "Anna", "Ivan")).andExpect(status().isBadRequest());
        mvc.perform(get("/bikes/with-customers").param("model", " ")).andExpect(status().isBadRequest());
        mvc.perform(get("/bikes/1").param("model", "City")).andExpect(status().isBadRequest());
    }
}
