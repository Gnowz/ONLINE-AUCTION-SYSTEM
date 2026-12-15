package com.auction.common.protocol;

/** Commands shared by the JavaFX client and server. */
public enum CommandType {
    LOGIN, REGISTER, LOGOUT,
    GET_AUCTIONS, CREATE_AUCTION,
    CREATE_PRODUCT, UPDATE_PRODUCT, DELETE_PRODUCT,
    PLACE_BID, GET_BID_HISTORY
}
