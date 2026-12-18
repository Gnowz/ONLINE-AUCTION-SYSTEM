package com.auction.client.controller;

import com.auction.client.app.ClientContext;
import com.auction.client.component.AuctionCardFactory;
import com.auction.client.component.AuctionData;
import com.auction.client.component.AuctionDetailDialog;
import com.auction.client.util.UiUtils;
import com.auction.common.protocol.Response;
import com.google.gson.JsonObject;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public final class MarketplaceController implements RefreshableView {
    private static final int PAGE_SIZE = 24;

    @FXML private TextField searchField;
    @FXML private ComboBox<String> statusFilter;
    @FXML private ComboBox<String> typeFilter;
    @FXML private ComboBox<String> sortFilter;
    @FXML private CheckBox leadingOnlyCheck;
    @FXML private Label resultCount;
    @FXML private FlowPane auctionGrid;
    @FXML private HBox paginationBar;
    @FXML private Button prevPageButton;
    @FXML private Label pageInfoLabel;
    @FXML private Button nextPageButton;
    @FXML private VBox emptyHost;

    private List<AuctionData.Entry> allEntries = new ArrayList<>();
    private List<AuctionData.Entry> filteredEntries = new ArrayList<>();
    private int currentPageIndex = 0;

    @FXML
    private void initialize() {
        statusFilter.getItems().setAll("All statuses", "RUNNING", "OPEN", "FINISHED", "PAID", "CANCELED");
        typeFilter.getItems().setAll("All categories", "ELECTRONICS", "ART", "VEHICLE");
        sortFilter.getItems().setAll(
                "Ending soon",
                "Price: low to high",
                "Price: high to low",
                "Most bids",
                "Newest start"
        );
        statusFilter.getSelectionModel().selectFirst();
        typeFilter.getSelectionModel().selectFirst();
        sortFilter.getSelectionModel().selectFirst();

        boolean isBidder = "BIDDER".equals(ClientContext.get().session().getRole());
        leadingOnlyCheck.setVisible(isBidder);
        leadingOnlyCheck.setManaged(isBidder);

        searchField.textProperty().addListener((obs, oldV, newV) -> {
            currentPageIndex = 0;
            applyFilters();
        });
        statusFilter.setOnAction(e -> { currentPageIndex = 0; applyFilters(); });
        typeFilter.setOnAction(e -> { currentPageIndex = 0; applyFilters(); });
        sortFilter.setOnAction(e -> { currentPageIndex = 0; applyFilters(); });
        leadingOnlyCheck.setOnAction(e -> { currentPageIndex = 0; applyFilters(); });
        loadData(true);
    }

    @Override
    public void onRealtimeEvent(Response event) {
        loadData(false);
    }

    @FXML
    private void refresh() {
        loadData(true);
    }

    @FXML
    private void clearFilters() {
        searchField.clear();
        statusFilter.getSelectionModel().selectFirst();
        typeFilter.getSelectionModel().selectFirst();
        sortFilter.getSelectionModel().selectFirst();
        leadingOnlyCheck.setSelected(false);
        currentPageIndex = 0;
        applyFilters();
    }

    @FXML
    private void prevPage() {
        if (currentPageIndex > 0) {
            currentPageIndex--;
            renderCurrentPage();
        }
    }

    @FXML
    private void nextPage() {
        int totalPages = Math.max(1, (filteredEntries.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        if (currentPageIndex + 1 < totalPages) {
            currentPageIndex++;
            renderCurrentPage();
        }
    }

    private void loadData(boolean showLoadingText) {
        if (showLoadingText) {
            resultCount.setText("Loading live catalog from server…");
        }
        var auctions = ClientContext.get().api().send("GET_AUCTIONS", new JsonObject());
        var products = ClientContext.get().api().send("GET_PRODUCTS", new JsonObject());
        AuctionData.load(auctions, products).whenComplete((entries, error) -> Platform.runLater(() -> {
            if (error != null) {
                allEntries = new ArrayList<>();
                showEmpty("Marketplace unavailable", UiUtils.rootMessage(error));
                return;
            }
            allEntries = entries;
            applyFilters();
        }));
    }

    private void applyFilters() {
        if (allEntries == null) {
            return;
        }
        String query = searchField.getText() == null ? "" : searchField.getText().trim().toLowerCase(Locale.ROOT);
        String status = statusFilter.getValue();
        String type = typeFilter.getValue();
        String sort = sortFilter.getValue();
        boolean onlyLeading = leadingOnlyCheck.isSelected();

        List<AuctionData.Entry> filtered = new ArrayList<>();
        for (AuctionData.Entry entry : allEntries) {
            String entryStatus = AuctionData.value(entry.auction(), "status");
            String entryType = AuctionData.value(entry.product(), "type");
            String searchable = (AuctionData.value(entry.product(), "name") + " "
                    + AuctionData.value(entry.product(), "description") + " "
                    + AuctionData.value(entry.auction(), "shopName")).toLowerCase(Locale.ROOT);
            if (!query.isBlank() && !searchable.contains(query)) continue;
            if (status != null && !"All statuses".equals(status) && !status.equals(entryStatus)) continue;
            if (type != null && !"All categories".equals(type) && !type.equals(entryType)) continue;
            if (onlyLeading && !UiUtils.bool(entry.auction(), "isLeading")) continue;
            filtered.add(entry);
        }

        Comparator<AuctionData.Entry> comparator = switch (sort == null ? "" : sort) {
            case "Price: low to high" -> Comparator.comparing(entry -> amount(entry, "currentPrice"));
            case "Price: high to low" -> Comparator.comparing((AuctionData.Entry entry) -> amount(entry, "currentPrice")).reversed();
            case "Most bids" -> Comparator.comparingInt((AuctionData.Entry entry) ->
                    UiUtils.integer(entry.auction(), "bidCount", 0)).reversed();
            case "Newest start" -> Comparator.comparing((AuctionData.Entry entry) -> instant(entry, "startTime")).reversed();
            default -> Comparator.comparingInt((AuctionData.Entry entry) -> statusRank(AuctionData.value(entry.auction(), "status")))
                    .thenComparing(entry -> instant(entry, "endTime"));
        };
        filtered.sort(comparator);
        this.filteredEntries = filtered;
        renderCurrentPage();
    }

    private void renderCurrentPage() {
        auctionGrid.getChildren().clear();
        if (filteredEntries.isEmpty()) {
            paginationBar.setVisible(false);
            paginationBar.setManaged(false);
            showEmpty(allEntries.isEmpty() ? "No auctions scheduled yet" : "No matching lots",
                    allEntries.isEmpty()
                            ? "Sellers can add products in Seller Studio and schedule the first live auction."
                            : "Adjust your search keywords or clear filters to explore more lots.");
            resultCount.setText("0 listings");
            return;
        }

        emptyHost.getChildren().clear();
        emptyHost.setVisible(false);
        emptyHost.setManaged(false);

        int totalPages = Math.max(1, (filteredEntries.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        if (currentPageIndex >= totalPages) {
            currentPageIndex = totalPages - 1;
        }
        int start = currentPageIndex * PAGE_SIZE;
        int end = Math.min(filteredEntries.size(), start + PAGE_SIZE);

        for (int i = start; i < end; i++) {
            AuctionData.Entry entry = filteredEntries.get(i);
            auctionGrid.getChildren().add(AuctionCardFactory.create(entry,
                    selected -> AuctionDetailDialog.show(selected, ignored -> loadData(false))));
        }

        resultCount.setText("Showing " + (start + 1) + "–" + end + " of " + filteredEntries.size()
                + (filteredEntries.size() == 1 ? " lot" : " lots"));
        boolean showPager = totalPages > 1;
        paginationBar.setVisible(showPager);
        paginationBar.setManaged(showPager);
        if (showPager) {
            pageInfoLabel.setText("Page " + (currentPageIndex + 1) + " of " + totalPages);
            prevPageButton.setDisable(currentPageIndex == 0);
            nextPageButton.setDisable(currentPageIndex + 1 >= totalPages);
        }
    }

    private void showEmpty(String title, String message) {
        auctionGrid.getChildren().clear();
        emptyHost.getChildren().setAll(UiUtils.emptyState(title, message));
        emptyHost.setVisible(true);
        emptyHost.setManaged(true);
    }

    private static int statusRank(String status) {
        return switch (status) {
            case "RUNNING" -> 0;
            case "OPEN" -> 1;
            default -> 2;
        };
    }

    private static BigDecimal amount(AuctionData.Entry entry, String field) {
        try {
            return new BigDecimal(AuctionData.value(entry.auction(), field));
        } catch (RuntimeException exception) {
            return BigDecimal.ZERO;
        }
    }

    private static Instant instant(AuctionData.Entry entry, String field) {
        try {
            return Instant.parse(AuctionData.value(entry.auction(), field));
        } catch (RuntimeException exception) {
            return Instant.MAX;
        }
    }
}
