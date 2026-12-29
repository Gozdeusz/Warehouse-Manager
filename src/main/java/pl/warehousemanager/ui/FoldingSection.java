package pl.warehousemanager.ui;

import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.beans.DefaultProperty;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.StringProperty;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleSupplier;

/**
 * A section whose content folds away under its title, eased out; it replaces TitledPane, which animates
 * linearly. The content keeps its height and slides under the title, so a table in it is not laid out anew on every
 * frame. In a split pane the divider decides the section's height, so there the section animates that height itself,
 * between its title and the height given by {@link #setUnfoldedHeight}.
 */
@DefaultProperty("content")
public final class FoldingSection extends VBox {

    private static final Duration DURATION = Duration.millis(250);

    private final Button title = new Button();
    private final Body body = new Body();
    private final ObjectProperty<Node> content = new SimpleObjectProperty<>(this, "content");
    private final BooleanProperty expanded = new SimpleBooleanProperty(this, "expanded", true);
    private final DoubleProperty openness = new SimpleDoubleProperty(this, "openness", 1);
    private final Timeline animation = new Timeline();
    private DoubleSupplier unfoldedHeight;

    /** An unfolded section; FXML sets its title and content. */
    public FoldingSection() {
        getStyleClass().add("folding-section");
        Region arrow = new Region();
        arrow.getStyleClass().add("folding-arrow");
        arrow.rotateProperty().bind(openness.subtract(1).multiply(90)); // to the right when folded, down when open
        title.getStyleClass().add("folding-title");
        title.setGraphic(arrow);
        title.setMaxWidth(Double.MAX_VALUE);
        title.setFocusTraversable(false);
        title.setOnAction(event -> setExpanded(!isExpanded()));
        VBox.setVgrow(body, Priority.ALWAYS);
        getChildren().addAll(title, body);
        content.addListener((observable, previous, node) -> body.show(node));
        openness.addListener(observable -> body.requestLayout());
        expanded.addListener((observable, wasExpanded, nowExpanded) -> fold(nowExpanded));
    }

    /** The title shown next to the arrow. */
    public final StringProperty textProperty() {
        return title.textProperty();
    }

    public final String getText() {
        return title.getText();
    }

    public final void setText(String text) {
        title.setText(text);
    }

    /** The node that folds away under the title. */
    public final ObjectProperty<Node> contentProperty() {
        return content;
    }

    public final Node getContent() {
        return content.get();
    }

    public final void setContent(Node node) {
        content.set(node);
    }

    /** Whether the content is shown; a change folds or unfolds it. */
    public final BooleanProperty expandedProperty() {
        return expanded;
    }

    public final boolean isExpanded() {
        return expanded.get();
    }

    public final void setExpanded(boolean value) {
        expanded.set(value);
    }

    /** For a section in a split pane: how tall it is once unfolded, asked for when it starts to unfold. */
    void setUnfoldedHeight(DoubleSupplier height) {
        unfoldedHeight = height;
    }

    /** Height of the folded section: just its title. */
    double foldedHeight() {
        return snappedTopInset() + title.prefHeight(-1) + snappedBottomInset();
    }

    private void fold(boolean open) {
        animation.stop();
        body.setVisible(true);
        if (getScene() == null || getHeight() == 0) { // not shown yet: nothing to animate
            openness.set(open ? 1 : 0);
            finish(open);
            return;
        }
        List<KeyValue> values = new ArrayList<>(List.of(new KeyValue(openness, open ? 1 : 0, Styles.EASE_OUT)));
        if (unfoldedHeight != null) {
            double target = open ? unfoldedHeight.getAsDouble() : foldedHeight();
            setMinHeight(getHeight());
            setMaxHeight(getHeight());
            values.add(new KeyValue(minHeightProperty(), target, Styles.EASE_OUT));
            values.add(new KeyValue(maxHeightProperty(), target, Styles.EASE_OUT));
        }
        animation.getKeyFrames().setAll(new KeyFrame(DURATION, values.toArray(KeyValue[]::new)));
        animation.setOnFinished(event -> finish(open));
        animation.playFromStart();
    }

    private void finish(boolean open) {
        body.setVisible(open); // the fields of a folded section are not reached with Tab
        setMinHeight(USE_COMPUTED_SIZE);
        setMaxHeight(open ? Double.MAX_VALUE : USE_PREF_SIZE);
    }

    /** Shows the part of the content the section has room for; the content keeps the height it had when unfolded. */
    private final class Body extends Region {

        private final Rectangle clip = new Rectangle();
        private double openHeight;

        Body() {
            getStyleClass().add("folding-content");
            setClip(clip);
        }

        void show(Node node) {
            if (node == null) {
                getChildren().clear();
            } else {
                getChildren().setAll(node);
            }
        }

        private Node node() {
            return getChildren().isEmpty() ? null : getChildren().get(0);
        }

        @Override
        protected double computeMinWidth(double height) {
            return snappedLeftInset() + (node() == null ? 0 : node().minWidth(-1)) + snappedRightInset();
        }

        @Override
        protected double computePrefWidth(double height) {
            return snappedLeftInset() + (node() == null ? 0 : node().prefWidth(-1)) + snappedRightInset();
        }

        @Override
        protected double computeMinHeight(double width) {
            return node() == null ? 0 : (insetsHeight() + node().minHeight(innerWidth(width))) * openness.get();
        }

        @Override
        protected double computePrefHeight(double width) {
            return node() == null ? 0 : (insetsHeight() + node().prefHeight(innerWidth(width))) * openness.get();
        }

        @Override
        protected void layoutChildren() {
            double height = getHeight();
            if (openness.get() == 1) {
                openHeight = height;
            }
            double full = Math.max(height, openHeight);
            if (node() != null) {
                node().resizeRelocate(snappedLeftInset(), height - full + snappedTopInset(),
                        getWidth() - snappedLeftInset() - snappedRightInset(), full - insetsHeight());
            }
            clip.setWidth(getWidth());
            clip.setHeight(height);
        }

        private double insetsHeight() {
            return snappedTopInset() + snappedBottomInset();
        }

        private double innerWidth(double width) {
            return width < 0 ? -1 : width - snappedLeftInset() - snappedRightInset();
        }
    }
}
