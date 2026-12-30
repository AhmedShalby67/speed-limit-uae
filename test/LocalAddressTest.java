package com.shalaboka.speedlimit;

import java.net.InetAddress;

public final class LocalAddressTest {
    public static void main(String[] args) throws Exception {
        int hotspot = rank("wlan0", "192.168.43.1", false), wifi = rank("wlan0", "172.20.10.2", true);
        check(hotspot > 0, "a hotspot that no phone has joined yet");
        check(wifi > 0 && rank("wlan0", "172.20.10.2", false) > 0, "on the hotspot of the phone");
        check(rank("softap0", "198.18.34.1", false) > wifi && hotspot > wifi, "the own hotspot goes first");
        check(rank("p2p-wlan0-0", "192.168.49.1", false) > wifi, "Wi-Fi Direct with the phone goes first");
        check(rank("eth0", "192.168.1.5", true) > 0 && rank("eth0", "192.168.1.5", false) == 0, "a cable");
        check(rank("rmnet_data0", "100.70.1.2", true) == 0, "mobile data");
        check(rank("wlan0", "169.254.3.4", true) == 0 && rank("wlan0", "fe80::1", true) == 0, "no usable address");
        System.out.println("local address ok");
    }

    private static int rank(String network, String address, boolean isUp) throws Exception {
        return LocalAddress.rank(network, InetAddress.getByName(address), isUp);
    }

    private static void check(boolean ok, String problem) {
        if (!ok) throw new AssertionError(problem);
    }
}
