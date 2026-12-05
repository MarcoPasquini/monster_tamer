package it.uni.monstertamer.collection

import com.tngtech.archunit.junit.AnalyzeClasses
import com.tngtech.archunit.junit.ArchTest
import com.tngtech.archunit.lang.ArchRule
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses

@AnalyzeClasses(packages = ["it.uni.monstertamer.collection"])
class CollectionArchitectureTest {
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

    @ArchTest
    val clientDoesNotDependOnRestOrPersistence: ArchRule = noClasses()
        .that().resideInAPackage("..adapter.outbound.client..")
        .should().dependOnClassesThat().resideInAnyPackage(
            "..adapter.inbound.rest..",
            "..adapter.outbound.persistence..",
        )

    @ArchTest
    val doesNotImportOtherServices: ArchRule = noClasses()
        .that().resideInAPackage("it.uni.monstertamer.collection..")
        .should().dependOnClassesThat().resideInAnyPackage(
            "it.uni.monstertamer.iam..",
            "it.uni.monstertamer.catalog..",
            "it.uni.monstertamer.bff..",
            "it.uni.monstertamer.profile..",
            "it.uni.monstertamer.encounter..",
            "it.uni.monstertamer.economy..",
            "it.uni.monstertamer.history..",
        )
}
