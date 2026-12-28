package com.shalaboka.speedlimit;

import android.util.Log;

import java.io.BufferedInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Collections;
import java.util.Locale;

/**
 * Talks to a phone or a laptop on the head unit's own Wi-Fi, while the QR code is on screen and no longer, and
 * only at an address with a random word that the code contains.
 */
abstract class LocalServer implements AutoCloseable {
    private static final int PORT = 8765, TIMEOUT_MS = 30_000, MAX_HEAD = 8_192;

    private final ServerSocket socket;
    private final String word = String.format("%08x", new SecureRandom().nextInt());

    LocalServer() throws IOException {
        ServerSocket open;
        try {
            open = new ServerSocket(PORT);
        } catch (IOException taken) {
            open = new ServerSocket(0);
        }
        socket = open;
    }

    /**
     * Runs on the server's own thread, one visitor at a time.
     *
     * @param call the method and what follows the random word, such as "GET " or "POST /roads"
     * @param body ends where the request ends
     */
    abstract void answer(String call, InputStream body, OutputStream out) throws IOException;

    final void start() {
        new Thread(this::serve, "local-server").start();
    }

    /** Null without a Wi-Fi network or hotspot. */
    final String address() throws SocketException {
        String best = null;
        for (NetworkInterface network : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            if (!network.isUp() || network.isLoopback() || network.isPointToPoint()) continue;
            for (InetAddress address : Collections.list(network.getInetAddresses())) {
                if (!(address instanceof Inet4Address) || !address.isSiteLocalAddress()) continue;
                // The phone is on the head unit's own hotspot, so that one goes first when there are more.
                boolean isHotspot = network.getName().contains("ap") || address.getHostAddress().startsWith("192.168.43.");
                if (best == null || isHotspot) best = address.getHostAddress();
            }
        }
        return best == null ? null : "http://" + best + ":" + socket.getLocalPort() + "/" + word;
    }

    @Override
    public final void close() {
        try {
            socket.close();
        } catch (IOException already) {
            Log.w("SpeedLimit", "Could not close the local server", already);
        }
    }

    private void serve() {
        while (!socket.isClosed()) {
            try (Socket visitor = socket.accept()) {
                visitor.setSoTimeout(TIMEOUT_MS);
                talk(visitor);
            } catch (IOException | RuntimeException gone) {
                if (!socket.isClosed()) Log.w("SpeedLimit", "A visit stopped halfway", gone);
            }
        }
    }

    private void talk(Socket visitor) throws IOException {
        InputStream in = new BufferedInputStream(visitor.getInputStream());
        String[] first = line(in).split(" ");
        long length = 0;
        int read = 0;
        for (String line; !(line = line(in)).isEmpty(); ) {
            if ((read += line.length()) > MAX_HEAD) throw new IOException("request too long");
            if (line.toLowerCase(Locale.ROOT).startsWith("content-length:")) length = Long.parseLong(line.substring(15).trim());
        }
        OutputStream out = visitor.getOutputStream();
        if (first.length < 2 || !(first[1] + "/").startsWith("/" + word + "/")) {
            reply(out, "404 Not Found", "text/plain", "", new byte[0]);
            return;
        }
        answer(first[0] + " " + first[1].substring(1 + word.length()), new Body(in, length), out);
    }

    /** One line of a request, or of a body, without its end. */
    static String line(InputStream in) throws IOException {
        StringBuilder line = new StringBuilder();
        for (int c; (c = in.read()) != '\n'; ) {
            if (c == -1) throw new EOFException("the visitor left");
            if (line.length() >= MAX_HEAD) throw new IOException("line too long");
            if (c != '\r') line.append((char) c);
        }
        return line.toString();
    }

    /** {@code headers} is empty or ends with a line break. */
    static void reply(OutputStream out, String status, String type, String headers, byte[] body) throws IOException {
        out.write(String.format(Locale.US, "HTTP/1.1 %s\r\nContent-Type: %s; charset=utf-8\r\n%sContent-Length: %d\r\n"
                + "Cache-Control: no-store\r\nConnection: close\r\n\r\n", status, type, headers, body.length)
                .getBytes(StandardCharsets.US_ASCII));
        out.write(body);
        out.flush();
    }

    /** Stops after the length the visitor announced, because the connection itself stays open. */
    private static final class Body extends InputStream {
        private final InputStream in;
        private long left;

        Body(InputStream in, long length) {
            this.in = in;
            left = length;
        }

        @Override
        public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
        }

        @Override
        public int read(byte[] to, int offset, int count) throws IOException {
            if (left <= 0) return -1;
            int n = in.read(to, offset, (int) Math.min(count, left));
            if (n < 0) throw new EOFException("the visitor left");
            left -= n;
            return n;
        }
    }
}
