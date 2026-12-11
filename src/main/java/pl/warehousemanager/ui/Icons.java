package pl.warehousemanager.ui;

import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.image.Image;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.SVGPath;
import javafx.scene.transform.Scale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

/**
 * Tabler Icons (MIT licence) from resources/icons, drawn as vector shapes, so the stylesheet sets their colour
 * (-wm-icon-color). Outline and filled icons are both supported. The application's logos are PNG images.
 */
final class Icons {

    private static final Logger log = LoggerFactory.getLogger(Icons.class);
    private static final double VIEW_BOX = 24;
    private static final Image APP_LOGO = image("app-logo.png");

    private Icons() {
    }

    static Node of(String name, double size) {
        Element svg;
        try {
            svg = read(name);
        } catch (IOException | ParserConfigurationException | SAXException e) {
            log.warn("Icon {} could not be loaded", name, e);
            return new Group();
        }
        String style = "none".equals(svg.getAttribute("fill")) ? "icon-outline" : "icon-filled";
        Rectangle frame = new Rectangle(VIEW_BOX, VIEW_BOX, Color.TRANSPARENT); // every icon takes the same space
        Group icon = new Group(scaled(frame, size));
        NodeList paths = svg.getElementsByTagName("path");
        for (int i = 0; i < paths.getLength(); i++) {
            Element path = (Element) paths.item(i);
            if ("none".equals(path.getAttribute("stroke")) && "none".equals(path.getAttribute("fill"))) {
                continue; // the invisible frame of a Tabler icon
            }
            SVGPath shape = new SVGPath();
            shape.setContent(path.getAttribute("d"));
            shape.getStyleClass().add(style);
            icon.getChildren().add(scaled(shape, size));
        }
        icon.getStyleClass().add("icon");
        return icon;
    }

    /** The application's logo: window icon and the top of the menu. */
    static Image appLogo() {
        return APP_LOGO;
    }

    /** The logo with the application's name, above the login form. */
    static Image loginLogo() {
        return image("login-logo.png");
    }

    private static Image image(String file) {
        return new Image(Objects.requireNonNull(Icons.class.getResource("/icons/" + file), file).toExternalForm());
    }

    private static Element read(String name) throws IOException, ParserConfigurationException, SAXException {
        try (InputStream file = Icons.class.getResourceAsStream("/icons/" + name + ".svg")) {
            if (file == null) {
                throw new IOException("No file icons/" + name + ".svg");
            }
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            return factory.newDocumentBuilder().parse(file).getDocumentElement();
        }
    }

    private static Node scaled(Node node, double size) {
        node.getTransforms().add(new Scale(size / VIEW_BOX, size / VIEW_BOX, 0, 0));
        return node;
    }
}
