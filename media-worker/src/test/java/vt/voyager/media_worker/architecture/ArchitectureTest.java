package vt.voyager.media_worker.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import vt.voyager.media_worker.domain.aggregate.Entity;
import vt.voyager.media_worker.domain.repository.Repository;

@AnalyzeClasses(
    packages = "vt.voyager.media_worker",
    importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

  @ArchTest
  static final ArchRule domain_is_pure_java =
      classes()
          .that()
          .resideInAPackage("vt.voyager.media_worker.domain..")
          .should()
          .onlyDependOnClassesThat()
          .resideInAnyPackage("java..", "vt.voyager.media_worker.domain..");

  @ArchTest
  static final ArchRule application_depends_only_on_domain =
      classes()
          .that()
          .resideInAPackage("vt.voyager.media_worker.application..")
          .should()
          .onlyDependOnClassesThat()
          .resideInAnyPackage(
              "java..",
              "vt.voyager.media_worker.domain..",
              "vt.voyager.media_worker.application..",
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
          .resideInAPackage("vt.voyager.media_worker.application..");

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
          .resideInAPackage("vt.voyager.media_worker.domain..")
          .should()
          .resideInAnyPackage(
              "..domain.aggregate",
              "..domain.value",
              "..domain.repository",
              "..domain.event",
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
              "vt.voyager.media_worker.adapter.configuration",
              "vt.voyager.media_worker.adapter.inbound.facade",
              "vt.voyager.media_worker.adapter.inbound.messaging",
              "vt.voyager.media_worker.adapter.inbound.restful",
              "vt.voyager.media_worker.adapter.inbound.restful.controller",
              "vt.voyager.media_worker.adapter.inbound.restful.dto.request",
              "vt.voyager.media_worker.adapter.inbound.restful.dto.response",
              "vt.voyager.media_worker.adapter.inbound.restful.filter",
              "vt.voyager.media_worker.adapter.inbound.scheduler",
              "vt.voyager.media_worker.adapter.inbound.websocket",
              "vt.voyager.media_worker.adapter.outbound.client",
              "vt.voyager.media_worker.adapter.outbound.messaging",
              "vt.voyager.media_worker.adapter.outbound.persistence",
              "vt.voyager.media_worker.adapter.outbound.persistence.jpa.entity",
              "vt.voyager.media_worker.adapter.outbound.persistence.jpa.repository",
              "vt.voyager.media_worker.adapter.outbound.persistence.repository",
              "vt.voyager.media_worker.adapter.outbound.persistence.mapper",
              "vt.voyager.media_worker.adapter.outbound.persistence.converter");

  /** Spring AMQP chỉ nằm ở messaging và cấu hình. */
  @ArchTest
  static final ArchRule amqp_is_confined_to_messaging =
      noClasses()
          .that()
          .resideOutsideOfPackages(
              "vt.voyager.media_worker.adapter.inbound.messaging",
              "vt.voyager.media_worker.adapter.outbound.messaging",
              "vt.voyager.media_worker.adapter.configuration")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("org.springframework.amqp..");

  @ArchTest
  static final ArchRule aggregate_package_holds_only_entities =
      classes()
          .that()
          .resideInAPackage("vt.voyager.media_worker.domain.aggregate")
          .should()
          .beAssignableTo(Entity.class);

  @ArchTest
  static final ArchRule entities_reside_in_aggregate_package =
      classes()
          .that()
          .areAssignableTo(Entity.class)
          .should()
          .resideInAPackage("vt.voyager.media_worker.domain.aggregate");

  @ArchTest
  static final ArchRule repositories_are_for_aggregates =
      classes()
          .that()
          .resideInAPackage("vt.voyager.media_worker.domain.repository")
          // Sổ các event đã nhận.
          .and()
          .doNotHaveSimpleName("InboxRepository")
          // Sổ các yêu cầu đã xử lý.
          .and()
          .doNotHaveSimpleName("ProcessingJobRepository")
          .should()
          .beAssignableTo(Repository.class);

  /** Có "id" nghĩa là có định danh, tức là không phải value. */
  @ArchTest
  static final ArchRule values_have_no_identity =
      noFields()
          .that()
          .areDeclaredInClassesThat()
          .resideInAPackage("vt.voyager.media_worker.domain.value")
          .should()
          .haveName("id");
}
