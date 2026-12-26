package dev.bored.labs.common.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.bored.labs.expenses.limits.Limits;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class BodySizeLimitFilterTest {

    private static final int LIMIT = 16;
    private static final int IMPORT_LIMIT = 48;
    private static final int GUEST_LIMIT = 64;
    private static final String PATH = "/api/v1/expenses/people";
    private static final String IMPORT_PATH = "/api/v1/expenses/import";
    private static final String GUEST_PATH = "/api/v1/expenses/guest/compute";

    private final ObjectMapper mapper = new ObjectMapper();
    private final BodySizeLimitFilter filter = new BodySizeLimitFilter(
            new Limits(200, 50, 30, 5_000, 1_000, 2_000, LIMIT, IMPORT_LIMIT,
                    new Limits.Guest(GUEST_LIMIT, 15, 5, 15, 150, 75)),
            new JsonErrors(mapper));

    private static byte[] bytes(int length) {
        return "x".repeat(length).getBytes(StandardCharsets.UTF_8);
    }

    private static MockHttpServletRequest request(String method, String path, byte[] body) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setContent(body);
        return request;
    }

    private MockHttpServletResponse run(MockHttpServletRequest request, MockFilterChain chain) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, chain);
        return response;
    }

    private void assertRefusedAsTooLarge(MockHttpServletResponse response, MockFilterChain chain) throws Exception {
        JsonNode body = mapper.readTree(response.getContentAsString());
        assertThat(response.getStatus()).isEqualTo(413);
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(body.get("status").asInt()).isEqualTo(413);
        assertThat(body.get("error").asText()).isEqualTo("Payload Too Large");
        assertThat(body.get("message").asText()).isEqualTo("The request is too large.");
        assertThat(body.get("path").asText()).isEqualTo(PATH);
        assertThat(body.hasNonNull("timestamp")).isTrue();
        assertThat(chain.getRequest()).as("the request must not go on").isNull();
    }

    /** A body at the limit of the route goes on, one byte more is refused. */
    private void assertLimitOf(String path, int limit) throws Exception {
        MockFilterChain atTheLimit = new MockFilterChain();
        MockFilterChain overTheLimit = new MockFilterChain();

        run(request("POST", path, bytes(limit)), atTheLimit);
        MockHttpServletResponse refused = run(request("POST", path, bytes(limit + 1)), overTheLimit);

        assertThat(atTheLimit.getRequest()).as(path + " at " + limit).isNotNull();
        assertThat(refused.getStatus()).as(path + " over " + limit).isEqualTo(413);
        assertThat(overTheLimit.getRequest()).as(path + " over " + limit).isNull();
    }

    /** A request that never declares a length, like a chunked one, and counts the bytes read from its body. */
    private static final class ChunkedRequest extends MockHttpServletRequest {

        final AtomicInteger bytesRead = new AtomicInteger();
        private final byte[] body;

        ChunkedRequest(byte[] body) {
            super("POST", PATH);
            this.body = body;
        }

        @Override
        public long getContentLengthLong() {
            return -1;
        }

        @Override
        public ServletInputStream getInputStream() {
            ByteArrayInputStream source = new ByteArrayInputStream(body);
            return new ServletInputStream() {
                @Override
                public int read() {
                    int next = source.read();
                    if (next >= 0) {
                        bytesRead.incrementAndGet();
                    }
                    return next;
                }

                @Override
                public boolean isFinished() {
                    return false;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener listener) {
                }
            };
        }
    }

    @Test
    void aBodyUnderTheLimitGoesOnAndCanBeReadAgain() throws Exception {
        MockFilterChain chain = new MockFilterChain();

        MockHttpServletResponse response = run(request("PUT", PATH, bytes(10)), chain);

        assertThat(response.getStatus()).isEqualTo(200);
        HttpServletRequest forwarded = (HttpServletRequest) chain.getRequest();
        assertThat(forwarded.getContentLength()).isEqualTo(10);
        assertThat(forwarded.getContentLengthLong()).isEqualTo(10);
        assertThat(forwarded.getInputStream().readAllBytes()).isEqualTo(bytes(10));
    }

    @Test
    void aBodyExactlyAtTheLimitGoesOn() throws Exception {
        MockFilterChain chain = new MockFilterChain();

        run(request("POST", PATH, bytes(LIMIT)), chain);

        assertThat(chain.getRequest()).isNotNull();
    }

    @Test
    void aBodyOneByteOverTheLimitIsRefused() throws Exception {
        MockFilterChain chain = new MockFilterChain();

        MockHttpServletResponse response = run(request("POST", PATH, bytes(LIMIT + 1)), chain);

        assertRefusedAsTooLarge(response, chain);
    }

    @Test
    void aDeclaredLengthOverTheLimitIsRefusedWithoutReadingTheBody() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", PATH) {
            @Override
            public long getContentLengthLong() {
                return 1_000_000;
            }

            @Override
            public ServletInputStream getInputStream() {
                throw new AssertionError("the body must not be read");
            }
        };
        MockFilterChain chain = new MockFilterChain();

        assertRefusedAsTooLarge(run(request, chain), chain);
    }

    @Test
    void aBodyWithNoDeclaredLengthIsCheckedByReadingAtMostOneByteOverTheLimit() throws Exception {
        ChunkedRequest request = new ChunkedRequest(bytes(1_000_000));
        MockFilterChain chain = new MockFilterChain();

        assertRefusedAsTooLarge(run(request, chain), chain);
        assertThat(request.bytesRead).hasValue(LIMIT + 1);
    }

    @Test
    void aSmallBodyWithNoDeclaredLengthGoesOn() throws Exception {
        MockFilterChain chain = new MockFilterChain();

        run(new ChunkedRequest(bytes(5)), chain);

        assertThat(((HttpServletRequest) chain.getRequest()).getInputStream().readAllBytes()).hasSize(5);
    }

    @Test
    void theReplayedBodyCanBeReadAsTextInTheDeclaredCharacterSet() throws Exception {
        MockHttpServletRequest request = request("POST", PATH, "caf\u00e9".getBytes(StandardCharsets.ISO_8859_1));
        request.setCharacterEncoding("ISO-8859-1");
        MockFilterChain chain = new MockFilterChain();

        run(request, chain);

        assertThat(((HttpServletRequest) chain.getRequest()).getReader().readLine()).isEqualTo("caf\u00e9");
    }

    @Test
    void theReplayedStreamReportsItsStateAndRefusesAsynchronousReads() throws Exception {
        MockFilterChain chain = new MockFilterChain();
        run(request("POST", PATH, bytes(2)), chain);

        ServletInputStream stream = ((HttpServletRequest) chain.getRequest()).getInputStream();

        assertThat(stream.isReady()).isTrue();
        assertThat(stream.isFinished()).isFalse();
        assertThat(stream.read()).isEqualTo('x');
        assertThat(stream.read(new byte[4], 0, 4)).isEqualTo(1);
        assertThat(stream.isFinished()).isTrue();
        assertThatThrownBy(() -> stream.setReadListener(null)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void requestsWithoutABodyAreLeftAlone() throws Exception {
        for (MockHttpServletRequest request : new MockHttpServletRequest[] {
                request("GET", PATH, bytes(LIMIT + 1)),
                request("DELETE", PATH + "/7c9e2d41", bytes(LIMIT + 1))}) {
            MockFilterChain chain = new MockFilterChain();

            MockHttpServletResponse response = run(request, chain);

            assertThat(response.getStatus()).as(request.getRequestURI()).isEqualTo(200);
            assertThat(chain.getRequest()).as(request.getRequestURI()).isSameAs(request);
        }
    }

    @Test
    void everyPostAndPutIsLimitedWhateverItsPath() throws Exception {
        for (String method : new String[] {"POST", "PUT"}) {
            for (String path : new String[] {"/api/v1/apps", "/api/v1/expenses", "/anything"}) {
                MockFilterChain chain = new MockFilterChain();

                MockHttpServletResponse response = run(request(method, path, bytes(LIMIT + 1)), chain);

                assertThat(response.getStatus()).as(method + " " + path).isEqualTo(413);
                assertThat(chain.getRequest()).as(method + " " + path).isNull();
            }
        }
    }

    @Test
    void aPathSpelledWithEscapesGetsTheLimitOfTheRouteItReaches() throws Exception {
        assertLimitOf("/api/v1/%65xpenses/people", LIMIT);
        assertLimitOf("/api/v1/%65xpenses/guest/compute", GUEST_LIMIT);
        assertLimitOf("/api/v1/expenses/%67uest/compute", GUEST_LIMIT);
        assertLimitOf("/api/v1/expenses/%69mport", IMPORT_LIMIT);
    }

    @Test
    void anImportGetsItsOwnLimitAndOnlyTheImportRouteDoes() throws Exception {
        MockFilterChain atTheImportLimit = new MockFilterChain();
        run(request("POST", IMPORT_PATH, bytes(IMPORT_LIMIT)), atTheImportLimit);
        MockFilterChain overTheImportLimit = new MockFilterChain();
        MockHttpServletResponse refused = run(request("POST", IMPORT_PATH, bytes(IMPORT_LIMIT + 1)), overTheImportLimit);

        assertThat(atTheImportLimit.getRequest()).isNotNull();
        assertThat(refused.getStatus()).isEqualTo(413);
        assertThat(overTheImportLimit.getRequest()).isNull();
        for (String path : new String[] {"/api/v1/expenses/import/more", "/api/v1/expenses/imports", PATH}) {
            MockFilterChain chain = new MockFilterChain();

            assertThat(run(request("POST", path, bytes(LIMIT + 1)), chain).getStatus()).as(path).isEqualTo(413);
            assertThat(chain.getRequest()).as(path).isNull();
        }
    }

    @Test
    void theGuestCalculatorsGetTheirOwnLimitAndNoOtherRouteBorrowsIt() throws Exception {
        MockFilterChain atTheGuestLimit = new MockFilterChain();
        run(request("POST", GUEST_PATH, bytes(GUEST_LIMIT)), atTheGuestLimit);
        MockFilterChain overTheGuestLimit = new MockFilterChain();
        MockHttpServletResponse refused = run(request("POST", GUEST_PATH, bytes(GUEST_LIMIT + 1)), overTheGuestLimit);

        assertThat(atTheGuestLimit.getRequest()).isNotNull();
        assertThat(refused.getStatus()).isEqualTo(413);
        assertThat(overTheGuestLimit.getRequest()).isNull();
        for (String path : new String[] {PATH, "/api/v1/expenses/guests", "/api/v1/expenses/groups/guest/split"}) {
            MockFilterChain chain = new MockFilterChain();

            assertThat(run(request("POST", path, bytes(LIMIT + 1)), chain).getStatus()).as(path).isEqualTo(413);
            assertThat(chain.getRequest()).as(path).isNull();
        }
    }

    @Test
    void anEmptyBodyGoesOn() throws Exception {
        MockFilterChain chain = new MockFilterChain();

        run(request("PUT", PATH + "/members", new byte[0]), chain);

        assertThat(chain.getRequest()).isNotNull();
    }
}
