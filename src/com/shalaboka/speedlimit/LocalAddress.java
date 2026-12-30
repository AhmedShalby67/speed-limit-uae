package com.shalaboka.speedlimit;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.Collections;

/** The address where a phone on the same Wi-Fi finds the head unit. */
final class LocalAddress {
    private LocalAddress() {}

    /** Null without a Wi-Fi network or hotspot. */
    static String find() throws SocketException {
        String best = null;
        int bestRank = 0;
        for (NetworkInterface network : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            if (network.isLoopback() || network.isPointToPoint()) continue;
            for (InetAddress address : Collections.list(network.getInetAddresses())) {
                int rank = rank(network.getName(), address, network.isUp());
                if (rank <= bestRank) continue;
                bestRank = rank;
                best = address.getHostAddress();
            }
        }
        return best;
    }

    /**
     * 0 when no phone can be there. Wi-Fi counts even when it is said to be down: Unisoc head units say so of
     * their own hotspot until a phone joins it (DiPlay issue 1187).
     */
    static int rank(String network, InetAddress address, boolean isUp) {
        if (!(address instanceof Inet4Address) || address.isLinkLocalAddress()) return 0;
        // The phone is on the head unit's own hotspot, so that one goes first when there are more.
        if (network.contains("ap") || network.startsWith("p2p") || address.getHostAddress().startsWith("192.168.43.")) return 3;
        if (network.contains("wlan")) return 2;
        return isUp && address.isSiteLocalAddress() ? 1 : 0;
    }

    /** What there is to see, for a photo of the screen when no address was found. */
    static String seen() throws SocketException {
        StringBuilder seen = new StringBuilder();
        for (NetworkInterface network : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            if (network.isLoopback() || !network.isUp() && !network.getInetAddresses().hasMoreElements()) continue;
            seen.append(seen.length() == 0 ? "" : ", ").append(network.getName()).append(network.isUp() ? "" : " (down)");
            for (InetAddress address : Collections.list(network.getInetAddresses())) {
                if (address instanceof Inet4Address) seen.append(' ').append(address.getHostAddress());
            }
        }
        return seen.toString();
    }
}
