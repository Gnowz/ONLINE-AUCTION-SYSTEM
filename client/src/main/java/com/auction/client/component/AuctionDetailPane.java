package com.auction.client.component;

import com.auction.client.app.ClientContext;
import com.auction.client.util.CountdownPulse;
import com.auction.client.util.ImageCache;
import com.auction.client.util.UiUtils;
import com.auction.common.protocol.Response;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Stable {@link BorderPane} Auction Detail component fixing the vertical-overflow bug:
 * <ul>
 *   <li><b>Top</b>: Product photo & info, status, live price, minimum next bid, countdown, and anti-sniping banner.</li>
 *   <li><b>Center</b>: Virtualized {@link ListView} rendering 0 to 10,000+ bids smoothly without pushing controls down.</li>
 *   <li><b>Bottom</b>: Permanently visible manual bidding + private automatic (proxy) bidding panel with Enter-key
 *       submission and duplicate-request prevention.</li>
 * </ul>
 */
public final class AuctionDetailPane extends BorderPane implements AutoCloseable {
    private final String auctionId;
    private final Consumer<Void> onUpdated;
    private JsonObject auctionState;
    private JsonObject productState;

    // Top UI controls
    private final Label statusPill = new Label();
    private final Label leaderPill = new Label();
    private final Label titleLabel = new Label();
    private final Label descriptionLabel = new Label();
    private final Label currentPriceValue = new Label();
    private final Label minNextBidValue = new Label();
    private final Label countdownValue = new Label();
    private final Label startingPriceFact = new Label();
    private final Label minStepFact = new Label();
    private final Label sellerFact = new Label();
    private final Label scheduleFact = new Label();
    private final HBox antiSnipingBanner = new HBox(8);
    private final Label antiSnipingText = new Label();
    private final StackPane artworkBox = new StackPane();

    // Center virtualized bid history
    private final Label historyCountLabel = new Label("Loading bid history…");
    private final ObservableList<JsonObject> bidItems = FXCollections.observableArrayList();
    private final ListView<JsonObject> historyListView = new ListView<>(bidItems);

    // Bottom permanently visible bidding & proxy-bidding controls
    private final VBox bottomContainer = new VBox(10);
    private final Label minBidHintLabel = new Label();
    private final TextField bidAmountField = new TextField();
    private final Button placeBidButton = new Button("Place Bid");
    private final Label feedbackLabel = new Label();

    private final Label autoBidStatusLabel = new Label("Auto-Bid: Not configured");
    private final TextField autoBidMaxField = new TextField();
    private final Button saveAutoBidButton = new Button("Set Auto-Bid");
    private final Button cancelAutoBidButton = new Button("Cancel Auto-Bid");

    private boolean bidSubmissionInFlight;
    private boolean autoBidSubmissionInFlight;
    private boolean hasActiveAutoBid;
    private Runnable eventUnsubscribe;
    private Runnable timerUnsubscribe;

    public AuctionDetailPane(AuctionData.Entry initialEntry, Consumer<Void> onUpdated) {
        this.auctionState = initialEntry.auction().deepCopy();
        this.productState = initialEntry.product().deepCopy();
        this.auctionId = UiUtils.value(auctionState, "auctionId");
        this.onUpdated = onUpdated;

        getStyleClass().add("detail-dialog-root");
        setPrefSize(840, 660);
        setMinSize(660, 520);

        setTop(buildTopSection());
        setCenter(buildCenterSection());
        setBottom(buildBottomSection());

        renderHeaderState();
        attachRealtimeListeners();
        refreshAllFromServer();
    }

