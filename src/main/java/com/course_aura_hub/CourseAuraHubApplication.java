package com.course_aura_hub;

import com.course_aura_hub.config.ProductionConfigGuard;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.util.TimeZone;

@SpringBootApplication
public class CourseAuraHubApplication {

	/** Dates and reports are in UTC, so the app runs on UTC whatever the server's own time zone is. */
	public static final String TIME_ZONE = "UTC";

	public static void main(String[] args) {
		// LocalDate.now() must give the same day everywhere: enrollment dates, drip unlocks and the funnel's UTC
		// windows all compare against it, and a server (or developer PC) in +07:00 is a day ahead after 17:00 UTC
		TimeZone.setDefault(TimeZone.getTimeZone(TIME_ZONE));
		SpringApplication application = new SpringApplication(CourseAuraHubApplication.class);
		// With APP_ENVIRONMENT=production, an unsafe setting stops the app before anything starts
		application.addInitializers(new ProductionConfigGuard());
		application.run(args);
	}

}
