package pl.warehousemanager.ui;

import javafx.animation.AnimationTimer;
import javafx.util.Duration;

import java.util.function.DoubleConsumer;

/** Runs the animations of the views: a module sliding in, the bars of a chart, the figures of the main panel. */
final class Animations {

    private static final double LONGEST_STEP_MILLIS = 20;

    private Animations() {
    }

    /**
     * Passes a value rising from 0 to 1, eased out, with every frame. A frame that takes long, e.g. the first layout of
     * a view, delays the animation instead of cutting off its beginning (E-43).
     */
    static AnimationTimer play(Duration duration, DoubleConsumer onFrame) {
        AnimationTimer animation = new AnimationTimer() {
            private long previousFrame;
            private double played;

            @Override
            public void handle(long now) {
                if (previousFrame != 0) {
                    played += Math.min((now - previousFrame) / 1e6, LONGEST_STEP_MILLIS);
                }
                previousFrame = now;
                double progress = Math.min(1, played / duration.toMillis());
                onFrame.accept(Styles.EASE_OUT.interpolate(0.0, 1.0, progress));
                if (progress == 1) {
                    stop();
                }
            }
        };
        animation.start();
        return animation;
    }
}