    private VBox buildTopSection() {
        VBox top = new VBox(10);
        top.setId("detailTopSection");
        top.getStyleClass().add("detail-top-panel");

        artworkBox.setMinSize(132, 102);
        artworkBox.setPrefSize(132, 102);
        artworkBox.setMaxSize(132, 102);
        artworkBox.getStyleClass().add("auction-card-artwork");

        HBox pills = new HBox(8, statusPill, leaderPill);
        pills.setAlignment(Pos.CENTER_LEFT);

        titleLabel.getStyleClass().add("section-heading");
        titleLabel.setStyle("-fx-font-size: 20px; -fx-font-weight: 800;");
        titleLabel.setWrapText(true);

        descriptionLabel.getStyleClass().add("muted");
        descriptionLabel.setWrapText(true);
        descriptionLabel.setMaxHeight(40);

        VBox titleCol = new VBox(5, pills, titleLabel, descriptionLabel);
        HBox.setHgrow(titleCol, Priority.ALWAYS);

        VBox metricsRight = new VBox(4);
        metricsRight.setAlignment(Pos.CENTER_RIGHT);
        metricsRight.setMinWidth(210);
        Label priceCap = new Label("CURRENT PRICE");
        priceCap.getStyleClass().add("metric-label");
        currentPriceValue.setId("detailCurrentPrice");
        currentPriceValue.getStyleClass().add("detail-price-highlight");

        Label countdownCap = new Label("TIME REMAINING");
        countdownCap.getStyleClass().add("metric-label");
        countdownValue.setId("detailCountdownLabel");
        countdownValue.getStyleClass().add("detail-countdown-value");

        minNextBidValue.setId("detailMinNextBidLabel");
        minNextBidValue.getStyleClass().add("muted-small");
        metricsRight.getChildren().addAll(priceCap, currentPriceValue, minNextBidValue, countdownCap, countdownValue);

        HBox heroRow = new HBox(16, artworkBox, titleCol, metricsRight);
        heroRow.setAlignment(Pos.CENTER_LEFT);

        GridPane factsGrid = new GridPane();
        factsGrid.setHgap(24);
        factsGrid.setVgap(6);
        addFactCell(factsGrid, 0, "STARTING PRICE", startingPriceFact);
        addFactCell(factsGrid, 1, "MIN INCREMENT", minStepFact);
        addFactCell(factsGrid, 2, "SELLER", sellerFact);
        addFactCell(factsGrid, 3, "SCHEDULE (" + UiUtils.activeZone().getId() + ")", scheduleFact);

        antiSnipingBanner.setId("antiSnipingBanner");
        antiSnipingBanner.getStyleClass().add("antisniping-banner");
        antiSnipingBanner.setAlignment(Pos.CENTER_LEFT);
        antiSnipingText.getStyleClass().add("antisniping-banner-text");
        antiSnipingText.setWrapText(true);
        antiSnipingBanner.getChildren().add(antiSnipingText);
        antiSnipingBanner.setVisible(false);
        antiSnipingBanner.setManaged(false);

        top.getChildren().addAll(heroRow, factsGrid, antiSnipingBanner);
        return top;
    }

    private VBox buildCenterSection() {
        VBox center = new VBox(8);
        center.setId("detailCenterSection");
        center.getStyleClass().add("detail-center-panel");

        HBox header = new HBox(10);
        header.setAlignment(Pos.CENTER_LEFT);
        Label heading = new Label("Auditable Bid History");
        heading.getStyleClass().add("section-heading");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        historyCountLabel.getStyleClass().add("muted-small");
        Button refreshBtn = new Button("Refresh");
        refreshBtn.getStyleClass().add("button-ghost");
        refreshBtn.setOnAction(e -> refreshAllFromServer());
        header.getChildren().addAll(heading, historyCountLabel, spacer, refreshBtn);

        historyListView.setId("bidHistoryListView");
        historyListView.getStyleClass().add("bid-history-listview");
        historyListView.setPlaceholder(new Label("No bids placed on this auction yet."));
        historyListView.setCellFactory(list -> new BidHistoryCell());
        VBox.setVgrow(historyListView, Priority.ALWAYS);
        historyListView.setMinHeight(140);

        center.getChildren().addAll(header, historyListView);
        return center;
    }

