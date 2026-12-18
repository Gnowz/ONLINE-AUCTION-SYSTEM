package com.auction.client.controller;

import com.auction.common.protocol.Response;

/**
 * Implemented by main workspace page controllers so live server push events update
 * data smoothly in place without reloading FXML or losing user filter/scroll state.
 */
public interface RefreshableView {
    void onRealtimeEvent(Response event);
}
