package vt.voyager.place_service.domain.value;

/**
 * Metadata một file Commons đọc từ {@code prop=imageinfo} (ADR-019). Dữ liệu ngoài, chưa kiểm:
 * {@link PhotoDecision} quyết định có dùng hay không. {@code artistHtml} là giá trị {@code Artist}
 * gốc (HTML).
 */
public record CommonsFile(
    String fileTitle,
    String descriptionUrl,
    String url,
    String thumbUrl,
    int width,
    String mime,
    String license,
    boolean nonFree,
    String artistHtml) {}