    private VBox buildBottomSection() {
        bottomContainer.setId("detailBottomSection");
        bottomContainer.getStyleClass().add("detail-bottom-panel");

        String role = ClientContext.get().session().getRole();
        String currentUserId = ClientContext.get().session().getUserId();
        boolean isOwnerSeller = currentUserId != null && currentUserId.equals(UiUtils.value(auctionState, "sellerId"));

        if (!"BIDDER".equals(role) || isOwnerSeller) {
            Label info = new Label(isOwnerSeller
                    ? "You are the seller of this lot. Sellers cannot bid on their own products."
                    : "Sign in with a BIDDER account to place manual or automatic proxy bids.");
            info.getStyleClass().add("muted");
            bottomContainer.getChildren().add(info);
            return bottomContainer;
        }

        // 1. Manual Bidding Row (Enter key + Place Bid button share exact same handler!)
        HBox hintAndQuickRow = new HBox(8);
        hintAndQuickRow.setAlignment(Pos.CENTER_LEFT);
        minBidHintLabel.getStyleClass().add("field-label");
        Region quickSpacer = new Region();
        HBox.setHgrow(quickSpacer, Priority.ALWAYS);

        Button quickMin = quickChip("Min Next Bid", 0);
        Button quickPlus1 = quickChip("+1 Step", 1);
        Button quickPlus2 = quickChip("+2 Steps", 2);
        hintAndQuickRow.getChildren().addAll(minBidHintLabel, quickSpacer, quickMin, quickPlus1, quickPlus2);

        bidAmountField.setId("bidAmountField");
        bidAmountField.setPromptText("Enter manual bid amount in VND (press Enter to submit)");
        bidAmountField.getStyleClass().add("text-input");
        HBox.setHgrow(bidAmountField, Priority.ALWAYS);
        bidAmountField.setOnAction(event -> submitManualBid());

        placeBidButton.setId("placeBidButton");
        placeBidButton.getStyleClass().add("button-primary");
        placeBidButton.setMinWidth(135);
        placeBidButton.setOnAction(event -> submitManualBid());

        HBox manualInputRow = new HBox(10, bidAmountField, placeBidButton);
        manualInputRow.setAlignment(Pos.CENTER_LEFT);

        // 2. Private Automatic (Proxy) Bidding Subpanel
        VBox autoBidBox = new VBox(7);
        autoBidBox.getStyleClass().add("autobid-subpanel");

        HBox autoHeader = new HBox(10);
        autoHeader.setAlignment(Pos.CENTER_LEFT);
        autoBidStatusLabel.setId("autoBidStatusLabel");
        autoBidStatusLabel.getStyleClass().add("field-label");
        Region autoSpacer = new Region();
        HBox.setHgrow(autoSpacer, Priority.ALWAYS);
        Label privacyHint = new Label("Private ceiling · server bids incrementally on your behalf");
        privacyHint.getStyleClass().add("muted-small");
        autoHeader.getChildren().addAll(autoBidStatusLabel, autoSpacer, privacyHint);

        autoBidMaxField.setId("autoBidMaxField");
        autoBidMaxField.setPromptText("Your private maximum limit (VND)");
        autoBidMaxField.getStyleClass().add("text-input");
        HBox.setHgrow(autoBidMaxField, Priority.ALWAYS);
        autoBidMaxField.setOnAction(event -> submitAutoBid());

        saveAutoBidButton.setId("saveAutoBidButton");
        saveAutoBidButton.getStyleClass().add("button-secondary");
        saveAutoBidButton.setOnAction(event -> submitAutoBid());

        cancelAutoBidButton.setId("cancelAutoBidButton");
        cancelAutoBidButton.getStyleClass().add("button-danger");
        cancelAutoBidButton.setDisable(true);
        cancelAutoBidButton.setOnAction(event -> cancelAutoBid());

        HBox autoInputRow = new HBox(8, autoBidMaxField, saveAutoBidButton, cancelAutoBidButton);
        autoInputRow.setAlignment(Pos.CENTER_LEFT);
        autoBidBox.getChildren().addAll(autoHeader, autoInputRow);

        feedbackLabel.setId("bidFeedbackLabel");
        feedbackLabel.getStyleClass().add("form-status");
        feedbackLabel.setWrapText(true);

        bottomContainer.getChildren().addAll(hintAndQuickRow, manualInputRow, autoBidBox, feedbackLabel);
        updateBiddingControlsInteractivity();
        return bottomContainer;
    }

