package com.finedge;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/** Fails the build when one module reaches into another module's internals. */
@AnalyzeClasses(packages = "com.finedge", importOptions = ImportOption.DoNotIncludeTests.class)
class ModuleBoundaryTest {

    @ArchTest
    static final ArchRule authUsesOnlyTheCustomerApi = noClasses().that().resideInAPackage("..finedge.auth..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "..finedge.customer.domain..", "..finedge.customer.service..", "..finedge.customer.web..");

    @ArchTest
    static final ArchRule customerDoesNotDependOnAuth = noClasses().that().resideInAPackage("..finedge.customer..")
            .should().dependOnClassesThat().resideInAPackage("..finedge.auth..");

    @ArchTest
    static final ArchRule commonDependsOnNoModule = noClasses().that().resideInAPackage("..finedge.common..")
            .should().dependOnClassesThat().resideInAnyPackage("..finedge.auth..", "..finedge.customer..");
}
