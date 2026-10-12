package dev.streamrag;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class StreamragApplication {

	public static void main(String[] args) {
		SpringApplication.run(StreamragApplication.class, args);
	}

}