    private Button quickChip(String label, int extraSteps) {
        Button chip = new Button(label);
        chip.getStyleClass().add("quick-chip");
        chip.setOnAction(event -> {
            BigDecimal base = computeAuthoritativeMinNextBid();
            BigDecimal step = UiUtils.decimal(auctionState, "minBidStep");
            if (step.signum() <= 0) {
                step = BigDecimal.ONE;
            }
            BigDecimal chosen = base.add(step.multiply(BigDecimal.valueOf(extraSteps)));
            bidAmountField.setText(chosen.toPlainString());
            bidAmountField.requestFocus();
            bidAmountField.positionCaret(bidAmountField.getText().length());
        });
        return chip;
    }

    public void submitManualBid() {
        if (bidSubmissionInFlight) {
            return;
        }
        if (!"RUNNING".equalsIgnoreCase(UiUtils.value(auctionState, "status"))) {
            showFeedback("Bidding is available only while the auction is LIVE.", false);
            return;
        }

        final BigDecimal amount;
        try {
            amount = UiUtils.parsePositiveMoney(bidAmountField.getText());
        } catch (IllegalArgumentException invalid) {
            showFeedback(invalid.getMessage(), false);
            return;
        }

        bidSubmissionInFlight = true;
        updateBiddingControlsInteractivity();
        showFeedback("Submitting bid to server…", true);

        JsonObject payload = new JsonObject();
        payload.addProperty("auctionId", auctionId);
        payload.addProperty("amount", amount.toPlainString());

        ClientContext.get().api().send("PLACE_BID", payload).whenComplete((response, error) ->
                Platform.runLater(() -> {
                    bidSubmissionInFlight = false;
                    updateBiddingControlsInteractivity();
                    if (error != null) {
                        showFeedback(UiUtils.rootMessage(error), false);
                        return;
                    }
                    if (!response.isSuccess()) {
                        showFeedback(response.getMessage(), false);
                        refreshAllFromServer();
                        return;
                    }

                    bidAmountField.clear();
                    boolean outbidByAuto = UiUtils.bool(response.getData(), "outbidByAutoBid");
                    showFeedback(response.getMessage(), !outbidByAuto);
                    applyPartialAuctionUpdate(response.getData());
                    refreshAllFromServer();
                    if (onUpdated != null) {
                        onUpdated.accept(null);
                    }
                }));
    }

    public void submitAutoBid() {
        if (autoBidSubmissionInFlight) {
            return;
        }
        if (!"RUNNING".equalsIgnoreCase(UiUtils.value(auctionState, "status"))) {
            showFeedback("Automatic proxy bidding can only be configured while the auction is LIVE.", false);
            return;
        }

        final BigDecimal maxAmount;
        try {
            maxAmount = UiUtils.parsePositiveMoney(autoBidMaxField.getText());
        } catch (IllegalArgumentException invalid) {
            showFeedback(invalid.getMessage(), false);
            return;
        }

        autoBidSubmissionInFlight = true;
        updateBiddingControlsInteractivity();
        String cmd = hasActiveAutoBid ? "UPDATE_AUTO_BID" : "SET_AUTO_BID";
        showFeedback("Saving private automatic proxy limit…", true);

        JsonObject payload = new JsonObject();
        payload.addProperty("auctionId", auctionId);
        payload.addProperty("maxAmount", maxAmount.toPlainString());

        ClientContext.get().api().send(cmd, payload).whenComplete((response, error) ->
                Platform.runLater(() -> {
                    autoBidSubmissionInFlight = false;
                    updateBiddingControlsInteractivity();
                    if (error != null) {
                        showFeedback(UiUtils.rootMessage(error), false);
                        return;
                    }
                    if (!response.isSuccess()) {
                        showFeedback(response.getMessage(), false);
                        return;
                    }
                    applyPrivateAutoBidPayload(response.getData());
                    showFeedback(response.getMessage(), UiUtils.bool(response.getData(), "isLeading"));
                    refreshAllFromServer();
                    if (onUpdated != null) {
                        onUpdated.accept(null);
                    }
                }));
    }

