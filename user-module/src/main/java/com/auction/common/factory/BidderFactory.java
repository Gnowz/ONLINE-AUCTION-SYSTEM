package com.auction.common.factory;

import com.auction.common.model.Bidder;

public class BidderFactory extends UserFactory {
  public Bidder createUser(int userId, String username, String password) {
    return new Bidder(userId, username, password);
  }
}
