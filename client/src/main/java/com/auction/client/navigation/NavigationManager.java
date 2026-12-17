package com.auction.client.navigation;

import com.auction.client.controller.MainController;

/** Keeps page switching in one place. */
public final class NavigationManager {
    private MainController mainController;

    public void attach(MainController controller) { this.mainController = controller; }
    public void show(String page) {
        if (mainController == null) throw new IllegalStateException("Main layout is not ready.");
        mainController.showPage(page);
    }
}
