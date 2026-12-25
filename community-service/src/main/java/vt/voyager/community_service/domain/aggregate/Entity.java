package vt.voyager.community_service.domain.aggregate;

/** Có định danh riêng: hai đối tượng cùng nội dung vẫn là hai, phân biệt bằng {@link #id}. */
public interface Entity<I> {
  I id();
}
