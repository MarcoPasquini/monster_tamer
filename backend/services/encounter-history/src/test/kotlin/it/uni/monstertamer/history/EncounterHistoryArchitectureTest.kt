package it.uni.monstertamer.history

import com.tngtech.archunit.core.importer.ImportOption
import com.tngtech.archunit.junit.AnalyzeClasses
import com.tngtech.archunit.junit.ArchTest
import com.tngtech.archunit.lang.ArchRule
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses

@AnalyzeClasses(
    packages = ["it.uni.monstertamer.history"],
    importOptions = [ImportOption.DoNotIncludeTests::class],
)
class EncounterHistoryArchitectureTest {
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
    val restDoesNotUsePersistenceOrMessaging: ArchRule = noClasses()
        .that().resideInAPackage("..adapter.inbound.rest..")
        .should().dependOnClassesThat().resideInAnyPackage(
            "..adapter.outbound.persistence..",
            "..adapter.inbound.messaging..",
        )

    @ArchTest
    val persistenceDoesNotDependOnInboundAdapters: ArchRule = noClasses()
        .that().resideInAPackage("..adapter.outbound.persistence..")
        .should().dependOnClassesThat().resideInAnyPackage(
            "..adapter.inbound.rest..",
            "..adapter.inbound.messaging..",
        )

    @ArchTest
    val serviceDoesNotImportOtherServicePackages: ArchRule = noClasses()
        .that().resideInAPackage("it.uni.monstertamer.history..")
        .should().dependOnClassesThat().resideInAnyPackage(
            "it.uni.monstertamer.iam..",
            "it.uni.monstertamer.profile..",
            "it.uni.monstertamer.catalog..",
            "it.uni.monstertamer.collection..",
            "it.uni.monstertamer.encounter..",
            "it.uni.monstertamer.economy..",
            "it.uni.monstertamer.bff..",
        )
}
