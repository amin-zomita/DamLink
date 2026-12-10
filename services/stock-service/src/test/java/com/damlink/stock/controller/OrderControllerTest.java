package com.damlink.stock.controller;

import com.damlink.stock.domain.BloodGroup;
import com.damlink.stock.domain.HospitalOrder;
import com.damlink.stock.domain.StorageCenter;
import com.damlink.stock.repository.HospitalOrderRepository;
import com.damlink.stock.support.DbFixture;
import com.damlink.stock.support.ServiceIntegrationTest;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.web.servlet.MockMvc;

import static com.damlink.stock.controller.UnitControllerTest.as;
import static com.damlink.stock.controller.UnitControllerTest.hospital;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** /api/v1/orders : création, propriété, automate, codes du contrat (H2, jetons jwt()). */
@ServiceIntegrationTest
class OrderControllerTest {

    private static final String ORDERS = "/api/v1/orders";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ApplicationContext context;
    @Autowired
    private HospitalOrderRepository orderRepository;

    private DbFixture db;
    private StorageCenter center;

    @BeforeEach
    void setUp() {
        db = new DbFixture(context);
        db.clear();
        center = db.center("CNTS-TUNIS", true);
        db.available(center, BloodGroup.O_NEG, 20);
        db.available(center, BloodGroup.O_NEG, 4);
        db.available(center, BloodGroup.O_NEG, 9);
    }

    private String order(String bloodGroup, int quantity, Long centerId) {
        return "{\"bloodGroup\":\"" + bloodGroup + "\",\"productType\":\"RED_CELLS\",\"quantity\":" + quantity
                + ",\"urgency\":\"URGENT\"" + (centerId == null ? "" : ",\"centerId\":" + centerId) + ",\"note\":\"Bloc 3\"}";
    }

    @Test
    void create_withoutToken_returns401() throws Exception {
        mvc.perform(post(ORDERS).contentType(APPLICATION_JSON).content(order("O_NEG", 2, center.getId())))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void create_asDonor_returns403() throws Exception {
        mvc.perform(post(ORDERS).with(as("DONOR")).contentType(APPLICATION_JSON).content(order("O_NEG", 2, center.getId())))
                .andExpect(status().isForbidden());
    }

    @Test
    void create_asHospital_returns201WithLocation_andHospitalIdFromClaim() throws Exception {
        String body = mvc.perform(post(ORDERS).with(hospital(1)).contentType(APPLICATION_JSON)
                        .content(order("O_NEG", 2, center.getId())))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", startsWith(ORDERS + "/")))
                .andExpect(jsonPath("$.hospitalId").value(1))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.lines", hasSize(0)))
                .andReturn().getResponse().getContentAsString();
        Integer id = JsonPath.read(body, "$.id");
        HospitalOrder saved = orderRepository.findById(id.longValue()).orElseThrow();
        assertThat(saved.getCreatedBy()).isEqualTo("hospital-sub-1");
    }

    @Test
    void create_withQuantityZero_returns400WithField() throws Exception {
        mvc.perform(post(ORDERS).with(hospital(1)).contentType(APPLICATION_JSON).content(order("O_NEG", 0, center.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("quantity"));
    }

    @Test
    void create_withMalformedJson_returns400MalformedJson() throws Exception {
        mvc.perform(post(ORDERS).with(hospital(1)).contentType(APPLICATION_JSON).content("{\"bloodGroup\":"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_JSON"));
    }

    @Test
    void create_withoutHospitalClaim_returns403HospitalClaimMissing() throws Exception {
        mvc.perform(post(ORDERS).with(as("HOSPITAL")).contentType(APPLICATION_JSON).content(order("O_NEG", 1, center.getId())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("HOSPITAL_CLAIM_MISSING"));
    }

    @Test
    void create_moreThanStock_returns409InsufficientStock() throws Exception {
        mvc.perform(post(ORDERS).with(hospital(1)).contentType(APPLICATION_JSON).content(order("O_NEG", 4, center.getId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));
    }

    @Test
    void create_unknownCenter_returns400OnCenterId() throws Exception {
        mvc.perform(post(ORDERS).with(hospital(1)).contentType(APPLICATION_JSON).content(order("O_NEG", 1, 999999L)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("centerId"));
    }

    @Test
    void search_hospitalSeesOnlyItsOrders_stockManagerSeesAll() throws Exception {
        db.pendingOrder(center, 1, BloodGroup.O_NEG, 1);
        db.pendingOrder(center, 2, BloodGroup.O_NEG, 1);

        mvc.perform(get(ORDERS).param("hospitalId", "2").with(hospital(1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].hospitalId").value(1))
                .andExpect(jsonPath("$.page.totalElements").value(1));
        mvc.perform(get(ORDERS).with(as("STOCK_MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(2));
    }

    @Test
    void get_unknown_returns404_andOtherHospital_returns403() throws Exception {
        HospitalOrder other = db.pendingOrder(center, 2, BloodGroup.O_NEG, 1);

        mvc.perform(get(ORDERS + "/999999").with(as("STOCK_MANAGER")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mvc.perform(get(ORDERS + "/" + other.getId()).with(hospital(1)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void lifecycle_reserveFefo_deliver_thenCancelIsInvalidTransition() throws Exception {
        HospitalOrder order = db.pendingOrder(center, 1, BloodGroup.O_NEG, 2);
        String uri = ORDERS + "/" + order.getId() + "/status";

        mvc.perform(patch(uri).with(as("STOCK_MANAGER")).contentType(APPLICATION_JSON).content("{\"status\":\"RESERVED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESERVED"))
                .andExpect(jsonPath("$.lines", hasSize(2)))
                .andExpect(jsonPath("$.lines[0].expiryDate").value(DbFixture.today().plusDays(4).toString()))
                .andExpect(jsonPath("$.lines[1].expiryDate").value(DbFixture.today().plusDays(9).toString()));
        mvc.perform(patch(uri).with(as("STOCK_MANAGER")).contentType(APPLICATION_JSON).content("{\"status\":\"DELIVERED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERED"))
                .andExpect(jsonPath("$.deliveredAt").isNotEmpty());
        mvc.perform(patch(uri).with(hospital(1)).contentType(APPLICATION_JSON).content("{\"status\":\"CANCELLED\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"));
    }

    @Test
    void reject_withoutReason_returns400OnReason() throws Exception {
        HospitalOrder order = db.pendingOrder(center, 1, BloodGroup.O_NEG, 1);

        mvc.perform(patch(ORDERS + "/" + order.getId() + "/status").with(as("STOCK_MANAGER"))
                        .contentType(APPLICATION_JSON).content("{\"status\":\"REJECTED\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("reason"));
    }

    @Test
    void changeStatus_byAnotherHospital_returns403() throws Exception {
        HospitalOrder order = db.pendingOrder(center, 1, BloodGroup.O_NEG, 1);

        mvc.perform(patch(ORDERS + "/" + order.getId() + "/status").with(hospital(2))
                        .contentType(APPLICATION_JSON).content("{\"status\":\"CANCELLED\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void reserve_moreThanAvailable_returns409_andOrderStaysPending() throws Exception {
        HospitalOrder order = db.pendingOrder(center, 1, BloodGroup.O_NEG, 4);

        mvc.perform(patch(ORDERS + "/" + order.getId() + "/status").with(as("STOCK_MANAGER"))
                        .contentType(APPLICATION_JSON).content("{\"status\":\"RESERVED\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));
        mvc.perform(get(ORDERS + "/" + order.getId()).with(as("STOCK_MANAGER")))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.lines", hasSize(0)));
    }
}
