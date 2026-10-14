package dev.streamrag.config;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** An embedding or chat model did not respond; reported as 503. */
public class ModelUnavailableException extends ResponseStatusException {

	public ModelUnavailableException(String model, Throwable cause) {
		super(HttpStatus.SERVICE_UNAVAILABLE, "The " + model + " model is not available", cause);
	}
}
