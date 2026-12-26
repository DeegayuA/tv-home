package com.gathin.tvhome;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.Test;
import static org.junit.Assert.*;

public class DlnaTest {
    private static final String LOCATION = "http://192.0.2.10:8200/rootDesc.xml";
    private static final String DIRECTORY = "urn:schemas-upnp-org:service:ContentDirectory:";

    private static String service(String type, String control) {
        return "<service><serviceType>" + type + "</serviceType><controlURL>" + control + "</controlURL></service>";
    }

    /** A description with one root device; inside comes after its name and UDN. */
    private static String description(String urlBase, String name, String inside) {
        return "<?xml version=\"1.0\"?>\n<root xmlns=\"urn:schemas-upnp-org:device-1-0\">\n"
                + (urlBase == null ? "" : "<URLBase>" + urlBase + "</URLBase>\n")
                + "<device><deviceType>urn:schemas-upnp-org:device:MediaServer:1</deviceType>\n"
                + (name == null ? "" : "<friendlyName>" + name + "</friendlyName>")
                + "<UDN>uuid:0000-1111</UDN>\n" + inside + "</device></root>";
    }

    /** The answer to Browse: the list travels as escaped text inside Result. */
    private static String soap(String didl, int returned, int total) {
        return "<?xml version=\"1.0\" encoding=\"utf-8\"?>"
                + "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\"><s:Body>"
                + "<u:BrowseResponse xmlns:u=\"" + DIRECTORY + "1\"><Result>"
                + didl.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
                + "</Result><NumberReturned>" + returned + "</NumberReturned><TotalMatches>" + total + "</TotalMatches>"
                + "<UpdateID>7</UpdateID></u:BrowseResponse></s:Body></s:Envelope>";
    }

    @Test public void locationIsFoundWhateverTheCaseOfItsName() {
        assertEquals(LOCATION, Dlna.location("HTTP/1.1 200 OK\r\nCACHE-CONTROL: max-age=1800\r\nLoCaTiOn: " + LOCATION
                + "\r\nST: urn:schemas-upnp-org:device:MediaServer:1\r\n\r\n"));
        assertEquals(LOCATION, Dlna.location("HTTP/1.1 200 OK\nlocation:" + LOCATION + "\n\n"));
    }

    @Test public void anAnswerWithoutLocationGivesNull() {
        assertNull(Dlna.location("HTTP/1.1 200 OK\r\nST: upnp:rootdevice\r\nUSN: uuid:0000-1111\r\n\r\n"));
        assertNull(Dlna.location("HTTP/1.1 200 OK\r\nLOCATION:\r\n\r\n"));
        assertNull(Dlna.location(""));
        assertNull(Dlna.location(null));
    }

    @Test public void aRelativeControlAddressIsResolvedAgainstUrlBase() {
        Dlna.Server server = Dlna.server(description("http://192.0.2.10:9000/base/", "Films", "<serviceList>"
                + service("urn:schemas-upnp-org:service:ConnectionManager:1", "/ctl/ConnectionMgr")
                + service(DIRECTORY + "1", "ctl/ContentDir") + "</serviceList>"), LOCATION);
        assertEquals("Films", server.name);
        assertEquals("uuid:0000-1111", server.udn);
        assertEquals("http://192.0.2.10:9000/base/ctl/ContentDir", server.control);
        assertEquals(DIRECTORY + "1", server.type);
    }

    @Test public void anAbsoluteControlAddressStaysAndAPathIsResolvedAgainstTheLocation() {
        Dlna.Server whole = Dlna.server(description(null, "Films",
                "<serviceList>" + service(DIRECTORY + "1", "http://192.0.2.10:8201/ctl/ContentDir") + "</serviceList>"), LOCATION);
        assertEquals("http://192.0.2.10:8201/ctl/ContentDir", whole.control);
        Dlna.Server path = Dlna.server(description(null, "",
                "<serviceList>" + service(DIRECTORY + "1", "/ctl/ContentDir") + "</serviceList>"), LOCATION);
        assertEquals("http://192.0.2.10:8200/ctl/ContentDir", path.control);
        assertEquals("a server without a name is called by its host", "192.0.2.10", path.name);
    }

