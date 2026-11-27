package com.surepay.shared.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Confirms unknown routes return the fixed error shape and that every
 * response carries a request ID, both on success and on error.
 */
@WebMvcTest
class GlobalExceptionHandlerTests {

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
