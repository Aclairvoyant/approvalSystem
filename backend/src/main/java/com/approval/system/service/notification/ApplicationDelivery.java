package com.approval.system.service.notification;

/** Immutable template inputs, so later retries send the same decision, names and title. */
public record ApplicationDelivery(Kind kind, String applicant, String approver, String title, String detail) {
    public enum Kind { SUBMITTED, APPROVED, REJECTED }
}
