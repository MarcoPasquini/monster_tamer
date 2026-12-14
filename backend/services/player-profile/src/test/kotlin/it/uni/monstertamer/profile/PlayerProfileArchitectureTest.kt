package it.uni.monstertamer.profile

import com.tngtech.archunit.core.importer.ImportOption
import com.tngtech.archunit.junit.AnalyzeClasses
import com.tngtech.archunit.junit.ArchTest
import com.tngtech.archunit.lang.ArchRule
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses

@AnalyzeClasses(
    packages = ["it.uni.monstertamer.profile"],
    importOptions = [ImportOption.DoNotIncludeTests::class],
)
class PlayerProfileArchitectureTest {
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
            "it.uni.monstertamer.serviceauth..",
        )

    @ArchTest
    val restDoesNotDependOnOutboundAdapters: ArchRule = noClasses()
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
    val serviceDoesNotImportOtherServicePackages: ArchRule = noClasses()
        .that().resideInAPackage("it.uni.monstertamer.profile..")
        .should().dependOnClassesThat().resideInAnyPackage(
            "it.uni.monstertamer.catalog..",
            "it.uni.monstertamer.collection..",
            "it.uni.monstertamer.encounter..",
            "it.uni.monstertamer.economy..",
            "it.uni.monstertamer.history..",
            "it.uni.monstertamer.bff..",
        )
}
