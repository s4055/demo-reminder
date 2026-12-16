package demo.ai.reminder.config;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.util.StringUtils;

import java.util.List;

public class RequiredPropertiesEnvironmentPostProcessor implements EnvironmentPostProcessor {

    static final String REQUIRED_PROPERTIES_KEY = "app.required-properties";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        List<String> missing = Binder.get(environment)
                .bind(REQUIRED_PROPERTIES_KEY, Bindable.listOf(String.class))
                .orElse(List.of())
                .stream()
                .filter(name -> !StringUtils.hasText(environment.getProperty(name)))
                .toList();
        if (!missing.isEmpty()) {
            throw new IllegalStateException("Required properties are not set: " + String.join(", ", missing));
        }
    }
}
