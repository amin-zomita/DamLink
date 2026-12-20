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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.web.servlet.MockMvc;

import static com.damlink.stock.support.TestJwt.as;
import static com.damlink.stock.support.TestJwt.hospital;
import static com.damlink.stock.support.TestJwt.hospitalAsString;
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

    /** Liste blanche des tris (contrat §4) : toute autre propriété, même portée par l'entité, donne 400 et jamais 500. */
    @ParameterizedTest
    @ValueSource(strings = {"foo", "foo.bar", "version", "createdBy", "lines", "id,asc,ignorecase"})
    void search_withUnsupportedSort_returns400OnSort(String sort) throws Exception {
        mvc.perform(get(ORDERS).param("sort", sort).with(as("STOCK_MANAGER")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors", hasSize(1)))
                .andExpect(jsonPath("$.errors[0].field").value("sort"))
                .andExpect(jsonPath("$.errors[0].message").isNotEmpty());
    }

    @Test
    void search_withOneUnsupportedSortAmongSeveral_returns400OnSort() throws Exception {
        mvc.perform(get(ORDERS).param("sort", "status,asc", "foo,desc").with(as("STOCK_MANAGER")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("sort"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"id", "hospitalId", "centerId", "bloodGroup", "productType", "quantity", "urgency", "status",
            "statusReason", "note", "createdAt",
            "reservedAt", "deliveredAt", "updatedAt"})
    void search_withSupportedSort_returns200(String property) throws Exception {
        db.pendingOrder(center, 1, BloodGroup.O_NEG, 1);
        db.pendingOrder(center, 2, BloodGroup.A_POS, 2);

        mvc.perform(get(ORDERS).param("sort", property + ",desc").with(as("STOCK_MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)));
    }

    @Test
    void search_withoutSort_returnsMostRecentFirst() throws Exception {
        HospitalOrder recent = db.pendingOrder(center, 1, BloodGroup.O_NEG, 1);
        HospitalOrder old = db.pendingOrder(center, 1, BloodGroup.O_NEG, 1);
        old.setCreatedAt(recent.getCreatedAt().minusSeconds(3600));
        orderRepository.save(old);

        mvc.perform(get(ORDERS).with(as("STOCK_MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(recent.getId()))
                .andExpect(jsonPath("$.content[1].id").value(old.getId()));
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

    // --- Matrice de sécurité (contrat §4) ---

    @Test
    void search_securityMatrix_401_403Donor_200HospitalAndManager() throws Exception {
        mvc.perform(get(ORDERS)).andExpect(status().isUnauthorized());
        mvc.perform(get(ORDERS).with(as("DONOR"))).andExpect(status().isForbidden());
        mvc.perform(get(ORDERS).with(as("QUALITY_AGENT"))).andExpect(status().isForbidden());
        mvc.perform(get(ORDERS).with(hospital(1))).andExpect(status().isOk());
        mvc.perform(get(ORDERS).with(as("STOCK_MANAGER"))).andExpect(status().isOk());
    }

    @Test
    void get_securityMatrix_401_403Donor_200OwnerAndManager_403OtherHospital() throws Exception {
        HospitalOrder order = db.pendingOrder(center, 1, BloodGroup.O_NEG, 1);
        String uri = ORDERS + "/" + order.getId();

        mvc.perform(get(uri)).andExpect(status().isUnauthorized());
        mvc.perform(get(uri).with(as("DONOR"))).andExpect(status().isForbidden());
        mvc.perform(get(uri).with(hospital(1))).andExpect(status().isOk()).andExpect(jsonPath("$.hospitalId").value(1));
        mvc.perform(get(uri).with(hospitalAsString("1"))).andExpect(status().isOk());
        mvc.perform(get(uri).with(as("STOCK_MANAGER"))).andExpect(status().isOk());
        mvc.perform(get(uri).with(hospital(2))).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(get(uri).with(hospitalAsString("2"))).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(get(uri).with(as("HOSPITAL"))).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("HOSPITAL_CLAIM_MISSING"));
    }

    @Test
    void create_asStockManager_returns403_andWithStringClaim_returns201() throws Exception {
        mvc.perform(post(ORDERS).with(as("STOCK_MANAGER")).contentType(APPLICATION_JSON).content(order("O_NEG", 1, center.getId())))
                .andExpect(status().isForbidden());
        mvc.perform(post(ORDERS).with(hospitalAsString("1")).contentType(APPLICATION_JSON).content(order("O_NEG", 1, center.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.hospitalId").value(1));
    }

    @Test
    void create_hospitalIdInBodyIsIgnored_claimWins() throws Exception {
        String body = "{\"bloodGroup\":\"O_NEG\",\"productType\":\"RED_CELLS\",\"quantity\":1,\"urgency\":\"NORMAL\","
                + "\"centerId\":" + center.getId() + ",\"hospitalId\":2}";
        mvc.perform(post(ORDERS).with(hospital(1)).contentType(APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.hospitalId").value(1));
    }

    @Test
    void search_hospital2_neverSeesOrdersOfHospital1_evenWithFilter() throws Exception {
        db.pendingOrder(center, 1, BloodGroup.O_NEG, 1);
        db.pendingOrder(center, 1, BloodGroup.O_NEG, 2);

        mvc.perform(get(ORDERS).param("hospitalId", "1").with(hospital(2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(0));
        mvc.perform(get(ORDERS).with(hospitalAsString("1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(2));
        mvc.perform(get(ORDERS).with(as("HOSPITAL")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("HOSPITAL_CLAIM_MISSING"));
    }

    @Test
    void changeStatus_securityMatrix() throws Exception {
        HospitalOrder order = db.pendingOrder(center, 1, BloodGroup.O_NEG, 1);
        String uri = ORDERS + "/" + order.getId() + "/status";
        String cancel = "{\"status\":\"CANCELLED\"}";

        mvc.perform(patch(uri).contentType(APPLICATION_JSON).content(cancel)).andExpect(status().isUnauthorized());
        mvc.perform(patch(uri).with(as("DONOR")).contentType(APPLICATION_JSON).content(cancel)).andExpect(status().isForbidden());
        // HOSPITAL propriétaire : seulement CANCELLED
        mvc.perform(patch(uri).with(hospital(1)).contentType(APPLICATION_JSON).content("{\"status\":\"RESERVED\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        // STOCK_MANAGER vers CANCELLED : transition absente de son automate
        mvc.perform(patch(uri).with(as("STOCK_MANAGER")).contentType(APPLICATION_JSON).content(cancel))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"));
        // Autre hôpital : 403
        mvc.perform(patch(uri).with(hospitalAsString("2")).contentType(APPLICATION_JSON).content(cancel))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        // Propriétaire, claim en chaîne : 200
        mvc.perform(patch(uri).with(hospitalAsString("1")).contentType(APPLICATION_JSON).content(cancel))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void changeStatus_stockManagerReserve_returns200() throws Exception {
        HospitalOrder order = db.pendingOrder(center, 1, BloodGroup.O_NEG, 1);
        mvc.perform(patch(ORDERS + "/" + order.getId() + "/status").with(as("STOCK_MANAGER"))
                        .contentType(APPLICATION_JSON).content("{\"status\":\"RESERVED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESERVED"));
    }
}
