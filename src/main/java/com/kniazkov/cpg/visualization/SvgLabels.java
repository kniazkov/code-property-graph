/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.visualization;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.regex.Pattern;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;

/** Lets the SVG viewer center an entire label line with the font it actually displays. */
final class SvgLabels {
    private static final String SVG = "http://www.w3.org/2000/svg";
    private static final String NUMBER = "[-+]?(?:\\d*\\.)?\\d+(?:[eE][-+]?\\d+)?";
    private static final Pattern POINT = Pattern.compile("(" + NUMBER + ")," + NUMBER);

    private SvgLabels() { }

    static byte[] center(byte[] svg) throws IOException {
        try {
            var factory = DocumentBuilderFactory.newDefaultNSInstance();
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            var document = factory.newDocumentBuilder().parse(new ByteArrayInputStream(svg));
            var graph = (Element) document.getElementsByTagNameNS(SVG, "g").item(0);
            if (graph == null || !List.of(graph.getAttribute("class").split("\\s+")).contains("cpg")) {
                return svg;
            }
            for (var child = graph.getFirstChild(); child != null; child = child.getNextSibling()) {
                if (child instanceof Element group && "node".equals(group.getAttribute("class"))) {
                    centerNode(group);
                }
            }
            var output = new ByteArrayOutputStream(svg.length);
            TransformerFactory.newDefaultInstance().newTransformer().transform(new DOMSource(document), new StreamResult(output));
            return output.toByteArray();
        } catch (ParserConfigurationException | SAXException | TransformerException failure) {
            throw new IOException("Cannot lay out Graphviz SVG labels", failure);
        }
    }

    private static void centerNode(Element node) {
        var rows = new LinkedHashMap<String, List<Element>>();
        String outline = "";
        for (var child = node.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof Element element) {
                switch (element.getLocalName()) {
                    case "path" -> outline = element.getAttribute("d");
                    case "polygon" -> outline = element.getAttribute("points");
                    case "text" -> rows.computeIfAbsent(element.getAttribute("y"), y -> new ArrayList<>()).add(element);
                }
            }
        }
        // Graphviz uses absolute coordinate pairs for rounded boxes and folder outlines.
        var xs = POINT.matcher(outline).results().mapToDouble(p -> Double.parseDouble(p.group(1))).summaryStatistics();
        if (xs.getCount() > 0) {
            double center = (xs.getMin() + xs.getMax()) / 2;
            rows.values().forEach(runs -> centerLine(runs, center));
        }
    }

    private static void centerLine(List<Element> runs, double center) {
        var first = runs.getFirst();
        // Graphviz centers the whole row before positioning each styled run from the left.
        double width = 2 * (center - Double.parseDouble(first.getAttribute("x")));
        var line = first;
        if (runs.size() > 1) {
            var document = first.getOwnerDocument();
            line = document.createElementNS(SVG, "text");
            for (String attr : List.of("y", "font-family", "font-size")) {
                line.setAttribute(attr, first.getAttribute(attr));
            }
            line.setAttributeNS(XMLConstants.XML_NS_URI, "xml:space", "preserve");
            first.getParentNode().insertBefore(line, first);
            for (var run : runs) {
                run.removeAttribute("x");
                run.removeAttribute("y");
                run.removeAttribute("text-anchor");
                for (String attr : List.of("font-family", "font-size")) {
                    if (run.getAttribute(attr).equals(line.getAttribute(attr))) {
                        run.removeAttribute(attr);
                    }
                }
                line.appendChild(document.renameNode(run, SVG, "tspan"));
            }
        }
        line.setAttribute("text-anchor", "middle");
        line.setAttribute("x", Double.toString(center));
        if (width > 0) {
            line.setAttribute("textLength", Double.toString(width));
            line.setAttribute("lengthAdjust", "spacingAndGlyphs");
        }
    }
}
