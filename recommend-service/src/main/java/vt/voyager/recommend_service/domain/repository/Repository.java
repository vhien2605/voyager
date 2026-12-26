package vt.voyager.recommend_service.domain.repository;

import vt.voyager.recommend_service.domain.aggregate.Aggregate;

/** Kho của một aggregate. */
public interface Repository<A extends Aggregate<?>> {}
