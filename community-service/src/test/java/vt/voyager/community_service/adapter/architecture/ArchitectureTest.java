package vt.voyager.community_service.adapter.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

@AnalyzeClasses(
    packages = "vt.voyager.community_service",
    importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

  @ArchTest
  static final ArchRule domain_is_pure_java =
      classes()
          .that()
          .resideInAPackage("vt.voyager.community_service.domain..")
          .should()
          .onlyDependOnClassesThat()
          .resideInAnyPackage("java..", "vt.voyager.community_service.domain..");

  @ArchTest
  static final ArchRule application_depends_only_on_domain =
      classes()
          .that()
          .resideInAPackage("vt.voyager.community_service.application..")
          .should()
          .onlyDependOnClassesThat()
          .resideInAnyPackage(
              "java..",
              "vt.voyager.community_service.domain..",
              "vt.voyager.community_service.application..",
              // Lombok chỉ để lại marker lombok.Generated trong bytecode.
              "lombok");

  @ArchTest
  static final ArchRule inbound_reaches_application_only_through_facade =
      noClasses()
          .that()
          .resideInAPackage("..adapter.inbound..")
          .and()
          .resideOutsideOfPackage("..adapter.inbound.facade..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("vt.voyager.community_service.application..");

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
          .resideInAPackage("vt.voyager.community_service.domain..")
          .should()
          .resideInAnyPackage(
              "..domain.aggregate",
              "..domain.value",
              "..domain.repository",
              "..domain.port",
              "..domain.event",
              "..domain.exception");

  /** Chỉ các thư mục đã duyệt của adapter; đặt sai chỗ là build fail. */
  @ArchTest
  static final ArchRule adapter_classes_reside_in_agreed_packages =
      classes()
          .that()
          .resideInAPackage("..adapter..")
          .should()
          .resideInAnyPackage(
              "vt.voyager.community_service.adapter.configuration",
              "vt.voyager.community_service.adapter.inbound.facade",
              "vt.voyager.community_service.adapter.inbound.messaging",
              "vt.voyager.community_service.adapter.inbound.restful",
              "vt.voyager.community_service.adapter.inbound.restful.controller",
              "vt.voyager.community_service.adapter.inbound.restful.dto.request",
              "vt.voyager.community_service.adapter.inbound.restful.dto.response",
              "vt.voyager.community_service.adapter.inbound.restful.filter",
              "vt.voyager.community_service.adapter.inbound.scheduler",
              "vt.voyager.community_service.adapter.outbound.client",
              "vt.voyager.community_service.adapter.outbound.messaging",
              "vt.voyager.community_service.adapter.outbound.persistence.repository");

  /** Spring AMQP chỉ nằm ở messaging và cấu hình. */
  @ArchTest
  static final ArchRule amqp_is_confined_to_messaging =
      noClasses()
          .that()
          .resideOutsideOfPackages(
              "vt.voyager.community_service.adapter.inbound.messaging",
              "vt.voyager.community_service.adapter.outbound.messaging",
              "vt.voyager.community_service.adapter.configuration")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("org.springframework.amqp..");
}
