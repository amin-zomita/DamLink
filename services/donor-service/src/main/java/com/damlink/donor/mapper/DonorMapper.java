package com.damlink.donor.mapper;

import com.damlink.donor.domain.Deferral;
import com.damlink.donor.domain.Donor;
import com.damlink.donor.dto.CreateDonorRequest;
import com.damlink.donor.dto.DeferralResponse;
import com.damlink.donor.dto.DonorResponse;

public final class DonorMapper {

    private DonorMapper() {}

    public static Donor toEntity(CreateDonorRequest request) {
        Donor donor = new Donor();
        donor.setFullName(request.fullName());
        donor.setEmail(request.email());
        donor.setCin(request.cin());
        donor.setBloodGroup(request.bloodGroup());
        donor.setCity(request.city());
        donor.setLatitude(request.latitude());
        donor.setLongitude(request.longitude());
        return donor;
    }

    public static DonorResponse toResponse(Donor d) {
        return new DonorResponse(d.getId(), d.getFullName(), d.getEmail(), d.getCin(),
                d.getBloodGroup(), d.getCity(), d.getLatitude(), d.getLongitude(),
                d.getLastDonationDate(), d.getNextEligibleDate(), d.getStatus());
    }

    public static DeferralResponse toResponse(Deferral f) {
        return new DeferralResponse(f.getId(), f.getDonor().getId(), f.getReason(),
                f.getStartDate(), f.getEndDate(), f.isPermanent());
    }
}