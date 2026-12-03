package com.auction.client.network;

import com.auction.common.protocol.Response;

/** Nhận các thông báo Server gửi chủ động, ví dụ BID_UPDATED. */
public interface MessageListener {
    void onMessage(Response response);
}
