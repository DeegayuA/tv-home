package com.gathin.tvhome;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.StringReader;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

/** Media servers of the home network (DLNA, UPnP AV). No Android classes: it runs in plain unit tests. */
final class Dlna {
    private static final String SEARCH = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\n"
            + "MAN: \"ssdp:discover\"\r\nMX: 2\r\nST: urn:schemas-upnp-org:device:MediaServer:1\r\n\r\n";
    private static final String CONTENT = "urn:schemas-upnp-org:service:ContentDirectory:";
    private static final List<String> SUBTITLES = Arrays.asList("text/srt", "application/x-subrip", "text/x-srt");
    /** No answer of a server is read beyond this: a box on the network must not fill the memory. */
    private static final int MAX = 4 * 1024 * 1024;
    /** So many "<" and "=" at most in one answer: each of them can become an object in the memory. */
    private static final int MARKS = 200_000;
    private static final int PAGE = 200;

    static final class Server {
        final String name;
        final String udn;
        final String control;
        final String type;

        Server(String name, String udn, String control, String type) {
            this.name = name;
            this.udn = udn;
            this.control = control;
            this.type = type;
        }
    }

    static final class Entry {
        final String id;
        final String title;
        final boolean folder;
        final String url;
        final long millis;
        final String subtitles;

        Entry(String id, String title, boolean folder, String url, long millis, String subtitles) {
            this.id = id;
            this.title = title;
            this.folder = folder;
            this.url = url;
            this.millis = millis;
            this.subtitles = subtitles;
        }
    }

    private Dlna() {}

    /** Blocks for about millis: asks the network, reads the description of every answerer. Empty when none. Never throws. */
    static List<Server> find(int millis) {
        List<Server> out = new ArrayList<>();
        Set<String> locations = new LinkedHashSet<>();
        long end = now() + millis;
        try (DatagramSocket socket = new DatagramSocket()) {
            byte[] ask = SEARCH.getBytes(StandardCharsets.US_ASCII);
            DatagramPacket question = new DatagramPacket(ask, ask.length, InetAddress.getByName("239.255.255.250"), 1900);
            byte[] buffer = new byte[4096];
            // Short steps: the question goes out three times, because one packet is easily lost.
            socket.setSoTimeout(100);
            long next = now();
            for (int sent = 0; now() < end; ) {
                if (sent < 3 && now() >= next) {
                    socket.send(question);
                    sent++;
                    next += 300;
                }
                DatagramPacket answer = new DatagramPacket(buffer, buffer.length);
                try {
                    socket.receive(answer);
                } catch (SocketTimeoutException e) {
                    continue;
                }
                String location = location(new String(buffer, 0, answer.getLength(), StandardCharsets.UTF_8));
                if (web(location)) locations.add(location);
            }
        } catch (Exception e) {
            // No network: what was heard until now still counts.
        }
        // ponytail: one description after the other; fetch them side by side if a home ever has many dead answerers.
        long last = end + 4000;
        Set<String> seen = new HashSet<>();
        for (String location : locations) {
            long left = last - now();
            if (left <= 0) break;
            try {
                Server found = server(http(location, null, null, (int) Math.min(2000, left), (int) Math.min(4000, left), last), location);
                if (found != null && seen.add(found.udn.isEmpty() ? found.control : found.udn)) out.add(found);
            } catch (Exception e) {
                // This one does not answer: the others still count.
            }
        }
        out.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
        return out;
    }

    /** Blocks: the folders and videos inside id ("0" is the top). IOException when the server does not answer properly. */
    static List<Entry> list(Server server, String id) throws IOException {
        List<Entry> out = new ArrayList<>();
        try {
            String action = "\"" + server.type + "#Browse\"";
            // ponytail: at most 2000 objects of one folder are asked for; load further pages on scroll if a folder is bigger.
            for (int start = 0; start < 2000; ) {
                String answer = http(server.control, action,
                        "<?xml version=\"1.0\" encoding=\"utf-8\"?>"
                        + "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\""
                        + " s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body>"
                        + "<u:Browse xmlns:u=\"" + escape(server.type) + "\"><ObjectID>" + escape(id) + "</ObjectID>"
                        + "<BrowseFlag>BrowseDirectChildren</BrowseFlag><Filter>*</Filter>"
                        + "<StartingIndex>" + start + "</StartingIndex><RequestedCount>" + PAGE + "</RequestedCount>"
                        + "<SortCriteria></SortCriteria></u:Browse></s:Body></s:Envelope>",
                        3000, 20000, now() + 30000);   // the disks of a NAS may sleep, and need a while to wake up
                String didl = result(answer);
                if (didl == null) throw new IOException("The server sent no list");
                out.addAll(items(didl));
                int[] count = counts(answer);
                start += count[0];
                // A total of 0 means that the server does not know it: then a page that is not full is the last one.
                if (count[0] <= 0 || (count[1] > 0 ? start >= count[1] : count[0] < PAGE)) break;
            }
        } catch (SocketTimeoutException e) {
            throw new IOException("The server did not answer in time");
        } catch (RuntimeException | StackOverflowError e) {
            throw new IOException("The server did not answer properly");
        }
        // The sort is stable: folders first, and each kind stays in the order of the server.
        out.sort((a, b) -> Boolean.compare(b.folder, a.folder));
        return out;
    }

