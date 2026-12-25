package dev.bored.labs.common.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.bored.common.exception.ErrorResponse;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

/**
 * Writes the one error body ({@code status, error, message, timestamp, path}) for the places that answer before or
 * outside Spring MVC: the security filters and the body size filter. Messages are fixed text.
 */
@Component
@RequiredArgsConstructor
public class JsonErrors {

    private final ObjectMapper mapper;

    public void write(HttpServletResponse response, HttpStatus status, String message, String path) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        mapper.writeValue(response.getOutputStream(),
                ErrorResponse.of(status.value(), status.getReasonPhrase(), message, path));
    }
}
