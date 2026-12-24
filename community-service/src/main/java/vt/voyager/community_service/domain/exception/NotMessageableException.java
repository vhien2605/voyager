package vt.voyager.community_service.domain.exception;

/** Không nói lý do: bị chặn, bị khoá, không phải bạn hay không tồn tại đều như nhau. */
public class NotMessageableException extends RuntimeException {
  public NotMessageableException() {
    super("Chưa nhắn tin được cho người này");
  }
}
