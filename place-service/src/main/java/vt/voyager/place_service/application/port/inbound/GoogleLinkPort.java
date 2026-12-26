package vt.voyager.place_service.application.port.inbound;

/** Một lượt Google Link; {@code true} khi đã xử lý ít nhất một dòng. */
public interface GoogleLinkPort {
  boolean runOnce();
}
