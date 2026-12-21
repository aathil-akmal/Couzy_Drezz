package com.couzydrezz.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaType;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import jakarta.persistence.Entity;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.RestController;

/**
 * Architecture rules from Section 3, enforced on every build:
 *
 * <ol>
 *   <li>Entities hold IDs, never another business module's types.</li>
 *   <li>Outside code reaches a module only through its {@code api} package, so
 *       entities, repositories and implementations stay private.</li>
 *   <li>Controllers never return JPA entities.</li>
 * </ol>
 */
class ModuleBoundaryArchitectureTest {

    private static final List<String> MODULES = List.of(
            "auth", "user", "catalog", "inventory", "cart", "order", "payment", "review");

    private static final JavaClasses PRODUCTION_CLASSES = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.couzydrezz");

    @Test
    void entities_reference_other_modules_by_id_only() {
        for (String module : MODULES) {
            String[] otherModules = MODULES.stream()
                    .filter(other -> !other.equals(module))
                    .map(other -> "com.couzydrezz." + other + "..")
                    .toArray(String[]::new);

            ArchRule rule = noFields()
                    .that().areDeclaredInClassesThat().areAnnotatedWith(Entity.class)
                    .and().areDeclaredInClassesThat().resideInAPackage("com.couzydrezz." + module + "..")
                    .should().haveRawType(JavaClass.Predicates.resideInAnyPackage(otherModules))
                    // No entities exist yet in Phase 0; the rule activates with the first entity.
                    .allowEmptyShould(true);

            rule.check(PRODUCTION_CLASSES);
        }
    }

    @Test
    void modules_are_reachable_from_outside_only_through_their_api_package() {
        for (String module : MODULES) {
            ArchRule rule = noClasses()
                    .that().resideOutsideOfPackage("com.couzydrezz." + module + "..")
                    .should().dependOnClassesThat(
                            JavaClass.Predicates.resideInAPackage("com.couzydrezz." + module + "..")
                                    .and(JavaClass.Predicates.resideOutsideOfPackage(
                                            "com.couzydrezz." + module + ".api..")));

            rule.check(PRODUCTION_CLASSES);
        }
    }

    @Test
    void controllers_never_return_jpa_entities() {
        ArchRule rule = noMethods()
                .that().areDeclaredInClassesThat().areAnnotatedWith(RestController.class)
                .should(returnAJpaEntity());

        rule.check(PRODUCTION_CLASSES);
    }

    private static ArchCondition<JavaMethod> returnAJpaEntity() {
        return new ArchCondition<>("return a JPA entity") {
            @Override
            public void check(JavaMethod method, ConditionEvents events) {
                JavaType returnType = method.getReturnType();
                boolean returnsEntity = returnType.getAllInvolvedRawTypes().stream()
                        .anyMatch(rawType -> rawType.isAnnotatedWith(Entity.class));
                if (returnsEntity) {
                    events.add(SimpleConditionEvent.violated(
                            method,
                            method.getFullName() + " returns JPA entity type " + returnType.getName()));
                }
            }
        };
    }
}
