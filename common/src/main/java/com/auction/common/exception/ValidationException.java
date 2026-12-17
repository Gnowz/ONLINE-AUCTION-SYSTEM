package com.auction.common.exception;

public class ValidationException extends AuctionException {
    private static final long serialVersionUID = 1L;

    public ValidationException(String message) {
        super(ErrorCode.VALIDATION_ERROR, message);
    }
}