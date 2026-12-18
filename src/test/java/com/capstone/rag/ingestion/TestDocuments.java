package com.capstone.rag.ingestion;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static java.nio.charset.StandardCharsets.UTF_16BE;
import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.springframework.ai.document.Document;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;

/** Builds real PDF, DOCX, PPTX and HTML files with the JDK only, so no binary is committed. */
final class TestDocuments {

  /** Appears in the body text of fixtures that include it, for log-leak checks. */
  static final String SENTINEL = "zq-sentinel-7731";

  private static final int MAX_LINE = 80;
  private static final int PAGE_HEIGHT = 14000;
  private static final String[] WORDS = {
    "alpha",
    "bravo",
    "charlie",
    "delta",
    "echo",
    "foxtrot",
    "golf",
    "hotel",
    "india",
    "juliet",
    "kilo",
    "lima",
    "mike",
    "november",
    "oscar",
    "papa",
    "quebec",
    "romeo",
    "sierra",
    "tango",
    "uniform",
    "victor",
    "whiskey",
    "xray",
    "yankee",
    "zulu",
    "river",
    "stone",
    "garden",
    "window",
    "forest",
    "bridge",
    "candle",
    "meadow",
    "harbor",
    "lantern",
    "pebble",
    "orchard",
    "summit",
    "valley"
  };

  record Run(String text, String propertiesXml) {}

  private static final String NS_W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
  private static final String NS_P = "http://schemas.openxmlformats.org/presentationml/2006/main";
  private static final String NS_A = "http://schemas.openxmlformats.org/drawingml/2006/main";
  private static final String NS_R =
      "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
  private static final String REL_NS =
      "http://schemas.openxmlformats.org/package/2006/relationships";
  private static final String CT_BASE = "application/vnd.openxmlformats-officedocument.";

  private TestDocuments() {}

  static byte[] pdf(List<String> pageTexts, Map<String, String> infoEntries) {
    int pageCount = pageTexts.size();
    List<String> objects = new ArrayList<>();
    StringBuilder kids = new StringBuilder();
    for (int i = 0; i < pageCount; i++) {
      kids.append(5 + 2 * i).append(" 0 R ");
    }
    objects.add("<< /Type /Catalog /Pages 2 0 R >>");
    objects.add("<< /Type /Pages /Kids [" + kids + "] /Count " + pageCount + " >>");
    objects.add("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>");
    objects.add(infoDictionary(infoEntries));
    for (int i = 0; i < pageCount; i++) {
      objects.add(
          "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 "
              + PAGE_HEIGHT
              + "] /Resources << /Font << /F1 3 0 R >> >> /Contents "
              + (6 + 2 * i)
              + " 0 R >>");
      String stream = contentStream(pageTexts.get(i));
      objects.add("<< /Length " + stream.length() + " >>\nstream\n" + stream + "\nendstream");
    }
    return assemblePdf(objects);
  }

  private static String infoDictionary(Map<String, String> entries) {
    StringBuilder info = new StringBuilder("<< ");
    entries.forEach((key, value) ->
        info.append('/').append(key).append(" <FEFF").append(hex(value)).append("> "));
    return info.append(">>").toString();
  }

  private static String hex(String value) {
    StringBuilder out = new StringBuilder();
    for (byte b : value.getBytes(UTF_16BE)) {
      out.append(String.format("%02X", b));
    }
    return out.toString();
  }

  private static String contentStream(String text) {
    StringBuilder stream =
        new StringBuilder("BT /F1 11 Tf 14 TL 50 " + (PAGE_HEIGHT - 50) + " Td\n");
    for (String line : wrap(text)) {
      stream.append('(').append(escape(line)).append(") Tj T*\n");
    }
    return stream.append("ET").toString();
  }

  private static List<String> wrap(String text) {
    List<String> lines = new ArrayList<>();
    StringBuilder line = new StringBuilder();
    for (String word : text.split(" ", -1)) {
      if (line.length() > 0 && line.length() + 1 + word.length() > MAX_LINE) {
        lines.add(line.toString());
        line.setLength(0);
      }
      line.append(line.length() > 0 ? " " : "").append(word);
      while (line.length() > MAX_LINE) {
        lines.add(line.substring(0, MAX_LINE));
        line.delete(0, MAX_LINE);
      }
    }
    lines.add(line.toString());
    return lines;
  }

