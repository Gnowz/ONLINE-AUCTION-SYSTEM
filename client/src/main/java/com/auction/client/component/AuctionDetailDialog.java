package com.auction.client.component;

import com.auction.client.app.ClientContext;
import com.auction.client.util.UiUtils;
import com.google.gson.JsonObject;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.control.ButtonType;
import com.google.gson.JsonArray;

import java.math.BigDecimal;
import java.util.function.Consumer;

public final class AuctionDetailDialog {
    private AuctionDetailDialog() { }

    public static void show(AuctionData.Entry entry, Consumer<Void> onUpdated) {
        Dialog<Void> dialog = new Dialog<>();
        dialog.setTitle("Auction details");
        dialog.setHeaderText(null);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        dialog.getDialogPane().getStylesheets().add(AuctionDetailDialog.class.getResource(
                "/com/auction/client/css/app.css").toExternalForm());

        VBox content = new VBox(15);
        content.setPadding(new Insets(8, 8, 8, 8));
        Label overline = new Label(AuctionCardFactory.statusLabel(UiUtils.value(entry.auction(), "status")));
        overline.getStyleClass().add("card-overline");
        Label title = new Label(UiUtils.value(entry.product(), "name"));
        title.getStyleClass().add("page-heading");
        Label description = new Label(UiUtils.value(entry.product(), "description"));
        description.setWrapText(true);
        description.getStyleClass().add("muted");
        Label detailStatus = new Label("Refreshing product details…");
        detailStatus.getStyleClass().add("muted-small");
        GridPane facts = new GridPane();
        facts.setHgap(26); facts.setVgap(13);
        addFact(facts, 0, 0, "CURRENT PRICE", UiUtils.money(UiUtils.value(entry.auction(), "currentPrice")));
        addFact(facts, 1, 0, "STARTING PRICE", UiUtils.money(UiUtils.value(entry.product(), "startingPrice")));
        addFact(facts, 0, 1, "MINIMUM BID STEP", UiUtils.money(UiUtils.value(entry.auction(), "minBidStep")));
        addFact(facts, 1, 1, "CATEGORY", UiUtils.value(entry.product(), "type"));
        addFact(facts, 0, 2, "STARTS", UiUtils.date(UiUtils.value(entry.auction(), "startTime")));
        addFact(facts, 1, 2, "ENDS", UiUtils.date(UiUtils.value(entry.auction(), "endTime")));
        addFact(facts, 0, 3, "SELLER ID", shortId(UiUtils.value(entry.auction(), "sellerId")));
        addFact(facts, 1, 3, "AUCTION STATUS", UiUtils.value(entry.auction(), "status"));
        content.getChildren().addAll(overline, title, description, detailStatus, facts);

        VBox historySection = new VBox(8);
        Label historyHeading = new Label("Bid history");
        historyHeading.getStyleClass().add("section-heading");
        Label historyStatus = new Label("Loading recent bids…");
        historyStatus.getStyleClass().add("muted-small");
        VBox historyRows = new VBox(6);
        historySection.getChildren().addAll(historyHeading, historyStatus, historyRows);
        content.getChildren().add(historySection);
        JsonObject historyRequest = new JsonObject();
        historyRequest.addProperty("auctionId", UiUtils.value(entry.auction(), "auctionId"));
        ClientContext.get().api().send("GET_BID_HISTORY", historyRequest).whenComplete((historyResponse, historyError) ->
                Platform.runLater(() -> {
                    historyRows.getChildren().clear();
                    if (historyError != null) {
                        historyStatus.setText("Bid history is currently unavailable.");
                        return;
                    }
                    if (!historyResponse.isSuccess()) {
                        historyStatus.setText(historyResponse.getMessage());
                        return;
                    }
                    JsonArray bids = AuctionData.array(historyResponse.getData(), "bids");
                    if (bids.size() == 0) {
                        historyStatus.setText("No bids have been placed on this auction yet.");
                        return;
                    }
                    historyStatus.setText(bids.size() + (bids.size() == 1 ? " recorded bid" : " recorded bids"));
                    for (int index = bids.size() - 1; index >= 0; index--) {
                        JsonObject bid = bids.get(index).getAsJsonObject();
                        HBox row = new HBox(10);
                        row.setAlignment(Pos.CENTER_LEFT);
                        Label amount = new Label(UiUtils.money(UiUtils.value(bid, "amount")));
                        amount.setStyle("-fx-font-weight: 800; -fx-font-size: 12px;");
                        Label time = new Label(UiUtils.date(UiUtils.value(bid, "placedAt")));
                        time.getStyleClass().add("muted-small");
                        Label ownership = new Label("true".equals(UiUtils.value(bid, "isYourBid")) ? "YOUR BID" : "BID");
                        ownership.getStyleClass().add("available-label");
                        Region spacer = new Region();
                        HBox.setHgrow(spacer, javafx.scene.layout.Priority.ALWAYS);
                        row.getStyleClass().add("bid-history-row");
                        row.getChildren().addAll(amount, spacer, time, ownership);
                        historyRows.getChildren().add(row);
                    }
                }));

        JsonObject productRequest = new JsonObject();
        productRequest.addProperty("itemId", UiUtils.value(entry.auction(), "itemId"));
        ClientContext.get().api().send("GET_PRODUCT", productRequest).whenComplete((productResponse, error) ->
                Platform.runLater(() -> {
                    if (error != null || productResponse == null || !productResponse.isSuccess()) {
                        detailStatus.setText("Showing the latest product snapshot from the marketplace.");
                        return;
                    }
                    JsonObject refreshedProduct = productResponse.getData();
                    title.setText(UiUtils.value(refreshedProduct, "name"));
                    String refreshedDescription = UiUtils.value(refreshedProduct, "descriptionText");
                    description.setText(refreshedDescription.isBlank()
                            ? UiUtils.value(refreshedProduct, "description") : refreshedDescription);
                    facts.getChildren().clear();
                    addFact(facts, 0, 0, "CURRENT PRICE", UiUtils.money(UiUtils.value(entry.auction(), "currentPrice")));
                    addFact(facts, 1, 0, "STARTING PRICE", UiUtils.money(UiUtils.value(refreshedProduct, "startingPrice")));
                    addFact(facts, 0, 1, "MINIMUM BID STEP", UiUtils.money(UiUtils.value(entry.auction(), "minBidStep")));
                    addFact(facts, 1, 1, "CATEGORY", UiUtils.value(refreshedProduct, "type"));
                    addFact(facts, 0, 2, "STARTS", UiUtils.date(UiUtils.value(entry.auction(), "startTime")));
                    addFact(facts, 1, 2, "ENDS", UiUtils.date(UiUtils.value(entry.auction(), "endTime")));
                    addFact(facts, 0, 3, "SELLER ID", shortId(UiUtils.value(entry.auction(), "sellerId")));
                    addFact(facts, 1, 3, "AUCTION STATUS", UiUtils.value(entry.auction(), "status"));
                    detailStatus.setText("Product data refreshed from the server.");
                }));

        if ("BIDDER".equals(ClientContext.get().session().getRole())) {
            VBox bidBox = new VBox(9);
            bidBox.setPadding(new Insets(14, 0, 0, 0));
            Label bidTitle = new Label("Place your bid");
            bidTitle.getStyleClass().add("section-heading");
            Label minHint = new Label(minimumBidHint(entry));
            minHint.getStyleClass().add("muted");
            TextField amountField = new TextField();
            amountField.setPromptText("Enter your bid amount in VND");
            amountField.getStyleClass().add("text-input");
            Button bidButton = new Button("Place bid");
            bidButton.getStyleClass().add("button-primary");
            Label feedback = new Label("");
            feedback.getStyleClass().add("form-status");
            bidButton.setOnAction(event -> {
                BigDecimal amount;
                try {
                    amount = new BigDecimal(amountField.getText().trim());
                    if (amount.signum() <= 0) throw new NumberFormatException();
                } catch (RuntimeException exception) {
                    feedback.setText("Enter a valid positive amount.");
                    return;
                }
                bidButton.setDisable(true);
                feedback.setText("Submitting bid…");
                JsonObject data = new JsonObject();
                data.addProperty("auctionId", UiUtils.value(entry.auction(), "auctionId"));
                data.addProperty("amount", amount.toPlainString());
                ClientContext.get().api().send("PLACE_BID", data).whenComplete((response, error) ->
                        Platform.runLater(() -> {
                            bidButton.setDisable(false);
                            if (error != null) {
                                feedback.setText(rootMessage(error));
                            } else if (!response.isSuccess()) {
                                feedback.setText(response.getMessage());
                            } else {
                                feedback.setStyle("-fx-text-fill: #24734F;");
                                feedback.setText("Bid placed successfully.");
                                if (onUpdated != null) onUpdated.accept(null);
                                dialog.close();
                            }
                        }));
            });
            bidBox.getChildren().addAll(bidTitle, minHint, amountField, bidButton, feedback);
            content.getChildren().add(bidBox);
        }
        dialog.getDialogPane().setContent(content);
        dialog.getDialogPane().setPrefWidth(620);
        dialog.showAndWait();
    }