    @Test public void theDirectoryMayBeInAnEmbeddedDevice() {
        String embedded = "<serviceList>" + service("urn:schemas-upnp-org:service:Layer3Forwarding:1", "/ctl/L3F") + "</serviceList>"
                + "<deviceList><device><friendlyName>Disk</friendlyName><UDN>uuid:2222</UDN><serviceList>"
                + service(DIRECTORY + "2", "/ctl/ContentDir") + "</serviceList></device></deviceList>";
        Dlna.Server named = Dlna.server(description(null, "Router", embedded), LOCATION);
        assertEquals("Router", named.name);
        assertEquals("uuid:0000-1111", named.udn);
        assertEquals(DIRECTORY + "2", named.type);
        assertEquals("http://192.0.2.10:8200/ctl/ContentDir", named.control);
        assertEquals("Disk", Dlna.server(description(null, null, embedded), LOCATION).name);
    }

    @Test public void aDeviceWithoutDirectoryIsNoServer() {
        assertNull(Dlna.server(description(null, "Lamp", "<serviceList>"
                + service("urn:schemas-upnp-org:service:SwitchPower:1", "/ctl/Power") + "</serviceList>"), LOCATION));
        assertNull(Dlna.server(description(null, "Odd", "<serviceList>"
                + service(DIRECTORY + "1", "file:///data/secret") + "</serviceList>"), LOCATION));
    }

    @Test public void textThatIsNotXmlIsNoServer() {
        assertNull(Dlna.server("404 Not Found", LOCATION));
        assertNull(Dlna.server("<root><device>", LOCATION));
        assertNull(Dlna.server("", LOCATION));
        assertNull(Dlna.server(null, LOCATION));
    }

    @Test public void entriesKeepFoldersAndVideosWithAWebAddress() {
        String media = "http://192.0.2.10:8200/MediaItems/";
        String didl = "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\""
                + " xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\">\n"
                + "<container id=\"64\" parentID=\"0\" childCount=\"3\"><dc:title>Holidays</dc:title>"
                + "<upnp:class>object.container.storageFolder</upnp:class></container>\n"
                + "<item id=\"64$1\"><dc:title>Two copies</dc:title><upnp:class>object.item.videoItem</upnp:class>"
                + "<res protocolInfo=\"http-get:*:video/mpeg:DLNA.ORG_PN=MPEG_PS_PAL;DLNA.ORG_CI=1\" duration=\"1:42:10.000\">"
                + media + "converted/1.mpg</res>"
                + "<res protocolInfo=\"http-get:*:video/x-matroska:*\" duration=\"1:42:10.000\">" + media + "1.mkv</res></item>\n"
                + "<item id=\"64$2\"><dc:title>Song</dc:title><upnp:class>object.item.audioItem.musicTrack</upnp:class>"
                + "<res protocolInfo=\"http-get:*:audio/mpeg:*\" duration=\"0:04:00\">" + media + "2.mp3</res></item>\n"
                + "<item id=\"64$3\"><dc:title>Local</dc:title><upnp:class>object.item.videoItem</upnp:class>"
                + "<res protocolInfo=\"http-get:*:video/mp4:*\">file:///sdcard/3.mp4</res></item>\n"
                + "<item id=\"64$4\"><dc:title>Cat &amp; mouse</dc:title><upnp:class>object.item.videoItem.movie</upnp:class>"
                + "<res protocolInfo=\"http-get:*:video/mp4:*\">" + media + "4.mp4?a=1&amp;b=2</res></item>\n"
                + "<item id=\"64$5\"><dc:title>With words</dc:title><upnp:class>object.item.videoItem</upnp:class>"
                + "<res protocolInfo=\"http-get:*:text/srt:*\">" + media + "5.srt</res>"
                + "<res protocolInfo=\"http-get:*:video/mp4:*\" duration=\"0:03:05\">" + media + "5.mp4</res></item>\n"
                + "<item id=\"64$6\"><title>Other words</title><class>object.item</class>"
                + "<res protocolInfo=\"http-get:*:video/mp4:*\">" + media + "6.mp4</res>"
                + "<sec:CaptionInfoEx sec:type=\"srt\">" + media + "6.srt</sec:CaptionInfoEx></item>\n"
                + "</DIDL-Lite>";
        List<Dlna.Entry> entries = Dlna.entries(soap(didl, 7, 7));
        assertEquals(5, entries.size());

        Dlna.Entry folder = entries.get(0);
        assertTrue(folder.folder);
        assertEquals("64", folder.id);
        assertEquals("Holidays", folder.title);
        assertNull(folder.url);

        Dlna.Entry copies = entries.get(1);
        assertFalse(copies.folder);
        assertEquals("64$1", copies.id);
        assertEquals("the file itself wins over the converted copy", media + "1.mkv", copies.url);
        assertEquals(6130000, copies.millis);
        assertNull(copies.subtitles);

        assertEquals("Cat & mouse", entries.get(2).title);
        assertEquals(media + "4.mp4?a=1&b=2", entries.get(2).url);
        assertEquals(0, entries.get(2).millis);

        assertEquals(media + "5.mp4", entries.get(3).url);
        assertEquals(185000, entries.get(3).millis);
        assertEquals(media + "5.srt", entries.get(3).subtitles);

        assertEquals("names without a prefix count too", "Other words", entries.get(4).title);
        assertEquals(media + "6.mp4", entries.get(4).url);
        assertEquals(media + "6.srt", entries.get(4).subtitles);
    }

