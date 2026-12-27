package vt.voyager.trip_service.adapter.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/** Quy tắc DDD của C-07 và Agent rules của CONSTRAINTS.md. */

@AnalyzeClasses(
    packages = "vt.voyager.trip_service",
    importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

  @ArchTest
  static final ArchRule domain_is_pure_java =
      classes()
          .that()
          .resideInAPackage("vt.voyager.trip_service.domain..")
          .should()
          .onlyDependOnClassesThat()
          .resideInAnyPackage("java..", "vt.voyager.trip_service.domain..");

  @ArchTest
  static final ArchRule application_depends_only_on_domain =
      classes()
          .that()
          .resideInAPackage("vt.voyager.trip_service.application..")
          .should()
          .onlyDependOnClassesThat()
          .resideInAnyPackage(
              "java..",
              "vt.voyager.trip_service.domain..",
              "vt.voyager.trip_service.application..");

  @ArchTest
  static final ArchRule inbound_reaches_application_only_through_facade =
      noClasses()
          .that()
          .resideInAPackage("..adapter.inbound..")
          .and()
          .resideOutsideOfPackage("..adapter.inbound.facade..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("vt.voyager.trip_service.application..");

  @ArchTest
  static final ArchRule inbound_does_not_touch_outbound =
      noClasses()
          .that()
          .resideInAPackage("..adapter.inbound..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("..adapter.outbound..");

  /** Cấu trúc package theo base DDD. */
  @ArchTest
  static final ArchRule domain_types_are_grouped_by_kind =
      classes()
          .that()
          .resideInAPackage("vt.voyager.trip_service.domain..")
          .should()
          .resideInAnyPackage(
              "..domain.aggregate",
              "..domain.value",
              "..domain.repository",
              "..domain.event",
              "..domain.service",
              "..domain.criteria",
              "..domain.port",
              "..domain.exception");

  @ArchTest
  static final ArchRule persistence_types_are_grouped_by_kind =
      classes()
          .that()
          .resideInAPackage("..adapter.outbound.persistence..")
          .should()
          .resideInAnyPackage(
              "..persistence.jpa.entity",
              "..persistence.jpa.repository",
              "..persistence.repository",
              "..persistence.mapper",
              "..persistence.converter");

  /** Chỉ các thư mục đã duyệt của adapter; đặt sai chỗ là build fail. */
  @ArchTest
  static final ArchRule adapter_classes_reside_in_agreed_packages =
      classes()
          .that()
          .resideInAPackage("..adapter..")
          .should()
          .resideInAnyPackage(
              "vt.voyager.trip_service.adapter.configuration",
              "vt.voyager.trip_service.adapter.inbound.facade",
              "vt.voyager.trip_service.adapter.inbound.messaging",
              "vt.voyager.trip_service.adapter.inbound.restful",
              "vt.voyager.trip_service.adapter.inbound.restful.controller",
              "vt.voyager.trip_service.adapter.inbound.restful.dto.request",
              "vt.voyager.trip_service.adapter.inbound.restful.dto.response",
              "vt.voyager.trip_service.adapter.inbound.restful.filter",
              "vt.voyager.trip_service.adapter.inbound.scheduler",
              "vt.voyager.trip_service.adapter.inbound.websocket",
              "vt.voyager.trip_service.adapter.outbound.client",
              "vt.voyager.trip_service.adapter.outbound.messaging",
              "vt.voyager.trip_service.adapter.outbound.persistence",
              "vt.voyager.trip_service.adapter.outbound.persistence.jpa.entity",
              "vt.voyager.trip_service.adapter.outbound.persistence.jpa.repository",
              "vt.voyager.trip_service.adapter.outbound.persistence.repository",
              "vt.voyager.trip_service.adapter.outbound.persistence.mapper",
              "vt.voyager.trip_service.adapter.outbound.persistence.converter");
}
