package vt.voyager.place_service.application.dto;

import vt.voyager.place_service.domain.value.HelpfulChoice;

/** {@code myVote} là null khi không còn lựa chọn. */
public record VoteResult(int helpfulCount, HelpfulChoice myVote) {}
