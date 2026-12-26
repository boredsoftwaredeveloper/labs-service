package dev.bored.labs.expenses;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AssignableTypeFilter;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/**
 * Guards against the next change forgetting the owner, or going around JPA: every repository method must be scoped to
 * one account, every query written by hand must be read-only JPQL that filters by the owner, and the main code must not
 * use JDBC or native SQL at all. It scans, so new classes are checked without touching this test.
 */
class QueryScopeTest {

    /** Spring Data's own methods for saving and deleting take the entity, which carries its owner. */
    private static final Set<String> ENTITY_METHODS = Set.of("save", "saveAll", "saveAndFlush", "delete");

    private static final List<String> FORBIDDEN_IN_MAIN =
            List.of("JdbcClient", "JdbcTemplate", "nativeQuery", "@Modifying", "createNativeQuery");

    private static List<Class<?>> repositories() throws ClassNotFoundException {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false) {
            @Override
            protected boolean isCandidateComponent(AnnotatedBeanDefinition beanDefinition) {
                return beanDefinition.getMetadata().isInterface();
            }
        };
        scanner.addIncludeFilter(new AssignableTypeFilter(Repository.class));
        List<Class<?>> found = new ArrayList<>();
        for (var definition : scanner.findCandidateComponents("dev.bored.labs.expenses.repo")) {
            found.add(Class.forName(definition.getBeanClassName()));
        }
        return found;
    }

    @Test
    void everyRepositoryMethodTakesTheOwnerOrIsASaveOrDeleteOfAnEntity() throws Exception {
        List<Class<?>> repositories = repositories();
        assertThat(repositories).as("the repositories were found").hasSizeGreaterThanOrEqualTo(4);

        List<String> unscoped = new ArrayList<>();
        for (Class<?> repository : repositories) {
            for (Method method : repository.getDeclaredMethods()) {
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
    void everyQueryWrittenByHandIsReadOnlyJpqlThatFiltersByTheOwner() throws Exception {
        List<String> wrong = new ArrayList<>();
        int queries = 0;
        for (Class<?> repository : repositories()) {
            for (Method method : repository.getDeclaredMethods()) {
                String name = repository.getSimpleName() + "." + method.getName();
                if (method.isAnnotationPresent(Modifying.class)) {
                    wrong.add(name + " is @Modifying");
                }
                Query query = method.getAnnotation(Query.class);
                if (query != null) {
                    queries++;
                    if (query.nativeQuery()) {
                        wrong.add(name + " is a native query");
                    }
                    if (!query.value().contains("ownerSub = :ownerSub")) {
                        wrong.add(name + " does not filter by ownerSub = :ownerSub");
                    }
                }
            }
        }

        assertThat(queries).as("the queries were found").isGreaterThanOrEqualTo(4);
        assertThat(wrong).isEmpty();
    }

    @Test
    void theMainCodeUsesNeitherJdbcNorNativeSql() throws IOException {
        List<String> found = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                String text = Files.readString(file);
                for (String token : FORBIDDEN_IN_MAIN) {
                    if (text.contains(token)) {
                        found.add(file + " uses " + token);
                    }
                }
            }
        }

        assertThat(found).isEmpty();
    }
}
