package vt.voyager.media_worker.domain.repository;

import vt.voyager.media_worker.domain.aggregate.Aggregate;

/** Kho của một aggregate; tham số kiểu chỉ để trình biên dịch chặn thứ không phải aggregate. */
public interface Repository<A extends Aggregate<?>> {}
