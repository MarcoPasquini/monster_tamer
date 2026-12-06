package it.uni.monstertamer.encounter

import com.tngtech.archunit.junit.AnalyzeClasses
import com.tngtech.archunit.junit.ArchTest
import com.tngtech.archunit.lang.ArchRule
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses

@AnalyzeClasses(packages = ["it.uni.monstertamer.encounter"])
class EncounterArchitectureTest {
    @ArchTest
    val domainIsFrameworkFree: ArchRule = noClasses()
        .that().resideInAPackage("..domain..")
        .should().dependOnClassesThat().resideInAnyPackage(
            "..application..",
            "..adapter..",
            "..config..",
            "io.quarkus..",
            "jakarta..",
            "org.hibernate..",
            "com.fasterxml..",
            "com.rabbitmq..",
            "org.eclipse.microprofile..",
        )

    @ArchTest
    val applicationDoesNotDependOnAdapters: ArchRule = noClasses()
        .that().resideInAPackage("..application..")
        .should().dependOnClassesThat().resideInAnyPackage(
            "..adapter..",
            "..config..",
            "jakarta.persistence..",
            "jakarta.ws.rs..",
            "org.hibernate..",
            "com.fasterxml..",
            "com.rabbitmq..",
            "org.eclipse.microprofile..",
        )

    @ArchTest
    val restDoesNotUsePersistence: ArchRule = noClasses()
        .that().resideInAPackage("..adapter.inbound.rest..")
        .should().dependOnClassesThat().resideInAPackage("..adapter.outbound.persistence..")

    @ArchTest
    val persistenceDoesNotDependOnRest: ArchRule = noClasses()
        .that().resideInAPackage("..adapter.outbound.persistence..")
        .should().dependOnClassesThat().resideInAPackage("..adapter.inbound.rest..")
}