  private static String escape(String text) {
    StringBuilder out = new StringBuilder();
    for (char c : text.toCharArray()) {
      if (c == '\\' || c == '(' || c == ')') {
        out.append('\\');
      }
      out.append(c < 128 ? c : '?');
    }
    return out.toString();
  }

  private static byte[] assemblePdf(List<String> objects) {
    StringBuilder pdf = new StringBuilder("%PDF-1.4\n");
    List<Integer> offsets = new ArrayList<>();
    for (int i = 0; i < objects.size(); i++) {
      offsets.add(pdf.length());
      pdf.append(i + 1).append(" 0 obj\n").append(objects.get(i)).append("\nendobj\n");
    }
    int xref = pdf.length();
    pdf.append("xref\n0 ").append(objects.size() + 1).append("\n0000000000 65535 f \n");
    for (int offset : offsets) {
      pdf.append(String.format("%010d 00000 n \n", offset));
    }
    pdf.append("trailer\n<< /Size ")
        .append(objects.size() + 1)
        .append(" /Root 1 0 R /Info 4 0 R >>\n");
    pdf.append("startxref\n").append(xref).append("\n%%EOF\n");
    return pdf.toString().getBytes(ISO_8859_1);
  }

  static byte[] docx(List<Run> runs, Map<String, String> coreProperties) {
    StringBuilder body = new StringBuilder("<w:p>");
    for (Run run : runs) {
      body.append("<w:r>");
      if (!run.propertiesXml().isEmpty()) {
        body.append("<w:rPr>").append(run.propertiesXml()).append("</w:rPr>");
      }
      body.append("<w:t xml:space=\"preserve\">")
          .append(xmlEscape(run.text()))
          .append("</w:t></w:r>");
    }
    return docxFromBodyXml(body.append("</w:p>").toString(), coreProperties);
  }

  /**
   * A DOCX whose body is the given WordprocessingML (used for markup {@link Run} cannot express).
   */
  static byte[] docxFromBodyXml(String bodyXml, Map<String, String> coreProperties) {
    String document =
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?><w:document xmlns:w=\""
            + NS_W
            + "\">"
            + bodyXml
            + "</w:document>";
    String contentTypes =
        contentTypes(
            override("/word/document.xml", CT_BASE + "wordprocessingml.document.main+xml"),
            override(
                "/docProps/core.xml",
                "application/vnd.openxmlformats-package.core-properties+xml"));
    Map<String, String> parts = new LinkedHashMap<>();
    parts.put("[Content_Types].xml", contentTypes);
    parts.put(
        "_rels/.rels",
        rels(
            rel("rId1", NS_R + "/officeDocument", "word/document.xml"),
            rel(
                "rId2",
                "http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties",
                "docProps/core.xml")));
    parts.put("word/document.xml", document);
    parts.put("docProps/core.xml", coreXml(coreProperties));
    return zip(parts);
  }

  static byte[] pptx(
      List<String> slideTexts,
      Set<Integer> hiddenSlideNumbers,
      Map<String, String> coreProperties) {
    Map<String, String> parts = new LinkedHashMap<>();
    List<String> overrides = new ArrayList<>();
    overrides.add(
        override("/ppt/presentation.xml", CT_BASE + "presentationml.presentation.main+xml"));
    overrides.add(
        override("/ppt/slideMasters/slideMaster1.xml", CT_BASE + "presentationml.slideMaster+xml"));
    overrides.add(
        override("/ppt/slideLayouts/slideLayout1.xml", CT_BASE + "presentationml.slideLayout+xml"));
    overrides.add(
        override(
            "/docProps/core.xml", "application/vnd.openxmlformats-package.core-properties+xml"));
    StringBuilder slideIds = new StringBuilder();
    List<String> presentationRels = new ArrayList<>();
    presentationRels.add(rel("rId1", NS_R + "/slideMaster", "slideMasters/slideMaster1.xml"));
    for (int i = 1; i <= slideTexts.size(); i++) {
      overrides.add(
          override("/ppt/slides/slide" + i + ".xml", CT_BASE + "presentationml.slide+xml"));
      slideIds
          .append("<p:sldId id=\"")
          .append(255 + i)
          .append("\" r:id=\"rId")
          .append(i + 1)
          .append("\"/>");
      presentationRels.add(rel("rId" + (i + 1), NS_R + "/slide", "slides/slide" + i + ".xml"));
      parts.put(
          "ppt/slides/slide" + i + ".xml",
          slideXml(slideTexts.get(i - 1), hiddenSlideNumbers.contains(i)));
      parts.put(
          "ppt/slides/_rels/slide" + i + ".xml.rels",
          rels(rel("rId1", NS_R + "/slideLayout", "../slideLayouts/slideLayout1.xml")));
    }
    parts.put("[Content_Types].xml", contentTypes(overrides.toArray(String[]::new)));
    parts.put(
        "_rels/.rels",
        rels(
            rel("rId1", NS_R + "/officeDocument", "ppt/presentation.xml"),
            rel(
                "rId2",
                "http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties",
                "docProps/core.xml")));
    parts.put("ppt/presentation.xml", presentationXml(slideIds.toString()));
    parts.put("ppt/_rels/presentation.xml.rels", rels(presentationRels.toArray(String[]::new)));
    parts.put("ppt/slideMasters/slideMaster1.xml", masterXml());
    parts.put(
        "ppt/slideMasters/_rels/slideMaster1.xml.rels",
        rels(rel("rId1", NS_R + "/slideLayout", "../slideLayouts/slideLayout1.xml")));
    parts.put("ppt/slideLayouts/slideLayout1.xml", layoutXml());
    parts.put(
        "ppt/slideLayouts/_rels/slideLayout1.xml.rels",
        rels(rel("rId1", NS_R + "/slideMaster", "../slideMasters/slideMaster1.xml")));
    parts.put("docProps/core.xml", coreXml(coreProperties));
    return zip(parts);
  }

