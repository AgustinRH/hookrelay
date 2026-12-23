package me.agustinrh.hookrelay.domain;

public enum DeliveryStatus {
    PENDING,
    DELIVERING,
    RETRY_SCHEDULED,
    SUCCEEDED,
    DLQ
}
