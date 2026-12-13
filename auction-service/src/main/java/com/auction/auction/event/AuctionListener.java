package com.auction.auction.event;

import com.auction.common.model.AuctionUpdate;

public interface AuctionListener {
    void onAuctionUpdated(AuctionUpdate update);
}

