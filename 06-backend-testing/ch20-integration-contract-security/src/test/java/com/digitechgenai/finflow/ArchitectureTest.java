package com.digitechgenai.finflow;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import jakarta.persistence.Entity;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.web.bind.annotation.RestController;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaType;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import com.tngtech.archunit.library.freeze.FreezingArchRule;

/**
 * Chapter 18: FinFlow's module rules (section 18.4.5), checked on every fast build (DECISION:
 * ArchUnit's core API inside an ordinary Jupiter test; no extra test engine).
 */
class ArchitectureTest {

    private static final String ROOT = "com.digitechgenai.finflow";
    private static final List<String> MODULES = List.of("account", "transfer", "ledger", "audit", "risk", "admin");

    private static final JavaClasses PRODUCTION = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages(ROOT);

    private static final JavaClasses TESTS = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.ONLY_INCLUDE_TESTS)
            .importPackages(ROOT);

    @Test
    void controllersNeverUseRepositories() {
        noClasses().that().resideInAPackage("..api..")
                .should().dependOnClassesThat().resideInAPackage("..persistence..")
                .because("controllers only translate HTTP to application calls")
                .check(PRODUCTION);
    }

    @Test
    void aModulesRepositoriesAreUsedOnlyInsideThatModule() {
        for (String module : MODULES) {
            noClasses().that().resideOutsideOfPackage(ROOT + "." + module + "..")
                    .should().dependOnClassesThat().resideInAPackage(ROOT + "." + module + ".persistence..")
                    .because("cross-module access goes through application services, not repositories")
                    .allowEmptyShould(true)   // risk and admin have no persistence package
                    .check(PRODUCTION);
        }
    }

    @Test
    void onlyTheWebLayerMayUseAnotherModulesWebTypes() {
        for (String module : MODULES) {
            noClasses().that().resideOutsideOfPackage(ROOT + "." + module + "..")
                    .and().resideOutsideOfPackage("..api..")
                    .should().dependOnClassesThat().resideInAPackage(ROOT + "." + module + ".api..")
                    .allowEmptyShould(true)
                    .check(PRODUCTION);
        }
    }

    @Test
    void controllersNeverExposeJpaEntities() {
        methods().that().areDeclaredInClassesThat().areAnnotatedWith(RestController.class)
                .and().arePublic()
                .should(notMentionAnEntity())
                .because("the API boundary uses DTOs; an entity in a response leaks columns and lazy proxies")
                .check(PRODUCTION);
    }

    /**
     * Known debt, frozen: {@code shared} should depend on no feature module, but the global exception
     * handler and the caller lookup do (Chapters 13-16). Freezing records today's violations in
     * src/test/resources/archunit_store and fails the build on any NEW one.
     */
    @Test
    void sharedDependsOnNoFeatureModuleExceptTheFrozenDebt() {
        FreezingArchRule.freeze(noClasses().that().resideInAPackage(ROOT + ".shared..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        MODULES.stream().map(m -> ROOT + "." + m + "..").toArray(String[]::new)))
                .check(PRODUCTION);
    }

    /**
     * Chapter 19 widened this rule: a @DataJpaTest that imports the PostgreSQL container is as slow
     * as a @SpringBootTest, and needs Docker, so it belongs to Failsafe too. Web and JSON slices do
     * not start a database and stay in the fast suite.
     */
    @Test
    void everyTestThatStartsSpringBootOrADatabaseIsNamedAsAnIntegrationTest() {
        DescribedPredicate<JavaClass> startsSpringBoot = DescribedPredicate.describe("are annotated with @SpringBootTest",
                type -> type.isAnnotatedWith(SpringBootTest.class));
        // Read from @Import itself: "depends on the class" would also match this test, which names it.
        DescribedPredicate<JavaClass> usesTheDatabaseContainer = DescribedPredicate.describe(
                "@Import(PostgresTestcontainersConfig.class)",
                type -> type.tryGetAnnotationOfType(Import.class.getName())
                        .flatMap(annotation -> annotation.get("value"))
                        .map(value -> Arrays.stream((JavaClass[]) value)
                                .anyMatch(imported -> imported.isEquivalentTo(PostgresTestcontainersConfig.class)))
                        .orElse(false));

        // Chapter 20: tests that start a container themselves (the WireMock contract test) need Docker too.
        // Names as strings: a class literal here would make this test depend on them and match itself.
        DescribedPredicate<JavaClass> startsAContainer = DescribedPredicate.describe(
                "use Testcontainers or WireMockRiskCheck directly",
                type -> type.getSimpleName().endsWith("Test") && type.getDirectDependenciesFromSelf().stream()
                        .map(dependency -> dependency.getTargetClass())
                        .anyMatch(target -> target.getPackageName().startsWith("org.testcontainers")
                                || target.getName().equals("com.digitechgenai.finflow.risk.client.WireMockRiskCheck")));

        classes().that(startsSpringBoot.or(usesTheDatabaseContainer).or(startsAContainer)).and().areTopLevelClasses()
                .should().haveSimpleNameEndingWith("IntegrationTest")
                .because("`./mvnw test` excludes *IntegrationTest; a slow test with another name would slip in")
                .check(TESTS);
    }

    private static ArchCondition<JavaMethod> notMentionAnEntity() {
        DescribedPredicate<JavaClass> entity = DescribedPredicate.describe("a JPA entity",
                type -> type.isAnnotatedWith(Entity.class));
        return new ArchCondition<>("not take or return a JPA entity, also inside generics") {
            @Override
            public void check(JavaMethod method, ConditionEvents events) {
                Set<JavaClass> involved = new java.util.HashSet<>(method.getReturnType().getAllInvolvedRawTypes());
                for (JavaType parameter : method.getParameterTypes()) {
                    involved.addAll(parameter.getAllInvolvedRawTypes());
                }
                involved.stream().filter(entity).forEach(type -> events.add(SimpleConditionEvent.violated(method,
                        method.getFullName() + " uses entity " + type.getName())));
            }
        };
    }
}
