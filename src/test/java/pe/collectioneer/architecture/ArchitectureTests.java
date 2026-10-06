package pe.collectioneer.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

@AnalyzeClasses(packages = "pe.collectioneer", importOptions = {ImportOption.DoNotIncludeTests.class})
public class ArchitectureTests {

    @ArchTest
    public static final ArchRule domainMustNotDependOnSpring =
            noClasses()
                    .that().resideInAPackage("..domain..")
                    .should().dependOnClassesThat().resideInAPackage("org.springframework..");

    @ArchTest
    public static final ArchRule domainMustNotDependOnJpa =
            noClasses()
                    .that().resideInAPackage("..domain..")
                    .should().dependOnClassesThat().resideInAPackage("jakarta.persistence..");

    @ArchTest
    public static final ArchRule domainMustNotDependOnInfrastructureOrInterfaces =
            noClasses()
                    .that().resideInAPackage("..domain..")
                    .should().dependOnClassesThat().resideInAnyPackage("..infrastructure..", "..interfaces..");

    @ArchTest
    public static final ArchRule applicationMustNotDependOnInterfaces =
            noClasses()
                    .that().resideInAPackage("..application..")
                    .should().dependOnClassesThat().resideInAPackage("..interfaces..");

    @ArchTest
    public static final ArchRule controllersMustResideInInterfacesPackage =
            classes()
                    .that().haveSimpleNameEndingWith("Controller")
                    .should().resideInAPackage("..interfaces.rest..");
}
