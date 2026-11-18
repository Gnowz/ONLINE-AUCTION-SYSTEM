package com.auction.common.exception;

public class AuthenticationException extends AuctionException {
    private static final long serialVersionUID = 1L;

    public AuthenticationException(String message) {
        super(ErrorCode.INVALID_CREDENTIALS, message);
    }
}