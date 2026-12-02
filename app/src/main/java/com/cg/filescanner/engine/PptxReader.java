package com.cg.filescanner.engine;

import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.parsers.DocumentBuilderFactory;

/**
 * Pure Java OOXML (.pptx) slide reader extracting slide text blocks and embedded
 * slide images in presentation order.
 */
public final class PptxReader {

    public static class SlideData {
        public final int slideNumber;
        public final String text;
        public final List<byte[]> images;

        public SlideData(int slideNumber, String text, List<byte[]> images) {
            this.slideNumber = slideNumber;
            this.text = text;
            this.images = images;
        }
    }

    private PptxReader() {
    }

    public static List<SlideData> readSlides(InputStream pptxStream) throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipInputStream zis = new ZipInputStream(pptxStream)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (!entry.isDirectory()) {
                    entries.put(entry.getName(), readAllBytes(zis));
                }
            }
        }

        TreeMap<Integer, byte[]> slideXmlMap = new TreeMap<>();
        for (Map.Entry<String, byte[]> e : entries.entrySet()) {
            String key = e.getKey();
            if (key.startsWith("ppt/slides/slide") && key.endsWith(".xml")) {
                String numStr = key.substring("ppt/slides/slide".length(), key.length() - ".xml".length());
                try {
                    slideXmlMap.put(Integer.parseInt(numStr), e.getValue());
                } catch (NumberFormatException ignored) {
                }
            }
        }

        if (slideXmlMap.isEmpty()) {
            throw new IOException("No slides found in .pptx file");
        }

        List<SlideData> slides = new ArrayList<>();
        for (Map.Entry<Integer, byte[]> slideEntry : slideXmlMap.entrySet()) {
            int num = slideEntry.getKey();
            String slideText = extractSlideText(slideEntry.getValue());
            List<byte[]> slideImages = extractSlideImages(num, entries);
            slides.add(new SlideData(num, slideText, slideImages));
        }
        return slides;
    }

    private static String extractSlideText(byte[] xml) throws IOException {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(true);
            Document doc = f.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
            NodeList pNodes = doc.getElementsByTagNameNS("*", "p");
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < pNodes.getLength(); i++) {
                org.w3c.dom.Element p = (org.w3c.dom.Element) pNodes.item(i);
                NodeList tNodes = p.getElementsByTagNameNS("*", "t");
                if (tNodes.getLength() == 0) {
                    continue;
                }
                if (sb.length() > 0) {
                    sb.append('\n');
                }
                for (int j = 0; j < tNodes.getLength(); j++) {
                    sb.append(tNodes.item(j).getTextContent());
                }
            }
            return sb.toString().trim();
        } catch (Exception e) {
            throw new IOException("Failed to parse slide XML", e);
        }
    }

    private static List<byte[]> extractSlideImages(int slideNum, Map<String, byte[]> entries) {
        List<byte[]> imgs = new ArrayList<>();
        String relsPath = "ppt/slides/_rels/slide" + slideNum + ".xml.rels";
        byte[] relsXml = entries.get(relsPath);
        if (relsXml == null) {
            return imgs;
        }
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(true);
            Document doc = f.newDocumentBuilder().parse(new ByteArrayInputStream(relsXml));
            NodeList rels = doc.getElementsByTagName("Relationship");
            for (int i = 0; i < rels.getLength(); i++) {
                org.w3c.dom.Element el = (org.w3c.dom.Element) rels.item(i);
                String target = el.getAttribute("Target");
                if (target != null && target.contains("media/")) {
                    String normalized = target.replace("../", "ppt/");
                    byte[] media = entries.get(normalized);
                    if (media != null && media.length > 0) {
                        imgs.add(media);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return imgs;
    }

    private static byte[] readAllBytes(InputStream in) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int len;
        while ((len = in.read(buf)) != -1) {
            baos.write(buf, 0, len);
        }
        return baos.toByteArray();
    }
}
