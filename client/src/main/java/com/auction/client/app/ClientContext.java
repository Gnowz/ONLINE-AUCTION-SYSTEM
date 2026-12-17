package com.auction.client.app;

import com.auction.client.navigation.NavigationManager;
import com.auction.client.network.AuctionApiClient;
import com.auction.client.session.SessionManager;

/** Application-scoped dependencies shared by FXML controllers. */
public final class ClientContext {
    private static ClientContext instance;

    private final AuctionApp app;
    private final AuctionApiClient api;
    private final SessionManager session;
    private final NavigationManager navigation;

    public ClientContext(AuctionApp app, AuctionApiClient api, SessionManager session) {
        this.app = app;
        this.api = api;
        this.session = session;
        this.navigation = new NavigationManager();
    }

    public static void install(ClientContext context) { instance = context; }
    public static ClientContext get() {
        if (instance == null) throw new IllegalStateException("Client context is not initialized.");
        return instance;
    }

    public AuctionApp app() { return app; }
    public AuctionApiClient api() { return api; }
    public SessionManager session() { return session; }
    public NavigationManager navigation() { return navigation; }
}
