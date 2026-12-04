package it.uni.monstertamer.stats

import com.tngtech.archunit.junit.AnalyzeClasses
import com.tngtech.archunit.junit.ArchTest
import com.tngtech.archunit.lang.ArchRule
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses

@AnalyzeClasses(packages = ["it.uni.monstertamer.stats"])
class MonsterStatsArchitectureTest {
    @ArchTest
    val sharedStatsModuleHasNoFrameworkOrPersistenceDependencies: ArchRule = noClasses()
        .that().resideInAPackage("it.uni.monstertamer.stats..")
        .should().dependOnClassesThat().resideInAnyPackage(
            "io.quarkus..",
            "jakarta..",
            "org.hibernate..",
            "com.fasterxml..",
            "java.sql..",
        )
}
