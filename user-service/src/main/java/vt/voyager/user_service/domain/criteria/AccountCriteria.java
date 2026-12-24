package vt.voyager.user_service.domain.criteria;

import java.util.List;
import vt.voyager.user_service.domain.value.RoleLevel;

public record AccountCriteria(String text, List<RoleLevel> levels, int page, int size) {}
