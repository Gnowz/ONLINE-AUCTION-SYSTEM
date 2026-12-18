package com.auction.client.app;

/**
 * Non-Application launcher entry point required when launching JavaFX 25 from a
 * packaged classpath JAR or jpackage native launcher without module-info.java.
 */
public final class AuctionClientLauncher {
    private AuctionClientLauncher() {
    }

    public static void main(String[] args) {
        AuctionApp.main(args);
    }
}
