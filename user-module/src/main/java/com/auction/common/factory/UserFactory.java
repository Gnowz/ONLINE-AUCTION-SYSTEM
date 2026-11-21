package com.auction.common.factory;

import com.auction.common.model.User;

public abstract class UserFactory {
  public abstract User createUser(int userId, String username, String password);
}
