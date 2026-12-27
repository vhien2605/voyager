package vt.voyager.trip_service.application.dto;

import vt.voyager.trip_service.domain.value.Person;
import vt.voyager.trip_service.domain.value.TripMember;

/** Thành viên kèm tên và ảnh (có thể không biết). */
public record MemberView(TripMember member, Person person) {}
