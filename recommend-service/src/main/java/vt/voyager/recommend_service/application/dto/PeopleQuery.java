package vt.voyager.recommend_service.application.dto;

import java.util.List;
import java.util.UUID;
import vt.voyager.recommend_service.domain.value.NamePiece;

public record PeopleQuery(NamePiece text, List<UUID> excludedUserIds, int from, int size) {}
