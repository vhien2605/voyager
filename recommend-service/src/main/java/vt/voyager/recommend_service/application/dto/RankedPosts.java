package vt.voyager.recommend_service.application.dto;

import java.util.List;
import vt.voyager.recommend_service.domain.value.Recommendation;

/** Hai bên đã xếp hạng, chưa xen kẽ. */
public record RankedPosts(
    List<Recommendation.Candidate> fitting, List<Recommendation.Candidate> popular) {}