    /** The LOCATION header of one SSDP answer, or null. */
    static String location(String answer) {
        if (answer == null) return null;
        for (String line : answer.split("\r?\n")) {
            int colon = line.indexOf(':');
            if (colon > 0 && line.substring(0, colon).trim().equalsIgnoreCase("LOCATION")) {
                String value = line.substring(colon + 1).trim();
                return value.isEmpty() ? null : value;
            }
        }
        return null;
    }

    /** From the device description XML, null when it has no ContentDirectory. */
    static Server server(String description, String location) {
        try {
            Element root = parse(description).getDocumentElement();
            Element top = all(root, "device").get(0);
            for (Element service : all(root, "service")) {
                String type = child(service, "serviceType");
                String spec = child(service, "controlURL");
                if (!type.startsWith(CONTENT) || spec.isEmpty()) continue;
                String base = child(root, "URLBase");
                String control = new URL(new URL(base.isEmpty() ? location : base), spec).toString();
                // The address comes from the network: only a web address is ever opened.
                if (!web(control)) continue;
                String name = child(top, "friendlyName");
                for (Node up = service; name.isEmpty() && up instanceof Element; up = up.getParentNode()) {
                    if (local(up).equals("device")) name = child((Element) up, "friendlyName");
                }
                if (name.isEmpty()) name = new URL(location).getHost();
                return new Server(cut(name), child(top, "UDN"), control, type);
            }
        } catch (Exception | StackOverflowError e) {
            // Not a description: the same as one without a ContentDirectory.
        }
        return null;
    }

    /** From the answer to Browse. */
    static List<Entry> entries(String soapAnswer) {
        try {
            return items(result(soapAnswer));
        } catch (RuntimeException | StackOverflowError e) {
            return new ArrayList<>();
        }
    }

    /** {NumberReturned, TotalMatches}, {0, 0} when unreadable. */
    static int[] counts(String soapAnswer) {
        try {
            Element root = parse(soapAnswer).getDocumentElement();
            return new int[] {
                Integer.parseInt(text(all(root, "NumberReturned").get(0))),
                Integer.parseInt(text(all(root, "TotalMatches").get(0)))
            };
        } catch (RuntimeException | StackOverflowError e) {
            return new int[] {0, 0};
        }
    }

    /** "1:42:10.000" gives 6130000, anything unreadable gives 0. */
    static long millis(String duration) {
        try {
            double seconds = 0;
            for (String part : duration.trim().split(":")) seconds = seconds * 60 + Double.parseDouble(part);
            return seconds > 0 && seconds < 1e9 ? Math.round(seconds * 1000) : 0;
        } catch (RuntimeException e) {
            return 0;
        }
    }

    /** The DIDL-Lite text inside the element Result, null when the answer has none. */
    private static String result(String soapAnswer) {
        Document doc = parse(soapAnswer);
        if (doc == null) return null;
        List<Element> found = all(doc.getDocumentElement(), "Result");
        return found.isEmpty() ? null : found.get(0).getTextContent();
    }

    private static List<Entry> items(String didl) {
        List<Entry> out = new ArrayList<>();
        Document doc = parse(didl);
        if (doc == null) return out;
        for (Node n = doc.getDocumentElement().getFirstChild(); n != null; n = n.getNextSibling()) {
            if (!(n instanceof Element)) continue;
            Element e = (Element) n;
            String id = e.getAttribute("id");
            if (local(e).equals("container") && !id.isEmpty()) {
                out.add(new Entry(id, cut(child(e, "title")), true, null, 0, null));
            } else if (local(e).equals("item")) {
                Entry video = video(e, id);
                if (video != null) out.add(video);
            }
        }
        return out;
    }

