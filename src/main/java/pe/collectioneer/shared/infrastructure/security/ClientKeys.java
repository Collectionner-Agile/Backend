package pe.collectioneer.shared.infrastructure.security;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;

/** What per-client limits count by: the caller's address, an IPv6 one by its /64. */
public final class ClientKeys {

    private ClientKeys() {
    }

    public static String of(String remoteAddress) {
        if (remoteAddress == null) return "unknown";
        // Only literals with ':' are parsed: those never trigger a DNS lookup.
        if (remoteAddress.indexOf(':') < 0) return remoteAddress;
        try {
            byte[] address = InetAddress.getByName(remoteAddress).getAddress();
            // IPv4-mapped addresses come back as 4 bytes.
            if (address.length != 16) return InetAddress.getByAddress(address).getHostAddress();
            Arrays.fill(address, 8, 16, (byte) 0);
            return InetAddress.getByAddress(address).getHostAddress() + "/64";
        } catch (UnknownHostException ex) {
            return remoteAddress;
        }
    }
}
