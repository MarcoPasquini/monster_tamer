package it.uni.monstertamer.bff

import com.tngtech.archunit.junit.AnalyzeClasses
import com.tngtech.archunit.junit.ArchTest
import com.tngtech.archunit.lang.ArchRule
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses

@AnalyzeClasses(packages = ["it.uni.monstertamer.bff"])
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
}
