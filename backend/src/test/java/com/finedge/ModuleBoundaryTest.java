package com.finedge;

import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.core.domain.properties.HasName.Predicates.nameMatching;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import java.util.List;

/** Fails the build when one module reaches into another module's internals. */
@AnalyzeClasses(packages = "com.finedge", importOptions = ImportOption.DoNotIncludeTests.class)
class ModuleBoundaryTest {

    private static final List<String> MODULES = List.of("auth", "customer", "account", "transaction",
            "loan", "fraud", "notification", "payment", "dayend", "assistant");

    @ArchTest
    static void modulesUseOnlyEachOthersApiPackage(JavaClasses classes) {
        for (String module : MODULES) {
            String root = "com.finedge." + module;
            noClasses().that().resideOutsideOfPackage(root + "..")
                    .should().dependOnClassesThat().resideInAnyPackage(root, root + ".config..", root + ".domain..",
                            root + ".messaging..", root + ".service..", root + ".storage..", root + ".web..")
                    .check(classes);
        }
    }

    /** The AI assistant may read through the Own... interfaces. It has no way to reach one that moves money. */
    @ArchTest
    static final ArchRule theAssistantOnlyReadsFromOtherModules = noClasses()
            .that().resideInAPackage("com.finedge.assistant..")
            .should().dependOnClassesThat(resideInAnyPackage(MODULES.stream().filter(module -> !module.equals("assistant"))
                    .map(module -> "com.finedge." + module + "..").toArray(String[]::new))
                    .and(not(nameMatching(".*\\.api\\.Own\\w+(\\$.*)?"))));

    /** With no cycles, a module can be moved out without dragging the others along. */
    @ArchTest
    static final ArchRule modulesHaveNoCircularDependencies =
            slices().matching("com.finedge.(*)..").should().beFreeOfCycles();

    @ArchTest
    static final ArchRule commonDependsOnNoModule = noClasses().that().resideInAPackage("com.finedge.common..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    MODULES.stream().map(module -> "com.finedge." + module + "..").toArray(String[]::new));
}
