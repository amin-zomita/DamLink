package com.damlink.stock.exception;

import com.damlink.stock.domain.BloodUnit;
import org.junit.jupiter.api.Test;
import org.springframework.data.mapping.PropertyPath;
import org.springframework.data.mapping.PropertyReferenceException;
import org.springframework.http.ProblemDetail;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/** Filet du tri : PropertyReferenceException n'est levée par aucune requête actuelle, d'où le test unitaire. */
class GlobalExceptionHandlerTest {

    @Test
    void propertyReferenceException_returns400ValidationErrorOnSort() {
        PropertyReferenceException ex = catchThrowableOfType(PropertyReferenceException.class,
                () -> PropertyPath.from("foo", BloodUnit.class));

        ProblemDetail pd = new GlobalExceptionHandler().unknownSortProperty(ex);

        assertThat(pd.getStatus()).isEqualTo(400);
        assertThat(pd.getProperties()).containsEntry("code", "VALIDATION_ERROR")
                .containsEntry("errors", List.of(Map.of("field", "sort", "message", "tri non pris en charge : foo")));
    }
}
