package com.auction.common.exception;

public class DuplicateResourceException extends AuctionException {
    private static final long serialVersionUID = 1L;

    public DuplicateResourceException(String message) {
        super(ErrorCode.DUPLICATE_RESOURCE, message);
    }
}