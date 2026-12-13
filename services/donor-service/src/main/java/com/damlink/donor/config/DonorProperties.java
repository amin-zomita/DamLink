package com.damlink.donor.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "damlink.donor")
public record DonorProperties(@DefaultValue("56") int minDaysBetweenDonations) {}