    /** A list with one film in it. */
    private static String film(String title, String url) {
        return "<DIDL-Lite><item id=\"1\"><dc:title>" + title + "</dc:title><upnp:class>object.item.videoItem</upnp:class>"
                + "<res protocolInfo=\"http-get:*:video/mp4:*\">" + url + "</res></item></DIDL-Lite>";
    }

    @Test public void aNameOffTheNetworkIsCutAndAnOverlongAddressIsNoFilm() {
        String long5000 = new String(new char[5000]).replace('\0', 'a');
        List<Dlna.Entry> entries = Dlna.entries(soap(film(long5000, "http://192.0.2.10/1.mp4"), 1, 1));
        assertEquals(1, entries.size());
        assertEquals(200, entries.get(0).title.length());
        assertTrue(Dlna.entries(soap(film("Film", "http://192.0.2.10/" + long5000), 1, 1)).isEmpty());
    }

    @Test public void anAnswerWithAMillionTagsIsNotRead() {
        String film = film("Film", "http://192.0.2.10/1.mp4");
        assertEquals(1, Dlna.entries(soap(film, 1, 1)).size());
        StringBuilder many = new StringBuilder();
        for (int i = 0; i < 250_000; i++) many.append("<a/>");
        assertTrue(Dlna.entries(soap(film.replace("</DIDL-Lite>", many + "</DIDL-Lite>"), 1, 1)).isEmpty());
    }

    /** A media server on this computer, for one test: it answers every Browse with the part that is asked for. Its last
     *  entry is a folder, the others are films. */
    private static final class Box implements AutoCloseable {
        private final ServerSocket door = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        /** The StartingIndex of every question, in their order. */
        final List<Integer> asked = Collections.synchronizedList(new ArrayList<>());

