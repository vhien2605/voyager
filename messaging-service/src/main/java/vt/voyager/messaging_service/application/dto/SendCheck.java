package vt.voyager.messaging_service.application.dto;


/** Có {@code stored} nghĩa là tin này đã lưu từ lần gửi trước; không thì ghi {@code draft}. */
public record SendCheck(MessageView stored, Draft draft) {}
