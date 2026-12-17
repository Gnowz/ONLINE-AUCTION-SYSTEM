package com.auction.auction.event;

import com.auction.common.model.AuctionUpdate;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;

public class AuctionEventPublisher {
    private static final Logger LOGGER = Logger.getLogger(AuctionEventPublisher.class.getName());
    private final List<AuctionListener> listeners = new CopyOnWriteArrayList<>();

    public void addListener(AuctionListener listener) {
        listeners.add(Objects.requireNonNull(listener));
    }

    public void removeListener(AuctionListener listener) {
        listeners.remove(listener);
    }

    public void publish(AuctionUpdate update) {
        for (AuctionListener listener : listeners) {
            try {
                listener.onAuctionUpdated(update);
            } catch (RuntimeException exception) {
                LOGGER.log(Level.WARNING, "Listener xử lý sự kiện thất bại", exception);
            }
        }
    }
}
