package com.damlink.geo.domain;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/** List<BloodGroup> ↔ texte "A_POS,A_NEG,O_POS,O_NEG" (contrat §2, compatibleGroups : jamais filtré en SQL). */
@Converter
public class BloodGroupListConverter implements AttributeConverter<List<BloodGroup>, String> {

    @Override
    public String convertToDatabaseColumn(List<BloodGroup> groups) {
        return groups == null ? null : groups.stream().map(Enum::name).collect(Collectors.joining(","));
    }

    @Override
    public List<BloodGroup> convertToEntityAttribute(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        return Arrays.stream(value.split(",")).map(String::trim).map(BloodGroup::valueOf).toList();
    }
}
