package com.auction.client.util;

import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.scene.Node;
import javafx.util.Duration;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Single shared 1-second pulse clock for JavaFX countdown labels.
 * Avoids allocating dozens of individual {@link Timeline} instances on Marketplace and Dashboard,
 * and automatically detaches callbacks when nodes leave the active {@link javafx.scene.Scene}.
 */
public final class CountdownPulse {
    private static final List<Runnable> SUBSCRIBERS = new CopyOnWriteArrayList<>();
    private static Timeline sharedTimeline;

    private CountdownPulse() {
    }

    public static synchronized Runnable subscribe(Runnable onTick) {
        SUBSCRIBERS.add(onTick);
        ensureRunning();
        return () -> unsubscribe(onTick);
    }

    public static void bindToNode(Node owner, Runnable onTick) {
        onTick.run();
        final Runnable[] handle = new Runnable[1];
        if (owner.getScene() != null) {
            handle[0] = subscribe(onTick);
        }
        owner.sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (newScene == null) {
                if (handle[0] != null) {
                    handle[0].run();
                    handle[0] = null;
                }
            } else if (handle[0] == null) {
                onTick.run();
                handle[0] = subscribe(onTick);
            }
        });
    }

    private static synchronized void unsubscribe(Runnable onTick) {
        SUBSCRIBERS.remove(onTick);
        if (SUBSCRIBERS.isEmpty() && sharedTimeline != null) {
            sharedTimeline.stop();
        }
    }

    private static synchronized void ensureRunning() {
        if (sharedTimeline == null) {
            sharedTimeline = new Timeline(new KeyFrame(Duration.seconds(1), event -> {
                for (Runnable tick : SUBSCRIBERS) {
                    try {
                        tick.run();
                    } catch (RuntimeException ignored) {
                    }
                }
            }));
            sharedTimeline.setCycleCount(Timeline.INDEFINITE);
        }
        if (!SUBSCRIBERS.isEmpty()) {
            sharedTimeline.play();
        }
    }
}
