package com.hungrycoders.bookkaro.notification;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Architecture rules for notification-service, as unit tests (ArchUnit). Other services' code is not even on the classpath
 * (Maven keeps services apart), so these rules guard the LAYERS inside the service:
 * controller -> service -> repository -> entity.
 */
@AnalyzeClasses(packages = "com.hungrycoders.bookkaro.notification", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    /** Entities, repositories and business rules never depend on services, controllers or DTOs. */
    @ArchTest
    static final ArchRule innerLayersAreIndependent = noClasses()
            .that().resideInAnyPackage("..entity..", "..repository..", "..rules..")
            .should().dependOnClassesThat().resideInAnyPackage("..service..", "..controller..", "..dto..");

    /** Controllers go through services; they never touch repositories directly. */
    @ArchTest
    static final ArchRule controllersUseServices = noClasses().that().resideInAPackage("..controller..")
            .should().dependOnClassesThat().haveSimpleNameEndingWith("Repository");

    /** Only the client classes in contracts talk HTTP to other services - never hand-written URLs here. */
    @ArchTest
    static final ArchRule noHandWrittenServiceCalls = noClasses().that().resideOutsideOfPackage("..config..").should()
            .dependOnClassesThat().haveFullyQualifiedName("com.hungrycoders.bookkaro.common.client.ServiceClient")
            .because("use the ready-made clients from the contracts library (e.g. BookingClient)");
}
