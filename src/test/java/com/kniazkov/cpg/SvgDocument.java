/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/** Reads the Graphviz node and edge groups from an SVG without resolving the external DTD. */
final class SvgDocument {
    final List<Element> nodes;
    final List<Element> edges;

    SvgDocument(Path path) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        var svg = factory.newDocumentBuilder().parse(path.toFile()).getDocumentElement();
        assertEquals("svg", svg.getLocalName());
        assertEquals("http://www.w3.org/2000/svg", svg.getNamespaceURI());
        var groups = elements(svg, "g");
        nodes = groups.stream().filter(e -> e.getAttribute("class").equals("node")).toList();
        edges = groups.stream().filter(e -> e.getAttribute("class").equals("edge")).toList();
    }

    List<Element> matching(String... labels) {
        return nodes.stream().filter(n -> labelsOn(n).containsAll(Arrays.asList(labels))).toList();
    }

    /** Graphviz puts separately styled runs on the same baseline for a property row. */
    private static Set<String> labelsOn(Element group) {
        var labels = new HashSet<String>();
        var lines = new HashMap<String, String>();
        for (var run : elements(group, "text")) {
            String text = run.getTextContent();
            labels.add(text);
            lines.merge(run.getAttribute("y"), text, String::concat);
        }
        labels.addAll(lines.values());
        return labels;
    }

    Element one(String... labels) {
        var found = matching(labels);
        assertEquals(1, found.size(), Arrays.toString(labels));
        return found.getFirst();
    }

    boolean connects(Element from, Element to, String label) {
        String title = title(from) + "->" + title(to);
        return edges.stream().anyMatch(edge -> title(edge).equals(title) && texts(edge).contains(label));
    }

    static String title(Element group) {
        return elements(group, "title").getFirst().getTextContent();
    }

    static List<String> texts(Element group) {
        return elements(group, "text").stream().map(Element::getTextContent).toList();
    }

    static List<Element> elements(Element group, String tag) {
        NodeList list = group.getElementsByTagNameNS("*", tag);
        return IntStream.range(0, list.getLength()).mapToObj(i -> (Element) list.item(i)).toList();
    }
}
