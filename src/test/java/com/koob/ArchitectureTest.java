package com.koob;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/** Garde-fous de l'architecture hexagonale api / domaine / infra. */
@AnalyzeClasses(packages = "com.koob", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule le_domaine_ne_depend_que_du_jdk = noClasses()
            .that().resideInAPackage("com.koob.domaine..")
            .should().dependOnClassesThat().resideOutsideOfPackages("com.koob.domaine..", "java..")
            .because("le domaine ne doit dépendre ni de Spring, ni de DuckDB, ni des adaptateurs");

    @ArchTest
    static final ArchRule l_api_ne_connait_pas_l_infra = noClasses()
            .that().resideInAPackage("com.koob.api..")
            .should().dependOnClassesThat().resideInAPackage("com.koob.infra..")
            .because("l'api passe par les ports entrants du domaine");

    @ArchTest
    static final ArchRule l_infra_ne_connait_pas_l_api = noClasses()
            .that().resideInAPackage("com.koob.infra..")
            .should().dependOnClassesThat().resideInAPackage("com.koob.api..");

    @ArchTest
    static final ArchRule l_api_n_appelle_pas_les_ports_sortants = noClasses()
            .that().resideInAPackage("com.koob.api..")
            .should().dependOnClassesThat().resideInAnyPackage("com.koob.domaine.port.sortant..", "com.koob.domaine.service..")
            .because("l'api n'utilise que les ports entrants");
}