    /** null for music, pictures and anything without a web address: a server must not make the app open local files. */
    private static Entry video(Element item, String id) {
        boolean isVideo = child(item, "class").startsWith("object.item.videoItem");
        String original = null;
        String any = null;
        String first = null;
        String subtitles = null;
        long length = 0;
        for (Element res : all(item, "res")) {
            // protocolInfo is protocol:network:MIME type:more, for example http-get:*:video/mp4:DLNA.ORG_OP=01
            String info = res.getAttribute("protocolInfo");
            String[] parts = info.split(":");
            String mime = parts.length > 2 ? parts[2].toLowerCase(Locale.ROOT) : "";
            String url = text(res);
            if (!web(url)) continue;
            if (SUBTITLES.contains(mime)) {
                if (subtitles == null) subtitles = url;
                continue;
            }
            if (!info.startsWith("http-get:")) continue;
            if (length == 0) length = millis(res.getAttribute("duration"));
            if (first == null) first = url;
            if (!mime.startsWith("video/")) continue;
            if (any == null) any = url;
            // DLNA.ORG_CI=1 marks a copy that the server converts while it plays: the file itself looks better.
            if (original == null && !info.contains("DLNA.ORG_CI=1")) original = url;
        }
        String url = original != null ? original : any != null ? any : isVideo ? first : null;
        if (url == null) return null;
        for (Element caption : all(item, "CaptionInfoEx")) {
            if (subtitles == null && caption.getAttribute("sec:type").equalsIgnoreCase("srt") && web(text(caption))) {
                subtitles = text(caption);
            }
        }
        return new Entry(id, cut(child(item, "title")), false, url, length, subtitles);
    }

    /** GET, or POST when there is a body. until is a time of now(): a slow server must not hold the search for ever. */
    private static String http(String address, String action, String body, int connect, int read, long until) throws IOException {
        if (!web(address)) throw new IOException("Not a web address");
        HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
        try {
            c.setConnectTimeout(connect);
            c.setReadTimeout(read);
            if (body != null) {
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"");
                c.setRequestProperty("SOAPACTION", action);
                try (OutputStream out = c.getOutputStream()) {
                    out.write(body.getBytes(StandardCharsets.UTF_8));
                }
            }
            if (c.getResponseCode() != 200) throw new IOException("The server answered " + c.getResponseCode());
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            try (InputStream in = c.getInputStream()) {
                for (int n; (n = in.read(buffer)) > 0; ) {
                    bytes.write(buffer, 0, n);
                    if (bytes.size() > MAX) throw new IOException("The answer is too long");
                    if (now() > until) throw new IOException("The server is too slow");
                }
            }
            return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            c.disconnect();
        }
    }

    /** null when the text is not XML. */
    private static Document parse(String xml) {
        // Some boxes send a byte order mark or blank lines before the first tag.
        int tag = xml == null ? -1 : xml.indexOf('<');
        if (tag < 0) return null;
        // A list of 200 films has some ten thousand tags and attributes. A box that sends a million would fill the memory.
        for (int i = tag, marks = 0; i < xml.length(); i++) {
            char c = xml.charAt(i);
            if ((c == '<' || c == '=') && ++marks > MARKS) return null;
        }
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(false);
            // Each on its own: Android's parser knows fewer of them than the JDK's, and must still work.
            String[] features = {
                "http://apache.org/xml/features/disallow-doctype-decl",
                "http://xml.org/sax/features/external-general-entities",
                "http://xml.org/sax/features/external-parameter-entities",
                "http://apache.org/xml/features/nonvalidating/load-external-dtd"
            };
            for (int i = 0; i < features.length; i++) {
                try {
                    factory.setFeature(features[i], i == 0);
                } catch (Exception e) {
                    // This parser does not know the feature.
                }
            }
            try {
                factory.setExpandEntityReferences(false);
            } catch (Exception e) {
                // The same.
            }
            return factory.newDocumentBuilder().parse(new InputSource(new StringReader(xml.substring(tag))));
        } catch (Exception | StackOverflowError e) {
            return null;
        }
    }

    /** Every element below root with that name, in the order of the document. */
    private static List<Element> all(Element root, String name) {
        List<Element> out = new ArrayList<>();
        NodeList list = root.getElementsByTagName("*");
        for (int i = 0; i < list.getLength(); i++) {
            if (local(list.item(i)).equals(name)) out.add((Element) list.item(i));
        }
        return out;
    }

    /** The text of the direct child with that name, "" when there is none. */
    private static String child(Element parent, String name) {
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element && local(n).equals(name)) return text(n);
        }
        return "";
    }

    /** The name without its prefix: servers do not agree on prefixes. */
    private static String local(Node n) {
        String name = n.getNodeName();
        return name.substring(name.indexOf(':') + 1);
    }

    private static String text(Node n) {
        String text = n.getTextContent();
        return text == null ? "" : text.trim();
    }

    /** Only such an address is ever opened. Its length has an end, for it travels on to the player. */
    private static boolean web(String address) {
        return address != null && address.length() <= 2048 && (address.startsWith("http://") || address.startsWith("https://"));
    }

    /** A name off the network goes into a row and on to the player: both have room for a line only. */
    private static String cut(String text) {
        return text.length() > 200 ? text.substring(0, 200) : text;
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private static long now() {
        return System.nanoTime() / 1000000;
    }
}
