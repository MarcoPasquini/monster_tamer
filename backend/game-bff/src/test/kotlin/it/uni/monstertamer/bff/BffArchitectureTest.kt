package it.uni.monstertamer.bff

import com.tngtech.archunit.core.importer.ImportOption
import com.tngtech.archunit.junit.AnalyzeClasses
import com.tngtech.archunit.junit.ArchTest
import com.tngtech.archunit.lang.ArchRule
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses

@AnalyzeClasses(
    packages = ["it.uni.monstertamer.bff"],
    importOptions = [ImportOption.DoNotIncludeTests::class],
)
class BffArchitectureTest {
    @ArchTest
    val bffHasNoPersistence: ArchRule = noClasses()
        .that().resideInAPackage("it.uni.monstertamer.bff..")
        .should().dependOnClassesThat().resideInAnyPackage(
            "jakarta.persistence..",
            "io.quarkus.hibernate..",
            "io.quarkus.panache..",
            "..domain.model..",
        )

    @ArchTest
    val domainIsFrameworkFree: ArchRule = noClasses()
        .that().resideInAPackage("..domain..")
        .should().dependOnClassesThat().resideInAnyPackage(
            "..application..",
            "..adapter..",
            "..config..",
            "io.quarkus..",
            "io.smallrye.mutiny..",
            "io.vertx..",
            "jakarta..",
            "com.fasterxml..",
            "org.eclipse.microprofile..",
            "it.uni.monstertamer.serviceauth..",
        )

    @ArchTest
    val applicationDoesNotDependOnAdaptersOrFrameworks: ArchRule = noClasses()
        .that().resideInAPackage("..application..")
        .should().dependOnClassesThat().resideInAnyPackage(
            "..adapter..",
            "..config..",
            "jakarta.persistence..",
            "jakarta.ws.rs..",
            "org.hibernate..",
            "com.fasterxml..",
            "org.eclipse.microprofile..",
            "io.quarkus..",
            "io.vertx..",
            "it.uni.monstertamer.serviceauth..",
        )

    @ArchTest
    val inboundRestDoesNotDependOnOutboundAdapters: ArchRule = noClasses()
        .that().resideInAPackage("..adapter.inbound.rest..")
        .should().dependOnClassesThat().resideInAnyPackage(
            "..adapter.outbound..",
        )

    @ArchTest
    val outboundAdaptersDoNotDependOnInboundAdapters: ArchRule = noClasses()
        .that().resideInAPackage("..adapter.outbound..")
        .should().dependOnClassesThat().resideInAnyPackage(
            "..adapter.inbound..",
        )

    @ArchTest
    val bffDoesNotImportOtherServicePackages: ArchRule = noClasses()
        .that().resideInAPackage("it.uni.monstertamer.bff..")
        .should().dependOnClassesThat().resideInAnyPackage(
            "it.uni.monstertamer.profile..",
            "it.uni.monstertamer.catalog..",
            "it.uni.monstertamer.collection..",
            "it.uni.monstertamer.encounter..",
            "it.uni.monstertamer.economy..",
            "it.uni.monstertamer.history..",
        )
}