    public void cancelAutoBid() {
        if (autoBidSubmissionInFlight || !hasActiveAutoBid) {
            return;
        }
        autoBidSubmissionInFlight = true;
        updateBiddingControlsInteractivity();

        JsonObject payload = new JsonObject();
        payload.addProperty("auctionId", auctionId);
        ClientContext.get().api().send("CANCEL_AUTO_BID", payload).whenComplete((response, error) ->
                Platform.runLater(() -> {
                    autoBidSubmissionInFlight = false;
                    if (error != null) {
                        updateBiddingControlsInteractivity();
                        showFeedback(UiUtils.rootMessage(error), false);
                        return;
                    }
                    if (!response.isSuccess()) {
                        updateBiddingControlsInteractivity();
                        showFeedback(response.getMessage(), false);
                        return;
                    }
                    hasActiveAutoBid = false;
                    autoBidMaxField.clear();
                    autoBidStatusLabel.setText("Auto-Bid: Not configured");
                    updateBiddingControlsInteractivity();
                    showFeedback(response.getMessage(), true);
                    if (onUpdated != null) {
                        onUpdated.accept(null);
                    }
                }));
    }

    public void refreshAllFromServer() {
        JsonObject historyReq = new JsonObject();
        historyReq.addProperty("auctionId", auctionId);
        ClientContext.get().api().send("GET_BID_HISTORY", historyReq).whenComplete((res, err) ->
                Platform.runLater(() -> {
                    if (err != null || res == null || !res.isSuccess()) {
                        historyCountLabel.setText(err != null ? "History unavailable" : (res == null ? "" : res.getMessage()));
                        return;
                    }
                    if (res.getData().has("auction") && res.getData().get("auction").isJsonObject()) {
                        auctionState = res.getData().getAsJsonObject("auction");
                        renderHeaderState();
                    }
                    JsonArray bids = AuctionData.array(res.getData(), "bids");
                    List<JsonObject> newestFirst = new ArrayList<>(bids.size());
                    for (int i = bids.size() - 1; i >= 0; i--) {
                        newestFirst.add(bids.get(i).getAsJsonObject());
                    }
                    bidItems.setAll(newestFirst);
                    historyCountLabel.setText(bids.size() + (bids.size() == 1 ? " recorded bid" : " recorded bids"));
                }));

        String itemId = UiUtils.value(auctionState, "itemId");
        if (!itemId.isBlank()) {
            JsonObject prodReq = new JsonObject();
            prodReq.addProperty("itemId", itemId);
            ClientContext.get().api().send("GET_PRODUCT", prodReq).whenComplete((res, err) ->
                    Platform.runLater(() -> {
                        if (err == null && res != null && res.isSuccess()) {
                            productState = res.getData();
                            renderHeaderState();
                        }
                    }));
        }

        if ("BIDDER".equals(ClientContext.get().session().getRole())) {
            JsonObject autoReq = new JsonObject();
            autoReq.addProperty("auctionId", auctionId);
            ClientContext.get().api().send("GET_MY_AUTO_BID", autoReq).whenComplete((res, err) ->
                    Platform.runLater(() -> {
                        if (err == null && res != null && res.isSuccess()) {
                            applyPrivateAutoBidPayload(res.getData());
                        }
                    }));
        }
    }

    private void attachRealtimeListeners() {
        timerUnsubscribe = CountdownPulse.subscribe(() -> Platform.runLater(this::refreshCountdownDisplay));
        eventUnsubscribe = ClientContext.get().api().subscribeEvents(response -> {
            if (response == null || response.getEventType() == null) {
                return;
            }
            JsonObject data = response.getData();
            String eventAuctionId = UiUtils.value(data, "auctionId");
            if (!auctionId.equals(eventAuctionId)) {
                return;
            }
            Platform.runLater(() -> {
                applyPartialAuctionUpdate(data);
                if ("AUCTION_EXTENDED".equals(response.getEventType())) {
                    showFeedback("Anti-sniping triggered! Auction extended to "
                            + UiUtils.dateWithSeconds(UiUtils.value(auctionState, "endTime")) + ".", true);
                }
                refreshAllFromServer();
            });
        });
    }

