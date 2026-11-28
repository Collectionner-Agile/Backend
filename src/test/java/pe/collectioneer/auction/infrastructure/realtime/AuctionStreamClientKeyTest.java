package pe.collectioneer.auction.infrastructure.realtime;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AuctionStreamClientKeyTest {

    @Test
    @DisplayName("IPv4 clients are told apart by their whole address")
    void ipv4() {
        assertThat(AuctionStreamHub.clientKey("203.0.113.7"))
                .isNotEqualTo(AuctionStreamHub.clientKey("203.0.113.8"));
    }

    @Test
    @DisplayName("IPv6 addresses of one /64 network count as the same client")
    void ipv6Network() {
        String one = AuctionStreamHub.clientKey("2001:db8:1:2:aaaa:bbbb:cccc:dddd");
        assertThat(AuctionStreamHub.clientKey("2001:db8:1:2::1")).isEqualTo(one);
        assertThat(AuctionStreamHub.clientKey("2001:db8:1:3::1")).isNotEqualTo(one);
    }

    @Test
    @DisplayName("An unreadable address is still a usable key")
    void unreadable() {
        assertThat(AuctionStreamHub.clientKey("not:an:address")).isEqualTo("not:an:address");
        assertThat(AuctionStreamHub.clientKey(null)).isEqualTo("unknown");
    }
}
