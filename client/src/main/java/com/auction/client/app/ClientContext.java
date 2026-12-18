package com.auction.client.app;

import com.auction.client.config.AppConfig;
import com.auction.client.config.AppConfigService;
import com.auction.client.navigation.NavigationManager;
import com.auction.client.network.AuctionApiClient;
import com.auction.client.session.SessionManager;

/** Application-scoped dependencies shared by FXML controllers and dialogs. */
public final class ClientContext {
    private static volatile ClientContext instance;

    private final AuctionApp app;
    private final AuctionApiClient api;
    private final SessionManager session;
    private final NavigationManager navigation;
    private final AppConfigService configService;
    private volatile AppConfig config;

    public ClientContext(AuctionApp app, AuctionApiClient api, SessionManager session) {
        this(app, api, session, new AppConfigService(), AppConfig.defaults());
    }

    public ClientContext(AuctionApp app, AuctionApiClient api, SessionManager session,
                         AppConfigService configService, AppConfig config) {
        this.app = app;
        this.api = api;
        this.session = session;
        this.navigation = new NavigationManager();
        this.configService = configService == null ? new AppConfigService() : configService;
        this.config = config == null ? AppConfig.defaults() : config;
    }

    public static void install(ClientContext context) {
        instance = context;
    }

    public static boolean isInitialized() {
        return instance != null;
    }

    public static ClientContext get() {
        ClientContext current = instance;
        if (current == null) {
            throw new IllegalStateException("Client context is not initialized.");
        }
        return current;
    }

    public AuctionApp app() {
        return app;
    }

    public AuctionApiClient api() {
        return api;
    }

    public SessionManager session() {
        return session;
    }

    public NavigationManager navigation() {
        return navigation;
    }

    public AppConfigService configService() {
        return configService;
    }

    public AppConfig config() {
        return config;
    }

    public void updateConfig(AppConfig updated) {
        if (updated != null) {
            this.config = updated;
        }
    }
}