    private static void addFact(GridPane grid, int col, int row, String caption, String value) {
        VBox box = new VBox(4);
        Label cap = new Label(caption); cap.getStyleClass().add("metric-label");
        Label val = new Label(value); val.setWrapText(true); val.setStyle("-fx-font-weight: 700; -fx-font-size: 11px;");
        box.getChildren().addAll(cap, val);
        grid.add(box, col, row);
    }

    private static String minimumBidHint(AuctionData.Entry entry) {
        String status = UiUtils.value(entry.auction(), "status");
        if (!"RUNNING".equals(status)) return "Bidding is available only while the auction is live.";
        BigDecimal current = UiUtils.decimal(entry.auction(), "currentPrice");
        BigDecimal step = UiUtils.decimal(entry.auction(), "minBidStep");
        if (UiUtils.value(entry.auction(), "leadingBidderId").isBlank()) {
            return "Your first bid must be at least " + UiUtils.money(current) + ".";
        }
        if (step.signum() == 0) {
            return "Your next bid must be higher than " + UiUtils.money(current) + ".";
        }
        return "Minimum next bid: " + UiUtils.money(current.add(step)) + ".";
    }

    private static String shortId(String value) { return value.length() > 16 ? value.substring(0, 16) + "…" : value; }
    private static String rootMessage(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null) cause = cause.getCause();
        return cause.getMessage() == null ? "The request could not be completed." : cause.getMessage();
    }
}
