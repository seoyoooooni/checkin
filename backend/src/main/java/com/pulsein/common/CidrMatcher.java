package com.pulsein.common;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;

public final class CidrMatcher {

    private record Block(byte[] network, int prefix) {

        boolean contains(byte[] address) {
            if (address.length != network.length) {
                return false;
            }
            int full = prefix / 8;
            for (int i = 0; i < full; i++) {
                if (address[i] != network[i]) {
                    return false;
                }
            }
            int rest = prefix % 8;
            if (rest == 0) {
                return true;
            }
            int mask = (0xff << (8 - rest)) & 0xff;
            return (address[full] & mask) == (network[full] & mask);
        }
    }

    private final List<Block> blocks;

    private CidrMatcher(List<Block> blocks) {
        this.blocks = blocks;
    }

    public static CidrMatcher parse(String spec) {
        List<Block> blocks = new ArrayList<>();
        if (spec != null) {
            for (String part : spec.split(",")) {
                String cidr = part.trim();
                if (cidr.isEmpty()) {
                    continue;
                }
                int slash = cidr.indexOf('/');
                String host = slash < 0 ? cidr : cidr.substring(0, slash);
                byte[] network = toBytes(host);
                if (network == null) {
                    throw new IllegalArgumentException("잘못된 CIDR: " + cidr);
                }
                int prefix = slash < 0 ? network.length * 8 : Integer.parseInt(cidr.substring(slash + 1));
                if (prefix < 0 || prefix > network.length * 8) {
                    throw new IllegalArgumentException("잘못된 CIDR: " + cidr);
                }
                blocks.add(new Block(network, prefix));
            }
        }
        return new CidrMatcher(List.copyOf(blocks));
    }

    public boolean isEmpty() {
        return blocks.isEmpty();
    }

    public boolean matches(String ip) {
        byte[] address = toBytes(ip);
        return address != null && blocks.stream().anyMatch(b -> b.contains(address));
    }

    private static byte[] toBytes(String ip) {
        if (ip == null || ip.isBlank() || !ip.matches("[0-9a-fA-F:.]+")) {
            return null;
        }
        try {
            return InetAddress.getByName(ip).getAddress();
        } catch (UnknownHostException e) {
            return null;
        }
    }
}
