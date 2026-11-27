package com.surepay.shared.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.surepay.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Confirms unknown routes return the fixed error shape and that every
 * response carries a request ID. A full context is needed (not a
 * {@code @WebMvcTest} slice) because the app-wide authentication
 * interceptor now depends on Redis-backed beans.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class GlobalExceptionHandlerIT {

	@Autowired
	private MockMvc mockMvc;

	@Test
	void unknownRouteReturnsFixedErrorShape() throws Exception {
		mockMvc.perform(get("/v1/does-not-exist").accept(MediaType.APPLICATION_JSON))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.error.type").value("invalid_request_error"))
				.andExpect(jsonPath("$.error.code").value("not_found"))
				.andExpect(header().exists(RequestIdFilter.HEADER));
	}
}