    private void applyPartialAuctionUpdate(JsonObject update) {
        if (update == null) {
            return;
        }
        if (update.has("currentPrice")) {
            auctionState.addProperty("currentPrice", UiUtils.value(update, "currentPrice"));
        } else if (update.has("amount")) {
            auctionState.addProperty("currentPrice", UiUtils.value(update, "amount"));
        }
        if (update.has("minimumNextBid")) {
            auctionState.addProperty("minimumNextBid", UiUtils.value(update, "minimumNextBid"));
        }
        if (update.has("endTime")) {
            auctionState.addProperty("endTime", UiUtils.value(update, "endTime"));
        }
        if (update.has("extensionCount")) {
            auctionState.addProperty("extensionCount", UiUtils.integer(update, "extensionCount", 0));
        }
        if (update.has("status")) {
            auctionState.addProperty("status", UiUtils.value(update, "status"));
        }
        if (update.has("bidderId")) {
            String leaderId = UiUtils.value(update, "bidderId");
            auctionState.addProperty("leadingBidderId", leaderId);
            String myId = ClientContext.get().session().getUserId();
            auctionState.addProperty("isLeading", myId != null && myId.equals(leaderId));
        } else if (update.has("leadingBidderId")) {
            String leaderId = UiUtils.value(update, "leadingBidderId");
            auctionState.addProperty("leadingBidderId", leaderId);
            String myId = ClientContext.get().session().getUserId();
            auctionState.addProperty("isLeading", myId != null && myId.equals(leaderId));
        }
        renderHeaderState();
    }

    private void applyPrivateAutoBidPayload(JsonObject data) {
        hasActiveAutoBid = UiUtils.bool(data, "active");
        if (hasActiveAutoBid) {
            String maxStr = UiUtils.value(data, "maxAmount");
            autoBidStatusLabel.setText("Active Private Auto-Bid Ceiling: " + UiUtils.money(maxStr));
            if (!autoBidMaxField.isFocused()) {
                autoBidMaxField.setText(maxStr);
            }
            saveAutoBidButton.setText("Update Auto-Bid");
        } else {
            autoBidStatusLabel.setText("Auto-Bid: Not configured");
            saveAutoBidButton.setText("Set Auto-Bid");
        }
        updateBiddingControlsInteractivity();
    }

