package com.auction.client.controller;

import com.auction.client.app.ClientContext;
import com.auction.client.component.AuctionCardFactory;
import com.auction.client.component.AuctionData;
import com.auction.client.component.AuctionDetailDialog;
import com.auction.client.util.UiUtils;
import com.google.gson.JsonObject;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public final class MarketplaceController {
    @FXML private TextField searchField;
    @FXML private ComboBox<String> statusFilter;
    @FXML private ComboBox<String> typeFilter;
    @FXML private ComboBox<String> sortFilter;
    @FXML private Label resultCount;
    @FXML private FlowPane auctionGrid;
    @FXML private VBox emptyHost;

    private List<AuctionData.Entry> allEntries = new ArrayList<>();

    @FXML
    private void initialize() {
        statusFilter.getItems().setAll("All statuses", "RUNNING", "OPEN", "FINISHED", "PAID", "CANCELED");
        typeFilter.getItems().setAll("All categories", "ELECTRONICS", "ART", "VEHICLE");
        sortFilter.getItems().setAll("Ending soon", "Price: low to high", "Price: high to low", "Newest start");
        statusFilter.getSelectionModel().selectFirst();
        typeFilter.getSelectionModel().selectFirst();
        sortFilter.getSelectionModel().selectFirst();
        searchField.textProperty().addListener((observable, oldValue, newValue) -> applyFilters());
        statusFilter.setOnAction(event -> applyFilters());
        typeFilter.setOnAction(event -> applyFilters());
        sortFilter.setOnAction(event -> applyFilters());
        loadData();
    }

    @FXML
    private void refresh() { loadData(); }

    private void loadData() {
        resultCount.setText("Loading listings from server…");
        auctionGrid.getChildren().clear();
        var auctions = ClientContext.get().api().send("GET_AUCTIONS", new JsonObject());
        var products = ClientContext.get().api().send("GET_PRODUCTS", new JsonObject());
        AuctionData.load(auctions, products).whenComplete((entries, error) -> Platform.runLater(() -> {
            if (error != null) {
                allEntries = new ArrayList<>();
                showEmpty("Marketplace unavailable", message(error));
                return;
            }
            allEntries = entries;
            applyFilters();
        }));
    }

    private void applyFilters() {
        if (allEntries == null) return;
        String query = searchField.getText() == null ? "" : searchField.getText().trim().toLowerCase(Locale.ROOT);
        String status = statusFilter.getValue();
        String type = typeFilter.getValue();
        String sort = sortFilter.getValue();
        List<AuctionData.Entry> filtered = new ArrayList<>();
        for (AuctionData.Entry entry : allEntries) {
            String entryStatus = AuctionData.value(entry.auction(), "status");
            String entryType = AuctionData.value(entry.product(), "type");
            String searchable = (AuctionData.value(entry.product(), "name") + " "
                    + AuctionData.value(entry.product(), "description")).toLowerCase(Locale.ROOT);
            if (!query.isBlank() && !searchable.contains(query)) continue;
            if (status != null && !"All statuses".equals(status) && !status.equals(entryStatus)) continue;
            if (type != null && !"All categories".equals(type) && !type.equals(entryType)) continue;
            filtered.add(entry);
        }
        Comparator<AuctionData.Entry> comparator = switch (sort == null ? "" : sort) {
            case "Price: low to high" -> Comparator.comparing(entry -> amount(entry, "currentPrice"));
            case "Price: high to low" -> Comparator.comparing((AuctionData.Entry entry) -> amount(entry, "currentPrice")).reversed();
            case "Newest start" -> Comparator.comparing((AuctionData.Entry entry) -> instant(entry, "startTime")).reversed();
            default -> Comparator.comparing((AuctionData.Entry entry) -> instant(entry, "endTime"));
        };
        filtered.sort(comparator);
        auctionGrid.getChildren().clear();
        if (filtered.isEmpty()) {
            showEmpty(allEntries.isEmpty() ? "No auctions yet" : "No matching lots",
                    allEntries.isEmpty()
                            ? "No auction records were returned by the server. Sellers can add products and create the first auction."
                            : "Try changing your search or filters to see more results.");
            resultCount.setText("0 listings");
            return;
        }
        emptyHost.getChildren().clear(); emptyHost.setVisible(false); emptyHost.setManaged(false);
        for (AuctionData.Entry entry : filtered) {
            auctionGrid.getChildren().add(AuctionCardFactory.create(entry,
                    selected -> AuctionDetailDialog.show(selected, ignored -> loadData())));
        }
        resultCount.setText(filtered.size() + (filtered.size() == 1 ? " listing" : " listings"));
    }

    private void showEmpty(String title, String message) {
        auctionGrid.getChildren().clear();
        emptyHost.getChildren().setAll(UiUtils.emptyState(title, message));
        emptyHost.setVisible(true); emptyHost.setManaged(true);
        resultCount.setText("No listings to display");
    }

    private static BigDecimal amount(AuctionData.Entry entry, String field) {
        try { return new BigDecimal(AuctionData.value(entry.auction(), field)); }
        catch (RuntimeException exception) { return BigDecimal.ZERO; }
    }

    private static Instant instant(AuctionData.Entry entry, String field) {
        try { return Instant.parse(AuctionData.value(entry.auction(), field)); }
        catch (RuntimeException exception) { return Instant.MAX; }
    }

    private static String message(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null) cause = cause.getCause();
        return cause.getMessage() == null ? "Unexpected network error." : cause.getMessage();
    }
}
