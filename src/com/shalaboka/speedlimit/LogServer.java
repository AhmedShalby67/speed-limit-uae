package com.shalaboka.speedlimit;

import android.content.Context;
import android.util.Log;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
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
 * Hands the log to a phone or a laptop on the head unit's own Wi-Fi, while the QR code is on screen and no
 * longer. It serves only the log, and only at an address with a random word that the code contains.
 */
final class LogServer implements AutoCloseable {
    private static final int PORT = 8765, TIMEOUT_MS = 10_000, MAX_REQUEST = 4_096;

    private final Context context;
    private final ServerSocket socket;
    private final String word = String.format("%08x", new SecureRandom().nextInt());
    private final Runnable onSent;

    /** @param onSent runs on another thread after each full download */
    LogServer(Context context, Runnable onSent) throws IOException {
        this.context = context;
        this.onSent = onSent;
        ServerSocket open;
        try {
            open = new ServerSocket(PORT);
        } catch (IOException taken) {
            open = new ServerSocket(0);
        }
        socket = open;
        new Thread(this::serve, "log-server").start();
    }

    /** Null without a Wi-Fi network or hotspot. */
    String address() throws SocketException {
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
    public void close() {
        try {
            socket.close();
        } catch (IOException already) {
            Log.w("SpeedLimit", "Could not close the log server", already);
        }
    }

    private void serve() {
        while (!socket.isClosed()) {
            try (Socket visitor = socket.accept()) {
                visitor.setSoTimeout(TIMEOUT_MS);
                answer(visitor);
            } catch (IOException gone) {
                if (!socket.isClosed()) Log.w("SpeedLimit", "A download of the log stopped", gone);
            }
        }
    }

    private void answer(Socket visitor) throws IOException {
        BufferedReader in = new BufferedReader(new InputStreamReader(visitor.getInputStream(), StandardCharsets.US_ASCII));
        StringBuilder first = new StringBuilder();
        int read = 0;
        for (int c; read < MAX_REQUEST && (c = in.read()) != -1 && c != '\n'; read++) first.append((char) c);
        for (String line; read < MAX_REQUEST && (line = in.readLine()) != null && !line.isEmpty(); read += line.length()) {
            // The rest of the request is not needed, but closing before reading it can cut the answer off.
        }
        OutputStream out = visitor.getOutputStream();
        if (!first.toString().startsWith("GET /" + word + " ")) {
            out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            return;
        }
        byte[] log = DriveLog.read(context);
        out.write(String.format(Locale.US, "HTTP/1.1 200 OK\r\nContent-Type: text/csv; charset=utf-8\r\n"
                + "Content-Disposition: attachment; filename=\"%s\"\r\nContent-Length: %d\r\nCache-Control: no-store\r\n"
                + "Connection: close\r\n\r\n", DriveLog.fileName(), log.length).getBytes(StandardCharsets.US_ASCII));
        out.write(log);
        out.flush();
        onSent.run();
    }
}
