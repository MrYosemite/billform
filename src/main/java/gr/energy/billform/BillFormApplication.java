package gr.energy.billform;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.ConfigurableApplicationContext;

@SpringBootApplication
@ConfigurationPropertiesScan
public class BillFormApplication {

    public static void main(String[] args) {
        ConfigurableApplicationContext context = SpringApplication.run(BillFormApplication.class, args);
        // The measurement runner is a one-off job: once it is done, end with its exit code.
        if (context.getEnvironment().matchesProfiles("measure")) {
            System.exit(SpringApplication.exit(context));
        }
    }
}
