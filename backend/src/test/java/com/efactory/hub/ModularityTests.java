package com.efactory.hub;

import com.efactory.hub.documents.AnonymisedStore;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.modulith.docs.Documenter;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Fails the build if a module reaches into another module's internal packages or modules depend
 * on each other in a cycle. Also writes module diagrams to build/spring-modulith-docs.
 */
class ModularityTests {

    private final ApplicationModules modules = ApplicationModules.of(FactoryHubApplication.class);

    @Test
    void modulesRespectTheirBoundaries() {
        modules.verify();
    }

    @Test
    void writeModuleDocumentation() {
        new Documenter(modules).writeModulesAsPlantUml().writeIndividualModulesAsPlantUml();
    }

    /** Only the Anonymisation module writes to the anonymised bucket vendors read from (FR-CF-01, D-41). */
    @Test
    void onlyAnonymisationStoresAnonymisedFiles() {
        noClasses().that().resideOutsideOfPackages("com.efactory.hub.anonymisation..", "com.efactory.hub.documents..")
                .should().dependOnClassesThat().areAssignableTo(AnonymisedStore.class)
                .check(new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                        .importPackages("com.efactory.hub"));
    }
}
