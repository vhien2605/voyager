package vt.voyager.recommend_service.adapter.inbound.restful.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.recommend_service.adapter.inbound.facade.HashtagFacade;
import vt.voyager.recommend_service.adapter.inbound.facade.MessageSearchFacade;
import vt.voyager.recommend_service.adapter.inbound.facade.PersonSearchFacade;
import vt.voyager.recommend_service.adapter.inbound.facade.PostSearchFacade;
import vt.voyager.recommend_service.adapter.inbound.restful.dto.request.SearchHashtagsRequest;
import vt.voyager.recommend_service.adapter.inbound.restful.dto.request.SearchMessagesRequest;
import vt.voyager.recommend_service.adapter.inbound.restful.dto.request.SearchPeopleRequest;
import vt.voyager.recommend_service.adapter.inbound.restful.dto.request.SearchPostsRequest;
import vt.voyager.recommend_service.adapter.inbound.restful.dto.request.TrendingHashtagsRequest;
import vt.voyager.recommend_service.adapter.inbound.restful.dto.response.HashtagsResponse;
import vt.voyager.recommend_service.adapter.inbound.restful.dto.response.SearchMessagesResponse;
import vt.voyager.recommend_service.adapter.inbound.restful.dto.response.SearchPeopleResponse;
import vt.voyager.recommend_service.adapter.inbound.restful.dto.response.SearchPostsResponse;

@RestController
@RequiredArgsConstructor
public class InternalSearchController {
  private final MessageSearchFacade messages;
  private final PostSearchFacade posts;
  private final HashtagFacade hashtags;
  private final PersonSearchFacade people;

  @PostMapping("/internal/search/people")
  SearchPeopleResponse searchPeople(@Valid @RequestBody SearchPeopleRequest request) {
    return people.search(request);
  }

  @PostMapping("/internal/search/messages")
  SearchMessagesResponse search(@Valid @RequestBody SearchMessagesRequest request) {
    return messages.search(request);
  }

  @PostMapping("/internal/search/posts")
  SearchPostsResponse searchPosts(@Valid @RequestBody SearchPostsRequest request) {
    return posts.search(request);
  }

  @PostMapping("/internal/search/hashtags")
  HashtagsResponse searchHashtags(@Valid @RequestBody SearchHashtagsRequest request) {
    return hashtags.suggest(request);
  }

  @PostMapping("/internal/search/trending")
  HashtagsResponse trending(@Valid @RequestBody TrendingHashtagsRequest request) {
    return hashtags.trending(request);
  }
}
