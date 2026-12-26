package vt.voyager.messaging_service.domain.repository;

import vt.voyager.messaging_service.domain.aggregate.Aggregate;

/** Kho của một aggregate. */
public interface Repository<A extends Aggregate<?>> {}
