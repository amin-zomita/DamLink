package com.damlink.template.mapper;

import com.damlink.template.domain.Sample;
import com.damlink.template.dto.CreateSampleRequest;
import com.damlink.template.dto.SampleResponse;

/** Conversion entité <-> DTO : une entité n'est jamais renvoyée par un contrôleur. */
public final class SampleMapper {

    private SampleMapper() {
    }

    public static Sample toEntity(CreateSampleRequest request) {
        return new Sample(request.name(), request.description());
    }

    public static SampleResponse toResponse(Sample sample) {
        return new SampleResponse(sample.getId(), sample.getName(), sample.getDescription(), sample.getCreatedAt());
    }
}