        /** @param saysTotal false: TotalMatches is 0, as with a server that does not know how many there are */
        Box(int entries, boolean saysTotal, int status) throws IOException {
            Thread thread = new Thread(() -> {
                while (!door.isClosed()) {
                    try (Socket one = door.accept()) {
                        String question = read(one.getInputStream());
                        int start = number(question, "StartingIndex");
                        int end = Math.min(entries, start + number(question, "RequestedCount"));
                        asked.add(start);
                        StringBuilder didl = new StringBuilder("<DIDL-Lite>");
                        for (int i = start; i < end; i++) {
                            if (i == entries - 1) didl.append("<container id=\"c\"><dc:title>Folder</dc:title></container>");
                            else didl.append("<item id=\"").append(i).append("\"><dc:title>Film ").append(i).append("</dc:title>")
                                    .append("<upnp:class>object.item.videoItem</upnp:class><res protocolInfo=\"http-get:*:video/mp4:*\">")
                                    .append("http://192.0.2.10/").append(i).append(".mp4</res></item>");
                        }
                        byte[] body = soap(didl + "</DIDL-Lite>", Math.max(0, end - start), saysTotal ? entries : 0)
                                .getBytes(StandardCharsets.UTF_8);
                        OutputStream out = one.getOutputStream();
                        out.write(("HTTP/1.1 " + status + " Answer\r\nContent-Type: text/xml\r\nContent-Length: " + body.length
                                + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                        out.write(body);
                        out.flush();
                    } catch (IOException | RuntimeException over) {
                        // The test is over, or a question was cut off: the test itself says what is wrong then.
                    }
                }
            });
            thread.setDaemon(true);
            thread.start();
        }

        Dlna.Server server() {
            return new Dlna.Server("Box", "uuid:box", "http://127.0.0.1:" + door.getLocalPort() + "/ctl", DIRECTORY + "1");
        }

        /** The head up to the empty line, and as many bytes after it as Content-Length says. */
        private static String read(InputStream in) throws IOException {
            StringBuilder head = new StringBuilder();
            for (int b; head.indexOf("\r\n\r\n") < 0 && (b = in.read()) >= 0; ) head.append((char) b);
            Matcher length = Pattern.compile("(?i)content-length: *(\\d+)").matcher(head);
            byte[] body = new byte[length.find() ? Integer.parseInt(length.group(1)) : 0];
            for (int got = 0, n; got < body.length && (n = in.read(body, got, body.length - got)) > 0; ) got += n;
            return head + new String(body, StandardCharsets.UTF_8);
        }

        private static int number(String question, String name) {
            Matcher found = Pattern.compile("<" + name + ">(\\d+)<").matcher(question);
            return found.find() ? Integer.parseInt(found.group(1)) : 0;
        }

        @Override public void close() throws IOException {
            door.close();
        }
    }

    @Test public void aFullFolderIsAskedForPageByPage() throws IOException {
        try (Box box = new Box(450, true, 200)) {
            List<Dlna.Entry> entries = Dlna.list(box.server(), "0");
            assertEquals(Arrays.asList(0, 200, 400), box.asked);
            assertEquals(450, entries.size());
            assertTrue("folders come first", entries.get(0).folder);
            assertEquals("Film 0", entries.get(1).title);
            assertEquals("Film 448", entries.get(449).title);
        }
        try (Box box = new Box(450, false, 200)) {   // the total is unknown: a page that is not full is the last one
            assertEquals(450, Dlna.list(box.server(), "0").size());
            assertEquals(Arrays.asList(0, 200, 400), box.asked);
        }
        try (Box box = new Box(400, false, 200)) {   // and after a last page that is full, one more question finds nothing
            assertEquals(400, Dlna.list(box.server(), "0").size());
            assertEquals(Arrays.asList(0, 200, 400), box.asked);
        }
        try (Box box = new Box(400, true, 200)) {   // with a total, no question too many
            assertEquals(400, Dlna.list(box.server(), "0").size());
            assertEquals(Arrays.asList(0, 200), box.asked);
        }
    }

    @Test(expected = IOException.class) public void aServerThatRefusesGivesAnError() throws IOException {
        try (Box box = new Box(1, true, 500)) {
            Dlna.list(box.server(), "0");
        }
    }

    @Test public void anAnswerWithoutAListGivesNoEntries() {
        assertTrue(Dlna.entries(soap("", 0, 0)).isEmpty());
        assertTrue(Dlna.entries("<s:Envelope><s:Body><s:Fault/></s:Body></s:Envelope>").isEmpty());
        assertTrue(Dlna.entries("not XML").isEmpty());
        assertTrue(Dlna.entries(null).isEmpty());
    }

    @Test public void countsAreReturnedAndTotal() {
        assertArrayEquals(new int[] {200, 512}, Dlna.counts(soap("", 200, 512)));
        assertArrayEquals(new int[] {0, 0}, Dlna.counts("<s:Envelope><NumberReturned>many</NumberReturned></s:Envelope>"));
        assertArrayEquals(new int[] {0, 0}, Dlna.counts("not XML"));
        assertArrayEquals(new int[] {0, 0}, Dlna.counts(null));
    }

    @Test public void millisReadsHoursMinutesSeconds() {
        assertEquals(6130000, Dlna.millis("1:42:10.000"));
        assertEquals(185000, Dlna.millis("0:03:05"));
        assertEquals(0, Dlna.millis(""));
        assertEquals(0, Dlna.millis(null));
        assertEquals(0, Dlna.millis("x"));
    }
}
