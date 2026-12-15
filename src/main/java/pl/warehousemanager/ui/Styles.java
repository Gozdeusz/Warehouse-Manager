package pl.warehousemanager.ui;

import javafx.animation.Interpolator;
import javafx.scene.text.Font;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Objects;

/** The application's single stylesheet (TECHNICAL_DESIGN 1), the fonts it uses and the easing of its animations. */
public final class Styles {

    static final String STYLESHEET = Objects.requireNonNull(Styles.class.getResource("app.css")).toExternalForm();
    /** Ease-out (E-38): an animation answers a click at once and slows down only as it settles. */
    static final Interpolator EASE_OUT = Interpolator.SPLINE(0, 0, 0.2, 1);

    private static final Logger log = LoggerFactory.getLogger(Styles.class);
    private static final List<String> FONTS = List.of("Manrope-Regular", "Manrope-SemiBold", "Manrope-Bold",
            "BarlowCondensed-SemiBold", "BarlowCondensed-Bold");

    private Styles() {
    }

    /** Registers the fonts before the first window is shown; without a font the system font is used. */
    public static void loadFonts() {
        for (String font : FONTS) {
            try (InputStream file = Styles.class.getResourceAsStream("/fonts/" + font + ".ttf")) {
                if (file == null || Font.loadFont(file, 13) == null) {
                    log.warn("Font {} could not be loaded, the system font is used instead", font);
                }
            } catch (IOException e) {
                log.warn("Font {} could not be loaded, the system font is used instead", font, e);
            }
        }
    }
}