    private void renderHeaderState() {
        String status = UiUtils.value(auctionState, "status");
        statusPill.setText(AuctionCardFactory.statusLabel(status));
        statusPill.getStyleClass().setAll("status-pill", AuctionCardFactory.statusClass(status));

        String leaderId = UiUtils.value(auctionState, "leadingBidderId");
        String myId = ClientContext.get().session().getUserId();
        boolean isLeading = UiUtils.bool(auctionState, "isLeading")
                || (!leaderId.isBlank() && leaderId.equals(myId));
        if (leaderId.isBlank()) {
            leaderPill.setText("NO BIDS YET");
            leaderPill.getStyleClass().setAll("status-pill", "status-other");
        } else if (isLeading) {
            leaderPill.setText("YOU ARE LEADING");
            leaderPill.getStyleClass().setAll("badge-leading");
        } else {
            String label = UiUtils.value(auctionState, "leadingBidderLabel");
            leaderPill.setText("LEADING: " + (label.isBlank() ? "Another bidder" : label));
            leaderPill.getStyleClass().setAll("status-pill", "status-other");
        }

        artworkBox.getChildren().clear();
        Image photo = ImageCache.decode(UiUtils.value(productState, "imageData"), 264, 204, false);
        if (photo != null) {
            ImageView iv = new ImageView(photo);
            iv.setFitWidth(132);
            iv.setFitHeight(102);
            iv.setPreserveRatio(false);
            artworkBox.getChildren().add(iv);
        } else {
            Label glyph = new Label(AuctionCardFactory.categoryGlyph(UiUtils.value(productState, "type")));
            glyph.setStyle("-fx-font-size: 34px; -fx-text-fill: #64748B;");
            artworkBox.getChildren().add(glyph);
        }

        titleLabel.setText(UiUtils.value(productState, "name"));
        String descText = UiUtils.value(productState, "descriptionText");
        descriptionLabel.setText(descText.isBlank() ? UiUtils.value(productState, "description") : descText);

        currentPriceValue.setText(UiUtils.money(UiUtils.value(auctionState, "currentPrice")));
        BigDecimal minNext = computeAuthoritativeMinNextBid();
        minNextBidValue.setText("RUNNING".equalsIgnoreCase(status)
                ? "Min next bid: " + UiUtils.money(minNext)
                : "Bidding closed (" + status + ")");
        minBidHintLabel.setText("RUNNING".equalsIgnoreCase(status)
                ? "Minimum next valid bid: " + UiUtils.money(minNext)
                : "This auction is currently " + status + ".");
        bidAmountField.setPromptText("Minimum " + minNext.toPlainString() + " VND (press Enter)");

        String startPrice = UiUtils.value(auctionState, "startingPrice");
        if (startPrice.isBlank()) {
            startPrice = UiUtils.value(productState, "startingPrice");
        }
        startingPriceFact.setText(UiUtils.money(startPrice));
        minStepFact.setText(UiUtils.money(UiUtils.value(auctionState, "minBidStep")));

        String shop = UiUtils.value(auctionState, "shopName");
        String sellerName = UiUtils.value(auctionState, "sellerName");
        if (!shop.isBlank()) {
            sellerFact.setText(shop + (sellerName.isBlank() ? "" : " (@" + sellerName + ")"));
        } else if (!sellerName.isBlank()) {
            sellerFact.setText("@" + sellerName);
        } else {
            String rawSeller = UiUtils.value(auctionState, "sellerId");
            sellerFact.setText(rawSeller.length() > 12 ? rawSeller.substring(0, 12) + "…" : rawSeller);
        }

        scheduleFact.setText(UiUtils.date(UiUtils.value(auctionState, "startTime"))
                + " → " + UiUtils.date(UiUtils.value(auctionState, "endTime")));

        int extensions = UiUtils.integer(auctionState, "extensionCount", 0);
        if (extensions > 0) {
            antiSnipingText.setText("Anti-Sniping Active · Extended " + extensions
                    + (extensions == 1 ? " time" : " times")
                    + " · Current end time: " + UiUtils.dateWithSeconds(UiUtils.value(auctionState, "endTime")));
            antiSnipingBanner.setVisible(true);
            antiSnipingBanner.setManaged(true);
        } else {
            antiSnipingBanner.setVisible(false);
            antiSnipingBanner.setManaged(false);
        }

        refreshCountdownDisplay();
        updateBiddingControlsInteractivity();
    }

    private void refreshCountdownDisplay() {
        String status = UiUtils.value(auctionState, "status");
        String start = UiUtils.value(auctionState, "startTime");
        String end = UiUtils.value(auctionState, "endTime");
        countdownValue.setText(UiUtils.formatCountdown(status, start, end));
        boolean urgent = UiUtils.isClosingSoon(status, end, 30);
        if (urgent && !countdownValue.getStyleClass().contains("countdown-urgent")) {
            countdownValue.getStyleClass().add("countdown-urgent");
        } else if (!urgent) {
            countdownValue.getStyleClass().remove("countdown-urgent");
        }
    }

    private BigDecimal computeAuthoritativeMinNextBid() {
        String serverProvided = UiUtils.value(auctionState, "minimumNextBid");
        if (!serverProvided.isBlank()) {
            try {
                return new BigDecimal(serverProvided);
            } catch (NumberFormatException ignored) {
            }
        }
        BigDecimal current = UiUtils.decimal(auctionState, "currentPrice");
        if (UiUtils.value(auctionState, "leadingBidderId").isBlank()) {
            return current;
        }
        BigDecimal step = UiUtils.decimal(auctionState, "minBidStep");
        return current.add(step.signum() > 0 ? step : BigDecimal.ONE);
    }

