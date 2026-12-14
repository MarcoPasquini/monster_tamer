package it.uni.monstertamer.serviceauth

import com.tngtech.archunit.core.importer.ImportOption
import com.tngtech.archunit.junit.AnalyzeClasses
import com.tngtech.archunit.junit.ArchTest
import com.tngtech.archunit.lang.ArchRule
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses

@AnalyzeClasses(
    packages = ["it.uni.monstertamer.serviceauth"],
    importOptions = [ImportOption.DoNotIncludeTests::class],
)
class ServiceAuthArchitectureTest {
    @ArchTest
    val serviceAuthHasNoGameplayOrPersistenceDependencies: ArchRule = noClasses()
        .that().resideInAPackage("it.uni.monstertamer.serviceauth..")
        .should().dependOnClassesThat().resideInAnyPackage(
            "jakarta.persistence..",
            "org.hibernate..",
            "io.quarkus.hibernate..",
            "io.quarkus.panache..",
            "it.uni.monstertamer.profile..",
            "it.uni.monstertamer.catalog..",
            "it.uni.monstertamer.collection..",
            "it.uni.monstertamer.encounter..",
            "it.uni.monstertamer.economy..",
            "it.uni.monstertamer.history..",
            "it.uni.monstertamer.bff..",
            "it.uni.monstertamer.stats..",
        )
}
