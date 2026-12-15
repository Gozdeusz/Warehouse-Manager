package pl.warehousemanager.ui;

import javafx.beans.binding.Bindings;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;

/** Cards under a list with the details of its selected row: of an order (E-38) and of a delivery (E-39). */
final class Details {

    private static final double TABLE_HEADER_HEIGHT = 34;
    private static final double TABLE_ROW_HEIGHT = 32;
    private static final int MIN_TABLE_ROWS = 1;

    private Details() {
    }

    /** A name and its value; a long value, e.g. an address, wraps onto more lines instead of being cut. */
    static HBox row(String name, String value) {
        Label nameLabel = new Label(name);
        nameLabel.getStyleClass().add("detail-name");
        Label valueLabel = new Label(value);
        valueLabel.setWrapText(true);
        valueLabel.setMinHeight(Region.USE_PREF_SIZE);
        HBox row = new HBox(nameLabel, valueLabel);
        row.getStyleClass().add("detail-row");
        return row;
    }

    /** What to select to see the details. */
    static Label hint(String text) {
        Label hint = new Label(text);
        hint.getStyleClass().add("muted");
        return hint;
    }

    /** Shows all rows of the table: the area with the cards scrolls instead of the table. */
    static void fitToRows(TableView<?> table) {
        table.prefHeightProperty().bind(Bindings.createDoubleBinding(() -> TABLE_HEADER_HEIGHT
                + Math.max(MIN_TABLE_ROWS, table.getItems().size()) * TABLE_ROW_HEIGHT, table.getItems()));
        table.setMinHeight(Region.USE_PREF_SIZE);
        table.setMaxHeight(Region.USE_PREF_SIZE);
    }
}
