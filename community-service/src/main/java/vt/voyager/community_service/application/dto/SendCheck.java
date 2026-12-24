package vt.voyager.community_service.application.dto;

import vt.voyager.community_service.domain.value.Message;

/** Có {@code stored} nghĩa là tin này đã lưu từ lần gửi trước; không thì ghi {@code draft}. */
public record SendCheck(Message stored, Draft draft) {}
