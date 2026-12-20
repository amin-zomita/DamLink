package com.damlink.lab.exception;

import com.damlink.lab.domain.Analysis;
import org.junit.jupiter.api.Test;
import org.springframework.data.mapping.PropertyPath;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Filet de sécurité : la liste blanche du service empêche normalement d'atteindre ce cas. */
class GlobalExceptionHandlerTest {

    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new UnknownPropertyController())
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    void propertyReferenceException_returns400OnSort() throws Exception {
        mvc.perform(get("/unknown-property"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("sort"))
                .andExpect(jsonPath("$.errors[0].message").value("tri impossible sur la propriété « foo »"));
    }

    @RestController
    static class UnknownPropertyController {

        @GetMapping("/unknown-property")
        String fail() {
            return PropertyPath.from("foo", Analysis.class).toDotPath();
        }
    }
}