    private void updateBiddingControlsInteractivity() {
        boolean isLive = "RUNNING".equalsIgnoreCase(UiUtils.value(auctionState, "status"));
        bidAmountField.setDisable(!isLive || bidSubmissionInFlight);
        placeBidButton.setDisable(!isLive || bidSubmissionInFlight);
        placeBidButton.setText(bidSubmissionInFlight ? "Submitting…" : "Place Bid");

        autoBidMaxField.setDisable(!isLive || autoBidSubmissionInFlight);
        saveAutoBidButton.setDisable(!isLive || autoBidSubmissionInFlight);
        cancelAutoBidButton.setDisable(!hasActiveAutoBid || autoBidSubmissionInFlight);
    }

    private void showFeedback(String message, boolean positive) {
        feedbackLabel.setText(message == null ? "" : message);
        feedbackLabel.getStyleClass().setAll(positive ? "form-status-ok" : "form-status");
    }

    private static void addFactCell(GridPane grid, int col, String label, Label valueLabel) {
        Label cap = new Label(label);
        cap.getStyleClass().add("metric-label");
        valueLabel.setStyle("-fx-font-weight: 700; -fx-font-size: 11.5px;");
        VBox box = new VBox(2, cap, valueLabel);
        grid.add(box, col, 0);
    }

    // Accessors for deterministic JavaFX UI tests
    public TextField getBidAmountField() { return bidAmountField; }
    public Button getPlaceBidButton() { return placeBidButton; }
    public TextField getAutoBidMaxField() { return autoBidMaxField; }
    public Button getSaveAutoBidButton() { return saveAutoBidButton; }
    public Button getCancelAutoBidButton() { return cancelAutoBidButton; }
    public ListView<JsonObject> getHistoryListView() { return historyListView; }
    public Label getCurrentPriceValue() { return currentPriceValue; }
    public Label getCountdownValue() { return countdownValue; }
    public HBox getAntiSnipingBanner() { return antiSnipingBanner; }
    public VBox getBottomContainer() { return bottomContainer; }
    public Label getFeedbackLabel() { return feedbackLabel; }

    @Override
    public void close() {
        if (eventUnsubscribe != null) {
            eventUnsubscribe.run();
            eventUnsubscribe = null;
        }
        if (timerUnsubscribe != null) {
            timerUnsubscribe.run();
            timerUnsubscribe = null;
        }
    }

    private static final class BidHistoryCell extends ListCell<JsonObject> {
        private final HBox root = new HBox(10);
        private final Label amountLabel = new Label();
        private final Label bidderTag = new Label();
        private final Label autoTag = new Label("AUTO-PROXY");
        private final Region spacer = new Region();
        private final Label timestampLabel = new Label();

        private BidHistoryCell() {
            root.setAlignment(Pos.CENTER_LEFT);
            root.getStyleClass().add("bid-history-row");
            amountLabel.setStyle("-fx-font-weight: 800; -fx-font-size: 13px;");
            autoTag.getStyleClass().add("badge-autobid");
            timestampLabel.getStyleClass().add("muted-small");
            HBox.setHgrow(spacer, Priority.ALWAYS);
            root.getChildren().addAll(amountLabel, bidderTag, autoTag, spacer, timestampLabel);
        }

        @Override
        protected void updateItem(JsonObject bid, boolean empty) {
            super.updateItem(bid, empty);
            if (empty || bid == null) {
                setGraphic(null);
                setText(null);
                return;
            }
            amountLabel.setText(UiUtils.money(UiUtils.value(bid, "amount")));
            boolean yours = UiUtils.bool(bid, "isYourBid");
            String label = UiUtils.value(bid, "bidderLabel");
            bidderTag.setText(yours ? "YOUR BID" : (label.isBlank() ? "BID" : label));
            bidderTag.getStyleClass().setAll(yours ? "badge-leading" : "muted-small");

            boolean isAuto = "AUTO".equalsIgnoreCase(UiUtils.value(bid, "bidType"));
            autoTag.setVisible(isAuto);
            autoTag.setManaged(isAuto);

            timestampLabel.setText(UiUtils.dateWithSeconds(UiUtils.value(bid, "placedAt")));
            setGraphic(root);
        }
    }
}
