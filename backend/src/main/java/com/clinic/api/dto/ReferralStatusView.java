package com.clinic.api.dto;

public record ReferralStatusView(Referral record, String status) {
    public record Referral(String externalRequestId, String visitorType) {}
}

