package com.auction.common.protocol;

/** Các lệnh Client có thể gửi cho Server. */
public enum CommandType {
    LOGIN,
    REGISTER,
    LOGOUT,
    GET_AUCTIONS,
    CREATE_PRODUCT,
    PLACE_BID
}
