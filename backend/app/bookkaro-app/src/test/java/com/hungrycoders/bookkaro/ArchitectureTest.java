package com.hungrycoders.bookkaro;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import java.util.List;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideOutsideOfPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Architecture rules as unit tests (ArchUnit). If someone takes a shortcut that would make the
 * microservice split painful, the build goes red. Maven already stops one -core module from
 * importing another; these rules add the finer-grained conventions.
 */
@AnalyzeClasses(packages = "com.hungrycoders.bookkaro", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    private static final String ROOT = "com.hungrycoders.bookkaro.";
    private static final List<String> MODULES = List.of("identity", "catalog", "booking", "payment", "notification",
            "assistant");

    /** Other modules may use only a module's public "api" package (the demo seeder is the composition root). */
    @ArchTest
    static void modulesTalkOnlyThroughTheirApi(JavaClasses classes) {
        for (String module : MODULES) {
            DescribedPredicate<JavaClass> internals = resideInAPackage(ROOT + module + "..")
                    .and(resideOutsideOfPackage(ROOT + module + ".api.."));
            noClasses().that().resideOutsideOfPackages(ROOT + module + "..", ROOT + "demo..")
                    .should().dependOnClassesThat(internals)
                    .because("module '" + module + "' must only be used through " + ROOT + module + ".api")
                    .check(classes);
        }
    }

    /** API packages are contracts: plain Java records/interfaces + the shared kernel, nothing else. */
    @ArchTest
    static final ArchRule apisAreLightweight = classes().that().resideInAPackage(ROOT + "*.api..")
            .should().onlyDependOnClassesThat().resideInAnyPackage(ROOT + "*.api..", ROOT + "common..", "java..")
            .because("an -api module will become a client library shared between microservices");

    /** The shared kernel must not know about any business module. */
    @ArchTest
    static final ArchRule sharedKernelHasNoBusinessDependencies = noClasses().that().resideInAPackage(ROOT + "common..")
            .should().dependOnClassesThat().resideInAnyPackage(MODULES.stream().map(m -> ROOT + m + "..").toArray(String[]::new));

    /**
     * Layering inside each module (controller -> service -> repository -> entity):
     * entities, repositories and business rules never depend on services, controllers or DTOs.
     */
    @ArchTest
    static final ArchRule entitiesAndRulesAreIndependent = noClasses()
            .that().resideInAnyPackage(ROOT + "*.entity..", ROOT + "*.repository..", ROOT + "*.rules..")
            .should().dependOnClassesThat().resideInAnyPackage(ROOT + "*.service..", ROOT + "*.controller..", ROOT + "*.dto..");

    /** Controllers go through services; they never touch repositories directly. */
    @ArchTest
    static final ArchRule controllersUseServices = noClasses().that().resideInAPackage("..controller..")
            .should().dependOnClassesThat().haveSimpleNameEndingWith("Repository");
}
