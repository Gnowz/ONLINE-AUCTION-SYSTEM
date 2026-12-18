package com.auction.client.component;

import com.auction.client.util.UiUtils;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;

import java.util.function.Consumer;

/**
 * Modal/non-closing dialog wrapper around {@link AuctionDetailPane}.
 * Stays open after accepted manual or automatic bids and cleans up live subscriptions on close.
 */
public final class AuctionDetailDialog {
    private AuctionDetailDialog() {
    }

    public static void show(AuctionData.Entry entry, Consumer<Void> onUpdated) {
        Dialog<Void> dialog = new Dialog<>();
        dialog.setTitle("Lot Details — " + UiUtils.value(entry.product(), "name"));
        dialog.setHeaderText(null);
        dialog.setResizable(true);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        UiUtils.styleDialog(dialog.getDialogPane());

        AuctionDetailPane detailPane = new AuctionDetailPane(entry, onUpdated);
        dialog.getDialogPane().setContent(detailPane);
        dialog.getDialogPane().setPrefSize(860, 710);
        dialog.setOnHidden(event -> detailPane.close());
        dialog.showAndWait();
    }
}
