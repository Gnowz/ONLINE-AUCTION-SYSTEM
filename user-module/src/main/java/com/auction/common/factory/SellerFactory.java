package com.auction.common.factory;

import com.auction.common.model.Seller;

public class SellerFactory extends UserFactory {
  public Seller createUser(int userId, String username, String password) {
    return new Seller(userId, username, password);
  }
}
