package com.auction.model;

/**
 * Vong doi phien dau gia:
 * SCHEDULED -> ACTIVE -> CLOSED
 *      \-----> CANCELLED (khi chua dong)
 */
public enum AuctionStatus {
    SCHEDULED,  // da tao, cho den gio bat dau
    ACTIVE,     // dang dien ra, nhan bid
    CLOSED,     // da ket thuc (co hoac khong co nguoi thang)
    CANCELLED   // bi huy
}
