package vt.voyager.community_service.domain.repository;

import vt.voyager.community_service.domain.aggregate.Aggregate;

/** Kho của một aggregate. */
public interface Repository<A extends Aggregate<?>> {}
