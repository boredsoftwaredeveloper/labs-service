package dev.bored.labs.expenses;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AssignableTypeFilter;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/**
 * Guards against the next change forgetting the owner: every repository method and every SQL statement of this feature
 * must be scoped to one account. It scans the packages, so new classes are checked without touching this test.
 */
class QueryScopeTest {

    /** Spring Data's own methods for saving and deleting take the entity, which carries its owner. */
    private static final Set<String> ENTITY_METHODS = Set.of("save", "saveAll", "saveAndFlush", "delete");

    private static List<Class<?>> scan(String basePackage, boolean interfaces) throws ClassNotFoundException {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false) {
            @Override
            protected boolean isCandidateComponent(AnnotatedBeanDefinition beanDefinition) {
                return interfaces == beanDefinition.getMetadata().isInterface();
            }
        };
        scanner.addIncludeFilter(new AssignableTypeFilter(interfaces ? Repository.class : Object.class));
        List<Class<?>> found = new ArrayList<>();
        for (var definition : scanner.findCandidateComponents(basePackage)) {
            found.add(Class.forName(definition.getBeanClassName()));
        }
        return found;
    }

    @Test
    void everyRepositoryMethodTakesTheOwnerOrIsASaveOrDeleteOfAnEntity() throws Exception {
        List<Class<?>> repositories = scan("dev.bored.labs.expenses.repo", true);
        assertThat(repositories).as("the repositories were found").hasSizeGreaterThanOrEqualTo(4);

        List<String> unscoped = new ArrayList<>();
        for (Class<?> repository : repositories) {
            for (Method method : repository.getDeclaredMethods()) {
                assertThat(method.isAnnotationPresent(Modifying.class) || method.isAnnotationPresent(Query.class))
                        .as(method + " must be a derived query: no @Modifying and no @Query").isFalse();
                boolean takesTheOwner = false;
                for (Parameter parameter : method.getParameters()) {
                    assertThat(parameter.isNamePresent()).as("compiled with -parameters").isTrue();
                    takesTheOwner |= parameter.getName().equals("ownerSub");
                }
                if (!takesTheOwner && !ENTITY_METHODS.contains(method.getName())) {
                    unscoped.add(repository.getSimpleName() + "." + method.getName());
                }
            }
        }

        assertThat(unscoped).as("repository methods without an ownerSub parameter").isEmpty();
    }

    @Test
    void everySqlStatementOfTheReadSideIsFilteredByTheOwner() throws Exception {
        List<Class<?>> queryClasses = scan("dev.bored.labs.expenses.query", false);
        assertThat(queryClasses).as("the query classes were found").isNotEmpty();

        List<String> unscoped = new ArrayList<>();
        int statements = 0;
        for (Class<?> queries : queryClasses) {
            for (var field : queries.getDeclaredFields()) {
                if (field.getName().endsWith("_SQL") && Modifier.isStatic(field.getModifiers())) {
                    field.setAccessible(true);
                    statements++;
                    if (!((String) field.get(null)).contains("owner_sub = :sub")) {
                        unscoped.add(queries.getSimpleName() + "." + field.getName());
                    }
                }
            }
        }

        assertThat(statements).as("the statements were found").isGreaterThanOrEqualTo(2);
        assertThat(unscoped).as("statements without owner_sub = :sub").isEmpty();
    }
}
