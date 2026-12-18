package com.auction.common.exception;

public class PermissionDeniedException extends AuctionException {
    private static final long serialVersionUID = 1L;

    public PermissionDeniedException(String message) {
        super(ErrorCode.PERMISSION_DENIED, message);
    }
}