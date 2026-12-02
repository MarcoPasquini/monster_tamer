package it.uni.monstertamer.iam

import com.tngtech.archunit.junit.AnalyzeClasses
import com.tngtech.archunit.junit.ArchTest
import com.tngtech.archunit.lang.ArchRule
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses

@AnalyzeClasses(packages = ["it.uni.monstertamer.iam"])
class IamArchitectureTest {
    @ArchTest
    val domainIsFrameworkFree: ArchRule = noClasses()
        .that().resideInAPackage("..domain..")
        .should().dependOnClassesThat().resideInAnyPackage(
            "..application..",
            "..adapter..",
            "..config..",
            "io.quarkus..",
            "jakarta..",
            "com.fasterxml..",
        )

    @ArchTest
    val applicationDoesNotDependOnAdapters: ArchRule = noClasses()
        .that().resideInAPackage("..application..")
        .should().dependOnClassesThat().resideInAnyPackage(
            "..adapter..",
            "jakarta.persistence..",
            "jakarta.ws.rs..",
            "com.fasterxml..",
        )

    @ArchTest
    val restDoesNotUsePersistence: ArchRule = noClasses()
        .that().resideInAPackage("..adapter.inbound.rest..")
        .should().dependOnClassesThat().resideInAPackage("..adapter.outbound.persistence..")
}
