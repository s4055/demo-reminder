package demo.ai.reminder.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ClientIpTest {

    private static final int UNAUTHORIZED = 401;
    private static final int TOO_MANY_REQUESTS = 429;

    private static final String PROD_PROPERTIES_DB_URL = "DB_URL=jdbc:tc:mysql:8.4:///reminder?TC_DAEMON=true";
    private static final String PROD_PROPERTIES_JWT_SECRET = "JWT_SECRET=client-ip-test-jwt-secret-0123456789abcdef";
    private static final String MAX_FAILURES_PER_IP = "app.auth.login-attempt.max-failures-per-ip=2";
    private static final String MANAGEMENT_PORT = "management.server.port=0";

    private static final HttpClient HTTP_CLIENT = HttpClient.newHttpClient();

    @Nested
    @SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
            PROD_PROPERTIES_DB_URL, "DB_USERNAME=test", "DB_PASSWORD=test", PROD_PROPERTIES_JWT_SECRET,
            MAX_FAILURES_PER_IP, MANAGEMENT_PORT
    })
    @ActiveProfiles("prod")
    class BehindTrustedProxy {

        @LocalServerPort
        private int port;

        @Test
        @DisplayName("신뢰할 프록시가 붙인 X-Real-IP 기준으로 제한하므로 X-Forwarded-For·Forwarded를 바꿔도 우회할 수 없다")
        void login_withForgedForwardedHeaders_isLimitedByRealIp() throws Exception {
            String realIp = "198.51.100.10";

            failLogin(port, Map.of("X-Real-IP", realIp, "X-Forwarded-For", "203.0.113.1", "Forwarded", "for=192.0.2.1"));
            failLogin(port, Map.of("X-Real-IP", realIp, "X-Forwarded-For", "203.0.113.2", "Forwarded", "for=192.0.2.2"));

            assertThat(failLogin(port, Map.of("X-Real-IP", realIp, "X-Forwarded-For", "203.0.113.3",
                    "Forwarded", "for=192.0.2.3")))
                    .isEqualTo(TOO_MANY_REQUESTS);
        }

        @Test
        @DisplayName("프론트엔드 프록시를 거친 요청은 입구가 붙인 X-Real-IP 기준으로 제한하므로 프록시가 더한 헤더나 위조한 원래 주소로 우회할 수 없다")
        void login_throughFrontendProxyWithForgedHeaders_isLimitedByRealIp() throws Exception {
            String realIp = "198.51.100.15";

            failLogin(port, throughFrontendProxy(realIp, "203.0.113.11"));
            failLogin(port, throughFrontendProxy(realIp, "203.0.113.12"));

            assertThat(failLogin(port, throughFrontendProxy(realIp, "203.0.113.13"))).isEqualTo(TOO_MANY_REQUESTS);
        }

        private static Map<String, String> throughFrontendProxy(String realIp, String forgedIp) {
            return Map.of(
                    "X-Real-IP", realIp,
                    "X-Original-Forwarded-For", forgedIp,
                    "X-Forwarded-For", forgedIp + ", 10.0.0.5",
                    "X-Forwarded-Host", "frontend.example.com");
        }

        @Test
        @DisplayName("신뢰할 프록시가 알려준 IP가 다르면 로그인 시도 제한을 따로 받는다")
        void login_fromDifferentRealIps_isLimitedSeparately() throws Exception {
            Map<String, String> blockedClient = Map.of("X-Real-IP", "198.51.100.20");
            failLogin(port, blockedClient);
            failLogin(port, blockedClient);

            assertThat(failLogin(port, blockedClient)).isEqualTo(TOO_MANY_REQUESTS);
            assertThat(failLogin(port, Map.of("X-Real-IP", "198.51.100.21"))).isEqualTo(UNAUTHORIZED);
        }
    }

    @Nested
    @SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
            PROD_PROPERTIES_DB_URL, "DB_USERNAME=test", "DB_PASSWORD=test", PROD_PROPERTIES_JWT_SECRET,
            MAX_FAILURES_PER_IP, MANAGEMENT_PORT,
            "server.tomcat.remoteip.internal-proxies=10.0.0.0/8"
    })
    @ActiveProfiles("prod")
    class FromUntrustedSource {

        @LocalServerPort
        private int port;

        @Test
        @DisplayName("신뢰할 프록시가 아닌 곳에서 직접 보낸 X-Real-IP는 무시하고 접속한 주소로 제한한다")
        void login_withForgedRealIpFromUntrustedSource_isLimitedByRemoteAddress() throws Exception {
            failLogin(port, Map.of("X-Real-IP", "198.51.100.30"));
            failLogin(port, Map.of("X-Real-IP", "198.51.100.31"));

            assertThat(failLogin(port, Map.of("X-Real-IP", "198.51.100.32"))).isEqualTo(TOO_MANY_REQUESTS);
        }
    }

    @Nested
    @SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {MAX_FAILURES_PER_IP, MANAGEMENT_PORT})
    class WithoutProxyConfiguration {

        @LocalServerPort
        private int port;

        @Test
        @DisplayName("프록시 설정이 없는 로컬에서는 프록시 헤더를 모두 무시하고 접속한 주소로 제한한다")
        void login_withForgedHeadersLocally_isLimitedByRemoteAddress() throws Exception {
            failLogin(port, Map.of("X-Real-IP", "198.51.100.40", "X-Forwarded-For", "203.0.113.40"));
            failLogin(port, Map.of("X-Real-IP", "198.51.100.41", "X-Forwarded-For", "203.0.113.41"));

            assertThat(failLogin(port, Map.of("X-Real-IP", "198.51.100.42", "X-Forwarded-For", "203.0.113.42")))
                    .isEqualTo(TOO_MANY_REQUESTS);
        }
    }

    private static int failLogin(int port, Map<String, String> headers) throws IOException, InterruptedException {
        String body = "{\"email\":\"" + UUID.randomUUID() + "@example.com\",\"password\":\"wrong-password\"}";
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/auth/login"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body));
        headers.forEach(request::header);
        return HTTP_CLIENT.send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }
}
