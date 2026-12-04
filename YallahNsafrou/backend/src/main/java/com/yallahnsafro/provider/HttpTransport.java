package com.yallahnsafro.provider;

import java.util.Map;

/** Minimal HTTP abstraction so providers can be unit-tested with recorded JSON. */
public interface HttpTransport {
    String get(String url, Map<String, String> headers) throws ProviderException;
    String postJson(String url, Map<String, String> headers, String jsonBody) throws ProviderException;
}
