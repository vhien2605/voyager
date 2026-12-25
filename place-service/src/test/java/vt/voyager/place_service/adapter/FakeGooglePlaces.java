package vt.voyager.place_service.adapter;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

/**
 * Google Places giả (TC-024, TC-026): Place {@code X} có ảnh {@code P1…P4}, mỗi ảnh một ghi
 * công. {@link #status}, {@link #detailsBody} và {@link #delayMillis} đổi được theo từng test.
 */
public final class FakeGooglePlaces implements AutoCloseable {
  public static final String DETAILS =
      """
      {"photos":[%s]}"""
          .formatted(
              String.join(
                  ",",
                  List.of(1, 2, 3, 4).stream()
                      .map(
                          n ->
                              """
                              {"name":"places/X/photos/P%d","widthPx":%d,"heightPx":%d,
                               "authorAttributions":[{"displayName":"Trần B%d",
                               "uri":"https://maps.google.com/b%d","photoUri":"//lh3/b%d"}]}"""
                                  .formatted(n, 4000 + n, 3000 + n, n, n, n))
                      .toList()));

  /** Mỗi phần tử: method, path?query, X-Goog-Api-Key, X-Goog-FieldMask. */
  public final List<List<String>> requests = new CopyOnWriteArrayList<>();

  public volatile int status = 200;
  public volatile String detailsBody = DETAILS;
  public volatile long delayMillis = 0;
  /** {@code null}: media trả {@code photoUri} theo tên ảnh. */
  public volatile String mediaBody = null;
  public volatile int mediaStatus = 200;

  private final HttpServer server;

  public FakeGooglePlaces() {
    try {
      server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
    server.createContext("/", this::handle);
    server.start();
  }

  public URI baseUrl() {
    return URI.create("http://127.0.0.1:" + server.getAddress().getPort());
  }

  public void reset() {
    requests.clear();
    status = 200;
    detailsBody = DETAILS;
    delayMillis = 0;
    mediaBody = null;
    mediaStatus = 200;
  }

  private void handle(HttpExchange exchange) throws IOException {
    var uri = exchange.getRequestURI();
    var headers = exchange.getRequestHeaders();
    requests.add(
        List.of(
            exchange.getRequestMethod(),
            uri.getRawPath() + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery()),
            String.valueOf(headers.getFirst("X-Goog-Api-Key")),
            String.valueOf(headers.getFirst("X-Goog-FieldMask"))));
    try {
      if (delayMillis > 0) {
        Thread.sleep(delayMillis);
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    String body;
    int code = uri.getPath().endsWith("/media") && status == 200 ? mediaStatus : status;
    if (code != 200) {
      body = "{\"error\":{\"code\":" + code + "}}";
    } else if (uri.getPath().endsWith("/media") && mediaBody != null) {
      body = mediaBody;
    } else if (uri.getPath().endsWith("/media")) {
      String name = uri.getPath().substring("/v1/".length(), uri.getPath().length() - "/media".length());
      body =
          "{\"name\":\"" + name + "/media\",\"photoUri\":\"https://lh3.example/"
              + name.substring(name.lastIndexOf('/') + 1) + "\"}";
    } else {
      body = detailsBody;
    }
    byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().putAll(Map.of("Content-Type", List.of("application/json")));
    try {
      exchange.sendResponseHeaders(code, bytes.length);
      exchange.getResponseBody().write(bytes);
    } catch (IOException ignored) {
      // client đã bỏ đi vì quá hạn
    }
    exchange.close();
  }

  @Override
  public void close() {
    server.stop(0);
  }
}
