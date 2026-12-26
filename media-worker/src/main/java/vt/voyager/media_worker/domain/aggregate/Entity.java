package vt.voyager.media_worker.domain.aggregate;

/** Thứ có định danh của chính nó. */
public interface Entity<I> {
  I id();
}
