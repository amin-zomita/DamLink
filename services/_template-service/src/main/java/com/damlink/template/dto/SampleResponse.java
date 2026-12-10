package com.damlink.template.dto;

import java.time.Instant;

public record SampleResponse(Long id, String name, String description, Instant createdAt) {
}