  static String html(String bodyHtml, Map<String, String> metaTags) {
    StringBuilder head = new StringBuilder();
    metaTags.forEach((name, content) -> {
      if (name.equals("title")) {
        head.append("<title>").append(xmlEscape(content)).append("</title>");
      } else {
        head.append("<meta name=\"")
            .append(xmlEscape(name))
            .append("\" content=\"")
            .append(xmlEscape(content))
            .append("\">");
      }
    });
    return "<html><head>" + head + "</head><body>" + bodyHtml + "</body></html>";
  }

  static Resource file(Path dir, String name, byte[] bytes) {
    try {
      Path path = dir.resolve(name);
      Files.write(path, bytes);
      return new FileSystemResource(path);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  static List<Document> withTags(List<Document> pages) {
    List<Document> tagged = new ArrayList<>();
    for (Document page : pages) {
      Map<String, Object> metadata = new LinkedHashMap<>(page.getMetadata());
      metadata.put("tenantId", "t1");
      metadata.put("sensitivityLabel", "internal");
      metadata.put("allowedRoles", List.of("kb-reader"));
      tagged.add(Document.builder().text(page.getText()).metadata(metadata).build());
    }
    return tagged;
  }

  static String words(int count) {
    StringBuilder out = new StringBuilder();
    for (int i = 0; i < count; i++) {
      out.append(i > 0 ? " " : "").append(WORDS[i % WORDS.length]);
    }
    return out.toString();
  }

  private static String coreXml(Map<String, String> properties) {
    StringBuilder xml =
        new StringBuilder(
            "<?xml version=\"1.0\" encoding=\"UTF-8\"?><cp:coreProperties"
                + " xmlns:cp=\"http://schemas.openxmlformats.org/package/2006/metadata/core-properties\""
                + " xmlns:dc=\"http://purl.org/dc/elements/1.1/\">");
    properties.forEach((key, value) -> {
      String tag = key.equals("keywords") ? "cp:keywords" : "dc:" + key;
      xml.append('<')
          .append(tag)
          .append('>')
          .append(xmlEscape(value))
          .append("</")
          .append(tag)
          .append('>');
    });
    return xml.append("</cp:coreProperties>").toString();
  }

  private static String slideXml(String text, boolean hidden) {
    return "<?xml version=\"1.0\" encoding=\"UTF-8\"?><p:sld xmlns:a=\""
        + NS_A
        + "\" xmlns:r=\""
        + NS_R
        + "\" xmlns:p=\""
        + NS_P
        + "\""
        + (hidden ? " show=\"0\"" : "")
        + "><p:cSld><p:spTree>"
        + groupProperties()
        + "<p:sp><p:nvSpPr><p:cNvPr id=\"2\" name=\"Text\"/><p:cNvSpPr txBox=\"1\"/><p:nvPr/>"
        + "</p:nvSpPr><p:spPr/><p:txBody><a:bodyPr/><a:p><a:r><a:t>"
        + xmlEscape(text)
        + "</a:t></a:r></a:p></p:txBody></p:sp></p:spTree></p:cSld></p:sld>";
  }

  private static String groupProperties() {
    return "<p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/>";
  }

  private static String presentationXml(String slideIds) {
    return "<?xml version=\"1.0\" encoding=\"UTF-8\"?><p:presentation xmlns:a=\""
        + NS_A
        + "\" xmlns:r=\""
        + NS_R
        + "\" xmlns:p=\""
        + NS_P
        + "\"><p:sldMasterIdLst><p:sldMasterId id=\"2147483648\" r:id=\"rId1\"/></p:sldMasterIdLst>"
        + "<p:sldIdLst>"
        + slideIds
        + "</p:sldIdLst><p:sldSz cx=\"9144000\" cy=\"6858000\"/><p:notesSz cx=\"6858000\" cy=\"9144000\"/>"
        + "</p:presentation>";
  }

  private static String masterXml() {
    return "<?xml version=\"1.0\" encoding=\"UTF-8\"?><p:sldMaster xmlns:a=\""
        + NS_A
        + "\" xmlns:r=\""
        + NS_R
        + "\" xmlns:p=\""
        + NS_P
        + "\"><p:cSld><p:spTree>"
        + groupProperties()
        + "</p:spTree></p:cSld><p:clrMap bg1=\"lt1\" tx1=\"dk1\" bg2=\"lt2\" tx2=\"dk2\" accent1=\"accent1\""
        + " accent2=\"accent2\" accent3=\"accent3\" accent4=\"accent4\" accent5=\"accent5\""
        + " accent6=\"accent6\" hlink=\"hlink\" folHlink=\"folHlink\"/><p:sldLayoutIdLst>"
        + "<p:sldLayoutId id=\"2147483649\" r:id=\"rId1\"/></p:sldLayoutIdLst></p:sldMaster>";
  }

  private static String layoutXml() {
    return "<?xml version=\"1.0\" encoding=\"UTF-8\"?><p:sldLayout xmlns:a=\""
        + NS_A
        + "\" xmlns:r=\""
        + NS_R
        + "\" xmlns:p=\""
        + NS_P
        + "\" type=\"blank\"><p:cSld name=\"Blank\"><p:spTree>"
        + groupProperties()
        + "</p:spTree></p:cSld></p:sldLayout>";
  }

  private static String contentTypes(String... overrides) {
    return "<?xml version=\"1.0\" encoding=\"UTF-8\"?><Types"
        + " xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default"
        + " Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
        + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
        + String.join("", overrides)
        + "</Types>";
  }

  private static String override(String partName, String contentType) {
    return "<Override PartName=\"" + partName + "\" ContentType=\"" + contentType + "\"/>";
  }

  private static String rels(String... relationships) {
    return "<?xml version=\"1.0\" encoding=\"UTF-8\"?><Relationships xmlns=\""
        + REL_NS
        + "\">"
        + String.join("", relationships)
        + "</Relationships>";
  }

  private static String rel(String id, String type, String target) {
    return "<Relationship Id=\"" + id + "\" Type=\"" + type + "\" Target=\"" + target + "\"/>";
  }

  private static String xmlEscape(String text) {
    return text.replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;");
  }

  /** Copies a zip, replacing {@code from} with {@code to} in the text of one entry. */
  static byte[] replaceInZip(byte[] zipBytes, String entryName, String from, String to) {
    Map<String, String> parts = new LinkedHashMap<>();
    try (java.util.zip.ZipInputStream in =
        new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(zipBytes))) {
      for (ZipEntry e = in.getNextEntry(); e != null; e = in.getNextEntry()) {
        String text = new String(in.readAllBytes(), UTF_8);
        parts.put(e.getName(), e.getName().equals(entryName) ? text.replace(from, to) : text);
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return zip(parts);
  }

  private static byte[] zip(Map<String, String> parts) {
    try (ByteArrayOutputStream out = new ByteArrayOutputStream();
        ZipOutputStream zip = new ZipOutputStream(out)) {
      for (Map.Entry<String, String> part : parts.entrySet()) {
        zip.putNextEntry(new ZipEntry(part.getKey()));
        zip.write(part.getValue().getBytes(UTF_8));
        zip.closeEntry();
      }
      zip.finish();
      return out.toByteArray();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
