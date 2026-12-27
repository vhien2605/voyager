package vt.voyager.trip_service.adapter;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

/**
 * {@code GET /route/v1/driving/{lng1},{lat1};{lng2},{lat2}} của OSRM trên 127.0.0.1 (NFR-006). Mặc
 * định trả {@code Ok} với {@link #duration} và {@link #distance}.
 */
public class FakeOsrm {
  /** Path và query của mọi request đã nhận. */
  public final List<String> requests = new CopyOnWriteArrayList<>();
  public volatile double duration = 2220.4;
  public volatile double distance = 31400.2;
  public volatile String geometry = "_p~iF~ps|U_ulLnnqC";
  /** Khác null thì trả {@code {"code": code}}. */
  public volatile String code;
  public volatile long delayMillis;
  /** Mã HTTP của câu trả lời. */
  public volatile int status = 200;
  private final HttpServer server;

  public FakeOsrm() {
    try {
      server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
    server.createContext("/route/v1/driving/", this::route);
    server.start();
  }

  public String url() {
    return "http://127.0.0.1:" + server.getAddress().getPort();
  }

  public void reset() {
    requests.clear();
    duration = 2220.4;
    distance = 31400.2;
    geometry = "_p~iF~ps|U_ulLnnqC";
    code = null;
    delayMillis = 0;
    status = 200;
  }

  private void route(HttpExchange exchange) throws IOException {
    var uri = exchange.getRequestURI();
    requests.add(uri.getRawPath() + "?" + uri.getRawQuery());
    if (delayMillis > 0) {
      try {
        Thread.sleep(delayMillis);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    }
    String body =
        code != null
            ? "{\"code\":\"" + code + "\"}"
            : """
              {"code":"Ok","routes":[{"duration":%s,"distance":%s,"geometry":"%s"}]}"""
                .formatted(duration, distance, geometry.replace("\\", "\\\\"));
    FakePlaceService.reply(exchange, status, body);
  }
}
