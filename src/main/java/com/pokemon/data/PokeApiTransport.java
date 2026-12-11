package com.pokemon.data;

import java.io.IOException;
import java.net.URI;

/**
 * Injectable HTTP transport seam for {@link PokeApiClient}.
 * Production code uses Java 27's {@link java.net.http.HttpClient}; tests inject
 * offline stubs with zero live network calls.
 */
@FunctionalInterface
public interface PokeApiTransport
{
    String get(URI uri) throws IOException, InterruptedException;
}
