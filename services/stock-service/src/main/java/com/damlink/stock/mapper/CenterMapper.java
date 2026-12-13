package com.damlink.stock.mapper;

import com.damlink.stock.domain.StorageCenter;
import com.damlink.stock.dto.CenterResponse;

public final class CenterMapper {

    private CenterMapper() {
    }

    public static CenterResponse toResponse(StorageCenter center) {
        return new CenterResponse(center.getId(), center.getCode(), center.getName(), center.getCity(),
                center.getLatitude(), center.getLongitude(), center.isActive());
    }
}
