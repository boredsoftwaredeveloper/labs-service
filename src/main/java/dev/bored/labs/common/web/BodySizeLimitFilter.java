package dev.bored.labs.common.web;

import dev.bored.common.util.StringUtils;
import dev.bored.labs.expenses.limits.Limits;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.PathContainer;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ServletRequestPathUtils;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

/**
 * Refuses request bodies over the limit of their route with a 413 before anything parses them: the guest calculators
 * take a whole ledger and get {@link Limits.Guest#maxBodyBytes()}, so does an import ({@link Limits#maxImportBodyBytes()}),
 * everything else {@link Limits#maxBodyBytes()}. It never trusts the {@code Content-Length} header: it reads at most one
 * byte more than the limit itself (so a chunked body or a lying header cannot slip through) and hands the bytes on to
 * the rest of the chain. It runs after Spring Security, so a request without a valid token never gets its body read,
 * except where the route is public.
 *
 * <p>Every POST and PUT is limited, whatever its path, so a path the filter does not recognise can only get the smaller
 * limit, never none. The route is matched on the decoded path, the way Spring Security and the controllers match it, so
 * an escaped spelling such as {@code /api/v1/%65xpenses/import} gets the limit of the route it reaches.</p>
 */
@Component
@RequiredArgsConstructor
public class BodySizeLimitFilter extends OncePerRequestFilter {

    // The routes as Spring Security and the controllers match them (decoded): /api/v1/%65xpenses/guest/compute is the same call.
    private static final PathPattern GUEST = PathPatternParser.defaultInstance.parse("/api/v1/expenses/guest/**");
    private static final PathPattern IMPORT = PathPatternParser.defaultInstance.parse("/api/v1/expenses/import");

    private final Limits limits;
    private final JsonErrors errors;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !HttpMethod.POST.matches(request.getMethod()) && !HttpMethod.PUT.matches(request.getMethod());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        int max = maxBytes(request);
        if (request.getContentLengthLong() > max) {
            tooLarge(request, response);
            return;
        }
        byte[] body = request.getInputStream().readNBytes(max + 1);
        if (body.length > max) {
            tooLarge(request, response);
            return;
        }
        chain.doFilter(new ReplayedRequest(request, body), response);
    }

    private int maxBytes(HttpServletRequest request) {
        PathContainer path = ServletRequestPathUtils.parseAndCache(request).pathWithinApplication();
        if (GUEST.matches(path)) {
            return limits.guest().maxBodyBytes();
        }
        return IMPORT.matches(path) ? limits.maxImportBodyBytes() : limits.maxBodyBytes();
    }

    private void tooLarge(HttpServletRequest request, HttpServletResponse response) throws IOException {
        errors.write(response, HttpStatus.PAYLOAD_TOO_LARGE, "The request is too large.", request.getRequestURI());
    }

    /** The request with its body already read, so the controllers can read it again. */
    private static final class ReplayedRequest extends HttpServletRequestWrapper {

        private final byte[] body;

        ReplayedRequest(HttpServletRequest request, byte[] body) {
            super(request);
            this.body = body;
        }

        @Override
        public ServletInputStream getInputStream() {
            return new ReplayedStream(body);
        }

        @Override
        public BufferedReader getReader() throws IOException {
            String encoding = StringUtils.defaultIfBlank(getCharacterEncoding(), "UTF-8");
            return new BufferedReader(new InputStreamReader(getInputStream(), encoding));
        }

        @Override
        public int getContentLength() {
            return body.length;
        }

        @Override
        public long getContentLengthLong() {
            return body.length;
        }
    }

    private static final class ReplayedStream extends ServletInputStream {

        private final ByteArrayInputStream bytes;

        ReplayedStream(byte[] body) {
            this.bytes = new ByteArrayInputStream(body);
        }

        @Override
        public int read() {
            return bytes.read();
        }

        @Override
        public int read(byte[] buffer, int offset, int length) {
            return bytes.read(buffer, offset, length);
        }

        @Override
        public boolean isFinished() {
            return bytes.available() == 0;
        }

        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public void setReadListener(ReadListener listener) {
            throw new IllegalStateException("Asynchronous reads are not supported.");
        }
    }
}
