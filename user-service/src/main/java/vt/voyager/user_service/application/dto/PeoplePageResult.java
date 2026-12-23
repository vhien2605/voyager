package vt.voyager.user_service.application.dto;

import java.util.List;

/** Không đếm tổng: từ khoá phổ biến khớp hàng chục nghìn người. */
public record PeoplePageResult(List<PublicProfileResult> items, boolean hasNext) {}
