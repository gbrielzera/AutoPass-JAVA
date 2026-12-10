package com.autopass.modules.vehicle;

import com.autopass.support.IntegrationTestBase;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class VehicleTagFlowIntegrationTest extends IntegrationTestBase {

    private static String vehicleJson(String plate) {
        return "{\"plate\":\"" + plate + "\",\"model\":\"Gol\",\"brand\":\"VW\",\"color\":\"Prata\","
                + "\"vehicleType\":\"CAR\"}";
    }

    private static String statusJson(String status) {
        return "{\"status\":\"" + status + "\"}";
    }

    private long createVehicle(String token, String plate) throws Exception {
        String body = mockMvc.perform(withJson(post("/api/v1/vehicles"), token, vehicleJson(plate)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private long associateTag(String token, long vehicleId, String code) throws Exception {
        String body = mockMvc.perform(withJson(post("/api/v1/vehicles/" + vehicleId + "/tags"), token,
                        "{\"code\":\"" + code + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    @Test
    void ownerManagesVehicleAndTagLifecycle() throws Exception {
        String driver = newDriverToken();
        String admin = adminToken();

        long vehicleId = createVehicle(driver, "mrc-2e45");
        mockMvc.perform(withToken(get("/api/v1/vehicles/" + vehicleId), driver))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plate").value("MRC2E45"));

        long tagId = associateTag(driver, vehicleId, "tag-life-0001");

        // A second tag cannot be attached while the first one is ACTIVE.
        mockMvc.perform(withJson(post("/api/v1/vehicles/" + vehicleId + "/tags"), driver,
                        "{\"code\":\"TAG-LIFE-0002\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("VEHICLE_ALREADY_HAS_TAG"));

        // Admin blocks; the owner can no longer touch it nor bypass it with a new tag.
        mockMvc.perform(withJson(patch("/api/v1/tags/" + tagId + "/status"), admin, statusJson("BLOCKED")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BLOCKED"));
        mockMvc.perform(withJson(patch("/api/v1/tags/" + tagId + "/status"), driver, statusJson("ACTIVE")))
                .andExpect(status().isForbidden());
        mockMvc.perform(withJson(post("/api/v1/vehicles/" + vehicleId + "/tags"), driver,
                        "{\"code\":\"TAG-LIFE-0003\"}"))
                .andExpect(status().isConflict());

        // Admin unblocks; the owner can deactivate it and then attach a new one.
        mockMvc.perform(withJson(patch("/api/v1/tags/" + tagId + "/status"), admin, statusJson("ACTIVE")))
                .andExpect(status().isOk());
        mockMvc.perform(withJson(patch("/api/v1/tags/" + tagId + "/status"), driver, statusJson("INACTIVE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INACTIVE"))
                .andExpect(jsonPath("$.deactivatedAt").isNotEmpty());
        associateTag(driver, vehicleId, "TAG-LIFE-0004");

        // The old tag cannot be reactivated while the new one is ACTIVE.
        mockMvc.perform(withJson(patch("/api/v1/tags/" + tagId + "/status"), driver, statusJson("ACTIVE")))
                .andExpect(status().isConflict());
    }

    @Test
    void usersCannotSeeOrUseEachOthersResources() throws Exception {
        String owner = newDriverToken();
        String intruder = newDriverToken();
        long vehicleId = createVehicle(owner, "OWN1A23");
        long tagId = associateTag(owner, vehicleId, "TAG-OWN-0001");

        mockMvc.perform(withToken(get("/api/v1/vehicles/" + vehicleId), intruder))
                .andExpect(status().isNotFound());
        mockMvc.perform(withToken(delete("/api/v1/vehicles/" + vehicleId), intruder))
                .andExpect(status().isNotFound());
        mockMvc.perform(withToken(get("/api/v1/tags/" + tagId), intruder))
                .andExpect(status().isNotFound());
        mockMvc.perform(withJson(post("/api/v1/vehicles/" + vehicleId + "/tags"), intruder,
                        "{\"code\":\"TAG-INTRUDER-1\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(withToken(get("/api/v1/vehicles"), intruder))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void duplicatePlateAndInvalidPlateAreRejected() throws Exception {
        String first = newDriverToken();
        String second = newDriverToken();
        createVehicle(first, "DUP1B23");

        mockMvc.perform(withJson(post("/api/v1/vehicles"), second, vehicleJson("DUP-1B23")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("PLATE_ALREADY_EXISTS"));
        mockMvc.perform(withJson(post("/api/v1/vehicles"), second, vehicleJson("12345")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"));
    }

    @Test
    void deactivatedVehicleCannotReceiveTags() throws Exception {
        String driver = newDriverToken();
        long vehicleId = createVehicle(driver, "OFF1C23");

        mockMvc.perform(withToken(delete("/api/v1/vehicles/" + vehicleId), driver))
                .andExpect(status().isNoContent());
        mockMvc.perform(withJson(post("/api/v1/vehicles/" + vehicleId + "/tags"), driver,
                        "{\"code\":\"TAG-OFF-0001\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("VEHICLE_INACTIVE"));
    }

    @Test
    void administratorsDoNotUseDriverEndpoints() throws Exception {
        mockMvc.perform(withToken(get("/api/v1/vehicles"), adminToken()))
                .andExpect(status().isForbidden());
    }

    @Test
    void databaseRejectsTwoActiveTagsForTheSameVehicle() throws Exception {
        String driver = newDriverToken();
        long vehicleId = createVehicle(driver, "DBC1D23");
        String insert = "INSERT INTO tags (code, vehicle_id, status, created_at) VALUES (?, ?, ?, NOW(6))";

        jdbc.update(insert, "RAW-ACTIVE-001", vehicleId, "ACTIVE");
        jdbc.update(insert, "RAW-INACTIVE-01", vehicleId, "INACTIVE");

        assertThatThrownBy(() -> jdbc.update(insert, "RAW-ACTIVE-002", vehicleId, "ACTIVE"))
                .isInstanceOf(DataIntegrityViolationException.class);
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM tags WHERE vehicle_id = ?", Integer.class,
                vehicleId);
        assertThat(count).isEqualTo(2);
    }
}
