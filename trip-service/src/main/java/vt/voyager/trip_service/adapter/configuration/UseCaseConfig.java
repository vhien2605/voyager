package vt.voyager.trip_service.adapter.configuration;

import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;
import vt.voyager.trip_service.adapter.outbound.client.HttpSocialGraph;
import vt.voyager.trip_service.adapter.outbound.client.HttpUserDirectory;
import vt.voyager.trip_service.application.usecase.InvitationUseCase;
import vt.voyager.trip_service.application.usecase.MembershipUseCase;
import vt.voyager.trip_service.domain.port.SocialGraph;
import vt.voyager.trip_service.domain.port.UserDirectory;
import vt.voyager.trip_service.domain.repository.MembershipRepository;
import vt.voyager.trip_service.domain.repository.PlaceSnapshotRepository;
import vt.voyager.trip_service.adapter.outbound.client.EstimatedRoutePlanner;
import vt.voyager.trip_service.adapter.outbound.client.FallbackRoutePlanner;
import vt.voyager.trip_service.adapter.outbound.client.HttpPlaceDirectory;
import vt.voyager.trip_service.adapter.outbound.client.OsrmRoutePlanner;
import vt.voyager.trip_service.adapter.outbound.client.HttpRegionDirectory;
import vt.voyager.trip_service.application.usecase.ItineraryUseCase;
import vt.voyager.trip_service.application.usecase.PlaceSnapshotRefreshUseCase;
import vt.voyager.trip_service.application.usecase.TripLifecycleUseCase;
import vt.voyager.trip_service.application.usecase.TripUseCase;
import vt.voyager.trip_service.application.usecase.VersionUseCase;
import vt.voyager.trip_service.domain.port.PlaceDirectory;
import vt.voyager.trip_service.domain.port.RegionDirectory;
import vt.voyager.trip_service.domain.port.RouteCache;
import vt.voyager.trip_service.domain.port.TransactionRunner;
import vt.voyager.trip_service.domain.repository.ItineraryRepository;
import vt.voyager.trip_service.domain.repository.TripRepository;
import vt.voyager.trip_service.domain.repository.VersionRepository;

/** Dựng use case bằng tay: tầng application không phụ thuộc Spring (C-07). */
@Configuration
public class UseCaseConfig {

  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }

  @Bean
  RegionDirectory regionDirectory(
      @Qualifier("placeService") RestClient http,
      @Value("${voyager.place-service.base-url}") String baseUrl,
      @Value("${voyager.place-service.regions-ttl}") Duration ttl,
      Clock clock) {
    return new HttpRegionDirectory(http, baseUrl, ttl, clock);
  }

  @Bean
  SocialGraph socialGraph(
      @Qualifier("userService") RestClient http,
      @Value("${voyager.user-service.base-url}") String baseUrl) {
    return new HttpSocialGraph(http, baseUrl);
  }

  @Bean
  UserDirectory userDirectory(
      @Qualifier("userNames") RestClient http,
      @Value("${voyager.user-service.base-url}") String baseUrl) {
    return new HttpUserDirectory(http, baseUrl);
  }

  @Bean
  PlaceDirectory placeDirectory(
      @Qualifier("placeService") RestClient http,
      @Value("${voyager.place-service.base-url}") String baseUrl,
      Clock clock) {
    return new HttpPlaceDirectory(http, baseUrl, clock);
  }

  /** ADR-031: {@code voyager.routing.osrm-url} rỗng thì chỉ ước tính, không gọi ra ngoài. */
  @Bean
  FallbackRoutePlanner routePlanner(
      RouteCache cache,
      @Qualifier("osrm") RestClient http,
      @Value("${voyager.routing.osrm-url:}") String osrmUrl,
      @Value("${voyager.routing.estimate.factor:1.4}") double factor,
      @Value("${voyager.routing.estimate.speed-kmh:35}") double speedKmh,
      Clock clock) {
    var osrm = osrmUrl.isBlank() ? null : new OsrmRoutePlanner(http, osrmUrl.strip());
    return new FallbackRoutePlanner(
        cache, osrm, new EstimatedRoutePlanner(factor, speedKmh), clock);
  }

  @Bean
  TripUseCase tripUseCase(
      TripRepository trips,
      ItineraryRepository itineraries,
      RegionDirectory regions,
      MembershipRepository memberships,
      UserDirectory users,
      TransactionRunner tx,
      Clock clock) {
    return new TripUseCase(trips, itineraries, regions, memberships, users, tx, clock);
  }

  @Bean
  InvitationUseCase invitationUseCase(
      TripRepository trips,
      MembershipRepository memberships,
      SocialGraph social,
      UserDirectory users,
      TripUseCase tripUseCase,
      TransactionRunner tx,
      Clock clock) {
    return new InvitationUseCase(trips, memberships, social, users, tripUseCase, tx, clock);
  }

  @Bean
  MembershipUseCase membershipUseCase(
      TripRepository trips,
      MembershipRepository memberships,
      UserDirectory users,
      TransactionRunner tx) {
    return new MembershipUseCase(trips, memberships, users, tx);
  }

  @Bean
  ItineraryUseCase itineraryUseCase(
      TripRepository trips,
      ItineraryRepository itineraries,
      PlaceDirectory places,
      FallbackRoutePlanner routes,
      TransactionRunner tx,
      Clock clock) {
    return new ItineraryUseCase(trips, itineraries, places, routes, tx, clock);
  }

  @Bean
  VersionUseCase versionUseCase(
      TripRepository trips,
      ItineraryRepository itineraries,
      VersionRepository versions,
      ItineraryUseCase views,
      TransactionRunner tx,
      Clock clock) {
    return new VersionUseCase(trips, itineraries, versions, views, tx, clock);
  }

  @Bean
  PlaceSnapshotRefreshUseCase placeSnapshotRefreshUseCase(
      PlaceDirectory places, PlaceSnapshotRepository snapshots, TransactionRunner tx, Clock clock) {
    return new PlaceSnapshotRefreshUseCase(places, snapshots, tx, clock);
  }

  @Bean
  TripLifecycleUseCase tripLifecycleUseCase(
      TripRepository trips, TransactionRunner tx, Clock clock) {
    return new TripLifecycleUseCase(trips, tx, clock);
  }
}
