package com.damlink.stock.controller;

import com.damlink.stock.support.DbFixture;
import com.damlink.stock.support.ServiceIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.web.servlet.MockMvc;

import static com.damlink.stock.support.TestJwt.as;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** /api/v1/centers : tout utilisateur authentifié. */
@ServiceIntegrationTest
class CenterControllerTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ApplicationContext context;

    @BeforeEach
    void setUp() {
        DbFixture db = new DbFixture(context);
        db.clear();
        db.center("CNTS-TUNIS", true);
        db.center("CRTS-SFAX", false);
    }

    @Test
    void list_withoutToken_returns401() throws Exception {
        mvc.perform(get("/api/v1/centers")).andExpect(status().isUnauthorized());
    }

    @Test
    void list_anyAuthenticatedUser_returnsAllCentersWithCoordinates() throws Exception {
        mvc.perform(get("/api/v1/centers").with(as("DONOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].code").value("CNTS-TUNIS"))
                .andExpect(jsonPath("$[0].latitude").value(36.8065))
                .andExpect(jsonPath("$[0].longitude").value(10.1815))
                .andExpect(jsonPath("$[1].active").value(false));
    }

    @Test
    void list_openToEveryRole_includingNoBusinessRole() throws Exception {
        for (String role : new String[]{"STOCK_MANAGER", "HOSPITAL", "QUALITY_AGENT", "default-roles-damlink"}) {
            mvc.perform(get("/api/v1/centers").with(as(role))).andExpect(status().isOk());
        }
    }
}
