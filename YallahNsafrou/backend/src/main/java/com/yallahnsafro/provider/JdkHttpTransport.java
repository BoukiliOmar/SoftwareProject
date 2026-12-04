package com.yallahnsafro.provider;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/** {@link HttpTransport} built on java.net.http. Decompresses gzip responses (Duffel requires gzip). */
public class JdkHttpTransport implements HttpTransport {
    private final HttpClient client;
    private final Duration timeout;

    public JdkHttpTransport(Duration timeout) {
        this.timeout = timeout;
        this.client = HttpClient.newBuilder().connectTimeout(timeout).build();
    }

    @Override public String get(String url, Map<String, String> headers) throws ProviderException {
        return send(builder(url, headers).GET().build());
    }

    @Override public String postJson(String url, Map<String, String> headers, String jsonBody) throws ProviderException {
        return send(builder(url, headers).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8)).build());
    }

    private HttpRequest.Builder builder(String url, Map<String, String> headers) {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url)).timeout(timeout).header("Accept", "application/json");
        headers.forEach(b::header);
        return b;
    }

    private String send(HttpRequest request) throws ProviderException {
        try {
            HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
            String body = decode(response);
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                String excerpt = body.length() > 300 ? body.substring(0, 300) + "…" : body;
                throw new ProviderException(ProviderException.forStatus(response.statusCode()),
                        "HTTP " + response.statusCode() + " from " + request.uri().getHost() + ": " + excerpt);
            }
            return body;
        } catch (java.net.http.HttpTimeoutException e) {
            throw new ProviderException(ProviderException.Reason.TIMEOUT,
                    "Timed out after " + timeout.toSeconds() + "s calling " + request.uri().getHost(), e);
        } catch (IOException e) {
            throw new ProviderException(ProviderException.Reason.UNREACHABLE,
                    "Network error calling " + request.uri().getHost() + ": " + e, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ProviderException("Interrupted calling " + request.uri().getHost(), e);
        }
    }

    private static String decode(HttpResponse<byte[]> response) throws IOException {
        byte[] bytes = response.body();
        boolean gzip = response.headers().firstValue("Content-Encoding").map(v -> v.toLowerCase().contains("gzip")).orElse(false);
        if (!gzip) return new String(bytes, StandardCharsets.UTF_8);
        try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(bytes))) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
