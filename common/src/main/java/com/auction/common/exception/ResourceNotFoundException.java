package com.auction.common.exception;

public class ResourceNotFoundException extends AuctionException {
    private static final long serialVersionUID = 1L;

    public ResourceNotFoundException(String message) {
        super(ErrorCode.NOT_FOUND, message);
    }
}